package pro.erez.launcher.ocean;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.vehicle.*;

/** Runs only in the marked disposable probe, never an owner world. */
@Mod("erez_hummer_dedicated_check")
@EventBusSubscriber(modid="erez_hummer_dedicated_check")
public final class HummerDedicatedCheck {
    static final UUID OWNER=UUID.fromString("abc01234-1234-5678-9012-34567890abcd");
    static final Path ROOT=Path.of("").toAbsolutePath(), REPORT=ROOT.resolve("hummer-server-validation.json"), COLD=ROOT.resolve(".hummer-cold.json");
    static final JsonObject report=new JsonObject();
    static int phase,ticks,total;static boolean initialized,done,cold;
    static ServerLevel level;static HummerController controller;static CompletableFuture<?> work;
    static void need(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    static void write(){try{Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;report.addProperty("phase",phase);write();}
    static net.neoforged.neoforge.common.util.FakePlayer actor(){var p=FakePlayerFactory.get(level,new GameProfile(OWNER,"H01Probe"));p.setPos(controller.world(4,1,3));return p;}
    static HummerController find(){var container=SubLevelContainer.getContainer(level);if(container!=null)for(var body:container.getAllSubLevels()){var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof HummerController c)return c;}return null;}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(!initialized){need(Files.isRegularFile(ROOT.resolve(".owned-eitan-r14")),"Disposable ownership marker required");level=server.overworld();cold=Files.isRegularFile(COLD);initialized=true;report.addProperty("cold",cold);report.addProperty("owner_world_used",false);}
        need(++total<1600,"Server tick deadline");if(work!=null){if(!work.isDone())return;work.join();work=null;}ticks++;
        if(cold){if(ticks<120)return;controller=find();need(controller!=null,"Cold H01 body absent");var old=JsonParser.parseString(Files.readString(COLD)).getAsJsonObject();var state=controller.saveWithFullMetadata(level.registryAccess());need(state.getInt("Fuel")==old.get("fuel").getAsInt(),"Cold fuel mismatch");need(state.getCompound("VehicleAccess").toString().equals(old.get("access").getAsString()),"Cold access mismatch");for(int i=0;i<6;i++)need(controller.progress[i]<.001&&controller.target[i]==0,"Cold closed hinge "+i);report.addProperty("passed",true);report.addProperty("cold_fuel_owner_hinges",true);write();done=true;server.halt(false);return;}
        switch(phase){
            case 0->{for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setChunkForced(x,z,true);for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)level.setBlock(new BlockPos(x,139,z),Blocks.STONE.defaultBlockState(),3);work=HummerAssembly.create(level,new BlockPos(0,140,0),OWNER).thenAccept(body->{controller=find();need(controller!=null,"H01 assembly controller");});next();}
            case 1->{if(ticks<100)return;for(int i=0;i<6;i++)need(controller.mechanism(actor(),i,true),"Open "+i);next();}
            case 2->{if(ticks%10==0){var actual=find();report.addProperty("motion",Arrays.toString(controller.progress));report.addProperty("actual_same",controller==actual);report.addProperty("removed",controller.isRemoved());report.addProperty("body_present",controller.body()!=null);report.addProperty("blocked",controller.blockedMask);var f=HummerController.class.getDeclaredField("ticks");f.setAccessible(true);report.addProperty("controller_ticks",f.getInt(controller));write();}if(ticks<80)return;for(int i=0;i<6;i++)need(controller.progress[i]>.999,"Open motion incomplete "+i+" "+Arrays.toString(controller.progress));report.addProperty("all_six_opened",true);for(int i=0;i<6;i++)need(controller.mechanism(actor(),i,false),"Close "+i);next();}
            case 3->{if(ticks<80)return;for(int i=0;i<6;i++)need(controller.progress[i]<.001,"Close motion incomplete "+i);var state=controller.saveWithFullMetadata(level.registryAccess());var old=new JsonObject();old.addProperty("fuel",controller.fuelTicks);old.addProperty("access",state.getCompound("VehicleAccess").toString());Files.writeString(COLD,old.toString());report.addProperty("all_six_closed",true);report.addProperty("passed",true);server.saveEverything(false,true,true);write();done=true;server.halt(false);}
        }
    }catch(Throwable e){e.printStackTrace();report.addProperty("passed",false);report.addProperty("error",e.toString());write();done=true;server.halt(false);}}
}
