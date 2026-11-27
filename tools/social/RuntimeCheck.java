package pro.erez.social.check;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import io.github.lightman314.lightmanscurrency.api.money.coins.CoinAPI;
import io.github.lightman314.lightmanscurrency.api.money.value.builtin.CoinValue;
import pro.erez.social.*;
import pro.erez.social.TransferJournal.*;
import pro.erez.interstice.vehicle.VehicleSecurity;

@Mod("erez_social_check")
@EventBusSubscriber(modid="erez_social_check")
public final class RuntimeCheck {
    static final UUID ALICE=UUID.fromString("12345678-1234-4234-9234-1234567890ab"),BOB=UUID.fromString("22345678-1234-4234-9234-1234567890ab"),CHILD=UUID.fromString("32345678-1234-4234-9234-1234567890ab");
    static final String SUBJECT="123456789012345678";
    static final Path ROOT=Path.of(".").toAbsolutePath().normalize(),FILE=ROOT.resolve("social-runtime.json"),MARKER=ROOT.resolve("social-runtime-cold.json");
    static final JsonArray cases=new JsonArray();static int ticks,phase;static boolean done,cold;
    static MinecraftServer server;static ServerPlayer alice,bob,child;static final Map<String,String> ids=new LinkedHashMap<>();
    static class Sink implements CommandSource {
        final List<String> messages=new ArrayList<>();
        public void sendSystemMessage(Component c){messages.add(c.getString());}
        public boolean acceptsSuccess(){return true;}public boolean acceptsFailure(){return true;}public boolean shouldInformAdmins(){return false;}
    }
    static void check(boolean value,String name){var row=new JsonObject();row.addProperty("case",name);row.addProperty("passed",value);cases.add(row);if(!value)throw new IllegalStateException(name);}
    static JsonObject console(String command){
        var sink=new Sink();try{server.getCommands().getDispatcher().execute(command,server.createCommandSourceStack().withSource(sink));}catch(com.mojang.brigadier.exceptions.CommandSyntaxException error){throw new IllegalStateException(command,error);}
        if(sink.messages.isEmpty())throw new IllegalStateException("No command reply: "+command);
        return JsonParser.parseString(sink.messages.getLast()).getAsJsonObject();
    }
    static int player(ServerPlayer p,String command){try{return server.getCommands().getDispatcher().execute(command,p.createCommandSourceStack().withPermission(0));}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){return 0;}}
    static long balance(){return BankRuntime.balance(server,ALICE);}
    static Transfer last(){return BankRuntime.service(server).history(ALICE,1).getFirst();}
    static JsonObject settle(Transfer t,boolean approved,String reason){return console("erezsocial_bridge transfers settle "+t.id()+" "+ALICE+" "+t.direction()+" "+t.amount()+" "+approved+" "+reason+" "+SUBJECT);}
    static void ack(Transfer t){check(console("erezsocial_bridge transfers ack "+t.id()).get("phase").getAsString().equals("ACKED"),"Acknowledgement "+t.direction());}
    static void save(boolean passed,String error){
        try{var report=new JsonObject();report.addProperty("passed",passed);report.addProperty("cold",cold);report.addProperty("ticks",ticks);report.add("cases",cases);report.addProperty("error",error);Files.writeString(FILE,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception failure){throw new RuntimeException(failure);}
    }
    static void finish()throws Exception{
        server.saveEverything(true,false,true);check(balance()==90,"Final bank balance 90 shekels");
        if(!cold){var state=new JsonObject();ids.forEach(state::addProperty);Files.writeString(MARKER,state.toString());}
        save(true,"");done=true;server.halt(false);
    }
    static void setup()throws Exception{
        check(Files.exists(ROOT.resolve(".owned-social-runtime")),"Owned fixture marker");cold=Files.exists(MARKER);
        var l=server.overworld();alice=FakePlayerFactory.get(l,new GameProfile(ALICE,"BankAlice"));bob=FakePlayerFactory.get(l,new GameProfile(BOB,"BankBob"));child=FakePlayerFactory.get(l,new GameProfile(CHILD,"BankChild"));
        check(Social.config.economyBridge()&&Social.config.chatBridge(),"Bridge flags loaded only in owned fixture");
        for(String id:List.of("couplesmod","emotecraft","playeranimator","exposure","lightmanscurrency","openpartiesandclaims","erez_social","create","sable","distanthorizons"))check(ModList.get().isLoaded(id),"Loaded "+id);
        var status=console("erezsocial_bridge status");check(status.get("version").getAsInt()==1&&status.get("pack").getAsString().equals("social-fixture"),"Real console status protocol");
        if(cold){
            var saved=JsonParser.parseString(Files.readString(MARKER)).getAsJsonObject();saved.entrySet().forEach(e->ids.put(e.getKey(),e.getValue().getAsString()));
            check(balance()==90,"Cold bank balance");
            check(BankRuntime.service(server).history(ALICE,10).size()==4,"Four cold bank receipts");
            for(var t:BankRuntime.service(server).history(ALICE,10))check(t.phase()==Phase.ACKED,"Cold terminal receipt");
            var family=FamilyStore.get(server).registry.family(ALICE);check(family!=null&&family.members().size()==2&&family.members().get(CHILD).role()==FamilyRegistry.Role.CHILD,"Cold voluntary family graph");
            var security=new VehicleSecurity();security.claim(ALICE);check(security.allowed(child)&&!security.owner(child),"Cold family vehicle grant preserves ownership");
            var queued=console("erezsocial_bridge chat poll").getAsJsonArray("messages");check(queued.size()==1&&queued.get(0).getAsJsonObject().get("id").getAsString().equals(ids.get("chat")),"Cold unacknowledged chat survives");
            console("erezsocial_bridge chat ack "+ids.get("chat"));console("erezsocial_bridge chat ack "+ids.get("chat"));check(console("erezsocial_bridge chat poll").getAsJsonArray("messages").isEmpty(),"Repeated chat acknowledgement");
            finish();return;
        }
        check(balance()==0,"Fresh bank has no free money");
        BankDataCache.TYPE.get(false).getAccount(ALICE).depositMoney(CoinValue.fromNumber(CoinAPI.MAIN_CHAIN,100));AtomicBank.flush(server);check(balance()==100,"Normal LC bank seed in disposable world");
        check(server.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse("lightmanscurrency:coinmint")).isEmpty(),"Coin mint crafting disabled");
        check(server.getRecipeManager().getRecipes().stream().noneMatch(r->r.id().getNamespace().equals("lightmanscurrency")&&r.id().getPath().startsWith("coin_mint/mint_")),"Resource-to-money recipes disabled");
        check(com.linceros.couplesmod.CouplesModConfig.MARRIAGE_PROXIMITY_EFFECTS.get().isEmpty()&&com.linceros.couplesmod.CouplesModConfig.SHARED_BED_EFFECTS.get().isEmpty(),"Marriage power buffs disabled");
        check(player(alice,"family create Erez Test")==1,"Public family create command");var store=FamilyStore.get(server);var registry=store.registry;
        var adult=registry.invite(ALICE,BOB,FamilyRegistry.Role.ADULT,System.currentTimeMillis());registry.accept(BOB,adult.id(),System.currentTimeMillis());
        var adopted=registry.invite(ALICE,CHILD,FamilyRegistry.Role.CHILD,System.currentTimeMillis());registry.accept(CHILD,adopted.id(),System.currentTimeMillis());store.flush(server);
        var security=new VehicleSecurity();security.claim(ALICE);check(!security.owner(bob)&&!security.allowed(bob),"Family does not automatically unlock a vehicle");
        check(player(alice,"family vehicles true")==1&&security.allowed(bob)&&security.allowed(child),"Explicit family vehicle grant");
        check(!security.owner(bob)&&!security.changePin(bob,"123456")&&!security.toggleMaintenance(bob,1),"Family grant cannot claim or dismantle owner vehicle");
        registry.leave(BOB);store.flush(server);check(!security.allowed(bob),"Leaving family immediately revokes its grant");
        NeoForge.EVENT_BUS.post(new ServerChatEvent(alice,"Unicode test",Component.literal("Minecraft chat test — no Discord post")));
        var chat=console("erezsocial_bridge chat poll").getAsJsonArray("messages");check(chat.size()==1,"Chat event enters durable outbox");ids.put("chat",chat.get(0).getAsJsonObject().get("id").getAsString());
        check(player(alice,"erezsocial_bridge transfers poll")==0,"Player cannot invoke administrative bridge");
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        if(done)return;server=event.getServer();ticks++;
        try{
            if(ticks==80){setup();if(done)return;phase=1;}
            if(phase==1&&ticks>=85){
                check(player(alice,"shekel todiscord 30")==1&&balance()==70,"Public withdraw reserves exactly once");var t=last();
                check(t.phase()==Phase.RESERVED,"Reservation has a durable receipt");
                check(settle(t,true,"ok").get("phase").getAsString().equals("APPLIED")&&balance()==70,"Approved Discord deposit has no second debit");
                settle(t,true,"ok");check(balance()==70,"Repeated approved callback");
                check(settle(t,false,"not_member").has("error")&&balance()==70,"Conflicting callback rejected");ack(t);ack(t);phase=2;
            }
            if(phase==2&&ticks>=145){
                check(player(alice,"shekel fromdiscord 40")==1&&balance()==70,"Inbound request gives no money before decision");var t=last();settle(t,false,"insufficient_funds");check(balance()==70,"Discord refusal never credits money");ack(t);phase=3;
            }
            if(phase==3&&ticks>=205){
                check(player(alice,"shekel fromdiscord 20")==1,"Second public inbound request");var t=last();settle(t,true,"ok");settle(t,true,"ok");check(balance()==90,"Inbound approved payment credited once");
                var mismatch=console("erezsocial_bridge transfers settle "+t.id()+" "+BOB+" TO_GAME 20 true ok "+SUBJECT);check(mismatch.has("error")&&balance()==90,"Callback actor mismatch rejected");ack(t);phase=4;
            }
            if(phase==4&&ticks>=265){
                check(player(alice,"shekel todiscord 10")==1&&balance()==80,"Second outbound reservation");var t=last();settle(t,false,"not_member");settle(t,false,"not_member");check(balance()==90,"Rejected outbound reservation refunded once");ack(t);
                check(player(alice,"shekel")==1,"Player balance and history command");finish();
            }
        }catch(Throwable error){error.printStackTrace();save(false,error.toString());done=true;server.halt(false);}
    }
}
