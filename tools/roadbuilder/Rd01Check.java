package pro.erez.launcher.ocean;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.interstice.client.*;
import pro.erez.interstice.vehicle.*;

/** Fresh isolated full-pack client: real UI packets, real wheels, real road edits. */
@Mod("erez_rd01_check")
@EventBusSubscriber(modid="erez_rd01_check",value=Dist.CLIENT)
public final class Rd01Check {
    static final JsonObject report=new JsonObject();static boolean started,closing,done;
    static int phase,ticks,delay;static long deadline,phaseServerTime;static CompletableFuture<?> work;
    static Rd01Controller server;static ServerLevel level;static NativeChunkSettler.Session settling;
    static String pending;static net.minecraft.world.phys.Vec3 before;
    static HummerController hummer;static EitanController eitan;static double laneStartZ,carStartY,carMaxSpeed,descentStartY;static int bridgeTop;static boolean restoreCamera,stallShot;
    static boolean diagnostic,diagnosticHead,diagnosticForce;static int diagnosticTicks;static net.minecraft.world.phys.Vec3 diagnosticAt;
    static Minecraft mc(){return Minecraft.getInstance();}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
    static void next(){phase++;ticks=0;phaseServerTime=level==null?0:level.getGameTime();write();System.out.println("RD01_PHASE "+phase);}
    static void write(){try{report.addProperty("phase",phase);Files.writeString(mc().gameDirectory.toPath().resolve("rd01-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void shot(String name){pending=name;delay=6;}
    static void camera(double x,double y,double z,double tx,double ty,double tz){var p=player();double dx=tx-x,dy=ty-y-p.getEyeHeight(),dz=tz-z;p.stopRiding();p.teleportTo(level,x,y,z,Set.of(),(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));p.getAbilities().flying=true;p.onUpdateAbilities();}
    static void finish(boolean ok,String error){if(closing)return;KeyMapping.releaseAll();work=null;report.addProperty("passed",ok);report.addProperty("error",error);write();settling=new NativeChunkSettler.Session("rd01-shutdown",300);closing=true;}
    static void press(String key){String text=net.minecraft.network.chat.Component.translatable("interstice.rd01."+key).getString();mc().screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals(text)).map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow(()->new IllegalStateException("Missing button "+key)).onPress();}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pending!=null&&--delay<=0){Screenshot.grab(mc().gameDirectory,"rd01-"+pending+".png",mc().getMainRenderTarget(),m->{});pending=null;if(restoreCamera){mc().setCameraEntity(mc().player);restoreCamera=false;}}}
    static void observeChassis(){mc().setScreen(null);var at=server.world(9,4,-5);var aim=server.world(0,1,-2);var camera=new net.minecraft.world.entity.decoration.ArmorStand(mc().level,at.x,at.y,at.z);double dx=aim.x-at.x,dy=aim.y-at.y,dz=aim.z-at.z;camera.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));camera.setXRot((float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));camera.yRotO=camera.getYRot();camera.xRotO=camera.getXRot();mc().setCameraEntity(camera);restoreCamera=true;shot("slope-stall");}
    static void contactSnapshot(){
        var examples=new JsonArray();int contacts=0;var states=server.collisionStates();
        for(var cell:Rd01Data.CELLS){var boxes=new ArrayList<double[]>(cell.boxes());for(var group:cell.groups())boxes.addAll(group.states().get(states[group.index()]));
            for(var b:boxes){boolean found=false;for(int i=0;i<9&&!found;i++){
                double x=i==8?(b[0]+b[3])/2:(i%2==0?b[0]+.002:b[3]-.002),y=i==8?(b[1]+b[4])/2:(i/2%2==0?b[1]+.002:b[4]-.002),z=i==8?(b[2]+b[5])/2:(i/4%2==0?b[2]+.002:b[5]-.002);
                var p=server.world(cell.pos().getX()+x,cell.pos().getY()+y,cell.pos().getZ()+z);var at=BlockPos.containing(p);if(!level.hasChunkAt(at))continue;var state=level.getBlockState(at);if(state.isAir())continue;
                var relative=p.subtract(at.getX(),at.getY(),at.getZ());if(state.getCollisionShape(level,at).toAabbs().stream().noneMatch(box->box.contains(relative)))continue;
                contacts++;found=true;if(examples.size()<24){var hit=new JsonObject();hit.addProperty("cell",cell.pos().toShortString());hit.addProperty("box",Arrays.toString(b));hit.addProperty("world_point",p.toString());hit.addProperty("terrain",state.toString());examples.add(hit);}
            }}
        }
        report.addProperty("rigid_penetrating_boxes",contacts);report.add("rigid_contact_examples",examples);report.addProperty("body_orientation",server.body().logicalPose().orientation().toString());report.addProperty("spring_anchor",server.suspensionAnchor);
        var near=new JsonArray();
        for(var cell:Rd01Data.CELLS){var boxes=new ArrayList<double[]>(cell.boxes());for(var group:cell.groups())boxes.addAll(group.states().get(states[group.index()]));
            for(var b:boxes)for(double x:new double[]{b[0],b[3]})for(double z:new double[]{b[2],b[5]}){
                var p=server.world(cell.pos().getX()+x,cell.pos().getY()+b[1],cell.pos().getZ()+z);var at=BlockPos.containing(p.add(0,-.05,0));var state=level.getBlockState(at);
                var q=p.subtract(at.getX(),at.getY(),at.getZ());if(state.getCollisionShape(level,at).toAabbs().stream().noneMatch(box->box.inflate(.025).contains(q)))continue;
                if(near.size()<30){var hit=new JsonObject();hit.addProperty("cell",cell.pos().toShortString());hit.addProperty("box",Arrays.toString(b));hit.addProperty("world_point",p.toString());hit.addProperty("terrain",state.toString());near.add(hit);}
            }
        }
        report.add("rigid_near_contacts",near);report.addProperty("job_start",server.job.start.toShortString());report.addProperty("job_distance",server.job.distance());
        try{var cls=dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity.class;var field=cls.getDeclaredField("extension");field.setAccessible(true);var cast=cls.getDeclaredMethod("computeMaxExtensionToTerrain",org.joml.Vector3dc.class,dev.ryanhcode.sable.companion.math.Pose3dc.class);cast.setAccessible(true);var wheels=new JsonArray();for(int i=0;i<6;i++){var wheel=server.wheel(i);var w=new JsonObject();w.addProperty("slot",i);w.addProperty("raw_extension",field.getDouble(wheel));w.addProperty("visible_extension",wheel.getLerpedExtension(1));w.addProperty("brake_signal",wheel.brakeSignal());w.addProperty("motor_speed",wheel.getSpeed());
            double yaw=wheel.yaw(1);var result=cast.invoke(wheel,new org.joml.Vector3d(Math.sin(yaw),0,Math.cos(yaw)),server.body().logicalPose());w.addProperty("cast",result.toString());
            for(String name:new String[]{"touchingFriction","queuedForce","queuedForcePos"}){var f=cls.getDeclaredField(name);f.setAccessible(true);w.addProperty(name,String.valueOf(f.get(wheel)));}wheels.add(w);}report.add("wheel_extensions",wheels);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}write();
    }
    @SubscribeEvent public static void differential(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        if(!diagnostic||phase!=19||server==null||closing)return;diagnosticTicks++;
        if(diagnosticTicks==240){contactSnapshot();diagnosticAt=server.world(0,0,0);diagnosticHead=true;var q=server.body().logicalPose().orientation();report.addProperty("diagnostic_pose",q.toString());report.addProperty("diagnostic_mass",((dev.ryanhcode.sable.sublevel.ServerSubLevel)server.body()).getMassTracker().getMass());}
        if(diagnosticHead)server.target[1]=1;
        if(diagnosticTicks==440){double moved=server.world(0,0,0).distanceTo(diagnosticAt);report.addProperty("head_only_metres",moved);if(moved>2){mc().execute(()->finish(false,"Diagnostic head experiment completed; acceptance remains open"));return;}}
        if(diagnosticTicks==500){diagnosticAt=server.world(0,0,0);diagnosticForce=true;}
        if(diagnosticForce)server.driveEffort=8*server.suspensionStrength;
        if(diagnosticTicks==650){report.addProperty("head_and_force_metres",server.world(0,0,0).distanceTo(diagnosticAt));report.addProperty("diagnostic_status",server.status);diagnosticForce=false;mc().execute(()->finish(false,"Differential diagnostic completed; acceptance remains open"));}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){var mc=mc();try{
        if(done)return;if(closing){if(work!=null&&!work.isDone())return;if(work!=null){work.join();work=null;}if(settling.ready()||settling.failed()){report.add("shutdown",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}else submit(()->settling.tick(mc.getSingleplayerServer()));return;}
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/rd01-native-"),"Isolated root");need(ModList.get().isLoaded("distanthorizons"),"DH required");report.addProperty("dh_loaded",true);report.addProperty("owner_world_used",false);mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(15);
            var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/rd01-owned")),"Fresh owned world");mc.createWorldOpenFlows().createFreshLevel("rd01-owned",new LevelSettings("RD01 owned acceptance",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        need(System.nanoTime()<deadline,"Deadline "+phase);if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null)return;diagnostic=Files.exists(mc.gameDirectory.toPath().resolve("rd01-diagnostic-mode.txt"));mc.mouseHandler.releaseMouse();mc.options.hideGui=true;
        if(work!=null){if(!work.isDone())return;work.join();work=null;}if(pending!=null)return;ticks++;
        switch(phase){
            case 0->{if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);for(int cx=-2;cx<=2;cx++)for(int cz=-11;cz<=2;cz++)level.setChunkForced(cx,cz,true);for(int x=-14;x<=14;x++)for(int z=-155;z<=20;z++){var p=new BlockPos(x,99,z);level.getChunkAt(p);level.setBlock(p,Blocks.DIRT.defaultBlockState(),3);}
                int[] hill={1,2,3,2,1};for(int x=-2;x<=2;x++){for(int i=0;i<hill.length;i++)for(int y=100;y<100+hill[i];y++)level.setBlock(new BlockPos(x,y,-9-i),Blocks.DIRT.defaultBlockState(),3);for(int z=-17;z>=-20;z--){level.setBlock(new BlockPos(x,97,z),Blocks.DIRT.defaultBlockState(),3);level.setBlock(new BlockPos(x,98,z),Blocks.AIR.defaultBlockState(),3);level.setBlock(new BlockPos(x,99,z),Blocks.AIR.defaultBlockState(),3);}}
                report.addProperty("earthwork_fixture","3 m ridge and 2 m trench in the paid corridor; native real terrain");camera(10,104,-10,0,102,0);});next();}
            case 1->{work=mc.getSingleplayerServer().submit(()->Rd01Assembly.create(level,new BlockPos(0,100,0),player().getUUID())).thenCompose(f->f).thenAccept(b->{var box=b.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller c)server=c;need(server!=null,"Controller relocated");report.addProperty("wheels",Rd01Data.MOUNTS.size());report.addProperty("seats",Rd01Data.SEATS.size());report.addProperty("monitors",Rd01Data.metadata("monitors").size());});next();}
            case 2->{if(ticks<100)return;report.addProperty("settled_position",server.world(0,0,0).toString());need(server.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.7,"RD01 overturned on level platform");shot("exterior");next();}
            case 3->{if(ticks==1){submit(()->need(Rd01SeatEntity.mount(server,0,player()),"Driver mount"));return;}if(ticks<40||Rd01Client.vehicle()==null)return;mc.player.setXRot(17);mc.player.xRotO=17;shot("driver");next();}
            case 4->{if(ticks==1){mc.setScreen(new Rd01Screen(Rd01Client.vehicle()));press("tab.machine");press("engine");return;}if(ticks<30)return;need(server.powered()&&Rd01Client.vehicle().powered(),"Engine UI packet");report.addProperty("engine_button",true);shot("machine-panel");next();}
            case 5->{if(ticks==1){press("tab.stock");press("inventory");return;}if(ticks<30)return;need(mc.screen instanceof RoadInventoryScreen,"Real inventory screen");shot("inventory");next();}
            case 6->{mc.setScreen(null);submit(()->{var rejected=server.inventory.insertItem(9,new ItemStack(Items.PINK_WOOL,32),false);need(rejected.getCount()==32&&server.inventory.count(RoadInventory.BASE)==0,"Wrong material accepted");for(int i=0;i<9;i++){server.inventory.insertItem(9+i,new ItemStack(Items.GRAVEL,64),false);server.inventory.insertItem(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64),false);server.inventory.insertItem(i,new ItemStack(Items.COBBLESTONE,64),false);server.inventory.insertItem(27+i,new ItemStack(Rd01Vehicles.BRIDGE_MODULE.get(),64),false);}need(server.inventory.count(RoadInventory.BASE)==576,"Base stock");report.addProperty("wrong_material_rejected",true);});next();}
            case 7->{if(ticks==1){mc.setScreen(new Rd01Screen(Rd01Client.vehicle()));press("tab.route");return;}if(ticks==15){mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals("16 м")).map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow().onPress();return;}if(ticks<30)return;press("tab.work");press("auto_toggle");next();}
            case 8->{if(ticks<25)return;need(server.automatic&&Rd01Client.vehicle().automatic,"Auto toggle packet");press("survey");next();}
            case 9->{if(ticks<30)return;if(server.job==null||server.job.phase!=RoadJob.Phase.READY){if(ticks%30==0){report.addProperty("survey_status",server.status);report.addProperty("surveyed",server.surveyed);write();}need(ticks<400,"Survey failed "+server.status);return;}need(server.routeLength==16&&server.surveyed==28,"Survey/runout");shot("surveyed");before=server.world(0,0,0);report.addProperty("estimate_base",server.estimateBase);report.addProperty("estimate_mix",server.estimateMix);next();}
            case 10->{if(ticks<12)return;press("start");next();}
            case 11->{
                if(ticks%20==0){report.addProperty("job_status",server.status);report.addProperty("job_phase",server.job.phase.name());report.addProperty("prepared",server.prepared);report.addProperty("finished",server.finished);report.addProperty("position",server.world(0,0,0).toString());report.addProperty("speed_kmh",server.speed*3.6);write();}
                need(ticks<1800,"Road work deadline "+server.status+" "+server.prepared+"/"+server.finished+" at "+server.world(0,0,0));
                if(server.job.phase==RoadJob.Phase.BLOCKED)throw new IllegalStateException("Job blocked "+server.status);
                if(server.job.phase!=RoadJob.Phase.DONE)return;
                report.addProperty("autopilot_m",server.world(0,0,0).distanceTo(before));need(server.finished==16&&server.world(0,0,0).distanceTo(before)>10,"Real road movement");shot("completed-panel");next();
            }
            case 12->{mc.setScreen(null);submit(()->{int asphalt=0;var j=server.job;for(int row=0;row<j.length;row++)for(int a=-2;a<=2;a++){var p=j.start.offset(j.direction.getStepX()*row-j.direction.getStepZ()*a,0,j.direction.getStepZ()*row+j.direction.getStepX()*a);if(level.getBlockState(new BlockPos(p.getX(),99,p.getZ())).is(Rd01Vehicles.ASPHALT.get()))asphalt++;}need(asphalt==80,"Actual asphalt blocks "+asphalt);need(server.inventory.count(RoadInventory.SURFACE)==496,"Mixture conservation "+server.inventory.count(RoadInventory.SURFACE));report.addProperty("asphalt_blocks",asphalt);report.addProperty("mixture_spent",80);var eye=server.world(10,6,9);var target=server.world(0,0,0);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);level.getServer().saveEverything(false,true,true);report.addProperty("saved",true);});next();}
            case 13->{if(ticks==1){submit(()->{int soil=0;for(int i=45;i<54;i++)if(server.inventory.getStackInSlot(i).is(Items.DIRT))soil+=server.inventory.getStackInSlot(i).getCount();need(soil==165,"Ridge/trench soil conservation "+soil);need(server.inventory.count(RoadInventory.FILL)==556,"Trench fill conservation");report.addProperty("earthwork_collected_dirt",soil);report.addProperty("earthwork_fill_spent",20);});return;}if(ticks<50)return;shot("road-exterior");next();}
            case 14->{submit(()->{need(Rd01SeatEntity.mount(server,1,player()),"Companion seat");player().stopRiding();need(Rd01SeatEntity.mount(server,0,player()),"Driver remount");});next();}
            case 15->{if(ticks<40)return;mc.player.setXRot(14);mc.player.xRotO=14;shot("driver-finished");next();}
            case 16->{
                // Continue from the finished lane, with the actual machine on its wheels.
                submit(()->{player().stopRiding();need(Rd01SeatEntity.mount(server,0,player()),"Slope driver mount");});next();
            }
            case 17->{if(ticks<40||server.speed>.1)return;mc.setScreen(new Rd01Screen(Rd01Client.vehicle()));press("tab.route");next();}
            case 18->{if(ticks==15){mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals("32 м")).map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow().onPress();return;}if(ticks==30){press("grade.up8");return;}if(ticks==45){press("tab.work");return;}if(ticks==60){press("survey");return;}if(ticks<90)return;need(server.job!=null,"Slope project absent "+server.status);if(server.job.phase==RoadJob.Phase.SURVEY)return;need(server.job.phase==RoadJob.Phase.READY,"Slope survey "+server.status);press("start");next();}
            case 19->{
                if(ticks%20==0){report.addProperty("slope_status",server.status);report.addProperty("slope_prepared",server.prepared);report.addProperty("slope_finished",server.finished);report.addProperty("slope_position",server.world(0,0,0).toString());report.addProperty("slope_brake",server.brake);report.addProperty("slope_effort",server.driveEffort);report.addProperty("slope_motion",Arrays.toString(server.progress));write();}
                if(diagnostic){need(ticks<1500,"Differential diagnostic timeout");return;}
                if(ticks>240&&server.speed<.1&&!stallShot){stallShot=true;submit(Rd01Check::contactSnapshot);return;}
                if(server.status.equals("driver_missing")){
                    var clock=Rd01Controller.class.getDeclaredField("lastInput");clock.setAccessible(true);
                    report.addProperty("input_age",level.getGameTime()-clock.getLong(server));report.addProperty("server_driver_position",player().position().toString());report.addProperty("server_riding",String.valueOf(player().getVehicle()));
                    report.addProperty("client_riding",String.valueOf(mc.player.getVehicle()));report.addProperty("client_controller",String.valueOf(Rd01Client.vehicle()));report.addProperty("server_pilot",server.pilot(player()));write();throw new IllegalStateException("Slope input interrupted; inspect driver diagnostics");
                }
                need(ticks<2200,"Slope deadline "+server.status);need(server.job.phase!=RoadJob.Phase.BLOCKED,"Slope blocked "+server.status);
                need(server.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Slope chassis unstable");
                if(server.job.phase!=RoadJob.Phase.DONE)return;
                report.addProperty("slope_asphalt_rows",server.finished);report.addProperty("slope_rise_m",RoadMath.profile(server.job.length,server.job.length,server.job.grade)/16.);
                shot("slope-driver");next();
            }
            case 20->{mc.setScreen(new Rd01Screen(Rd01Client.vehicle()));press("tab.road");shot("clear-road-panel");next();}
            case 21->{mc.setScreen(null);submit(()->{var eye=server.world(12,6,13);var target=server.world(0,0,4);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);});next();}
            case 22->{if(ticks<40)return;shot("slope-exterior");next();}
            case 23->{submit(()->{
                // Compatibility lanes reproduce the exact block states placed by RD01.
                var j=server.job;laneStartZ=j.start.getZ()+4;
                for(int a=-2;a<=2;a++)for(int row=0;row<j.totalRows();row++)for(int y=98;y<=103;y++){
                    var p=new BlockPos(j.start.getX()+a,y,j.start.getZ()-row);var state=level.getBlockState(p);
                    if(state.getBlock() instanceof RoadSurfaceBlock||state.is(Rd01Vehicles.FILL_BLOCK.get()))for(int shift:new int[]{8,-8})level.setBlock(p.offset(shift,0,0),state,3);
                }
            });next();}
            case 24->{work=mc.getSingleplayerServer().submit(()->HummerAssembly.create(level,new BlockPos(8,100,(int)laneStartZ),player().getUUID())).thenCompose(f->f).thenAccept(sl->{var b=sl.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof HummerController c)hummer=c;need(hummer!=null,"H01 compatibility chassis");});next();}
            case 25->{if(ticks<100)return;submit(()->need(HummerSeatEntity.mount(hummer,0,player()),"H01 road driver"));carStartY=hummer.world(0,0,0).y;carMaxSpeed=0;next();}
            case 26->{if(ticks<40)return;mc.options.keyUp.setDown(true);carMaxSpeed=Math.max(carMaxSpeed,hummer.speed*3.6);need(ticks<900,"H01 slope timeout");need(hummer.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"H01 slope instability");if(hummer.world(0,0,0).z>server.job.start.getZ()-35)return;mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(true);need(hummer.world(0,0,0).y-carStartY>1.2,"H01 did not climb");report.addProperty("hummer_climbed_m",hummer.world(0,0,0).y-carStartY);report.addProperty("hummer_max_kmh",carMaxSpeed);shot("hummer-slope-driver");next();}
            case 27->{if(ticks<30)return;KeyMapping.releaseAll();submit(()->{hummer.engine=false;player().stopRiding();camera(-3,105,laneStartZ,-8,102,laneStartZ-4);});next();}
            case 28->{work=mc.getSingleplayerServer().submit(()->EitanAssembly.create(level,new BlockPos(-8,100,(int)laneStartZ),player().getUUID())).thenCompose(f->f).thenAccept(sl->{var b=sl.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof EitanController c)eitan=c;need(eitan!=null,"Eitan compatibility chassis");});next();}
            case 29->{if(ticks<100)return;submit(()->need(EitanSeatEntity.mount(eitan,0,player()),"Eitan road driver"));carStartY=eitan.world(0,0,0).y;carMaxSpeed=0;next();}
            case 30->{if(ticks<40)return;mc.options.keyUp.setDown(true);carMaxSpeed=Math.max(carMaxSpeed,eitan.speed*3.6);need(ticks<1100,"Eitan slope timeout");need(eitan.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Eitan slope instability");if(eitan.world(0,0,0).z>server.job.start.getZ()-35)return;mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(true);need(eitan.world(0,0,0).y-carStartY>1.2,"Eitan did not climb");report.addProperty("eitan_climbed_m",eitan.world(0,0,0).y-carStartY);report.addProperty("eitan_max_kmh",carMaxSpeed);shot("eitan-slope-driver");next();}
            case 31->{if(ticks<30)return;KeyMapping.releaseAll();submit(()->{eitan.engine=false;player().stopRiding();level.getServer().saveEverything(false,true,true);});next();}
            case 32->{if(ticks==1){submit(()->need(Rd01SeatEntity.mount(server,0,player()),"Bridge driver mount"));return;}if(ticks<50||Rd01Client.vehicle()==null)return;submit(()->{
                server.action(player(),8,32);server.action(player(),9,2);server.engine=true;
                var project=RoadJob.begin(server,32,0);int top=Math.floorDiv(project.top16,16);
                for(int a=-2;a<=2;a++)for(int row=12;row<=31;row++){
                    var p=project.start.offset(a,0,-row);level.setBlock(new BlockPos(p.getX(),top-10,p.getZ()),Blocks.DIRT.defaultBlockState(),3);
                    for(int y=top-9;y<top;y++)level.setBlock(new BlockPos(p.getX(),y,p.getZ()),Blocks.WATER.defaultBlockState(),3);
                    for(int y=top;y<=top+3;y++)level.setBlock(new BlockPos(p.getX(),y,p.getZ()),Blocks.AIR.defaultBlockState(),3);
                }
                // Contain this artificial pond; it is a fixture, not a fluid test.
                for(int a=-3;a<=3;a++)for(int row=11;row<=32;row++)if(Math.abs(a)==3||row==11||row==32)for(int y=top-10;y<top;y++){
                    var p=project.start.offset(a,0,-row);level.setBlock(new BlockPos(p.getX(),y,p.getZ()),Blocks.DIRT.defaultBlockState(),3);
                }
                for(int i=0;i<9;i++){server.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));server.inventory.setStackInSlot(9+i,new ItemStack(Items.GRAVEL,64));server.inventory.setStackInSlot(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64));server.inventory.setStackInSlot(27+i,new ItemStack(Rd01Vehicles.BRIDGE_MODULE.get(),64));}
                server.job=project;report.addProperty("bridge_fixture","20 m pond, 10 m bed reach; finite stock replenished explicitly for this separate scenario");
            });next();}
            case 33->{if(ticks<40)return;need(server.job!=null,"Bridge project");if(server.job.phase==RoadJob.Phase.SURVEY)return;need(server.job.phase==RoadJob.Phase.READY&&server.job.bridge,"Bridge survey "+server.status);submit(()->server.action(player(),6,0));next();}
            case 34->{if(ticks%20==0){report.addProperty("bridge_status",server.status);report.addProperty("bridge_prepared",server.prepared);report.addProperty("bridge_finished",server.finished);write();}need(ticks<2600,"Bridge deadline "+server.status);need(server.job.phase!=RoadJob.Phase.BLOCKED,"Bridge blocked "+server.status);need(server.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Bridge instability");if(server.job.phase!=RoadJob.Phase.DONE)return;need(server.inventory.count(RoadInventory.BRIDGE)<576,"No bridge materials spent");report.addProperty("bridge_finished",server.finished);report.addProperty("bridge_modules_spent",576-server.inventory.count(RoadInventory.BRIDGE));report.addProperty("supported_bridge_completed",true);shot("bridge-driver");next();}
            case 35->{submit(()->{var eye=server.world(11,6,10);var target=server.world(0,0,12);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);level.getServer().saveEverything(false,true,true);});next();}
            case 36->{if(ticks<40)return;shot("bridge-exterior");next();}
            case 37->{submit(()->{
                var j=server.job;laneStartZ=j.start.getZ()+4;bridgeTop=(int)Math.ceil(j.top16/16.);
                for(int a=-3;a<=3;a++)for(int row=-10;row<j.totalRows();row++)for(int y=bridgeTop-11;y<=bridgeTop+4;y++){
                    var p=new BlockPos(j.start.getX()+a,y,j.start.getZ()-row);var state=level.getBlockState(p);
                    for(int shift:new int[]{16,-16}){var at=p.offset(shift,0,0);level.getChunkAt(at);level.setBlock(at,state,3);}
                }
                report.addProperty("bridge_compatibility_fixture","Two parallel copies of the exact RD01-built bridge/pond, outside the paid lane; not additional claimed construction");
            });next();}
            case 38->{work=mc.getSingleplayerServer().submit(()->HummerAssembly.create(level,new BlockPos(16,bridgeTop,(int)laneStartZ),player().getUUID())).thenCompose(f->f).thenAccept(sl->{var b=sl.getPlot().getBoundingBox();hummer=null;for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof HummerController c)hummer=c;need(hummer!=null,"H01 bridge chassis");});next();}
            case 39->{if(ticks<100)return;submit(()->{var at=hummer.world(4,2,2);camera(at.x,at.y,at.z,hummer.world(0,1,0).x,hummer.world(0,1,0).y,hummer.world(0,1,0).z);need(HummerSeatEntity.mount(hummer,0,player()),"H01 bridge driver");});carMaxSpeed=0;next();}
            case 40->{if(ticks<40)return;mc.options.keyUp.setDown(true);carMaxSpeed=Math.max(carMaxSpeed,hummer.speed*3.6);need(ticks<1000,"H01 bridge timeout at "+hummer.world(0,0,0));need(hummer.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"H01 bridge roll");need(hummer.world(0,0,0).y>bridgeTop-1,"H01 fell through bridge");if(hummer.world(0,0,0).z>server.job.start.getZ()-36)return;mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(true);report.addProperty("hummer_bridge_crossed",true);report.addProperty("hummer_bridge_max_kmh",carMaxSpeed);shot("hummer-bridge-driver");next();}
            case 41->{if(ticks<30)return;KeyMapping.releaseAll();submit(()->{hummer.engine=false;player().stopRiding();camera(-10,bridgeTop+5,laneStartZ,-16,bridgeTop+1,laneStartZ-4);});next();}
            case 42->{work=mc.getSingleplayerServer().submit(()->EitanAssembly.create(level,new BlockPos(-16,bridgeTop,(int)laneStartZ),player().getUUID())).thenCompose(f->f).thenAccept(sl->{var b=sl.getPlot().getBoundingBox();eitan=null;for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof EitanController c)eitan=c;need(eitan!=null,"Eitan bridge chassis");});next();}
            case 43->{if(ticks<100)return;submit(()->{var at=eitan.world(4,2,2);camera(at.x,at.y,at.z,eitan.world(0,1,0).x,eitan.world(0,1,0).y,eitan.world(0,1,0).z);need(EitanSeatEntity.mount(eitan,0,player()),"Eitan bridge driver");});carMaxSpeed=0;next();}
            case 44->{if(ticks<40)return;mc.options.keyUp.setDown(true);carMaxSpeed=Math.max(carMaxSpeed,eitan.speed*3.6);need(ticks<1200,"Eitan bridge timeout at "+eitan.world(0,0,0));need(eitan.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Eitan bridge roll");need(eitan.world(0,0,0).y>bridgeTop-1,"Eitan fell through bridge");if(eitan.world(0,0,0).z>server.job.start.getZ()-36)return;mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(true);report.addProperty("eitan_bridge_crossed",true);report.addProperty("eitan_bridge_max_kmh",carMaxSpeed);shot("eitan-bridge-driver");next();}
            case 45->{if(ticks<30)return;KeyMapping.releaseAll();submit(()->{eitan.engine=false;player().stopRiding();level.getServer().saveEverything(false,true,true);});next();}
            case 46->{if(ticks==1){submit(()->need(Rd01SeatEntity.mount(server,0,player()),"Descent driver remount"));return;}if(ticks<50||Rd01Client.vehicle()==null)return;next();}
            case 47->{submit(()->{descentStartY=server.world(0,0,0).y;server.action(player(),8,32);server.action(player(),9,0);server.engine=true;for(int i=0;i<9;i++){server.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));server.inventory.setStackInSlot(9+i,new ItemStack(Items.GRAVEL,64));server.inventory.setStackInSlot(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64));server.inventory.setStackInSlot(27+i,new ItemStack(Rd01Vehicles.BRIDGE_MODULE.get(),64));}server.action(player(),5,0);report.addProperty("descent_fixture","Separate 32 m -1:8 project, explicitly replenished finite stocks");});next();}
            case 48->{if(ticks<40)return;need(server.job!=null,"Descent project");if(server.job.phase==RoadJob.Phase.SURVEY)return;need(server.job.phase==RoadJob.Phase.READY,"Descent survey "+server.status);submit(()->server.action(player(),6,0));next();}
            case 49->{if(ticks%20==0){report.addProperty("descent_status",server.status);report.addProperty("descent_finished",server.finished);report.addProperty("descent_position",server.world(0,0,0).toString());write();}need(ticks<2200,"Descent deadline "+server.status);need(server.job.phase!=RoadJob.Phase.BLOCKED,"Descent blocked "+server.status);need(server.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.8,"Descent roll");if(server.job.phase!=RoadJob.Phase.DONE)return;need(server.world(0,0,0).y<descentStartY-1,"RD01 did not descend");report.addProperty("descent_finished",server.finished);report.addProperty("descent_drop_m",descentStartY-server.world(0,0,0).y);shot("descent-driver");next();}
            case 50->{submit(()->{var eye=server.world(11,6,12);var target=server.world(0,0,10);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);level.getServer().saveEverything(false,true,true);});next();}
            case 51->{if(ticks<40)return;shot("descent-exterior");next();}
            case 52->{finish(true,"");}
        }
    }catch(Throwable error){error.printStackTrace();finish(false,error.toString());}}
}
