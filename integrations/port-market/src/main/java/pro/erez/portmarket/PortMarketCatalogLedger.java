package pro.erez.portmarket;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/** Holds funds in the bank document while a single inventory receipt is being committed. */
final class PortMarketCatalogLedger {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ACCOUNTS = "Accounts";
    private static final String TREASURY = "Treasury";
    private static final String PENDING = "Pending";
    private static final String STEP = "Step";
    private static final String GIFTS = "Gifts";
    private static final String DAY = "Day";
    private static final String RECEIVED = "Received";
    private static final String GLOBAL_DAY = "GlobalDay";
    private static final String PURCHASES = "Purchases";
    private static final String BUYBACKS = "Buybacks";
    private static final String RESERVED = "Reserved";
    private static final String DAILY = "LastDaily";
    private static final String WEEKLY = "LastWeekly";
    static final long MAX_TREASURY = Long.MAX_VALUE / 2;

    enum Kind { BUY, SELL, DELIVERY, GIFT, DAILY_KIT, WEEKLY_KIT }

    record Pending(Kind kind, UUID token, long money, String product, int index, long day) {
        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Kind", kind.name());
            tag.putUUID("Token", token);
            tag.putLong("Money", money);
            tag.putString("Product", product);
            tag.putInt("Index", index);
            tag.putLong(DAY, day);
            return tag;
        }

