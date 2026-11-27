package pro.erez.portmarket;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

final class PortSitesSavedData extends SavedData {
    static final int MAX_SHOPS = 64;
    private static final Factory<PortSitesSavedData> FACTORY =
            new Factory<>(PortSitesSavedData::new, PortSitesSavedData::load, null);

    record Shop(String id, String name, String description, UUID owner, String ownerName, BlockPos pos, int booth) {}

    final Map<String, Shop> shops = new LinkedHashMap<>();
    final Map<Integer, UUID> booths = new LinkedHashMap<>();
    BlockPos origin;
    boolean built;
    boolean previewOnly;

    static PortSitesSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "erez_port_market_sites");
    }

    private static PortSitesSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        PortSitesSavedData data = new PortSitesSavedData();
        if (tag.contains("PreviewOrigin", Tag.TAG_LONG)) {
            data.origin = BlockPos.of(tag.getLong("PreviewOrigin"));
            data.built = tag.getBoolean("PreviewBuilt");
            data.previewOnly = true;
        } else if (tag.contains("Origin", Tag.TAG_LONG)) {
            data.origin = BlockPos.of(tag.getLong("Origin"));
            data.built = tag.getBoolean("Built");
            data.previewOnly = tag.getBoolean("PreviewOnly");
        }
        for (Tag value : tag.getList("Booths", Tag.TAG_COMPOUND)) {
            CompoundTag booth = (CompoundTag) value;
            int number = booth.getInt("Number");
            if (number >= 1 && number <= 2 && booth.hasUUID("Owner")) {
                data.booths.put(number, booth.getUUID("Owner"));
            }
        }
        for (Tag value : tag.getList("Shops", Tag.TAG_COMPOUND)) {
            CompoundTag shop = (CompoundTag) value;
            String id = shop.getString("Id");
            String name = shop.getString("Name");
            String description = shop.getString("Description");
            int booth = shop.getInt("Booth");
            if (data.shops.size() >= MAX_SHOPS) break;
            if (!PortSites.validId(id) || name.isBlank() || name.length() > 42 || description.length() > 80
                    || !shop.contains("Pos", Tag.TAG_LONG) || !shop.hasUUID("Owner") || booth < 0 || booth > 2) {
                continue;
            }
            data.shops.put(id, new Shop(id, name, description, shop.getUUID("Owner"),
                    shop.getString("OwnerName"), BlockPos.of(shop.getLong("Pos")), booth));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (origin != null) {
            if (previewOnly) {
                // Older builds must see no public origin if the server rolls back while construction is private.
                tag.putLong("PreviewOrigin", origin.asLong());
                tag.putBoolean("PreviewBuilt", built);
            } else {
                tag.putLong("Origin", origin.asLong());
                tag.putBoolean("Built", built);
            }
        }
        ListTag boothList = new ListTag();
        booths.forEach((number, owner) -> {
            CompoundTag booth = new CompoundTag();
            booth.putInt("Number", number);
            booth.putUUID("Owner", owner);
            boothList.add(booth);
        });
        tag.put("Booths", boothList);
        ListTag shopList = new ListTag();
        for (Shop shop : shops.values()) {
            CompoundTag value = new CompoundTag();
            value.putString("Id", shop.id());
            value.putString("Name", shop.name());
            value.putString("Description", shop.description());
            value.putUUID("Owner", shop.owner());
            value.putString("OwnerName", shop.ownerName());
            value.putLong("Pos", shop.pos().asLong());
            value.putInt("Booth", shop.booth());
            shopList.add(value);
        }
        tag.put("Shops", shopList);
        return tag;
    }
}
