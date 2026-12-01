package pro.erez.familyplanning;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import pro.erez.familyplanning.FamilyLedger.Child;
import pro.erez.familyplanning.FamilyLedger.Milestone;
import pro.erez.familyplanning.FamilyLedger.Produce;

/** One marked crop per walk. A harvested item stays in the family ledger until a guardian receives it. */
final class FamilyChildErrands {
    enum Result { STARTED, DELIVERED, BUSY, UNAVAILABLE, UNRIPE, BLOCKED, NO_ROOM }

    private record Job(UUID actor, BlockPos crop, BlockPos stand, BlockPos delivery, long expires) {}
    private final Map<UUID, Job> jobs = new HashMap<>();

    Result start(ServerPlayer actor, FamilyChild child, FamilyLedger ledger) throws IOException {
        UUID id = child.getUUID();
        Child record = ledger.child(id);
        if (!record.canCare(actor.getUUID())) return Result.UNAVAILABLE;
        if (jobs.containsKey(id)) return Result.BUSY;
        if (record.parcel() != null) return collect(actor, record, ledger);
        BlockPos crop = cropAt(actor, record, ledger.travel(id));
        if (!record.canHelp() || !child.canRunErrand() || crop == null) {
            return Result.UNAVAILABLE;
        }
        var state = actor.serverLevel().getBlockState(crop);
        if (!(state.getBlock() instanceof CropBlock plant) || !plant.isMaxAge(state)) return Result.UNRIPE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos stand = crop.relative(direction);
            if (!child.requestErrand(actor, stand)) continue;
            jobs.put(id, new Job(actor.getUUID(), crop, stand, actor.blockPosition(),
                actor.server.overworld().getGameTime() + 1200));
            return Result.STARTED;
        }
        return Result.BLOCKED;
    }

    void tick(MinecraftServer server, FamilyLedger ledger, FamilyChildren children) throws IOException {
        long now = server.overworld().getGameTime();
        var iterator = jobs.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            FamilyChild child = children.live(entry.getKey());
            Child record = ledger.child(entry.getKey());
            Job job = entry.getValue();
            ServerPlayer actor = server.getPlayerList().getPlayer(job.actor());
            if (child != null && actor != null && !actor.isSpectator() && actor.level() == child.level()
                    && record != null && record.canCare(actor.getUUID()) && now < job.expires()
                    && child.onErrand() && child.canRunErrand()
                    && job.crop().equals(cropAt(actor, record, ledger.travel(record.id())))) {
                if (record.parcel() == null) {
                    if (child.distanceToSqr(job.stand().getBottomCenter()) > 1.1) continue;
                    if (harvest(actor, child, record, job.crop(), ledger) && child.requestErrand(actor, job.delivery())) continue;
                } else {
                    if (child.distanceToSqr(job.delivery().getBottomCenter()) > 2.25) continue;
                    if (actor.distanceToSqr(child) <= 9) {
                        Result result = collect(actor, record, ledger);
                        actor.sendSystemMessage(FamilyPlanning.msg("garden." + result.name().toLowerCase(java.util.Locale.ROOT)));
                    }
                }
            }
            iterator.remove();
            if (child != null) child.finishErrand();
        }
    }

    private boolean harvest(ServerPlayer actor, FamilyChild child, Child record, BlockPos crop, FamilyLedger ledger) throws IOException {
        var level = actor.serverLevel();
        if (!crop.equals(cropAt(actor, record, ledger.travel(record.id()))) || !level.mayInteract(actor, crop)) return false;
        var state = level.getBlockState(crop);
        if (!(state.getBlock() instanceof CropBlock plant) || !plant.isMaxAge(state)) return false;
        Produce produce = state.is(Blocks.CARROTS) ? Produce.CARROT : state.is(Blocks.POTATOES) ? Produce.POTATO : null;
        if (produce == null || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, crop, state, actor)).isCanceled()) return false;
        if (!level.getBlockState(crop).equals(state) || !level.setBlockAndUpdate(crop, plant.getStateForAge(0))) return false;
        try {
            ledger.commitChild(record.withParcel(produce));
        } catch (IOException error) {
            level.setBlockAndUpdate(crop, state);
            throw error;
        }
        child.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
    }

    private static BlockPos cropAt(ServerPlayer actor, Child record, FamilyLedger.Travel travel) {
        if (travel != null && travel.garden() != null
                && actor.serverLevel().dimension().location().toString().equals(travel.dimension())) {
            var crop = BlockPos.of(travel.garden());
            if (actor.distanceToSqr(crop.getCenter()) <= 36 && actor.serverLevel().hasChunkAt(crop)
                    && FamilyHome.usable(actor, BlockPos.of(travel.position()), FamilyHome.Place.GARDEN, crop) != null) return crop;
        }
        var homeCrop = record.places().get(FamilyHome.Place.GARDEN);
        return FamilyHome.canAssign(actor, record, FamilyHome.Place.GARDEN, homeCrop) ? homeCrop : null;
    }

    private Result collect(ServerPlayer actor, Child record, FamilyLedger ledger) throws IOException {
        ItemStack item = new ItemStack(record.parcel() == Produce.CARROT ? Items.CARROT : Items.POTATO);
        var inventory = actor.getInventory();
        if (inventory.getSlotWithRemainingSpace(item) < 0 && inventory.getFreeSlot() < 0) return Result.NO_ROOM;
        ledger.commitChild(record.withParcel(null).withMilestone(Milestone.FIRST_HARVEST));
        if (!inventory.add(item)) actor.drop(item, false);
        return Result.DELIVERED;
    }

    boolean active(UUID child) { return jobs.containsKey(child); }

    void cancel(UUID id, FamilyChildren children) {
        if (jobs.remove(id) == null) return;
        FamilyChild child = children.live(id);
        if (child != null) child.finishErrand();
    }

    void clear() { jobs.clear(); }
}
