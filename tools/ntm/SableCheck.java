package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.backport.SubLevelNuke;
import com.hbm.backport.SubLevelPush;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import xaero.pac.common.server.api.OpenPACServerAPI;

/** Actual Sable storage plots on both sides of an OPAC world-space boundary. */
@Mod("erez_ntm_sable")
@EventBusSubscriber(modid="erez_ntm_sable")
public final class SableCheck {
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static final UUID OWNER=UUID.fromString("c37d8398-e0ec-4601-84d2-37b40c4a3df7");
    static ServerLevel level;static CompletableFuture<?> work;static ServerSubLevel protectedBody,exposedBody;
    static int ticks,phase,waitUntil;static boolean done;
    static void need(boolean ok,String name){var r=new JsonObject();r.addProperty("name",name);r.addProperty("passed",ok);cases.add(r);if(!ok)throw new IllegalStateException(name);}
    static CompletableFuture<ServerSubLevel> assemble(int x,int z){
        var at=new BlockPos(x,140,z);var positions=List.of(at,at.above(),at.east());
        level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());level.setBlockAndUpdate(at.east(),Blocks.GRASS_BLOCK.defaultBlockState());level.setBlockAndUpdate(at.above(),Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity)level.getBlockEntity(at.above())).setItem(0,new ItemStack(Items.DIAMOND,7));
        var cp=new ChunkPos(at);return level.getChunkSource().getLightEngine().waitForPendingTasks(cp.x,cp.z).thenApplyAsync(v->{
            var body=SubLevelAssemblyHelper.assembleBlocks(level,at,positions,new BoundingBox3i(x,140,z,x+1,141,z));
            need(body!=null,"Actual Sable build assembled "+x+","+z);return body;
        },level.getServer());
    }
    static BlockPos cell(ServerSubLevel body,Block target){var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++){var p=new BlockPos(x,y,z);if(level.getBlockState(p).is(target))return p;}return null;}
    static boolean chestIntact(ServerSubLevel body){var p=cell(body,Blocks.CHEST);return p!=null&&level.getBlockEntity(p) instanceof ChestBlockEntity c&&c.getItem(0).is(Items.DIAMOND)&&c.getItem(0).getCount()==7;}
    static void pair(int z){work=assemble(130,z).thenAccept(b->protectedBody=b).thenCompose(v->assemble(114,z)).thenAccept(b->exposedBody=b);}
    static void save(){try{report.add("cases",cases);Files.writeString(Path.of("ntm-sable.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;try{
        if(++ticks>500)throw new IllegalStateException("Sable claim fixture deadline");if(ticks<100)return;
        if(work!=null){if(!work.isDone())return;work.join();work=null;}
        var server=event.getServer();
        if(phase==0){
            need(Files.isRegularFile(Path.of(".owned-ntm-probe")),"Owned disposable root");level=server.overworld();level.setChunkForced(7,0,true);level.setChunkForced(8,0,true);
            need(OpenPACServerAPI.get(server).getServerClaimsManager().claim(level.dimension().location(),OWNER,0,8,0,false)!=null,"Protected physical chunk outside Sable storage plots");pair(4);phase=1;return;
        }
        if(phase==1){
            need(chestIntact(protectedBody)&&chestIntact(exposedBody),"Both relocated inventories exist before nuclear pass");
            SubLevelNuke.crater(level,122.5,140.5,4.5,64,32);
            report.addProperty("protected_crater_inventory",chestIntact(protectedBody));report.addProperty("exposed_crater_inventory",chestIntact(exposedBody));
            need(!chestIntact(exposedBody),"Unclaimed Sable build retains nuclear destruction");need(chestIntact(protectedBody),"Claimed Sable inventory survives nuclear pass");pair(12);phase=2;return;
        }
        if(phase==2){
            var p=cell(protectedBody,Blocks.GRASS_BLOCK);var e=cell(exposedBody,Blocks.GRASS_BLOCK);need(p!=null&&e!=null,"Fresh Sable fallout grass controls");
            SubLevelNuke.fallout(level,122.5,140.5,12.5,32);
            report.addProperty("protected_fallout_grass",level.getBlockState(p).is(Blocks.GRASS_BLOCK));report.addProperty("exposed_fallout_grass",level.getBlockState(e).is(Blocks.GRASS_BLOCK));
            need(!level.getBlockState(e).is(Blocks.GRASS_BLOCK),"Unclaimed Sable fallout control transforms");need(level.getBlockState(p).is(Blocks.GRASS_BLOCK),"Claimed Sable grass survives fallout");need(chestIntact(protectedBody),"Claimed Sable inventory retained after fallout");
            pair(8);waitUntil=ticks+8;phase=3;return;
        }
        if(phase==3){
            if(ticks<waitUntil)return;
            need(RigidBodyHandle.of(protectedBody).isValid()&&RigidBodyHandle.of(exposedBody).isValid(),"Both real rigid body handles ready");
            SubLevelPush.blast(level,new net.minecraft.world.phys.Vec3(122.5,140.5,8.5),32,10);
            waitUntil=ticks+8;phase=4;return;
        }
        if(phase==4){
            if(ticks<waitUntil)return;
            double protectedX=RigidBodyHandle.of(protectedBody).getLinearVelocity().x(),exposedX=RigidBodyHandle.of(exposedBody).getLinearVelocity().x();
            report.addProperty("protected_horizontal_velocity",protectedX);report.addProperty("exposed_horizontal_velocity",exposedX);
            need(Math.abs(protectedX)<.01,"Claimed Sable build does not receive nuclear impulse");
            need(Math.abs(exposedX)>.1,"Unclaimed Sable build receives real nuclear impulse");
            report.addProperty("passed",true);save();done=true;server.saveEverything(false,true,true);server.halt(false);
        }
    }catch(Throwable failure){failure.printStackTrace();report.addProperty("passed",false);report.addProperty("error",failure.toString());save();done=true;event.getServer().halt(false);}}
}
