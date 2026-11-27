package pro.erez.social.check;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.vehicle.*;
import xaero.pac.common.server.api.OpenPACServerAPI;

@Mod("erez_claims_check")
@EventBusSubscriber(modid="erez_claims_check")
public final class ClaimsCheck {
    static final UUID OWNER=UUID.fromString("42345678-1234-4234-9234-1234567890ab"),FOREIGN=UUID.fromString("52345678-1234-4234-9234-1234567890ab");
    static final JsonArray cases=new JsonArray();static int tick,phase;static boolean done;static ServerLevel level;static ServerPlayer actor;static Rd01Controller c;static CompletableFuture<?> work;
    static final BlockPos AT=new BlockPos(68,100,20);static RoadJob job;static String inventory;
    static void check(boolean v,String name){var row=new JsonObject();row.addProperty("case",name);row.addProperty("passed",v);cases.add(row);if(!v)throw new IllegalStateException(name);}
    static void report(boolean passed,String error){try{var r=new JsonObject();r.addProperty("passed",passed);r.add("cases",cases);r.addProperty("error",error);r.addProperty("actor","ServerPlayer with packet sink; not network load");Files.writeString(Path.of("social-claims.json"),new GsonBuilder().setPrettyPrinting().create().toJson(r));}catch(Exception e){throw new RuntimeException(e);}}
    static void invoke(String method,Class<?>[] types,Object...args)throws Exception{var m=RoadJob.class.getDeclaredMethod(method,types);m.setAccessible(true);try{m.invoke(job,args);}catch(java.lang.reflect.InvocationTargetException e){if(e.getCause() instanceof Exception x)throw x;throw e;}}
    static void budget(String method,Class<?>[] types,Object...args)throws Exception{if(RoadBudget.begin(level.getServer(),job))try{invoke(method,types,args);}finally{RoadBudget.end(level.getServer(),job);}}
    @SubscribeEvent public static void tick(ServerTickEvent.Post e){if(done)return;try{
        tick++;var s=e.getServer();if(tick<80)return;if(work!=null){if(!work.isDone())return;work.join();work=null;}
        if(phase==0){
            check(Files.isRegularFile(Path.of(".owned-social-runtime")),"Owned disposable claim fixture");level=s.overworld();
            for(int x=-1;x<=5;x++)for(int z=-1;z<=2;z++)level.setChunkForced(x,z,true);
            for(int x=-12;x<=80;x++)for(int z=-12;z<=28;z++)level.setBlockAndUpdate(new BlockPos(x,100,z),Blocks.DIRT.defaultBlockState());
            var profile=new GameProfile(OWNER,"ClaimsDriver");actor=new ServerPlayer(s,level,profile,ClientInformation.createDefault());
            actor.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(s,new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),actor,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
                @Override public void send(net.minecraft.network.protocol.Packet<?> p){} @Override public void send(net.minecraft.network.protocol.Packet<?> p,net.minecraft.network.PacketSendListener l){}
            };actor.setPos(10,101,10);level.addNewPlayer(actor);
            var api=OpenPACServerAPI.get(s);var claims=api.getServerClaimsManager();
            check(claims.getPlayerBaseForceloadLimit(OWNER)==0,"No automatic chunk forceload allowance");
            var claim=claims.claim(level.dimension().location(),FOREIGN,0,AT.getX()>>4,AT.getZ()>>4,false);check(claim!=null,"Actual foreign chunk claim");
            check(!api.getChunkProtection().hasChunkAccess(OWNER,level.dimension().location(),AT.getX()>>4,AT.getZ()>>4),"Foreign actor has no claim access");
            check(api.getChunkProtection().hasChunkAccess(FOREIGN,level.dimension().location(),AT.getX()>>4,AT.getZ()>>4),"Claim owner retains access");
            var event=new BlockEvent.BreakEvent(level,AT,level.getBlockState(AT),actor);NeoForge.EVENT_BUS.post(event);check(event.isCanceled(),"NeoForge block break denied inside foreign claim");
            work=Rd01Assembly.create(level,new BlockPos(0,101,0),OWNER).thenAccept(body->{var box=body.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller value)c=value;});phase=1;return;
        }
        if(phase==1){
            check(c!=null,"Actual RD01 assembly with OPAC enabled");for(int i=0;i<9;i++)c.inventory.setStackInSlot(i+9,new ItemStack(Items.GRAVEL,64));
            inventory=c.inventory.serializeNBT(level.registryAccess()).toString();job=new RoadJob(c,AT,Direction.NORTH,1616,16,0);job.phase=RoadJob.Phase.WORK;
            budget("beginRow",new Class<?>[]{int.class,boolean.class,ServerPlayer.class},0,false,actor);phase=2;return;
        }
        if(phase==2){
            budget("applyPending",new Class<?>[]{ServerPlayer.class},actor);
            check(job.phase==RoadJob.Phase.BLOCKED&&job.status.equals("protected_block"),"Real RD01 transaction stops on foreign claim");
            for(int x=-3;x<=3;x++)check(level.getBlockState(AT.offset(x,0,0)).is(Blocks.DIRT),"Protected terrain retained "+x);
            check(job.cancel()&&inventory.equals(c.inventory.serializeNBT(level.registryAccess()).toString()),"Unplaced reserved road material refunded exactly");
            var claims=OpenPACServerAPI.get(s).getServerClaimsManager();claims.unclaim(level.dimension().location(),AT.getX()>>4,AT.getZ()>>4);claims.claim(level.dimension().location(),OWNER,0,AT.getX()>>4,AT.getZ()>>4,false);
            var event=new BlockEvent.BreakEvent(level,AT,level.getBlockState(AT),actor);NeoForge.EVENT_BUS.post(event);check(!event.isCanceled(),"Owner can build in own claim");
            job=new RoadJob(c,AT,Direction.NORTH,1616,16,0);job.phase=RoadJob.Phase.WORK;phase=3;return;
        }
        if(phase==3){budget("beginRow",new Class<?>[]{int.class,boolean.class,ServerPlayer.class},0,false,actor);phase=4;return;}
        if(phase==4){budget("applyPending",new Class<?>[]{ServerPlayer.class},actor);if(job.hasPending())return;check(job.prepared==1,"Owner RD01 builds its claimed road");check(c.inventory.count(RoadInventory.BASE)==569,"Seven foundation cells charged exactly");s.saveEverything(true,false,true);report(true,"");done=true;s.halt(false);}
    }catch(Throwable x){x.printStackTrace();report(false,x.toString());done=true;e.getServer().halt(false);}}
}
