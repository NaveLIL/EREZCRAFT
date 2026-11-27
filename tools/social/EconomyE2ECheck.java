package pro.erez.social.check;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import io.github.lightman314.lightmanscurrency.api.money.coins.CoinAPI;
import io.github.lightman314.lightmanscurrency.api.money.value.builtin.CoinValue;
import pro.erez.social.*;

/** Only the disposable end-to-end fixture contains these console controls. */
@Mod("erez_social_e2e")
@EventBusSubscriber(modid="erez_social_e2e")
public final class EconomyE2ECheck {
    static ServerPlayer actor;static int ticks;static boolean ready;
    @SubscribeEvent public static void commands(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("erezsocial_fixture").requires(s->s.hasPermission(4)&&s.getEntity()==null)
            .then(Commands.literal("status").executes(c->{
                if(!ready){c.getSource().sendSuccess(()->Component.literal("{\"ready\":false}"),false);return 0;}
                var s=c.getSource().getServer();var data=Map.of("ready",true,"balance",BankRuntime.balance(s,actor.getUUID()),"receipts",BankRuntime.service(s).history(actor.getUUID(),10));
                c.getSource().sendSuccess(()->Component.literal(new Gson().toJson(data)),false);return 1;
            }))
            .then(Commands.literal("request").then(Commands.argument("direction",com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("amount",com.mojang.brigadier.arguments.LongArgumentType.longArg(1,10000000)).executes(c->{
                if(!ready)throw new IllegalStateException("Fixture not ready");String d=com.mojang.brigadier.arguments.StringArgumentType.getString(c,"direction");if(!Set.of("fromdiscord","todiscord").contains(d))throw new IllegalArgumentException("Fixture direction");
                return c.getSource().getServer().getCommands().getDispatcher().execute("shekel "+d+" "+com.mojang.brigadier.arguments.LongArgumentType.getLong(c,"amount"),actor.createCommandSourceStack().withPermission(0));
            })))));
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e){if(ready||++ticks<80)return;try{
        if(!Files.isRegularFile(Path.of(".owned-social-e2e")))throw new IllegalStateException("Not a disposable economy fixture");
        var config=JsonParser.parseString(Files.readString(Path.of("e2e-player.json"))).getAsJsonObject();var id=UUID.fromString(config.get("uuid").getAsString());var s=e.getServer();
        actor=FakePlayerFactory.get(s.overworld(),new GameProfile(id,"SocialBankE2E"));
        if(!Files.exists(Path.of(".e2e-bank-seeded"))){
            if(BankRuntime.balance(s,id)!=0)throw new IllegalStateException("Unexpected fixture money");
            BankDataCache.TYPE.get(false).getAccount(id).depositMoney(CoinValue.fromNumber(CoinAPI.MAIN_CHAIN,100));AtomicBank.flush(s);Files.writeString(Path.of(".e2e-bank-seeded"),"100 synthetic shekels, no production account");
        }
        ready=true;Files.writeString(Path.of("social-e2e-ready.json"),"{\"ready\":true}");
    }catch(Exception x){throw new RuntimeException(x);}}
}
