package pro.erez.portmarket;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** The public project has one construction account and at most one open freight manifest. */
final class PortProjectData extends SavedData {
    private static final Factory<PortProjectData> FACTORY = new Factory<>(PortProjectData::new, PortProjectData::load);

    record Site(BlockPos counter, BlockPos bollard, BlockPos source, BlockPos sourceBollard) {
        Site {
            counter = counter.immutable();
            bollard = bollard.immutable();
            source = source.immutable();
            sourceBollard = sourceBollard.immutable();
        }
    }

    record Manifest(UUID id, UUID ship, UUID locker, int units) {}

    Site site;
    Manifest manifest;
    int stage;
    int delivered;
    int fuel;

    static PortProjectData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "erez_port_project");
    }

    void contribute(int amount) {
        delivered += amount;
        if (delivered >= PortProject.required(stage)) {
            stage++;
            delivered = 0;
        }
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        if (site == null) return tag;
        tag.putLong("Counter", site.counter.asLong());
        tag.putLong("Bollard", site.bollard.asLong());
        tag.putLong("Source", site.source.asLong());
        tag.putLong("SourceBollard", site.sourceBollard.asLong());
        tag.putInt("Stage", stage);
        tag.putInt("Delivered", delivered);
        tag.putInt("Fuel", fuel);
        if (manifest != null) {
            var cargo = new CompoundTag();
            cargo.putUUID("Id", manifest.id);
            cargo.putUUID("Ship", manifest.ship);
            cargo.putUUID("Locker", manifest.locker);
            cargo.putInt("Units", manifest.units);
            tag.put("Manifest", cargo);
        }
        return tag;
    }

    private static PortProjectData load(CompoundTag tag, HolderLookup.Provider lookup) {
        var data = new PortProjectData();
        if (!tag.contains("Counter")) return data;
        data.site = new Site(BlockPos.of(tag.getLong("Counter")), BlockPos.of(tag.getLong("Bollard")),
                BlockPos.of(tag.getLong("Source")), BlockPos.of(tag.getLong("SourceBollard")));
        data.stage = Math.clamp(tag.getInt("Stage"), 0, PortProject.COMPLETE);
        data.delivered = Math.clamp(tag.getInt("Delivered"), 0, Math.max(0, PortProject.required(data.stage) - 1));
        data.fuel = Math.clamp(tag.getInt("Fuel"), 0, PortProject.FUEL_CAPACITY);
        var cargo = tag.getCompound("Manifest");
        if (data.stage == PortProject.FREIGHT && cargo.hasUUID("Id") && cargo.hasUUID("Ship") && cargo.hasUUID("Locker")
                && cargo.getInt("Units") == PortProject.required(PortProject.FREIGHT)) {
            data.manifest = new Manifest(cargo.getUUID("Id"), cargo.getUUID("Ship"), cargo.getUUID("Locker"),
                    cargo.getInt("Units"));
        }
        return data;
    }
}
