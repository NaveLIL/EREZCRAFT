package pro.erez.social;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import io.github.lightman314.lightmanscurrency.api.money.coins.CoinAPI;
import io.github.lightman314.lightmanscurrency.api.money.value.builtin.CoinValue;

public final class BankRuntime {
    public static long balance(MinecraftServer server,UUID player){return adapter(server).balance(player);}
    static BankDataCache cache(MinecraftServer server){
        if(!server.isSameThread())throw new IllegalStateException("server_thread_required");
        var cache=BankDataCache.TYPE.get(false);if(cache==null)throw new IllegalStateException("bank_not_ready");return cache;
    }
    public static ShekelTransfers service(MinecraftServer server){return new ShekelTransfers(((BankTransferBook)cache(server)).erez$transfers(),adapter(server));}
    static ShekelTransfers.Bank adapter(MinecraftServer server){return new ShekelTransfers.Bank(){
        public long balance(UUID player){return cache(server).getAccount(player).getMoneyStorage().valueOf(CoinValue.fromNumber(CoinAPI.MAIN_CHAIN,1).getUniqueName()).getCoreValue();}
        public void change(UUID player,long delta){
            var account=cache(server).getAccount(player);long before=balance(player),next=Math.addExact(before,delta);
            if(next<0)throw new IllegalStateException("insufficient_funds");
            var value=CoinValue.fromNumber(CoinAPI.MAIN_CHAIN,Math.abs(delta));
            if(value.isInvalid()||value.isEmpty()||value.getCoreValue()!=Math.abs(delta))throw new IllegalStateException("currency_not_ready");
            if(delta>0)account.depositMoney(value);else if(account.withdrawMoney(value).getCoreValue()!=-delta)throw new IllegalStateException("bank_value_mismatch");
            if(balance(player)!=next)throw new IllegalStateException("bank_value_mismatch");
        }
        public void persist(){AtomicBank.flush(server);}
    };}
    private BankRuntime(){}
}
