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
import pro.erez.interstice.vehicle.*;

/** Real dedicated/DH, restricted to the previously marked disposable probe. */
@Mod("erez_rd01_dedicated_check")
@EventBusSubscriber(modid="erez_rd01_dedicated_check")
public final class Rd01DedicatedCheck {
    static final UUID OWNER=UUID.fromString("a23d0101-1234-4567-9012-340000001001");
    static final int BASE_X=192;
    static final Path ROOT=Path.of("").toAbsolutePath(),REPORT=ROOT.resolve("rd01-server-validation.json"),COLD=ROOT.resolve(".rd01-cold.json");
    static final JsonObject report=new JsonObject();
    static ServerLevel level;static Rd01Controller c;static RoadJob survey;static ServerPlayer driver;
    static int phase,ticks,total;static boolean initialized,done,cold,stocked;static CompletableFuture<?> work;static RoadJob materialJob;
    static Object invoke(Object target,String name,Class<?>[] types,Object... args)throws Exception{var method=target.getClass().getDeclaredMethod(name,types);method.setAccessible(true);try{return method.invoke(target,args);}catch(java.lang.reflect.InvocationTargetException e){if(e.getCause() instanceof Exception cause)throw cause;throw e;}}
    static int output(net.minecraft.world.item.Item item){int n=0;for(int i=45;i<54;i++)if(c.inventory.getStackInSlot(i).is(item))n+=c.inventory.getStackInSlot(i).getCount();return n;}
    static boolean materials()throws Exception{
        var start=new BlockPos(BASE_X+32,199,0);var tree=start.above();
        if(materialJob==null){
            level.setBlock(start.offset(-2,0,0),Blocks.COAL_ORE.defaultBlockState(),3);level.setBlock(start.offset(-1,0,0),Blocks.DIAMOND_ORE.defaultBlockState(),3);level.setBlock(start.offset(1,0,0),Blocks.IRON_ORE.defaultBlockState(),3);level.setBlock(start.offset(2,0,0),Blocks.COPPER_ORE.defaultBlockState(),3);
            for(int y=0;y<4;y++)level.setBlock(tree.above(y),Blocks.OAK_LOG.defaultBlockState(),3);level.setBlock(tree.above(4),Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,false).setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE,1),3);
            need(RoadTrees.plan(level,tree,p->need(level.hasChunkAt(p),"Loaded tree fixture")).size()==4,"Bounded natural tree plan");
            materialJob=new RoadJob(c,start,Direction.NORTH,3200,16,0);materialJob.phase=RoadJob.Phase.WORK;
            for(int i=45;i<54;i++)c.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));String before=c.inventory.serializeNBT(level.registryAccess()).toString();
            boolean refused=false;try{invoke(materialJob,"beginRow",new Class<?>[]{int.class,boolean.class,ServerPlayer.class},0,false,actor());}catch(Exception expected){refused="output_full".equals(expected.getMessage());}
            need(refused&&!materialJob.hasPending()&&before.equals(c.inventory.serializeNBT(level.registryAccess()).toString())&&level.getBlockState(tree).is(Blocks.OAK_LOG),"Full output must prevent tree/ore writes and charges");
            report.addProperty("tree_ore_full_output_no_writes_or_charge",true);for(int i=45;i<54;i++)c.inventory.setStackInSlot(i,ItemStack.EMPTY);
            if(RoadBudget.begin(level.getServer(),materialJob)){try{invoke(materialJob,"beginRow",new Class<?>[]{int.class,boolean.class,ServerPlayer.class},0,false,actor());}finally{RoadBudget.end(level.getServer(),materialJob);}}return false;
        }
        if(materialJob.prepared==0&&!materialJob.hasPending()){
            if(RoadBudget.begin(level.getServer(),materialJob)){try{invoke(materialJob,"beginRow",new Class<?>[]{int.class,boolean.class,ServerPlayer.class},0,false,actor());}finally{RoadBudget.end(level.getServer(),materialJob);}}return false;
        }
        if(materialJob.hasPending()){materialJob.tick(actor());need(materialJob.phase!=RoadJob.Phase.BLOCKED,"Tree/ore transaction "+materialJob.status+" "+materialJob.failureDetail);return false;}
        need(materialJob.prepared==1&&c.inventory.count(RoadInventory.BASE)==576-7,"Tree/ore paid seven-wide foundation");
        need(output(Items.OAK_LOG)==4&&output(Items.COAL)==1&&output(Items.DIAMOND)==1&&output(Items.RAW_IRON)==1&&output(Items.RAW_COPPER)>=2&&output(Items.RAW_COPPER)<=5,"Normal tree/ore item drops in output");
        for(int a=-3;a<=3;a++)need(level.getBlockState(start.offset(a,0,0)).is(Rd01Vehicles.FOUNDATION.get()),"Actual paid foundation strip");for(int y=0;y<4;y++)need(level.getBlockState(tree.above(y)).isAir(),"Whole trunk removed");
        report.addProperty("actual_tree_four_logs_and_normal_coal_diamond_iron_copper_drops",true);report.addProperty("tree_ore_exact_foundation_cost",7);
        for(int i=45;i<54;i++)c.inventory.setStackInSlot(i,ItemStack.EMPTY);stock();return true;
    }
    static final List<Double> durations=new ArrayList<>();static long frame;
    static final List<Double> idleDurations=new ArrayList<>(),workDurations=new ArrayList<>();
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static void write(){try{Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;report.addProperty("phase",phase);write();}
    static Rd01Controller find(String body){var container=SubLevelContainer.getContainer(level);if(container!=null)for(var sl:container.getAllSubLevels()){if(body!=null&&!sl.getUniqueId().toString().equals(body))continue;var box=sl.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller value)return value;}return null;}
    static ServerPlayer actor(){
        if(driver==null){
            var profile=new GameProfile(OWNER,"RD01Probe");
            driver=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
            var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            driver.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),connection,driver,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
                @Override public void send(net.minecraft.network.protocol.Packet<?> packet){}
                @Override public void send(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener listener){}
            };
            driver.setPos(BASE_X+12,201,8);level.addNewPlayer(driver);
            report.addProperty("driver_kind","server entity with packet sink; not a networked player load test");
        }
        if(c!=null)driver.setPos(c.world(-.46,1.845,-1.92));return driver;
    }
    static void heartbeat(){var p=actor();if(!c.pilot(p)){p.stopRiding();need(Rd01SeatEntity.mount(c,0,p),"Mount dedicated driver entity");}c.input(p,0,0,false,false);}
    static void stock(){for(int i=0;i<9;i++){c.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));c.inventory.setStackInSlot(9+i,new ItemStack(Items.GRAVEL,64));c.inventory.setStackInSlot(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64));c.inventory.setStackInSlot(27+i,new ItemStack(Rd01Vehicles.BRIDGE_MODULE.get(),64));}}
    static void distribution(String key,List<Double> samples){if(samples.isEmpty())return;var sorted=samples.stream().mapToDouble(Double::doubleValue).sorted().toArray();var d=new JsonObject();d.addProperty("p50_ms",sorted[sorted.length/2]);d.addProperty("p95_ms",sorted[(int)((sorted.length-1)*.95)]);d.addProperty("max_ms",sorted[sorted.length-1]);d.addProperty("samples",sorted.length);report.add(key,d);}
    static void metric(){distribution("all_ticks",durations);distribution("parked_baseline",idleDurations);distribution("road_work",workDurations);report.addProperty("capacity_10_players_measured",false);}
    @SubscribeEvent public static void pre(ServerTickEvent.Pre e){frame=System.nanoTime();}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(!initialized){need(Files.isRegularFile(ROOT.resolve(".owned-eitan-r14")),"Disposable marker required");level=server.overworld();cold=Files.exists(COLD);initialized=true;report.addProperty("cold",cold);report.addProperty("owner_world_used",false);report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));}
        if(frame>0&&total>120){double ms=(System.nanoTime()-frame)/1e6;durations.add(ms);if(phase==1&&ticks>200)idleDurations.add(ms);if(phase==6&&ticks>40)workDurations.add(ms);}need(++total<6000,"Dedicated deadline phase "+phase);
        if(work!=null){if(!work.isDone())return;work.join();work=null;}ticks++;
        if(cold){
            if(ticks<120)return;var saved=JsonParser.parseString(Files.readString(COLD)).getAsJsonObject();c=find(saved.get("body").getAsString());need(c!=null,"Cold controller");
            need(!c.powered()&&c.parking()&&!c.working,"Cold safe state");need(c.job!=null&&c.job.phase==RoadJob.Phase.PAUSED,"Cold job pause");need(c.job.hasPending(),"Cold pending journal");
            need(c.inventory.serializeNBT(level.registryAccess()).toString().equals(saved.get("inventory").getAsString()),"Cold exact inventory");need(c.security.owner().equals(OWNER),"Cold owner");
            need(c.fuelTicks==saved.get("fuel").getAsInt(),"Cold fuel");need(c.job.prepared==saved.get("prepared").getAsInt(),"Cold progress");
            report.addProperty("cold_reservation_inventory_owner_fuel",true);
            var journal=c.job.save().getCompound("Pending");var changes=journal.getList("Changes",net.minecraft.nbt.Tag.TAG_COMPOUND);int applied=journal.getInt("Index");int[] expected=new int[4],beforeStock=new int[4];int expectedDrops=0;var worldBefore=new LinkedHashMap<BlockPos,String>();
            for(int i=0;i<4;i++)beforeStock[i]=c.inventory.count(i);int beforeOutput=0;for(int i=45;i<54;i++)beforeOutput+=c.inventory.getStackInSlot(i).getCount();
            for(int i=0;i<changes.size();i++){var change=changes.getCompound(i);var at=BlockPos.of(change.getLong("Pos"));worldBefore.put(at,level.getBlockState(at).toString());String block=change.getCompound("After").getString("Block");
                if(i<applied){for(var drop:change.getList("Drops",net.minecraft.nbt.Tag.TAG_COMPOUND))expectedDrops+=ItemStack.parseOptional(level.registryAccess(),(net.minecraft.nbt.CompoundTag)drop).getCount();}
                else{int row=block.equals("interstice:road_fill")?0:block.equals("interstice:road_foundation")?1:block.equals("interstice:asphalt_road")?2:block.equals("interstice:road_bridge_support")||block.equals("interstice:bridge_road_deck")?3:-1;if(row>=0)expected[row]++;}
            }
            heartbeat();c.action(actor(),12,0);need(c.job==null&&c.status.equals("cancelled"),"Cancel pending project");for(int i=0;i<4;i++)need(c.inventory.count(i)==beforeStock[i]+expected[i],"Cancel exact refund row "+i);int afterOutput=0;for(int i=45;i<54;i++)afterOutput+=c.inventory.getStackInSlot(i).getCount();need(afterOutput==beforeOutput+expectedDrops,"Cancel collected soil");for(var entry:worldBefore.entrySet())need(level.getBlockState(entry.getKey()).toString().equals(entry.getValue()),"Cancel changed paid terrain");
            report.addProperty("cold_cancel_exact_refund_soil_world",true);report.addProperty("passed",true);metric();write();done=true;server.halt(false);return;
        }
        if(c!=null)heartbeat();
        switch(phase){
            case 0->{
                for(int cx=BASE_X/16-1;cx<=BASE_X/16+3;cx++)for(int cz=-11;cz<=1;cz++)level.setChunkForced(cx,cz,true);
                for(int x=BASE_X-12;x<=BASE_X+46;x++)for(int z=-150;z<=12;z++)level.setBlock(new BlockPos(x,199,z),Blocks.DIRT.defaultBlockState(),3);
                work=Rd01Assembly.create(level,new BlockPos(BASE_X,200,0),OWNER).thenAccept(sl->{c=find(sl.getUniqueId().toString());need(c!=null,"RD01 dedicated assembly");});next();
            }
            case 1->{if(ticks<320)return;need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Stable flat chassis");if(!stocked){stock();stocked=true;}if(!materials())return;
                var fuelCheck=new RoadInventory(()->{});fuelCheck.setStackInSlot(36,new ItemStack(Items.LAVA_BUCKET));need(fuelCheck.refuel(240000)==20000&&fuelCheck.getStackInSlot(36).isEmpty()&&fuelCheck.getStackInSlot(45).is(Items.BUCKET),"Fuel bucket remainder");report.addProperty("fuel_bucket_conserved",true);
                // A buried container must stop a read-only survey without touching it.
                level.setBlock(new BlockPos(BASE_X+32,199,-8),Blocks.CHEST.defaultBlockState(),3);survey=new RoadJob(c,new BlockPos(BASE_X+32,199,0),Direction.NORTH,3200,16,0);next();}
            case 2->{survey.tick(actor());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.BLOCKED&&survey.status.equals("protected_block"),"Container refusal "+survey.status);need(level.getBlockState(new BlockPos(BASE_X+32,199,-8)).is(Blocks.CHEST),"Container changed");report.addProperty("container_survey_unchanged",true);
                level.setBlock(new BlockPos(BASE_X+32,199,-8),Blocks.DIRT.defaultBlockState(),3);
                for(int x=BASE_X+30;x<=BASE_X+34;x++)for(int z=-12;z>=-16;z--)for(int y=184;y<=199;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);
                survey=new RoadJob(c,new BlockPos(BASE_X+32,199,0),Direction.NORTH,3200,16,0);next();}
            case 3->{survey.tick(actor());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.BLOCKED&&survey.status.equals("foundation_too_deep"),"Deep gap refusal "+survey.status);need(c.inventory.count(RoadInventory.SURFACE)==576,"Survey consumed materials");report.addProperty("unsupported_gap_no_road_no_charge",true);
                for(int x=BASE_X+30;x<=BASE_X+34;x++)for(int z=-12;z>=-16;z--){level.setBlock(new BlockPos(x,190,z),Blocks.DIRT.defaultBlockState(),3);for(int y=191;y<=198;y++)level.setBlock(new BlockPos(x,y,z),Blocks.WATER.defaultBlockState(),3);}
                survey=new RoadJob(c,new BlockPos(BASE_X+32,199,0),Direction.NORTH,3200,16,0);next();}
            case 4->{survey.tick(actor());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.READY&&survey.bridge&&survey.estimatedBridge>0,"Supported water survey "+survey.status);report.addProperty("supported_water_estimated_bridge",survey.estimatedBridge);report.addProperty("survey_inventory_preserved",c.inventory.count(RoadInventory.SURFACE)==576);
                c.engine=true;c.automatic=true;c.job=RoadJob.begin(c,16,0);next();}
            case 5->{if(c.job.phase==RoadJob.Phase.SURVEY||ticks<120)return;need(c.job.phase==RoadJob.Phase.READY,"Flat survey "+c.status);c.action(actor(),6,0);next();}
            case 6->{if(ticks%20==0){report.addProperty("work_status",c.status);report.addProperty("prepared",c.prepared);report.addProperty("finished",c.finished);report.addProperty("position",c.world(0,0,0).toString());write();}need(c.job.phase!=RoadJob.Phase.BLOCKED,"Flat build blocked "+c.status);if(c.job.phase!=RoadJob.Phase.DONE)return;need(c.job.finished==16&&c.inventory.count(RoadInventory.SURFACE)==496,"Flat road conservation");report.addProperty("real_autopilot_80_asphalt",true);
                // Remove an actually prepared row within the stopping corridor.
                var previous=c.job;int row=Math.min(previous.totalRows()-1,(int)Math.ceil(previous.distance())+5);var at=previous.start.relative(previous.direction,row);var old=level.getBlockState(at);need(old.getBlock() instanceof RoadSurfaceBlock,"Prepared runway fixture");String inventory=c.inventory.serializeNBT(level.registryAccess()).toString();level.setBlock(at,Blocks.AIR.defaultBlockState(),3);
                var broken=new RoadJob(c,previous.start,previous.direction,previous.top16,previous.length,previous.grade);broken.prepared=previous.prepared;broken.phase=RoadJob.Phase.WORK;broken.tick(actor());need(broken.phase==RoadJob.Phase.BLOCKED&&broken.status.equals("foundation_changed"),"Destroyed runway ignored "+broken.status);need(level.getBlockState(at).isAir()&&inventory.equals(c.inventory.serializeNBT(level.registryAccess()).toString()),"Runway refusal changed world or inventory");level.setBlock(at,old,3);report.addProperty("destroyed_prepared_runway_stops_without_charge",true);
                // An existing Sable body is an obstacle even though it is not a LivingEntity.
                var obstacle=new BlockPos(BASE_X+32,200,-8);level.setBlock(obstacle,Blocks.IRON_BLOCK.defaultBlockState(),3);var body=dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level,obstacle,List.of(obstacle),new dev.ryanhcode.sable.companion.math.BoundingBox3i(obstacle.getX(),obstacle.getY(),obstacle.getZ(),obstacle.getX(),obstacle.getY(),obstacle.getZ()));need(body!=null,"Obstacle sublevel");
                var guarded=new RoadJob(c,new BlockPos(BASE_X+32,199,0),Direction.NORTH,3200,16,0);for(int i=0;i<20&&guarded.phase==RoadJob.Phase.SURVEY;i++)guarded.tick(actor());
                // Budget may require the following ticks to finish this survey.
                survey=guarded;next();}
            case 7->{survey.tick(actor());if(survey.phase==RoadJob.Phase.SURVEY)return;need(survey.phase==RoadJob.Phase.BLOCKED&&survey.status.equals("vehicle_obstacle"),"Existing sublevel ignored "+survey.status);report.addProperty("existing_sable_body_blocks_survey",true);
                c.job=null;c.pause("operator_paused");c.job=RoadJob.begin(c,16,0);
                for(int a=-2;a<=2;a++)for(int y=200;y<=201;y++)level.setBlock(c.job.start.offset(a,y-c.job.start.getY(),-14),Blocks.DIRT.defaultBlockState(),3);
                next();}
            case 8->{if(c.job.phase==RoadJob.Phase.SURVEY)return;need(c.job.phase==RoadJob.Phase.READY,"Second survey "+c.status);c.action(actor(),6,0);next();}
            case 9->{need(c.job.phase!=RoadJob.Phase.BLOCKED,"Cold preparation blocked "+c.status);if(!c.job.hasPending())return;c.pause("operator_paused");c.engine=false;var saved=new JsonObject();saved.addProperty("body",c.body().getUniqueId().toString());saved.addProperty("inventory",c.inventory.serializeNBT(level.registryAccess()).toString());saved.addProperty("fuel",c.fuelTicks);saved.addProperty("prepared",c.job.prepared);Files.writeString(COLD,saved.toString());server.saveEverything(false,true,true);report.addProperty("clean_pending_reservation_saved",true);report.addProperty("passed",true);metric();write();done=true;server.halt(false);}
        }
    }catch(Throwable error){error.printStackTrace();report.addProperty("passed",false);report.addProperty("error",error.toString());metric();write();done=true;server.halt(false);}}
}
