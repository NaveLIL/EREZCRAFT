package pro.erez.portmarket;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The first community contract builds a working refuelling station at the lower NS-01 pier. */
final class PortProject {
    static final ResourceKey<Level> REGION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse("interstice:islands_v6"));
    private static final BlockPos NS_01 = new BlockPos(24, 38, 14);
    private static final BlockPos ANCHOR = new BlockPos(214, 39, 1290);
    private static final double NS_01_RADIUS = 20;
    private static final double ANCHOR_RADIUS = 18;
    static final int FREIGHT = 2;
    static final int COMPLETE = 3;
    static final int FUEL_CAPACITY = 128;

    record Snapshot(int stage, int delivered, int required, int fuel, BlockPos site, BlockPos source,
            boolean freightInTransit) {}

    private PortProject() {}

    static int required(int stage) {
        return switch (stage) {
            case 0 -> 16;
            case 1 -> 4;
            case FREIGHT -> 12;
            default -> 0;
        };
    }

    static Snapshot snapshot(ServerPlayer player) {
        var region = player.server.getLevel(REGION);
        if (region == null) return new Snapshot(-1, 0, 0, 0, null, null, false);
        var data = PortProjectData.get(region);
        if (data.site == null) return new Snapshot(-1, 0, 0, 0, null, null, false);
        return new Snapshot(data.stage, data.delivered, required(data.stage), data.fuel, data.site.counter(),
                data.site.source(), data.manifest != null);
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var sourceBollard = Commands.argument("sourceBollard", BlockPosArgument.blockPos())
                .executes(PortProject::setupContext);
        var sourceCounter = Commands.argument("sourceCounter", BlockPosArgument.blockPos()).then(sourceBollard);
        var bollard = Commands.argument("bollard", BlockPosArgument.blockPos()).then(sourceCounter);
        var counter = Commands.argument("counter", BlockPosArgument.blockPos()).then(bollard);
        var setup = Commands.literal("setup").requires(source -> source.hasPermission(4))
                .then(counter);
        dispatcher.register(Commands.literal("erezmarket").then(Commands.literal("project")
                .then(Commands.literal("status").executes(context -> status(context.getSource().getPlayerOrException())))
                .then(Commands.literal("contribute").executes(context -> contribute(context.getSource().getPlayerOrException())))
                .then(Commands.literal("freight_load").executes(context -> load(context.getSource().getPlayerOrException())))
                .then(Commands.literal("freight_unload").executes(context -> unload(context.getSource().getPlayerOrException())))
                .then(Commands.literal("freight_cancel").executes(context -> cancel(context.getSource().getPlayerOrException())))
                .then(Commands.literal("refuel").executes(context -> refuel(context.getSource().getPlayerOrException())))
                .then(Commands.literal("freight_forget").requires(source -> source.hasPermission(4))
                        .executes(context -> forget(context.getSource())))
                .then(setup)));
    }

    private static int setupContext(CommandContext<CommandSourceStack> context) {
        var site = new PortProjectData.Site(BlockPosArgument.getBlockPos(context, "counter"),
                BlockPosArgument.getBlockPos(context, "bollard"), BlockPosArgument.getBlockPos(context, "sourceCounter"),
                BlockPosArgument.getBlockPos(context, "sourceBollard"));
        return setup(context.getSource(), site);
    }

    private static int setup(CommandSourceStack source, PortProjectData.Site site) {
        ServerLevel level = source.getLevel();
        if (!REGION.equals(level.dimension()) || !site.counter().closerThan(NS_01, NS_01_RADIUS)
                || !site.source().closerThan(ANCHOR, ANCHOR_RADIUS)
                || !nearBollard(site.counter(), site.bollard()) || !nearBollard(site.source(), site.sourceBollard())) {
            source.sendFailure(message("setup_region"));
            return 0;
        }
        var data = PortProjectData.get(level);
        if (data.site != null) {
            source.sendFailure(message("already_configured"));
            return 0;
        }
        if (!PortProjectWorks.suitable(level, site)) {
            source.sendFailure(message("setup_footing"));
            return 0;
        }
        data.site = site;
        data.setDirty();
        PortProjectWorks.reconcile(level, site, 0, false);
        PortProjectWorks.reconcile(level, site, 0, true);
        source.sendSuccess(() -> message("configured"), true);
        return 1;
    }

    private static boolean nearBollard(BlockPos counter, BlockPos bollard) {
        return !counter.equals(bollard) && Math.abs(counter.getY() - bollard.getY()) <= 1
                && counter.distSqr(bollard) <= 8 * 8;
    }

    private static int forget(CommandSourceStack source) {
        var level = source.getLevel();
        if (!REGION.equals(level.dimension())) return 0;
        var data = PortProjectData.get(level);
        if (data.manifest == null) return 0;
        data.manifest = null;
        data.setDirty();
        source.sendSuccess(() -> message("freight_forgotten"), true);
        return 1;
    }

    static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().getLevel(REGION);
        if (level == null || level.players().isEmpty() || level.getGameTime() % 40 != 0) return;
        var data = PortProjectData.get(level);
        if (data.site == null) return;
        if (level.isPositionEntityTicking(data.site.counter())) {
            PortProjectWorks.reconcile(level, data.site, data.stage, false);
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && player.distanceToSqr(Vec3.atCenterOf(data.site.counter())) <= 8 * 8) {
                    PortProgress.completed(player, "port_project_visit");
                }
            }
        }
        if (level.isPositionEntityTicking(data.site.source())) PortProjectWorks.reconcile(level, data.site, data.stage, true);
    }

    static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !REGION.equals(player.level().dimension())) return;
        var data = PortProjectData.get(player.serverLevel());
        if (data.site == null) return;
        var at = event.getPos();
        var site = data.site;
        boolean source = at.equals(site.source()) || at.equals(site.source().above());
        if (!source && !at.equals(site.counter()) && !at.equals(site.counter().above())) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (source) {
            if (player.getMainHandItem().isEmpty()) status(player);
            else load(player);
        } else if (data.stage == COMPLETE) {
            refuel(player);
        } else if (data.stage == FREIGHT && player.getMainHandItem().isEmpty()) {
            unload(player);
        } else if (player.getMainHandItem().isEmpty()) {
            status(player);
        } else {
            contribute(player);
        }
    }

    static void protectBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && reserved(level, event.getPos())) event.setCanceled(true);
    }

    static void protectPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            if (multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> reserved(level, snapshot.getPos()))) {
                event.setCanceled(true);
            }
        } else if (reserved(level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    static void protectExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && REGION.equals(level.dimension())) {
            event.getAffectedBlocks().removeIf(pos -> reserved(level, pos));
        }
    }

    static void protectPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !REGION.equals(level.dimension())) return;
        if (reserved(level, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var move = event.getStructureHelper();
        if (move != null && move.resolve() && (move.getToPush().stream().anyMatch(pos -> reserved(level, pos)
                || reserved(level, pos.relative(move.getPushDirection())))
                || move.getToDestroy().stream().anyMatch(pos -> reserved(level, pos)))) event.setCanceled(true);
    }

    private static boolean reserved(ServerLevel level, BlockPos at) {
        if (!REGION.equals(level.dimension())) return false;
        var site = PortProjectData.get(level).site;
        if (site == null || !at.closerThan(site.counter(), 15) && !at.closerThan(site.source(), 15)) return false;
        var plan = PortProjectWorks.plan(site);
        var foundation = plan.get(at.above());
        return plan.containsKey(at) || (foundation != null && foundation.needsFoundation())
                || at.equals(site.bollard()) || at.equals(site.sourceBollard());
    }

    private static int status(ServerPlayer player) {
        var data = snapshot(player);
        return switch (data.stage()) {
            case -1 -> error(player, "unavailable");
            case 0 -> tell(player, "stage_platform", data.delivered(), data.required());
            case 1 -> tell(player, "stage_lights", data.delivered(), data.required());
            case FREIGHT -> tell(player, data.freightInTransit() ? "stage_freight_arrival" : "stage_freight_departure",
                    data.required());
            default -> tell(player, "stage_open", data.fuel(), FUEL_CAPACITY);
        };
    }

    private static int contribute(ServerPlayer player) {
        var data = interact(player, false);
        if (data == null) return 0;
        Item expected = switch (data.stage) {
            case 0 -> Items.STONE_BRICKS;
            case 1 -> Items.LANTERN;
            default -> null;
        };
        ItemStack held = player.getMainHandItem();
        if (expected == null || !ItemStack.isSameItemSameComponents(held, new ItemStack(expected))) {
            status(player);
            return 0;
        }
        int amount = Math.min(held.getCount(), required(data.stage) - data.delivered);
        held.shrink(amount);
        data.contribute(amount);
        PortProjectWorks.reconcile(player.serverLevel(), data.site, data.stage, false);
        PortProgress.completed(player, "project_contribute");
        return tell(player, "contributed", amount, expected.getDescription());
    }

    private static int load(ServerPlayer player) {
        var data = interact(player, true);
        if (data == null) return 0;
        if (data.stage != FREIGHT || data.manifest != null) {
            status(player);
            return 0;
        }
        var held = player.getMainHandItem();
        int amount = required(FREIGHT);
        if (!ItemStack.isSameItemSameComponents(held, new ItemStack(Items.COPPER_BLOCK)) || held.getCount() < amount) {
            return error(player, "load_copper", amount);
        }
        var ship = PortProjectShip.atBerth(player, data.site.sourceBollard(), null);
        if (ship == null) return error(player, "moor_here");
        var locker = ship.deckLocker(player.serverLevel());
        int slot = locker == null ? -1 : PortProjectShip.availableSlot(locker);
        if (slot < 0) return error(player, "locker_full");
        var manifest = new PortProjectData.Manifest(UUID.randomUUID(), ship.body().getUniqueId(), locker.inventoryId(), amount);
        held.shrink(amount);
        locker.setItem(slot, PortProjectShip.sealed(manifest));
        data.manifest = manifest;
        data.setDirty();
        return tell(player, "freight_loaded", amount);
    }

    private static int cancel(ServerPlayer player) {
        var data = interact(player, true);
        if (data == null) return 0;
        var manifest = data.manifest;
        if (manifest == null) return error(player, "freight_not_loaded");
        var ship = PortProjectShip.atBerth(player, data.site.sourceBollard(), manifest.ship());
        if (ship == null) return error(player, "moor_freight");
        var locker = ship.deckLocker(player.serverLevel());
        int slot = locker == null ? -1 : PortProjectShip.findParcel(locker, manifest);
        if (slot < 0) return error(player, "freight_missing");
        locker.setItem(slot, new ItemStack(Items.COPPER_BLOCK, manifest.units()));
        data.manifest = null;
        data.setDirty();
        return tell(player, "freight_cancelled");
    }

    private static int unload(ServerPlayer player) {
        var data = interact(player, false);
        if (data == null) return 0;
        if (data.stage != FREIGHT) {
            status(player);
            return 0;
        }
        var manifest = data.manifest;
        if (manifest == null) return error(player, "stage_freight_departure", required(FREIGHT));
        var ship = PortProjectShip.atBerth(player, data.site.bollard(), manifest.ship());
        if (ship == null) return error(player, "moor_freight");
        var locker = ship.deckLocker(player.serverLevel());
        int slot = locker == null ? -1 : PortProjectShip.findParcel(locker, manifest);
        if (slot < 0) return error(player, "freight_missing");
        locker.removeItem(slot, manifest.units());
        data.manifest = null;
        data.contribute(manifest.units());
        PortProjectWorks.reconcile(player.serverLevel(), data.site, COMPLETE, false);
        PortProgress.completed(player, "project_contribute");
        PortProgress.completed(player, "project_freight");
        return tell(player, "freight_unloaded");
    }

    private static int refuel(ServerPlayer player) {
        var data = interact(player, false);
        if (data == null) return 0;
        if (data.stage != COMPLETE) {
            status(player);
            return 0;
        }
        if (!PortProjectWorks.reconcile(player.serverLevel(), data.site, COMPLETE, false)) return error(player, "work_area_blocked");
        ItemStack held = player.getMainHandItem();
        if (ItemStack.isSameItemSameComponents(held, new ItemStack(Items.COAL))) {
            int amount = Math.min(held.getCount(), FUEL_CAPACITY - data.fuel);
            if (amount == 0) return error(player, "stock_full");
            held.shrink(amount);
            data.fuel += amount;
            data.setDirty();
            return tell(player, "stocked", amount, data.fuel);
        }
        if (!held.isEmpty()) {
            status(player);
            return 0;
        }
        if (data.fuel == 0) return error(player, "stock_empty");
        var ship = PortProjectShip.atBerth(player, data.site.bollard(), null);
        if (ship == null) return error(player, "moor_here");
        int sent = ship.fuel(player.serverLevel(), Math.min(16, data.fuel));
        if (sent == 0) return error(player, "bunker_full");
        data.fuel -= sent;
        data.setDirty();
        return tell(player, "fuel_sent", sent, data.fuel);
    }

    private static PortProjectData interact(ServerPlayer player, boolean source) {
        var level = player.serverLevel();
        if (!REGION.equals(level.dimension())) {
            tell(player, "travel_to_project");
            return null;
        }
        var data = PortProjectData.get(level);
        if (data.site == null) {
            tell(player, "unavailable");
            return null;
        }
        var at = source ? data.site.source() : data.site.counter();
        if (!player.isAlive() || player.isSpectator() || player.isFakePlayer() || player.isPassenger()
                || player.isInWaterOrBubble() || player.isInLava() || !player.onGround()
                || !loaded(level, at) || !level.mayInteract(player, at) || !player.canInteractWithBlock(at, 0)
                || !level.getBlockState(at).is(source ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE)) {
            tell(player, source ? "near_source" : "near_counter");
            return null;
        }
        return data;
    }

    static boolean loaded(ServerLevel level, BlockPos at) {
        return !level.isOutsideBuildHeight(at) && level.getWorldBorder().isWithinBounds(at) && level.hasChunkAt(at);
    }

    private static Component message(String code, Object... args) {
        return Component.translatable("erez_port_market.project." + code, args);
    }

    private static int tell(ServerPlayer player, String code, Object... args) {
        player.sendSystemMessage(message(code, args));
        return 1;
    }

    private static int error(ServerPlayer player, String code, Object... args) {
        player.sendSystemMessage(message(code, args));
        return 0;
    }
}
