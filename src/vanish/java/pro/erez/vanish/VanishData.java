package pro.erez.vanish;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

final class VanishData extends SavedData {
    private static final Factory<VanishData> FACTORY = new Factory<>(VanishData::new, VanishData::load);
    private final Set<UUID> hidden = new HashSet<>();

    static VanishData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "erez_vanish");
    }

    private static VanishData load(CompoundTag tag, HolderLookup.Provider registries) {
        VanishData data = new VanishData();
        for (Tag entry : tag.getList("hidden", Tag.TAG_INT_ARRAY)) {
            if (entry instanceof IntArrayTag array && array.size() == 4) {
                data.hidden.add(NbtUtils.loadUUID(array));
            }
        }
        return data;
    }

    Set<UUID> snapshot() {
        return Set.copyOf(hidden);
    }

    boolean setHidden(UUID id, boolean value) {
        boolean changed = value ? hidden.add(id) : hidden.remove(id);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        hidden.stream().sorted().map(NbtUtils::createUUID).forEach(players::add);
        tag.put("hidden", players);
        return tag;
    }
}
