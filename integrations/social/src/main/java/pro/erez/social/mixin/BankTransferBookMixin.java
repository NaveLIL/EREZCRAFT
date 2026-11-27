package pro.erez.social.mixin;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.social.*;

/** Bank balances and receipts are one saved document. Never sync receipts to clients. */
@Mixin(BankDataCache.class)
public abstract class BankTransferBookMixin implements BankTransferBook {
    @Unique private Map<UUID,TransferJournal.Transfer> erez$book=new LinkedHashMap<>();
    @Unique private CompoundTag erez$orders=new CompoundTag();
    @Override public Map<UUID,TransferJournal.Transfer> erez$transfers(){return erez$book;}
    @Override public CompoundTag erez$marketOrders(){return erez$orders;}
    @Override public void erez$marketOrders(CompoundTag orders){erez$orders=orders;}
    @Inject(method="save",at=@At("TAIL"))
    private void erez$save(CompoundTag tag,HolderLookup.Provider lookup,CallbackInfo ci){
        tag.putString("EREZShekelTransfers",FamilyStore.JSON.toJson(erez$book.values()));
        if (!erez$orders.isEmpty()) tag.put(MarketBank.DATA_KEY, erez$orders.copy());
    }
    @Inject(method="load",at=@At("TAIL"))
    private void erez$load(CompoundTag tag,HolderLookup.Provider lookup,CallbackInfo ci){
        erez$orders=tag.contains(MarketBank.DATA_KEY,Tag.TAG_COMPOUND)?tag.getCompound(MarketBank.DATA_KEY).copy():new CompoundTag();
        if(!tag.contains("EREZShekelTransfers"))return;
        String json=tag.getString("EREZShekelTransfers");if(json.length()>24_000_000)throw new IllegalStateException("Transfer journal too large");
        var rows=FamilyStore.JSON.fromJson(json,TransferJournal.Transfer[].class);erez$book=TransferJournal.restore(Arrays.asList(rows));
    }
}
