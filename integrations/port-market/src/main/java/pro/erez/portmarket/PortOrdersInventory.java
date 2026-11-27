package pro.erez.portmarket;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import pro.erez.portmarket.PortMarketCatalogData.Lot;
import pro.erez.social.AtomicBank;

/** Inventory and its operation receipt are replaced together before the bank settles an order. */
final class PortOrdersInventory {
    private static final String RECEIPT = "EREZMarketInventoryReceipt";
    private record Slot(int index, ItemStack before, ItemStack after) {}
    private final List<Slot> slots;

    private PortOrdersInventory(List<Slot> slots) {
        this.slots = slots;
    }

    static boolean available(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.containerMenu == player.inventoryMenu;
    }

    static boolean receiptMatches(ServerPlayer player, UUID token) {
        var data = player.getPersistentData();
        return data.hasUUID(RECEIPT) && data.getUUID(RECEIPT).equals(token);
    }

    static PortOrdersInventory prepare(ServerPlayer player, Item item, int amount, boolean add) {
        return prepare(player, List.of(item.getDefaultInstance().copyWithCount(amount)), add);
    }

    static PortOrdersInventory prepareReward(ServerPlayer player, List<Lot> lots) {
        return prepare(player, lots.stream().map(lot -> lot.resolved().getDefaultInstance().copyWithCount(lot.count())).toList(), true);
    }

    private static PortOrdersInventory prepare(ServerPlayer player, List<ItemStack> templates, boolean add) {
        var inventory = player.getInventory();
        var working = inventory.items.toArray(ItemStack[]::new);
        for (var template : templates) {
            int remaining = template.getCount();
            for (int i = 0; i < working.length && remaining > 0; i++) {
                var stack = working[i];
                boolean matches = ItemStack.isSameItemSameComponents(stack, template);
                int capacity = add ? space(stack, template, matches, inventory) : (matches ? stack.getCount() : 0);
                int count = Math.min(remaining, capacity);
                if (count <= 0) continue;
                working[i] = add ? template.copyWithCount(stack.getCount() + count) : stack.copyWithCount(stack.getCount() - count);
                remaining -= count;
            }
            if (remaining != 0) return null;
        }
        var slots = new ArrayList<Slot>();
        for (int i = 0; i < working.length; i++) {
            var before = inventory.getItem(i);
            if (before != working[i]) slots.add(new Slot(i, before.copy(), working[i]));
        }
        return new PortOrdersInventory(slots);
    }

    private static int space(ItemStack stack, ItemStack template, boolean matches, Inventory inventory) {
        int limit = Math.min(template.getMaxStackSize(), inventory.getMaxStackSize());
        if (stack.isEmpty()) return limit;
        return matches ? limit - stack.getCount() : 0;
    }

    void persist(ServerPlayer player, UUID token) throws IOException {
        var inventory = player.getInventory();
        var data = player.getPersistentData();
        Tag previous = data.get(RECEIPT);
        for (Slot slot : slots) inventory.setItem(slot.index, slot.after);
        data.putUUID(RECEIPT, token);
        try {
            var document = player.saveWithoutId(new CompoundTag());
            NbtUtils.addCurrentDataVersion(document);
            var file = player.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat");
            AtomicBank.writeDocument(document, file);
        } catch (IOException | RuntimeException error) {
            for (Slot slot : slots) inventory.setItem(slot.index, slot.before);
            if (previous == null) data.remove(RECEIPT);
            else data.put(RECEIPT, previous);
            throw error;
        }
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }
}