        private static Pending load(CompoundTag tag) {
            return new Pending(Kind.valueOf(tag.getString("Kind")), tag.getUUID("Token"), tag.getLong("Money"),
                tag.getString("Product"), tag.getInt("Index"), tag.getLong(DAY));
        }
    }

    private PortMarketCatalogLedger() {}

    static long today() { return Math.floorDiv(Instant.now().getEpochSecond(), 86_400); }

    static long day(PortOrdersLedger ledger, CompoundTag player) {
        return Math.max(today(), Math.max(player.getLong(DAY), ledger.catalog.getLong(GLOBAL_DAY)));
    }

    static CompoundTag player(PortOrdersLedger ledger, UUID id) {
        return ledger.catalog.getCompound(ACCOUNTS).getCompound(id.toString());
    }

    static void store(PortOrdersLedger ledger, UUID id, CompoundTag personal) {
        var accounts = ledger.catalog.getCompound(ACCOUNTS);
        if (personal.isEmpty()) accounts.remove(id.toString());
        else accounts.put(id.toString(), personal);
        if (accounts.isEmpty()) ledger.catalog.remove(ACCOUNTS);
        else ledger.catalog.put(ACCOUNTS, accounts);
    }

    static int step(CompoundTag player) { return player.getInt(STEP); }

    static boolean claimed(CompoundTag player, int level) { return (player.getInt(GIFTS) & 1 << level) != 0; }

    static boolean pending(CompoundTag player) { return player.contains(PENDING, Tag.TAG_COMPOUND); }

    static int stock(PortOrdersLedger ledger, PortMarketCatalogData.Offer offer, long day) {
        return Math.max(0, offer.stock() - lots(ledger, PURCHASES, offer.item(), day));
    }

    static int buyback(PortOrdersLedger ledger, CompoundTag personal, PortMarketCatalogData.Offer offer, long day) {
        return Math.max(0, Math.min(offer.buybackLimit() - sold(personal, offer.item(), day),
            offer.portBuybackLimit() - lots(ledger, BUYBACKS, offer.item(), day)));
    }

    static long period(long day, boolean weekly) {
        return weekly ? Math.floorDiv(day + 3, 7) : day;
    }

    static boolean kitClaimed(CompoundTag personal, long period, boolean weekly) {
        String key = weekly ? WEEKLY : DAILY;
        return personal.contains(key, Tag.TAG_LONG) && personal.getLong(key) >= period;
    }

    private static int lots(PortOrdersLedger ledger, String key, String item, long day) {
        return ledger.catalog.getLong(GLOBAL_DAY) == day ? ledger.catalog.getCompound(key).getInt(item) : 0;
    }

    private static void changeLots(PortOrdersLedger ledger, Pending pending, int delta) {
        long currentDay = ledger.catalog.getLong(GLOBAL_DAY);
        if (pending.day < currentDay) return;
        if (pending.day > currentDay) {
            ledger.catalog.remove(PURCHASES);
            ledger.catalog.remove(BUYBACKS);
            ledger.catalog.putLong(GLOBAL_DAY, pending.day);
        }
        String key = pending.kind == Kind.SELL ? BUYBACKS : PURCHASES;
        var counts = ledger.catalog.getCompound(key);
        int count = counts.getInt(pending.product) + delta;
        if (count <= 0) counts.remove(pending.product);
        else counts.putInt(pending.product, count);
        ledger.catalog.put(key, counts);
    }

    static int sold(CompoundTag player, String item, long day) {
        return player.getLong(DAY) == day ? player.getCompound(RECEIVED).getInt(item) : 0;
    }

    static long treasury(PortOrdersLedger ledger) {
        long amount = ledger.catalog.getLong(TREASURY);
        if (amount < 0) throw new IllegalStateException("invalid_market_treasury");
        return amount;
    }

    static boolean fund(ServerPlayer player, PortOrdersLedger ledger, long amount) {
        ledger.catalog.putLong(TREASURY, Math.addExact(treasury(ledger), amount));
        return PortOrders.commit(player.server, ledger, player.getUUID(), -amount);
    }

    static PortOrders.Action run(ServerPlayer player, PortOrdersLedger ledger, Pending pending, PortOrdersInventory inventory) {
        UUID actor = player.getUUID();
        CompoundTag personal = player(ledger, actor);
        if (personal.contains(PENDING)) return new PortOrders.Action(false, "processing");
        var record = pending.save();
        if (pending.kind == Kind.BUY || pending.kind == Kind.SELL) {
            changeLots(ledger, pending, 1);
            record.putBoolean(RESERVED, true);
        }
        personal.put(PENDING, record);
        store(ledger, actor, personal);
        long debit = 0;
        if (pending.kind == Kind.BUY) debit = -pending.money;
        if (pending.kind == Kind.SELL) ledger.catalog.putLong(TREASURY, Math.subtractExact(treasury(ledger), pending.money));
        if (!PortOrders.commit(player.server, ledger, actor, debit)) return new PortOrders.Action(false, "storage_unavailable");

        try {
            inventory.persist(player, pending.token);
        } catch (IOException | RuntimeException error) {
            LOGGER.error("Could not persist port catalogue inventory receipt {}", pending.token, error);
            boolean applied = PortOrdersInventory.receiptMatches(player, pending.token);
            if (!settle(player, ledger)) return new PortOrders.Action(false, "processing");
            return new PortOrders.Action(applied, applied ? "ok" : "storage_unavailable");
        }
        return settle(player, ledger) ? new PortOrders.Action(true, "ok") : new PortOrders.Action(false, "processing");
    }

    static boolean settle(ServerPlayer player, PortOrdersLedger ledger) {
        UUID actor = player.getUUID();
        CompoundTag personal = player(ledger, actor);
        if (!pending(personal)) return true;
        var record = personal.getCompound(PENDING);
        Pending pending = Pending.load(record);
        boolean applied = PortOrdersInventory.receiptMatches(player, pending.token);
        if (!applied && record.getBoolean(RESERVED)) changeLots(ledger, pending, -1);
        long delta = 0;
        switch (pending.kind) {
            case BUY -> {
                if (applied) ledger.catalog.putLong(TREASURY, Math.addExact(treasury(ledger), pending.money));
                else delta = pending.money;
            }
            case SELL -> {
                if (applied) {
                    delta = pending.money;
                    if (personal.getLong(DAY) <= pending.day) {
                        int previous = sold(personal, pending.product, pending.day);
                        var received = personal.getLong(DAY) == pending.day ? personal.getCompound(RECEIVED) : new CompoundTag();
                        received.putInt(pending.product, Math.addExact(previous, 1));
                        personal.put(RECEIVED, received);
                        personal.putLong(DAY, pending.day);
                    }
                } else ledger.catalog.putLong(TREASURY, Math.addExact(treasury(ledger), pending.money));
            }
            case DELIVERY -> {
                if (applied) personal.putInt(STEP, pending.index + 1);
            }
            case GIFT -> {
                if (applied) personal.putInt(GIFTS, personal.getInt(GIFTS) | 1 << pending.index);
            }
            case DAILY_KIT, WEEKLY_KIT -> {
                if (applied) {
                    String key = pending.kind == Kind.WEEKLY_KIT ? WEEKLY : DAILY;
                    personal.putLong(key, Math.max(personal.getLong(key), pending.day));
                }
            }
        }
        personal.remove(PENDING);
        store(ledger, actor, personal);
        return PortOrders.commit(player.server, ledger, actor, delta);
    }
}
