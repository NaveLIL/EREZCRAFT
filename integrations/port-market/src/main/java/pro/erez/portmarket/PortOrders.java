package pro.erez.portmarket;

import static pro.erez.portmarket.PortOrdersLedger.State.*;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import pro.erez.portmarket.PortOrdersLedger.Order;
import pro.erez.social.BankRuntime;
import pro.erez.social.MarketBank;

public final class PortOrders {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Set<UUID>> PORT_DELIVERIES = Collections.synchronizedMap(new WeakHashMap<>());

    public record Offer(UUID id, UUID buyer, ResourceLocation item, int count, long price, String state, boolean port) {}
    public record Action(boolean success, String reason) {}

    public static long balance(ServerPlayer player) {
        return BankRuntime.balance(player.server, player.getUUID());
    }

    public static List<Offer> offers(ServerPlayer player) {
        return ledger(player.server).orders.values().stream()
            .filter(order -> order.state() == OPEN || order.buyer().equals(player.getUUID()) || player.getUUID().equals(order.seller()))
            .sorted(Comparator.<Order, Boolean>comparing(order -> order.state().terminal()).thenComparing(Comparator.comparingLong(Order::created).reversed()))
            .limit(PortOrdersLedger.MAX_ACTIVE)
            .map(order -> new Offer(order.id(), order.buyer(), order.item(), order.count(), order.price(),
                order.state().name().toLowerCase(Locale.ROOT), order.port()))
            .toList();
    }

    public static Action place(ServerPlayer buyer, Item item, int count, long price) {
        return place(buyer, item, count, price, false);
    }

    public static Action placePort(ServerPlayer treasurer, Item item, int count, long price) {
        if (!treasurer.hasPermissions(2)) return rejected("not_allowed");
        return place(treasurer, item, count, price, true);
    }

