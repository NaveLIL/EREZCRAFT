package pro.erez.launcher.ocean;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.vehicle.*;

/** Three real Sable chassis on untouched NORMAL terrain. Drivers have packet sinks.
 * No vehicle teleports, road prebuilding, automatic terrain flattening or infinite stock. */
@Mod("erez_rd01_dedicated_check")
@EventBusSubscriber(modid="erez_rd01_dedicated_check")
public final class Rd01FleetCheck {
    static final Path ROOT=Path.of("").toAbsolutePath(),REPORT=ROOT.resolve("rd01-server-validation.json"),COLD=ROOT.resolve(".rd01-fleet-cold.json");
    public static final JsonObject report=new JsonObject();
    public static volatile boolean done,cold;static boolean chainRun;static int targetLength=100;static final BlockPos[] starts=new BlockPos[3];static final int[] tops=new int[3],trials=new int[3],probeSegments=new int[3],grades=new int[3];static final RoadJob[] probes=new RoadJob[3];static final boolean[] planned=new boolean[3];static final int[] TRIAL_GRADES={0,1,2,-1,-2};public static volatile int phase;public static ServerLevel level;
    public static final Rd01Controller[] cars=new Rd01Controller[3];
    static final ServerPlayer[] drivers=new ServerPlayer[3];
    static final UUID[] owners={UUID.fromString("a23d0101-1234-4567-9012-340000001101"),UUID.fromString("a23d0101-1234-4567-9012-340000001102"),UUID.fromString("a23d0101-1234-4567-9012-340000001103")};
    static final int[][] supplied=new int[3][4],placed=new int[3][4],warehouse=new int[3][4];
    static final int[] drained=new int[3];static final double[] maxSpeed=new double[3];
    static final Map<BlockPos,String> sentinels=new LinkedHashMap<>();
    static final Map<net.minecraft.world.entity.Mob,Boolean> movedFauna=new IdentityHashMap<>();
    static final List<Double> baseline=new ArrayList<>(),workTimes=new ArrayList<>(),allTimes=new ArrayList<>();
    static int ticks,total,attempt,loadIndex,choiceIndex,baseX,baseZ,spawnIndex,threeWorking,threeMoving,maxWritersThisTick,placementsThisTick,starvedAt=-1;
    static int[][] sites;static boolean initialized,starvationVerified,stagedRetry;static long frame;static CompletableFuture<?> task;static net.minecraft.world.level.ChunkPos loading;
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static void write(){try{Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;report.addProperty("phase",phase);write();}
    static Rd01Controller find(String id){for(var body:SubLevelContainer.getContainer(level).getAllSubLevels()){
        if(!body.getUniqueId().toString().equals(id))continue;var b=body.getPlot().getBoundingBox();
        for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller c)return c;
    }return null;}
    static ServerPlayer actor(int i){if(drivers[i]==null){var profile=new GameProfile(owners[i],"RD01Fleet"+i);var p=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),connection,p,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet){}
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener listener){}
        };p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);p.setPos(baseX+35,100,baseZ+10);level.addNewPlayer(p);drivers[i]=p;
    }return drivers[i];}
    static void heartbeat(int i){var c=cars[i];if(c==null)return;var p=actor(i);if(!c.pilot(p)){p.setPos(c.world(-.46,1.845,-1.92));need(Rd01SeatEntity.mount(c,0,p),"Driver mount "+i);}c.input(p,0,0,false,false);}
    static ItemStack material(int row,int n){return new ItemStack(switch(row){case 0->Items.COBBLESTONE;case 1->Items.GRAVEL;case 2->Rd01Vehicles.MIX.get();default->Rd01Vehicles.BRIDGE_MODULE.get();},n);}
    static int load(int i,int row,int wanted){int count=0;for(int slot=row*9;slot<(row+1)*9&&wanted>0;slot++){
        int n=Math.min(Math.min(64,wanted),warehouse[i][row]);if(n==0)break;var left=cars[i].inventory.insertItem(slot,material(row,n),false);int accepted=n-left.getCount();warehouse[i][row]-=accepted;wanted-=accepted;count+=accepted;
    }supplied[i][row]+=count;return count;}
    static int ground(int x,int z){int y=level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;for(int n=0;n<48;n++,y--){var p=new BlockPos(x,y,z);var s=level.getBlockState(p);if(!s.getFluidState().isEmpty())return Integer.MIN_VALUE;if(s.isAir()||s.canBeReplaced()||RoadTrees.vegetation(s)||s.is(Blocks.BEE_NEST))continue;
        if(s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.DIRT)||s.is(Blocks.COARSE_DIRT)||s.is(Blocks.SAND)||s.is(Blocks.RED_SAND)||s.is(Blocks.STONE)||s.is(Blocks.GRAVEL))return y+1;return Integer.MIN_VALUE;
    }return Integer.MIN_VALUE;}
    static String lastSiteFailure="";static int[] reject(String reason){lastSiteFailure=reason;return null;}
    static int[] site(int x,int z){int hi=Integer.MIN_VALUE,lo=Integer.MAX_VALUE;
        for(int a=-2;a<=2;a++)for(int k=-4;k<=5;k++){int h=ground(x+a,z+k);if(h==Integer.MIN_VALUE)return reject("initial ground "+x+","+z);hi=Math.max(hi,h);lo=Math.min(lo,h);}if(hi-lo>1)return reject("initial slope "+lo+".."+hi);for(var cell:Rd01Data.CELLS)if(cell.pos().getY()==0){int h=ground(x+cell.pos().getX(),z+cell.pos().getZ());if(h==Integer.MIN_VALUE||h>hi+1)return reject("cell ground "+cell.pos()+" height "+h+" origin "+hi);hi=Math.max(hi,h);}
        int min=hi,max=hi;for(int row=-5;row<140;row++)for(int a=-2;a<=2;a++){int h=ground(x+a,z+5-row);if(h==Integer.MIN_VALUE||h>hi+RoadMath.MAX_CUT-1||h<hi-8)return reject("route row "+row+" across "+a+" height "+h+" origin "+hi);min=Math.min(min,h);max=Math.max(max,h);
            for(int y=h;y<=hi+6;y++){var at=new BlockPos(x+a,y,z+5-row);var state=level.getBlockState(at);if(!state.isAir()&&!state.canBeReplaced()&&!RoadTrees.vegetation(state))return reject("route block "+at+" "+state);}
        }
        for(var cell:Rd01Data.CELLS){if(cell.pos().getY()<0)continue;var at=new BlockPos(x,hi,z).offset(cell.pos());var s=level.getBlockState(at);if(!s.isAir()&&(!s.canBeReplaced()&&!RoadTrees.vegetation(s)||!s.getFluidState().isEmpty()))return reject("assembly cell "+at+" "+s);}
        return new int[]{x,hi,z,min,max};
    }
    static void perimeter(){sentinels.clear();for(int i=0;i<3;i++)for(int a:new int[]{-4,4})for(int r=20;r<100;r++)for(int y=sites[i][1]-4;y<=sites[i][1]+5;y++){var at=new BlockPos(sites[i][0]+a,y,sites[i][2]+5-r);var s=level.getBlockState(at);if(s.is(net.minecraft.tags.BlockTags.DIRT)||s.is(net.minecraft.tags.BlockTags.SAND)||s.is(Blocks.STONE)||s.is(Blocks.GRAVEL)||s.is(Blocks.CLAY))sentinels.put(at,s.toString());}}
    static boolean clearTestFauna(RoadJob job){
        boolean duringWork=job.surveyed>=job.totalRows();var at=job.start.relative(job.direction,duringWork?(int)Math.floor(job.distance())+5:job.surveyed);boolean moved=false;
        for(var mob:level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,new net.minecraft.world.phys.AABB(at).inflate(duringWork?12:6,12,duringWork?18:6))){
            movedFauna.putIfAbsent(mob,mob.isNoAi());mob.getNavigation().stop();mob.setNoAi(true);
            int x=baseX+32,z=baseZ+8;mob.teleportTo(x+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)+1,z+.5);moved=true;
        }
        if(moved){report.addProperty("fauna_safety_stop_observed",true);report.addProperty("test_operator_relocated_living_fauna",movedFauna.size());write();}return moved;
    }
    static boolean relocateTestNest(RoadJob job){
        var at=job.blockedAt;if(at==null||!level.getBlockState(at).is(Blocks.BEE_NEST))return false;
        var original=level.getBlockEntity(at);need(original!=null,"Protected natural nest data");var state=level.getBlockState(at);var tag=original.saveWithFullMetadata(level.registryAccess());
        int index=report.has("test_operator_relocated_protected_nests")?report.get("test_operator_relocated_protected_nests").getAsInt():0;
        int x=baseX+25,z=baseZ+4+index;var target=new BlockPos(x,level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z),z);need(level.hasChunkAt(target)&&level.getBlockState(target).isAir(),"Empty nest relocation site "+target+" loaded="+level.hasChunkAt(target)+" "+level.getBlockState(target));
        need(level.setBlock(target,state,3),"Nest relocation placement");var moved=net.minecraft.world.level.block.entity.BlockEntity.loadStatic(target,state,tag,level.registryAccess());need(moved!=null,"Nest contents transfer");level.setBlockEntity(moved);need(level.setBlock(at,Blocks.AIR.defaultBlockState(),3),"Nest relocation removal");
        report.addProperty("protected_nest_safety_stop_observed",true);report.addProperty("test_operator_relocated_protected_nests",index+1);write();return true;
    }
    static void contacts(int lane){
        var c=cars[lane];var out=new JsonArray();var origin=c.origin();int tested=0;var unique=new HashSet<String>();var poses=c.collisionStates().clone();
        if(Files.exists(ROOT.resolve(".rd01-inspect-only"))){float tool=Rd01ToolClearance.head(c);poses[1]=Rd01Dynamics.pose(tool,tool,Rd01Data.STEPS);poses[4]=c.routeGrade==0?0:Rd01Data.STEPS;report.addProperty("reconstructed_working_head_target_"+lane,tool);}
        for(var cell:Rd01Data.CELLS)for(var local:Rd01Data.shape(cell,poses).toAabbs()){
            var box=local.move(origin.offset(cell.pos()));net.minecraft.world.phys.AABB bounds=null;
            for(double x:new double[]{box.minX,box.maxX})for(double y:new double[]{box.minY,box.maxY})for(double z:new double[]{box.minZ,box.maxZ}){var p=c.body().logicalPose().transformPosition(new org.joml.Vector3d(x,y,z));var point=new net.minecraft.world.phys.AABB(p.x,p.y,p.z,p.x,p.y,p.z);bounds=bounds==null?point:bounds.minmax(point);}
            for(int x=(int)Math.floor(bounds.minX);x<=Math.floor(bounds.maxX);x++)for(int y=(int)Math.floor(bounds.minY);y<=Math.floor(bounds.maxY);y++)for(int z=(int)Math.floor(bounds.minZ);z<=Math.floor(bounds.maxZ);z++){
                var at=new BlockPos(x,y,z);if(!level.hasChunkAt(at))continue;var state=level.getBlockState(at);for(var terrain:state.getCollisionShape(level,at).toAabbs()){
                    var terrainWorld=terrain.move(at);double ox=Math.min(bounds.maxX,terrainWorld.maxX)-Math.max(bounds.minX,terrainWorld.minX),oy=Math.min(bounds.maxY,terrainWorld.maxY)-Math.max(bounds.minY,terrainWorld.minY),oz=Math.min(bounds.maxZ,terrainWorld.maxZ)-Math.max(bounds.minZ,terrainWorld.minZ);if(Math.min(ox,Math.min(oy,oz))<-.04||out.size()>=40||!unique.add(cell.pos()+" "+at))continue;
                    var v=new JsonObject();v.addProperty("cell",cell.pos().toString());v.addProperty("world_block",at.toString());v.addProperty("state",state.toString());v.addProperty("overlap_xyz",ox+","+oy+","+oz);out.add(v);
                }
            }tested++;
        }
        report.add("stalled_contacts_lane_"+lane,out);report.addProperty("stalled_contact_boxes_checked_"+lane,tested);report.addProperty("stalled_origin_"+lane,c.world(0,0,0).toString());write();
    }
    static void distribution(String name,List<Double> values){if(values.isEmpty())return;var v=values.stream().mapToDouble(Double::doubleValue).sorted().toArray();var d=new JsonObject();d.addProperty("samples",v.length);d.addProperty("p50_ms",v[v.length/2]);d.addProperty("p95_ms",v[(int)((v.length-1)*.95)]);d.addProperty("p99_ms",v[(int)((v.length-1)*.99)]);d.addProperty("max_ms",v[v.length-1]);report.add(name,d);}
    static void metrics(){distribution("all_ticks",allTimes);distribution("three_parked",baseline);distribution("three_building",workTimes);report.addProperty("three_working_ticks",threeWorking);report.addProperty("three_moving_ticks",threeMoving);report.addProperty("max_road_placements_per_tick",maxWritersThisTick);report.addProperty("heap_used_bytes",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());report.addProperty("capacity_10_players_measured",false);}
    static void stop(boolean passed,String why){for(var entry:movedFauna.entrySet())entry.getKey().setNoAi(entry.getValue());report.addProperty("passed",passed);report.addProperty("error",why);metrics();write();done=true;if(level.getServer().isDedicatedServer())level.getServer().halt(false);}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void placed(BlockEvent.EntityPlaceEvent event){if(done||event.isCanceled()||!(event.getEntity() instanceof Player p))return;for(int i=0;i<3;i++)if(p.getUUID().equals(owners[i])){
        var s=event.getPlacedBlock();int row=s.is(Rd01Vehicles.FILL_BLOCK.get())?0:s.is(Rd01Vehicles.FOUNDATION.get())?1:s.is(Rd01Vehicles.ASPHALT.get())?2:s.is(Rd01Vehicles.PIER.get())||s.is(Rd01Vehicles.DECK.get())?3:-1;if(row>=0){placed[i][row]++;placementsThisTick++;}return;
    }}
    @SubscribeEvent public static void pre(ServerTickEvent.Pre e){frame=System.nanoTime();placementsThisTick=0;}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(!initialized){need(Files.isRegularFile(ROOT.resolve(".owned-rd01-fleet")),"Owned fleet marker required");level=server.overworld();cold=Files.exists(COLD);chainRun=Files.exists(ROOT.resolve(".rd01-chain-mode"));targetLength=chainRun?128:100;initialized=true;report.addProperty("target_road_metres_per_lane",targetLength);report.addProperty("continuous_segment_metres",chainRun?32:100);report.addProperty("cold",cold);report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("owner_world_used",false);report.addProperty("dimension",level.dimension().location().toString());report.addProperty("world_kind","NORMAL seed 20261101; natural terrain, no synthetic platform");report.addProperty("driver_kind","three ServerPlayer entities with packet sinks, not three network clients");
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0,server);level.setDayTime(6000);if(!cold&&Files.exists(ROOT.resolve(".rd01-staged-retry"))){var old=JsonParser.parseString(Files.readString(ROOT.resolve("rd01-staging-before-retry.json"))).getAsJsonObject();sites=new int[3][5];for(int i=0;i<3;i++)for(int j=0;j<5;j++)sites[i][j]=old.getAsJsonArray("natural_sites_xyz_min_max").get(i).getAsJsonArray().get(j).getAsInt();report.add("natural_sites_xyz_min_max",old.get("natural_sites_xyz_min_max"));report.addProperty("terrain_flattening_writes",0);stagedRetry=true;phase=7;baseX=464;baseZ=24;}}
        if(frame!=0&&total>120){double ms=(System.nanoTime()-frame)/1e6;allTimes.add(ms);if(phase==3&&ticks>60)baseline.add(ms);if(phase==5)workTimes.add(ms);}need(++total<24000,"Fleet deadline phase "+phase);maxWritersThisTick=Math.max(maxWritersThisTick,placementsThisTick);need(placementsThisTick<=48,"Global write budget exceeded");
        if(task!=null){if(!task.isDone())return;task.join();task=null;}ticks++;
        if(cold){if(ticks==1){var locations=JsonParser.parseString(Files.readString(COLD)).getAsJsonArray();for(var value:locations){var v=value.getAsJsonObject();if(v.has("world_x"))for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)SubLevelContainer.getContainer(level).getHoldingChunkMap().updateChunkStatus(new net.minecraft.world.level.ChunkPos(Math.floorDiv(v.get("world_x").getAsInt(),16)+dx,Math.floorDiv(v.get("world_z").getAsInt(),16)+dz),true);}}if(ticks<140)return;var saved=JsonParser.parseString(Files.readString(COLD)).getAsJsonArray();for(int i=0;i<3;i++){var v=saved.get(i).getAsJsonObject();cars[i]=find(v.get("body").getAsString());var c=cars[i];need(c!=null,"Cold fleet controller "+i);need(!c.powered()&&c.parking()&&!c.working&&c.job.phase==RoadJob.Phase.PAUSED,"Cold fleet safe state "+i);need(c.completedMetres+c.job.finished==targetLength,"Cold total progress "+i);need(c.security.owner().equals(owners[i]),"Cold owner "+i);need(c.inventory.serializeNBT(level.registryAccess()).toString().equals(v.get("inventory").getAsString()),"Cold stock "+i);}report.addProperty("cold_all_three_100m_stock_owner_safe",true);stop(true,"");return;}
        if(phase>=3)for(int i=0;i<3;i++)heartbeat(i);
        switch(phase){
            case 7->{if(ticks==1){for(var site:sites)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)SubLevelContainer.getContainer(level).getHoldingChunkMap().updateChunkStatus(new net.minecraft.world.level.ChunkPos(Math.floorDiv(site[0],16)+dx,Math.floorDiv(site[2],16)+dz),true);}if(ticks<140)return;for(var body:SubLevelContainer.getContainer(level).getAllSubLevels()){var c=find(body.getUniqueId().toString());if(c!=null)for(int i=0;i<3;i++)if(owners[i].equals(c.security.owner()))cars[i]=c;}if(Arrays.stream(cars).anyMatch(Objects::isNull)&&ticks<400)return;report.addProperty("restored_sublevel_count",SubLevelContainer.getContainer(level).getAllSubLevels().size());need(Arrays.stream(cars).allMatch(Objects::nonNull),"Staged controllers restored");if(Files.exists(ROOT.resolve(".rd01-inspect-only"))){report.addProperty("diagnostic_only_no_construction",true);for(int i=0;i<3;i++)contacts(i);stop(false,"Diagnostic inspection only; not a construction acceptance");return;}for(int i=0;i<3;i++)for(int row=0;row<4;row++)supplied[i][row]=cars[i].inventory.count(row);for(long packed:level.getForcedChunks().toLongArray()){var at=new net.minecraft.world.level.ChunkPos(packed);if(at.x<27||at.x>31||at.z< -8||at.z>2)level.setChunkForced(at.x,at.z,false);}perimeter();report.addProperty("reused_unworked_staging",true);phase=3;ticks=0;write();}
            case 0->{// Generate at most one fresh chunk each server tick, before measuring work.
                baseX=464+(attempt%4)*160;baseZ=24+(attempt/4)*160;
                if(loading!=null){if(level.getChunkSource().getChunkNow(loading.x,loading.z)==null)return;level.setChunkForced(loading.x,loading.z,true);loading=null;loadIndex++;}
                if(loadIndex<55){int cx=Math.floorDiv(baseX,16)-2+loadIndex%5,cz=Math.floorDiv(baseZ,16)-9+loadIndex/5;loading=new net.minecraft.world.level.ChunkPos(cx,cz);level.getChunkSource().updateChunkForced(loading,true);if(loadIndex%8==0){report.addProperty("search_regions",attempt+1);report.addProperty("loaded_region_chunks",loadIndex);write();}return;}next();}
            case 1->{
                if(attempt==0&&choiceIndex==0){for(int x:new int[]{458,468,478}){var test=site(x,16);report.addProperty("site_probe_"+x,test==null?lastSiteFailure:Arrays.toString(test));}write();}
                boolean found=false;for(int n=0;n<2&&choiceIndex<81;n++,choiceIndex++){int x=baseX-8+choiceIndex%9*2,z=baseZ-8+choiceIndex/9*2;int[][] choices=new int[3][];for(int lane=0;lane<3;lane++)for(int dz=-8;dz<=8;dz+=2){choices[lane]=site(x+(lane-1)*10,baseZ+dz);if(choices[lane]!=null)break;}if(Arrays.stream(choices).allMatch(Objects::nonNull)){sites=choices;found=true;break;}}
                if(!found){if(choiceIndex<81)return;need(++attempt<16,"No three natural corridors found; terrain unchanged");loadIndex=choiceIndex=0;phase=0;ticks=0;write();return;}
                var locations=new JsonArray();for(var at:sites){var a=new JsonArray();for(int v:at)a.add(v);locations.add(a);}report.add("natural_sites_xyz_min_max",locations);report.addProperty("search_regions",attempt+1);report.addProperty("terrain_flattening_writes",0);
                for(int i=0;i<3;i++)for(int a:new int[]{-4,4})for(int r=20;r<100;r++)for(int y=sites[i][1]-4;y<=sites[i][1]+5;y++){var at=new BlockPos(sites[i][0]+a,y,sites[i][2]+5-r);if(!RoadTrees.vegetation(level.getBlockState(at)))sentinels.put(at,level.getBlockState(at).toString());}
                for(long chunk:level.getForcedChunks().toLongArray()){var at=new net.minecraft.world.level.ChunkPos(chunk);if(at.x<Math.floorDiv(baseX,16)-2||at.x>Math.floorDiv(baseX,16)+2||at.z<Math.floorDiv(baseZ,16)-9||at.z>Math.floorDiv(baseZ,16)+1)level.setChunkForced(at.x,at.z,false);}report.addProperty("retained_test_forced_chunks",level.getForcedChunks().size());next();}
            case 2->{if(spawnIndex>=3){next();return;}int i=spawnIndex++;var at=sites[i];var origin=new BlockPos(at[0],at[1],at[2]);int plants=0;var stagingLogs=new HashSet<BlockPos>();for(var cell:Rd01Data.CELLS){if(cell.pos().getY()<0)continue;var p=origin.offset(cell.pos());if(RoadTrees.log(level.getBlockState(p)))stagingLogs.addAll(RoadTrees.plan(level,p,q->need(level.hasChunkAt(q),"Loaded tree at staging site")));}for(var wood:stagingLogs)level.setBlock(wood,Blocks.AIR.defaultBlockState(),3);report.addProperty("staging_site_logs_cleared_"+i,stagingLogs.size());for(var cell:Rd01Data.CELLS){if(cell.pos().getY()<0)continue;var p=origin.offset(cell.pos());var s=level.getBlockState(p);if(!s.isAir()){need((s.canBeReplaced()||RoadTrees.leaves(s))&&s.getFluidState().isEmpty(),"Only site vegetation may be cleared");level.setBlock(p,Blocks.AIR.defaultBlockState(),3);plants++;}}report.addProperty("site_plants_cleared_"+i,plants);task=Rd01Assembly.create(level,origin,owners[i]).thenAccept(body->{cars[i]=find(body.getUniqueId().toString());need(cars[i]!=null,"Fleet assembly "+i);});}
            case 3->{if(ticks<300)return;for(int i=0;i<3;i++){var c=cars[i];need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.95,"Natural starting stability "+i);for(int row=0;row<4;row++){warehouse[i][row]=2304;load(i,row,Math.max(0,(row==2&&i==0?128:576)-c.inventory.count(row)));}need(c.inventory.insertItem(18,new ItemStack(Items.DIAMOND),false).is(Items.DIAMOND),"Wrong mix accepted");c.action(actor(i),8,100);need(c.routeLength==100,"100 m control selection");if(chainRun)c.action(actor(i),8,32);c.action(actor(i),9,2);if(!c.automatic)c.action(actor(i),10,0);need(c.automatic,"Automatic selection");if(chainRun){if(!c.continuous)c.action(actor(i),13,0);need(c.continuous,"Continuous control selection");}c.action(actor(i),5,0);need(c.job!=null&&c.job.length==(chainRun?32:100),"Project length selection");starts[i]=c.job.start;tops[i]=c.job.top16;}next();}
            case 4->{
                boolean all=true;
                for(int i=0;i<3;i++){
                    if(planned[i])continue;all=false;var c=cars[i];RoadJob survey=probes[i]==null?c.job:probes[i];if(probes[i]!=null)survey.tick(actor(i));
                    if(survey.phase==RoadJob.Phase.SURVEY)continue;
                    if(survey.phase==RoadJob.Phase.BLOCKED){
                        if(survey.status.equals("occupied")&&clearTestFauna(survey)){survey.resume();continue;}
                        if(survey.status.equals("protected_block")&&relocateTestNest(survey)){survey.resume();continue;}
                        var attempts=report.has("profile_attempts")?report.getAsJsonArray("profile_attempts"):new JsonArray();var attempt=new JsonObject();attempt.addProperty("lane",i);attempt.addProperty("grade",TRIAL_GRADES[trials[i]]);attempt.addProperty("segment",probeSegments[i]);attempt.addProperty("reason",survey.status);attempt.addProperty("detail",survey.failureDetail);attempt.addProperty("surveyed",survey.surveyed);var near=survey.start.relative(survey.direction,survey.surveyed);var entities=new JsonArray();for(var entity:level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new net.minecraft.world.phys.AABB(near).inflate(6,12,6))){var data=new JsonObject();data.addProperty("type",net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());data.addProperty("position",entity.position().toString());data.addProperty("passenger",entity.getVehicle()==null?"none":entity.getVehicle().toString());entities.add(data);}attempt.add("nearby_entities",entities);attempts.add(attempt);report.add("profile_attempts",attempts);write();
                        need(++trials[i]<TRIAL_GRADES.length,"Natural profiles all blocked "+i+" "+survey.status);c.action(actor(i),9,TRIAL_GRADES[trials[i]]+2);c.action(actor(i),5,0);probes[i]=null;probeSegments[i]=0;starts[i]=c.job.start;tops[i]=c.job.top16;continue;
                    }
                    need(survey.phase==RoadJob.Phase.READY,"Preflight state "+survey.phase);
                    int segments=chainRun?4:1;
                    if(++probeSegments[i]>=segments){planned[i]=true;grades[i]=c.routeGrade;report.addProperty("chosen_grade_"+i,grades[i]);write();continue;}
                    int length=c.job.length,offset=probeSegments[i]*length;
                    probes[i]=new RoadJob(c,starts[i].relative(c.job.direction,offset),c.job.direction,tops[i]+probeSegments[i]*RoadMath.profile(length,length,c.routeGrade),length,c.routeGrade);
                }
                if(!all)return;
                for(int i=0;i<3;i++){var c=cars[i];if(!c.powered())c.action(actor(i),0,0);c.action(actor(i),6,0);need(c.working,"Fleet did not start "+i+" "+c.status);}report.addProperty("all_three_started",true);next();}
            case 5->{int active=0,moving=0;for(int i=0;i<3;i++){var c=cars[i];maxSpeed[i]=Math.max(maxSpeed[i],c.speed*3.6);if(chainRun&&c.completedMetres+c.job.finished>=targetLength&&c.continuous)c.action(actor(i),13,0);if(c.working)active++;if(c.working&&c.speed>.3)moving++;need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Fleet rollover "+i);if(c.job.phase==RoadJob.Phase.BLOCKED){
                        if(c.status.equals("occupied")&&clearTestFauna(c.job)){c.action(actor(i),6,0);continue;}
                        if(i==0&&c.status.equals("material_2")&&!starvationVerified){if(starvedAt<0){starvedAt=total;report.addProperty("mix_shortage_at_row",c.job.finished);}if(total-starvedAt<60){need(c.brake,"Shortage brake");continue;}starvationVerified=true;report.addProperty("mix_shortage_safe_stop_and_refill",true);need(load(i,2,576)>0,"Finite mix reserve");c.action(actor(i),6,0);continue;}
                        if(c.status.equals("output_full")){for(int s=45;s<54;s++)drained[i]+=c.inventory.automation().extractItem(s,64,false).getCount();c.action(actor(i),6,0);continue;}
                        if(c.status.matches("material_[0-3]")){int row=Integer.parseInt(c.status.substring(9));need(load(i,row,576)>0,"Finite reserve exhausted "+i+" "+row);c.action(actor(i),6,0);continue;}
                        throw new IllegalStateException("Fleet blocked "+i+" "+c.status+" distance "+c.job.distance()+" "+c.job.failureDetail);
                    }if(ticks>900&&c.working&&c.job.canDrive()&&!c.brake&&c.speed<.03&&!report.has("stalled_contacts_lane_"+i))contacts(i);}if(active==3)threeWorking++;if(moving==3)threeMoving++;
                if(ticks%40==0){var progress=new JsonArray();for(int i=0;i<3;i++){var c=cars[i];var v=new JsonObject();v.addProperty("lane",i);v.addProperty("finished",c.completedMetres+c.job.finished);v.addProperty("prepared",c.job.prepared);v.addProperty("status",c.status);v.addProperty("kmh",c.speed*3.6);v.addProperty("distance",c.job.distance());v.addProperty("cross_track",c.job.crossTrack());v.addProperty("can_drive",c.job.canDrive());v.addProperty("brake",c.brake);v.addProperty("powered",c.powered());v.addProperty("drive_effort",c.driveEffort);v.addProperty("bridge_target",c.target[2]);v.addProperty("bridge_progress",c.progress[2]);v.addProperty("phase",c.job.phase.toString());progress.add(v);}report.add("progress",progress);metrics();write();}
                if(Arrays.stream(cars).anyMatch(c->c.job.phase!=RoadJob.Phase.DONE))return;need(starvationVerified&&threeWorking>100&&threeMoving>20,"Three simultaneous builders and shortage scenario");next();}
            case 6->{if(ticks<100)return;var lanes=new JsonArray();var saved=new JsonArray();for(int i=0;i<3;i++){var c=cars[i];need(c.completedMetres+c.job.finished==targetLength&&!c.working&&c.parking()&&c.speed<.1,"Completed fleet stable "+i);int asphalt=0;for(int row=0;row<targetLength;row++)for(int a=-2;a<=2;a++){
                    int segmentLength=chainRun?32:100,n0=tops[i]+(row/segmentLength)*RoadMath.profile(segmentLength,segmentLength,grades[i])+RoadMath.profile(row%segmentLength,segmentLength,grades[i]);
                    int nextRow=row+1,n1=tops[i]+(nextRow/segmentLength)*RoadMath.profile(segmentLength,segmentLength,grades[i])+RoadMath.profile(nextRow%segmentLength,segmentLength,grades[i]);
                    int bottom=Math.floorDiv(Math.min(n0,n1)-1,16),top=Math.floorDiv(Math.max(n0,n1)-1,16);
                    var base=starts[i].relative(c.job.direction,row).relative(c.job.direction.getClockWise(),a);
                    for(int y=bottom;y<=top;y++){var p=new BlockPos(base.getX(),y,base.getZ());var state=level.getBlockState(p);need(state.is(Rd01Vehicles.ASPHALT.get())&&RoadSurfaceBlock.base(state)==n0-y*16&&RoadSurfaceBlock.rise(state)==n1-n0,"Missing/mismatched actual asphalt "+i+" "+p);asphalt++;}
                }
                    var v=new JsonObject();v.addProperty("lane",i);v.addProperty("asphalt_blocks",asphalt);v.addProperty("finished_m",c.completedMetres+c.job.finished);v.addProperty("completed_segments",c.completedMetres/(chainRun?32:100)+(c.job.phase==RoadJob.Phase.DONE?1:0));v.addProperty("max_kmh",maxSpeed[i]);v.addProperty("grade",grades[i]);var costs=new JsonArray();for(int r=0;r<4;r++){int spent=supplied[i][r]-c.inventory.count(r);need(spent==placed[i][r],"Material accounting "+i+" "+r+" spent "+spent+" placed "+placed[i][r]);costs.add(spent);}need(placed[i][2]==asphalt,"Exact mixture per profile cell "+i);v.add("spent_fill_base_mix_bridge",costs);v.addProperty("collected_soil_removed",drained[i]);lanes.add(v);var persist=new JsonObject();persist.addProperty("body",c.body().getUniqueId().toString());persist.addProperty("world_x",(int)Math.floor(c.world(0,0,0).x));persist.addProperty("world_z",(int)Math.floor(c.world(0,0,0).z));persist.addProperty("inventory",c.inventory.serializeNBT(level.registryAccess()).toString());saved.add(persist);}
                for(var s:sentinels.entrySet())need(level.getBlockState(s.getKey()).toString().equals(s.getValue()),"Off-corridor terrain modified "+s.getKey());report.add("lanes",lanes);report.addProperty("off_corridor_sentinel_cells_unchanged",sentinels.size());report.addProperty("all_three_actual_100m_completed",true);report.addProperty("all_three_actual_metres_completed",targetLength);Files.writeString(COLD,saved.toString());server.saveEverything(false,true,true);stop(true,"");}
        }
    }catch(Throwable error){error.printStackTrace();stop(false,error.toString());}}
}
