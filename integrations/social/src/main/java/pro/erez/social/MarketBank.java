package pro.erez.social;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

/** Market reservations and Lightman's balances are committed in the same file. */
public final class MarketBank {
    public static final String DATA_KEY = "EREZMarketOrders";

    public static CompoundTag snapshot(MinecraftServer server) {
        return ((BankTransferBook) BankRuntime.cache(server)).erez$marketOrders().copy();
    }

    public static void commit(MinecraftServer server, CompoundTag ledger, UUID account, long delta) {
        var book = (BankTransferBook) BankRuntime.cache(server);
        var old = book.erez$marketOrders();
        var bank = BankRuntime.adapter(server);
        long balance = delta == 0 ? 0 : bank.balance(account);
        try {
            if (delta != 0) bank.change(account, delta);
            book.erez$marketOrders(ledger.copy());
            bank.persist();
        } catch (RuntimeException error) {
            book.erez$marketOrders(old);
            if (delta != 0) {
                long correction = Math.subtractExact(balance, bank.balance(account));
                if (correction != 0) bank.change(account, correction);
            }
            throw error;
        }
    }

    private MarketBank() {}
}