    private static Action place(ServerPlayer buyer, Item item, int count, long price, boolean port) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (item == Items.AIR || !item.getDefaultInstance().isStackable() || BuiltInRegistries.ITEM.get(itemId) != item) {
            return rejected("invalid_item");
        }
        if (count < 1 || count > PortOrdersLedger.MAX_COUNT || price < 1 || price > PortOrdersLedger.MAX_PRICE) {
            return rejected("invalid_amount");
        }
        var ledger = ready(buyer);
        if (ledger == null) return rejected("storage_unavailable");
        UUID buyerId = buyer.getUUID();
        var active = ledger.orders.values().stream().filter(order -> !order.state().terminal()).toList();
        if (active.size() >= PortOrdersLedger.MAX_ACTIVE
            || active.stream().filter(order -> order.buyer().equals(buyerId)).count() >= PortOrdersLedger.MAX_PER_BUYER) {
            return rejected("order_limit");
        }
        if (balance(buyer) < price) return rejected("insufficient_funds");
        UUID id = UUID.randomUUID();
        if (ledger.orders.containsKey(id)) return rejected("storage_unavailable");
        long now = System.currentTimeMillis();
        ledger.put(new Order(id, buyerId, itemId, count, price, port, now, now, OPEN, null, null));
        return commit(buyer.server, ledger, buyerId, -price) ? accepted("placed") : rejected("storage_unavailable");
    }

    public static Action deliver(ServerPlayer seller, UUID id) {
        if (!PortOrdersInventory.available(seller) || seller.isCreative()) return rejected("not_allowed");
        var ledger = ready(seller);
        if (ledger == null) return rejected("storage_unavailable");
        var order = ledger.orders.get(id);
        if (order == null || order.state() != OPEN) return rejected("order_unavailable");
        UUID sellerId = seller.getUUID();
        if (order.buyer().equals(sellerId)) return rejected("own_order");
        if (order.port() && ledger.firstDeliveries.contains(sellerId)) return rejected("port_already_completed");
        Item item = BuiltInRegistries.ITEM.get(order.item());
        if (item == Items.AIR) return rejected("invalid_item");
        var change = PortOrdersInventory.prepare(seller, item, order.count(), false);
        if (change == null) return rejected("not_enough_items");
        return runInventory(seller, ledger, order.transition(DELIVERING, sellerId, UUID.randomUUID()), change, "delivered");
    }

    public static Action collect(ServerPlayer buyer, UUID id) {
        if (!PortOrdersInventory.available(buyer)) return rejected("not_allowed");
        var ledger = ready(buyer);
        if (ledger == null) return rejected("storage_unavailable");
        var order = ledger.orders.get(id);
        if (order == null || order.state() != DELIVERED || !order.buyer().equals(buyer.getUUID())) return rejected("order_unavailable");
        Item item = BuiltInRegistries.ITEM.get(order.item());
        if (item == Items.AIR) return rejected("invalid_item");
        var change = PortOrdersInventory.prepare(buyer, item, order.count(), true);
        if (change == null) return rejected("inventory_full");
        return runInventory(buyer, ledger, order.transition(COLLECTING, order.seller(), UUID.randomUUID()), change, "collected");
    }

    public static Action cancel(ServerPlayer buyer, UUID id) {
        var ledger = ready(buyer);
        if (ledger == null) return rejected("storage_unavailable");
        var order = ledger.orders.get(id);
        if (order == null || order.state() != OPEN || !order.buyer().equals(buyer.getUUID())) return rejected("order_unavailable");
        ledger.put(order.transition(CANCELLED, null, null));
        return commit(buyer.server, ledger, buyer.getUUID(), order.price()) ? accepted("cancelled") : rejected("storage_unavailable");
    }

    public static boolean hasPortDelivery(ServerPlayer player) {
        return PORT_DELIVERIES.computeIfAbsent(player.server, server -> new HashSet<>(ledger(server).firstDeliveries))
            .contains(player.getUUID());
    }

    public static void onLogin(ServerPlayer player) {
        ready(player);
    }

    private static Action runInventory(ServerPlayer player, PortOrdersLedger ledger, Order pending, PortOrdersInventory change, String success) {
        ledger.put(pending);
        if (!commit(player.server, ledger, null, 0)) return rejected("storage_unavailable");
        try {
            change.persist(player, pending.token());
        } catch (IOException | RuntimeException error) {
            LOGGER.error("Could not persist market inventory receipt for order {}", pending.id(), error);
            finish(player, ledger, pending);
            return rejected("storage_unavailable");
        }
        return finish(player, ledger, pending) ? accepted(success) : rejected("processing");
    }

    static PortOrdersLedger ready(ServerPlayer player) {
        return ready(player, ledger(player.server));
    }

    static PortOrdersLedger ready(ServerPlayer player, PortOrdersLedger ledger) {
        var pending = ledger.pendingFor(player.getUUID());
        if (pending.isPresent() && !finish(player, ledger, pending.get())) return null;
        return PortMarketCatalogLedger.settle(player, ledger) ? ledger : null;
    }

    private static boolean finish(ServerPlayer player, PortOrdersLedger ledger, Order pending) {
        boolean applied = PortOrdersInventory.receiptMatches(player, pending.token());
        boolean delivery = pending.state() == DELIVERING;
        if (delivery && !applied) ledger.put(pending.transition(OPEN, null, null));
        else ledger.put(pending.transition(!delivery && applied ? COLLECTED : DELIVERED, pending.seller(), null));
        boolean firstDelivery = delivery && applied && pending.port();
        if (firstDelivery) ledger.firstDeliveries.add(pending.actor());
        if (!commit(player.server, ledger, pending.actor(), delivery && applied ? pending.price() : 0)) return false;
        if (firstDelivery) PORT_DELIVERIES.remove(player.server);
        return true;
    }

    static boolean commit(MinecraftServer server, PortOrdersLedger ledger, UUID actor, long delta) {
        try {
            MarketBank.commit(server, ledger.save(), actor, delta);
            return true;
        } catch (RuntimeException error) {
            LOGGER.error("Market ledger commit failed", error);
            return false;
        }
    }

    static PortOrdersLedger ledger(MinecraftServer server) {
        return PortOrdersLedger.load(MarketBank.snapshot(server));
    }

    private static Action accepted(String reason) {
        return new Action(true, reason);
    }

    private static Action rejected(String reason) {
        return new Action(false, reason);
    }

    private PortOrders() {}
}
