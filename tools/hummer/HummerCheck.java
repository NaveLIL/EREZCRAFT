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

@Mod("erez_hummer_check")
@EventBusSubscriber(modid="erez_hummer_check",value=Dist.CLIENT)
public final class HummerCheck {
    static final JsonObject report=new JsonObject();static boolean started,closing,done;
    static int phase,ticks,delay;static long deadline,phaseServerTime;static CompletableFuture<?> work;
    static HummerController server;static ServerLevel level;static NativeChunkSettler.Session settling;
    static volatile boolean motionReady;static String pending;static net.minecraft.world.phys.Vec3 before;static double startYaw;
    static Minecraft mc(){return Minecraft.getInstance();}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
    static void next(){phase++;ticks=0;phaseServerTime=level==null?0:level.getGameTime();write();System.out.println("H01_PHASE "+phase);}
    static void write(){try{report.addProperty("phase",phase);Files.writeString(mc().gameDirectory.toPath().resolve("hummer-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void shot(String name){pending=name;delay=6;}
    static void camera(double x,double y,double z,double tx,double ty,double tz){var p=player();double dx=tx-x,dy=ty-y-p.getEyeHeight(),dz=tz-z;p.stopRiding();p.teleportTo(level,x,y,z,Set.of(),(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));p.getAbilities().flying=true;p.onUpdateAbilities();}
    static void finish(boolean ok,String error){if(closing)return;KeyMapping.releaseAll();work=null;report.addProperty("passed",ok);report.addProperty("error",error);write();settling=new NativeChunkSettler.Session("h01-shutdown",300);closing=true;}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pending!=null&&--delay<=0){Screenshot.grab(mc().gameDirectory,"hummer-"+pending+".png",mc().getMainRenderTarget(),m->{});pending=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){var mc=mc();try{
        if(done)return;if(closing){if(work!=null&&!work.isDone())return;if(work!=null){work.join();work=null;}if(settling.ready()||settling.failed()){report.add("shutdown",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}else submit(()->settling.tick(mc.getSingleplayerServer()));return;}
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/hummer-native-"),"Isolated root");need(ModList.get().isLoaded("distanthorizons"),"DH required");report.addProperty("dh_loaded",true);report.addProperty("cameras_created",false);mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);
            var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/h01-owned")),"Fresh owned world");mc.createWorldOpenFlows().createFreshLevel("h01-owned",new LevelSettings("H01 owned acceptance",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261031,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        need(System.nanoTime()<deadline,"Deadline "+phase);if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null)return;mc.mouseHandler.releaseMouse();mc.options.hideGui=true;
        if(work!=null){if(!work.isDone())return;work.join();work=null;}if(pending!=null)return;ticks++;
        switch(phase){
            case 0->{if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);for(int x=-22;x<=22;x++)for(int z=-55;z<=12;z++){var p=new BlockPos(x,99,z);level.getChunkAt(p);level.setBlock(p,Blocks.SMOOTH_STONE.defaultBlockState(),3);}camera(6,102,-7,0,101,0);});next();}
            case 1->{work=mc.getSingleplayerServer().submit(()->HummerAssembly.create(level,new BlockPos(0,100,0),player().getUUID())).thenCompose(f->f).thenAccept(b->{var box=b.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof HummerController c)server=c;need(server!=null,"Controller relocated");report.addProperty("wheels",HummerData.MOUNTS.size());report.addProperty("seats",HummerData.SEATS.size());});next();}
            case 2->{if(ticks<100)return;shot("exterior");next();}
            case 3->{if(ticks==1){submit(()->{var eye=server.world(.55,.10,.60);var target=server.world(0,1.14,-.35);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);});return;}if(ticks<40)return;shot("console");next();}
            case 4->{if(ticks==1){submit(()->{need(HummerSeatEntity.mount(server,0,player()),"Driver mount");server.action(player(),0,0);});return;}if(ticks<40||HummerClient.vehicle()==null)return;mc.player.setXRot(38);mc.player.xRotO=38;shot("driver");before=server.world(0,0,0);startYaw=player().getYRot();report.addProperty("driver_eye_y",mc.gameRenderer.getMainCamera().getPosition().y);next();}
            case 5->{if(ticks==1){mc.player.setXRot(12);mc.player.xRotO=12;}mc.options.keyUp.setDown(true);if(ticks<80)return;KeyMapping.releaseAll();double d=server.world(0,0,0).distanceTo(before);report.addProperty("forward_m",d);report.addProperty("speed_kmh",server.speed*3.6);need(d>8,"H01 failed forward drive "+d);before=server.world(0,0,0);startYaw=player().getYRot();next();}
            case 6->{mc.options.keyUp.setDown(true);mc.options.keyLeft.setDown(true);if(ticks<45)return;KeyMapping.releaseAll();double yaw=Math.abs(net.minecraft.util.Mth.wrapDegrees(player().getYRot()-(float)startYaw));report.addProperty("forward_turn_deg",yaw);need(yaw>5,"Combined throttle/steer failed");next();}
            case 7->{mc.options.keyJump.setDown(true);if(ticks<60)return;KeyMapping.releaseAll();shot("driving");next();}
            case 8->{if(ticks==1){submit(()->{server.action(player(),4,0);player().stopRiding();var eye=server.world(5,3,4);var target=server.world(0,1,0);camera(eye.x,eye.y,eye.z,target.x,target.y,target.z);});return;}if(ticks<40)return;submit(()->{phaseServerTime=level.getGameTime();for(int i=0;i<6;i++)need(server.mechanism(player(),i,true),"Open mechanism "+i+" speed="+server.speed+" near="+server.nearby(player()));});next();}
            case 9->{if(motionReady){shot("service");motionReady=false;next();return;}if(ticks%5!=0)return;submit(()->{var actual=level.getBlockEntity(server.getBlockPos());if(actual instanceof HummerController c&&c!=server){server=c;report.addProperty("controller_recreated",true);}motionReady=true;for(int i=0;i<6;i++)motionReady&=server.progress[i]>.999;report.addProperty("motion_open",Arrays.toString(server.progress));report.addProperty("motion_server_actual",actual==server);report.addProperty("open_server_ticks",level.getGameTime()-phaseServerTime);need(motionReady||level.getGameTime()-phaseServerTime<140,"Opening deadline "+Arrays.toString(server.progress)+" blocked="+server.blockedMask);write();});}
            case 10->{if(ticks==1){submit(()->{phaseServerTime=level.getGameTime();for(int i=0;i<6;i++)need(server.mechanism(player(),i,false),"Close mechanism "+i);});return;}if(!motionReady){if(ticks%5!=0)return;submit(()->{motionReady=true;for(int i=0;i<6;i++)motionReady&=server.progress[i]<.001;report.addProperty("motion_closed",Arrays.toString(server.progress));report.addProperty("close_server_ticks",level.getGameTime()-phaseServerTime);need(motionReady||level.getGameTime()-phaseServerTime<140,"Closing deadline "+Arrays.toString(server.progress)+" target="+Arrays.toString(server.target)+" blocked="+server.blockedMask);write();});return;}submit(()->{for(int i=1;i<4;i++){need(HummerSeatEntity.mount(server,i,player()),"Passenger seat "+i);player().stopRiding();}var t=server.saveWithFullMetadata(level.registryAccess());need(t.getInt("Fuel")==server.fuelTicks&&t.hasUUID("id")==false,"Serialized fuel");level.getServer().saveEverything(false,true,true);report.addProperty("all_four_seats_mounted",true);report.addProperty("saved",true);});next();}
            case 11->{submit(()->{need(HummerSeatEntity.mount(server,0,player()),"Night driver");if(!server.powered())server.action(player(),0,0);if(server.lights)server.action(player(),1,0);level.setDayTime(18000);});next();}
            case 12->{if(ticks<40)return;mc.player.setXRot(7);mc.player.xRotO=7;shot("night-off");next();}
            case 13->{if(ticks==1){HummerClient.action(HummerClient.vehicle(),1,0);return;}if(ticks<60)return;var c=HummerClient.vehicle();need(c.lights,"Headlight toggle packet");double front=HummerEffects.sample(BlockPos.containing(c.world(0,.1,-8))),rear=HummerEffects.sample(BlockPos.containing(c.world(0,.1,8)));report.addProperty("headlight_front_luminance",front);report.addProperty("headlight_rear_luminance",rear);report.addProperty("engine_loops",HummerEffects.engineLoops());need(front>3&&rear==0,"Directional headlight field "+front+"/"+rear);need(HummerEffects.engineLoops()==2,"Distinct H01 engine loops");shot("night-on");next();}
            case 14->{mc.options.keyJump.setDown(true);if(ticks<12)return;need(HummerClient.vehicle().stopLights(),"Brake light synchronization");KeyMapping.releaseAll();report.addProperty("brake_lights",true);submit(()->{server.action(player(),4,0);player().stopRiding();var at=server.world(-4,2,5);var target=server.world(0,1,1.8);camera(at.x,at.y,at.z,target.x,target.y,target.z);});next();}
            case 15->{if(ticks<35)return;shot("stop-lights");next();}
            case 16->{if(ticks==1){submit(()->need(HummerSeatEntity.mount(server,0,player()),"Panel driver"));return;}if(ticks<30)return;var c=HummerClient.vehicle();need(c!=null&&c.powered(),"Panel driver running engine");mc.setScreen(new HummerScreen(c));shot("panel");var button=mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals("Двигатель")).map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow();button.onPress();next();}
            case 17->{if(level.getGameTime()-phaseServerTime<15)return;need(!server.powered()&&!HummerClient.vehicle().powered(),"Panel engine button packet");report.addProperty("panel_engine_button",true);mc.setScreen(null);finish(true,"");}
        }
    }catch(Throwable error){error.printStackTrace();finish(false,error.toString());}}
}
