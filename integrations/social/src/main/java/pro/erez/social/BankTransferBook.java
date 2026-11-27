package pro.erez.social;

import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

public interface BankTransferBook {
    Map<UUID,TransferJournal.Transfer> erez$transfers();
    CompoundTag erez$marketOrders();
    void erez$marketOrders(CompoundTag orders);
}
