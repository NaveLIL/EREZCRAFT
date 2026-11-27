package pro.erez.launcher.ocean;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.vehicle.*;
import pro.erez.interstice.worldgen.IslandWorld;
import pro.erez.interstice.ocean.LowerToxinSurface;

/** Real V6/fluid/physics in a fresh isolated dedicated world. No network player load claim. */
@Mod("erez_rd01_dedicated_check")
@EventBusSubscriber(modid="erez_rd01_dedicated_check")
public final class Rd01ToxinCheck {
    static final UUID OWNER=UUID.fromString("a23d0106-1234-4567-9012-340000001006");
    static final Path ROOT=Path.of("").toAbsolutePath(),REPORT=ROOT.resolve("rd01-server-validation.json"),COLD=ROOT.resolve(".rd01-cold.json");
    static final JsonObject report=new JsonObject();static ServerLevel level;static volatile Rd01Controller c;static ServerPlayer actor;static RoadJob survey;
    static CompletableFuture<?> work;static volatile boolean initialized,done;static boolean cold;static volatile int phase;static int ticks,total,sea,loadIndex;static net.minecraft.world.level.ChunkPos loading;static final int X=512;
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static void write(){try{Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;report.addProperty("phase",phase);write();}
    static void stop(net.minecraft.server.MinecraftServer server){done=true;if(server.isDedicatedServer())server.halt(false);}
    static Rd01Controller find(String id){var container=SubLevelContainer.getContainer(level);if(container!=null)for(var body:container.getAllSubLevels()){if(id!=null&&!body.getUniqueId().toString().equals(id))continue;var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller value)return value;}return null;}
    static ServerPlayer driver(){
        if(actor==null){var profile=new GameProfile(OWNER,"RD01ToxinProbe");actor=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);actor.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),connection,actor,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(net.minecraft.network.protocol.Packet<?> p){}
            @Override public void send(net.minecraft.network.protocol.Packet<?> p,net.minecraft.network.PacketSendListener l){}
        };actor.setPos(X+6,sea+3,6);actor.setGameMode(net.minecraft.world.level.GameType.CREATIVE);level.addNewPlayer(actor);}
        return actor;
    }
    static void heartbeat(){var p=driver();if(!c.pilot(p)){p.stopRiding();need(Rd01SeatEntity.mount(c,0,p),"V6 driver mount");}c.input(p,0,0,false,false);}
    static BlockPos row(RoadJob j,int index,int across,int y){return new BlockPos(j.start.getX()+j.direction.getStepX()*index-j.direction.getStepZ()*across,y,j.start.getZ()+j.direction.getStepZ()*index+j.direction.getStepX()*across);}
    static void bed(RoadJob j,boolean supported){for(int a=-RoadMath.PREPARED_HALF_WIDTH;a<=RoadMath.PREPARED_HALF_WIDTH;a++)for(int i=12;i<=31;i++)for(int y=sea-20;y<=sea-6;y++)level.setBlock(row(j,i,a,y),supported&&y==sea-6?Blocks.DIRT.defaultBlockState():Interstice.HEAVY_BLOCK.get().defaultBlockState(),2);}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(!initialized){need(Files.isRegularFile(ROOT.resolve(".owned-rd01-probe")),"Owned marker required");level=server.getLevel(IslandWorld.TENSION_WORLD);need(level!=null&&LowerToxinSurface.active(level),"Actual V6 required");sea=pro.erez.interstice.geometry.GeometryProfiles.get(level).lowerSeaTop();cold=Files.exists(COLD);report.addProperty("cold",cold);report.addProperty("dimension",level.dimension().location().toString());report.addProperty("lower_sea_top",sea);report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("owner_world_used",false);report.addProperty("driver_kind","server entity with packet sink; not a networked player load test");initialized=true;}
        need(++total<9000,"V6 deadline phase "+phase);if(work!=null){if(!work.isDone())return;work.join();work=null;}ticks++;
        if(cold){if(ticks<120)return;var saved=JsonParser.parseString(Files.readString(COLD)).getAsJsonObject();c=find(saved.get("body").getAsString());need(c!=null&&!c.powered()&&c.parking()&&!c.working,"V6 cold safe state");need(c.job!=null&&c.job.phase==RoadJob.Phase.PAUSED&&c.job.finished==32,"V6 cold road progress");need(c.security.owner().equals(OWNER)&&c.inventory.serializeNBT(level.registryAccess()).toString().equals(saved.get("inventory").getAsString()),"V6 cold owner/stock");report.addProperty("cold_v6_bridge_owner_inventory_paused",true);report.addProperty("passed",true);write();stop(server);return;}
        if(c!=null)heartbeat();
        switch(phase){
            case 0->{
                if(loading!=null){if(level.getChunkSource().getChunkNow(loading.x,loading.z)==null)return;level.setChunkForced(loading.x,loading.z,true);loading=null;loadIndex++;}if(loadIndex<10){loading=new net.minecraft.world.level.ChunkPos(((X-7)>>4)+loadIndex%2,-4+loadIndex/2);level.getChunkSource().updateChunkForced(loading,true);return;}
                for(int x=X-7;x<=X+7;x++)for(int z=-50;z<=10;z++)for(int y=sea-6;y<=sea+8;y++){var at=new BlockPos(x,y,z);level.setBlock(at,y<=sea+1?Blocks.DIRT.defaultBlockState():Blocks.AIR.defaultBlockState(),2);}
                work=Rd01Assembly.create(level,new BlockPos(X,sea+2,0),OWNER).thenAccept(b->{c=find(b.getUniqueId().toString());need(c!=null,"V6 RD01 assembly");});next();}
            case 1->{if(ticks<120)return;need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"V6 settled chassis");for(int i=0;i<9;i++){c.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));c.inventory.setStackInSlot(9+i,new ItemStack(Items.GRAVEL,64));c.inventory.setStackInSlot(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64));c.inventory.setStackInSlot(27+i,new ItemStack(Rd01Vehicles.BRIDGE_MODULE.get(),64));}
                var j=RoadJob.begin(c,32,0);for(int a=-RoadMath.PREPARED_HALF_WIDTH;a<=RoadMath.PREPARED_HALF_WIDTH;a++)for(int i=12;i<=31;i++)for(int y=sea-5;y<=sea+1;y++)level.setBlock(row(j,i,a,y),y<=sea?Interstice.HEAVY_BLOCK.get().defaultBlockState():Blocks.AIR.defaultBlockState(),2);
                bed(j,false);survey=j;report.addProperty("toxin_fixture","Actual lower sea Y, 20 m pond, explicit finite stock, fresh disposable V6 terrain");next();}
            case 2->{survey.tick(driver());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.BLOCKED&&survey.status.equals("foundation_too_deep"),"V6 unsupported gap refusal "+survey.status);need(c.inventory.count(RoadInventory.BRIDGE)==576,"Unsupported survey spent bridge modules");report.addProperty("v6_20m_unsupported_gap_refused",true);bed(survey,true);survey=new RoadJob(c,survey.start,survey.direction,(sea+1)*16,32,0);next();}
            case 3->{survey.tick(driver());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.BLOCKED&&survey.status.equals("fluid_clearance"),"Wave clearance ignored "+survey.status);need(c.inventory.count(RoadInventory.BRIDGE)==576,"Low survey spent modules");report.addProperty("v6_low_deck_refused_for_wave_crest",true);c.engine=true;c.automatic=true;c.job=RoadJob.begin(c,32,0);next();}
            case 4->{if(c.job.phase==RoadJob.Phase.SURVEY)return;need(c.job.phase==RoadJob.Phase.READY&&c.job.bridge,"V6 bridge survey "+c.status);c.action(driver(),6,0);next();}
            case 5->{if(ticks%20==0){report.addProperty("status",c.status);report.addProperty("prepared",c.prepared);report.addProperty("finished",c.finished);report.addProperty("position",c.world(0,0,0).toString());write();}need(c.job.phase!=RoadJob.Phase.BLOCKED,"V6 bridge work "+c.status);need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"V6 bridge roll");need(c.world(0,0,0).y>sea+1.4,"RD01 entered toxin");if(c.job.phase!=RoadJob.Phase.DONE)return;need(c.job.finished==32,"V6 road rows");need(c.inventory.count(RoadInventory.BRIDGE)<576,"V6 bridge free modules");int top=Math.floorDiv(c.job.top16-1,16),beams=0,pierCells=0;for(int a=-RoadMath.PREPARED_HALF_WIDTH;a<=RoadMath.PREPARED_HALF_WIDTH;a++)for(int i=12;i<=31;i++){need(level.getBlockState(row(c.job,i,a,top-1)).is(Rd01Vehicles.PIER.get()),"V6 missing beam");beams++;for(int y=sea-5;y<top-1;y++)if(level.getBlockState(row(c.job,i,a,y)).is(Rd01Vehicles.PIER.get()))pierCells++;}need(beams==140&&pierCells>0,"V6 support structure");report.addProperty("v6_bridge_finished",32);report.addProperty("v6_beam_cells",beams);report.addProperty("v6_pier_cells",pierCells);report.addProperty("bridge_modules_spent",576-c.inventory.count(RoadInventory.BRIDGE));need(576-c.inventory.count(RoadInventory.BRIDGE)==beams*2+pierCells,"V6 exact paid deck/beams/piers");report.addProperty("seven_wide_bridge_exact_material_accounting",true);c.engine=false;c.pause("operator_paused");var saved=new JsonObject();saved.addProperty("body",c.body().getUniqueId().toString());saved.addProperty("inventory",c.inventory.serializeNBT(level.registryAccess()).toString());Files.writeString(COLD,saved.toString());server.saveEverything(false,true,true);report.addProperty("passed",true);write();stop(server);}
        }
    }catch(Throwable error){error.printStackTrace();report.addProperty("passed",false);report.addProperty("error",error.toString());write();stop(server);}}
}
