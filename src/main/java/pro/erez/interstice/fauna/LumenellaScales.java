package pro.erez.interstice.fauna;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.fauna.LowerSeaFauna.Habitat;
import pro.erez.interstice.gear.ShoreEquipment;
import pro.erez.interstice.tide.TidePhase;
import pro.erez.interstice.tide.TideState;

/** A school has to reach its feeding grounds before the falling tide can leave a scale on shore. */
final class LumenellaScales extends SavedData {
    private static final Factory<LumenellaScales> FACTORY = new Factory<>(LumenellaScales::new, LumenellaScales::load, null);
    private final Map<Habitat, Long> feeding = new EnumMap<>(Habitat.class);
    private final Map<Habitat, Long> deposited = new EnumMap<>(Habitat.class);

    static void watch(ServerLevel level, Habitat habitat, TideState tide, Vec3 school) {
        BlockPos ledge = habitat.scaleLedge;
        if (ledge == null || (tide.phase() != TidePhase.SURGE && tide.phase() != TidePhase.EBB)) return;
        double distance = school.distanceToSqr(habitat.feedingGround);
        long cycle = tide.totalCycles();
        LumenellaScales data = level.getDataStorage().computeIfAbsent(FACTORY, "interstice_lumenella_scales");
        if (tide.phase() == TidePhase.SURGE) {
            if (tide.progress() >= .45F && distance <= 3.5 * 3.5 && data.feeding.getOrDefault(habitat, -1L) < cycle) {
                data.feeding.put(habitat, cycle);
                data.setDirty();
            }
            return;
        }
        if (tide.progress() < .50F || distance < 4.25 * 4.25 || data.feeding.getOrDefault(habitat, -1L) != cycle
                || data.deposited.getOrDefault(habitat, -1L) >= cycle || !level.getWorldBorder().isWithinBounds(ledge)) return;
        var chunk = level.getChunkSource().getChunkNow(ledge.getX() >> 4, ledge.getZ() >> 4);
        if (chunk == null || !chunk.getBlockState(ledge).isAir()
                || !chunk.getBlockState(ledge.below()).isFaceSturdy(level, ledge.below(), Direction.UP)) return;
        if (level.players().stream().noneMatch(player -> player.isAlive() && !player.isSpectator() && player.distanceToSqr(Vec3.atCenterOf(ledge)) <= 28 * 28)) return;
        var item = new ItemEntity(level, ledge.getX() + .5, ledge.getY() + .13, ledge.getZ() + .5,
                new ItemStack(ShoreEquipment.SCALE.get()), 0, 0, 0);
        item.setDefaultPickUpDelay();
        if (level.addFreshEntity(item)) {
            data.deposited.put(habitat, cycle);
            data.setDirty();
        }
    }

    private static LumenellaScales load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new LumenellaScales();
        var fed = tag.getCompound("Feeding");
        var shed = tag.getCompound("Deposited");
        for (Habitat habitat : Habitat.values()) {
            String key = habitat.name();
            if (fed.contains(key, Tag.TAG_LONG)) data.feeding.put(habitat, fed.getLong(key));
            if (shed.contains(key, Tag.TAG_LONG)) data.deposited.put(habitat, shed.getLong(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var fed = new CompoundTag();
        var shed = new CompoundTag();
        feeding.forEach((habitat, cycle) -> fed.putLong(habitat.name(), cycle));
        deposited.forEach((habitat, cycle) -> shed.putLong(habitat.name(), cycle));
        tag.put("Feeding", fed);
        tag.put("Deposited", shed);
        return tag;
    }
}
