package pro.erez.portmarket;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** The ledger lives in the Lightman's Currency bank document. */
final class PortOrdersLedger {
    static final int MAX_ACTIVE = 250;
    static final int MAX_PER_BUYER = 10;
    static final int MAX_HISTORY = 2_048;
    static final int MAX_COUNT = 576;
    static final long MAX_PRICE = 1_000_000;
    private static final int DATA_VERSION = 1;

    enum State {
        OPEN, DELIVERING, DELIVERED, COLLECTING, COLLECTED, CANCELLED;

        boolean pending() {
            return this == DELIVERING || this == COLLECTING;
        }

        boolean terminal() {
            return this == COLLECTED || this == CANCELLED;
        }
    }

    record Order(UUID id, UUID buyer, ResourceLocation item, int count, long price, boolean port,
                 long created, long changed, State state, UUID seller, UUID token) {
        Order {
            if (count < 1 || count > MAX_COUNT || price < 1 || price > MAX_PRICE || created < 0 || changed < created) {
                throw new IllegalStateException("invalid_order_amount");
            }
            boolean needsSeller = state != State.OPEN && state != State.CANCELLED;
            if ((seller != null) != needsSeller || (token != null) != state.pending() || buyer.equals(seller)) {
                throw new IllegalStateException("invalid_order_state");
            }
        }

        Order transition(State next, UUID newSeller, UUID newToken) {
            long time = Math.max(changed, System.currentTimeMillis());
            return new Order(id, buyer, item, count, price, port, created, time, next, newSeller, newToken);
        }

        UUID actor() {
            return state == State.DELIVERING ? seller : buyer;
        }

        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putUUID("Buyer", buyer);
            tag.putString("Item", item.toString());
            tag.putInt("Count", count);
            tag.putLong("Price", price);
            tag.putBoolean("Port", port);
            tag.putLong("Created", created);
            tag.putLong("Changed", changed);
            tag.putString("State", state.name());
            if (seller != null) tag.putUUID("Seller", seller);
            if (token != null) tag.putUUID("Token", token);
            return tag;
        }

        private static Order load(CompoundTag tag) {
            return new Order(tag.getUUID("Id"), tag.getUUID("Buyer"), ResourceLocation.parse(tag.getString("Item")),
                tag.getInt("Count"), tag.getLong("Price"), tag.getBoolean("Port"), tag.getLong("Created"), tag.getLong("Changed"),
                State.valueOf(tag.getString("State")), tag.contains("Seller") ? tag.getUUID("Seller") : null,
                tag.contains("Token") ? tag.getUUID("Token") : null);
        }
    }

    final Map<UUID, Order> orders = new LinkedHashMap<>();
    final Set<UUID> firstDeliveries = new LinkedHashSet<>();
    CompoundTag catalog = new CompoundTag();

    Optional<Order> pendingFor(UUID actor) {
        return orders.values().stream().filter(order -> order.state.pending() && order.actor().equals(actor)).findFirst();
    }

    void put(Order order) {
        orders.put(order.id, order);
        if (order.state.terminal()) {
            long excess = orders.values().stream().filter(entry -> entry.state.terminal()).count() - MAX_HISTORY;
            if (excess > 0) {
                var old = orders.values().stream().filter(entry -> entry.state.terminal())
                    .sorted(Comparator.comparingLong(Order::changed)).limit(excess).map(Order::id).toList();
                old.forEach(orders::remove);
            }
        }
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putInt("Version", DATA_VERSION);
        var encodedOrders = new ListTag();
        orders.values().forEach(order -> encodedOrders.add(order.save()));
        tag.put("Orders", encodedOrders);
        var encodedDeliveries = new ListTag();
        firstDeliveries.forEach(player -> encodedDeliveries.add(NbtUtils.createUUID(player)));
        tag.put("FirstDeliveries", encodedDeliveries);
        if (!catalog.isEmpty()) tag.put("Catalog", catalog.copy());
        return tag;
    }

    static PortOrdersLedger load(CompoundTag tag) {
        var ledger = new PortOrdersLedger();
        if (tag.isEmpty()) return ledger;
        if (tag.getInt("Version") != DATA_VERSION || !tag.contains("Orders", Tag.TAG_LIST)
            || !tag.contains("FirstDeliveries", Tag.TAG_LIST)) {
            throw new IllegalStateException("invalid_market_ledger");
        }
        var savedOrders = (ListTag) tag.get("Orders");
        var savedDeliveries = (ListTag) tag.get("FirstDeliveries");
        ledger.catalog = tag.getCompound("Catalog").copy();
        if (savedOrders.size() > MAX_ACTIVE + MAX_HISTORY
            || (!savedOrders.isEmpty() && savedOrders.getElementType() != Tag.TAG_COMPOUND)
            || (!savedDeliveries.isEmpty() && savedDeliveries.getElementType() != Tag.TAG_INT_ARRAY)) {
            throw new IllegalStateException("invalid_market_ledger");
        }
        var pendingActors = new LinkedHashSet<UUID>();
        for (Tag row : savedOrders) {
            var order = Order.load((CompoundTag) row);
            if (ledger.orders.putIfAbsent(order.id, order) != null || (order.state.pending() && !pendingActors.add(order.actor()))) {
                throw new IllegalStateException("duplicate_order_receipt");
            }
        }
        for (Tag player : savedDeliveries) {
            if (!ledger.firstDeliveries.add(NbtUtils.loadUUID(player))) throw new IllegalStateException("duplicate_first_delivery");
        }
        return ledger;
    }
}
