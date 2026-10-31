package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.clientui.*;
import pro.erez.clientui.audio.*;
import pro.erez.clientui.vehicle.*;
import pro.erez.interstice.client.*;
import pro.erez.interstice.vehicle.*;

/** Real full-pack clicks, OpenAL streams and Sable body in a fresh owned world. */
@Mod("erez_vehicle_check")
@EventBusSubscriber(modid="erez_vehicle_check",value=Dist.CLIENT)
public final class VehicleAudioCheck {
    static final JsonObject report=new JsonObject();static final JsonArray shots=new JsonArray();
    static boolean started,closing,done,radioOnly;static int phase,ticks,delay;static long deadline;
    static CompletableFuture<?> work;static ServerLevel level;static EitanController serverEitan;
    static String pendingShot;static NativeChunkSettler.Session settling;static boolean engineBefore,lightsBefore;
    static float idleRpm;static long shotsBefore;
    static final List<Long> directFrames=new ArrayList<>(),voiceFrames=new ArrayList<>();static long lastFrame;static int directStart,voiceStart;static long awayBefore;
    static Minecraft mc(){return Minecraft.getInstance();}
    static void need(boolean yes,String why){if(!yes)throw new IllegalStateException(why);}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
    static void next(){phase++;ticks=0;System.out.println("VEHICLE_AUDIO_PHASE "+phase);write();}
    static EitanController c(){var c=EitanClient.vehicle();need(c!=null,"Real passenger controller missing");return c;}
    static EitanDashboard dashboard(){try{var f=mc().screen.getClass().getDeclaredField("erez$dashboard");f.setAccessible(true);return (EitanDashboard)f.get(mc().screen);}catch(Exception e){throw new RuntimeException(e);}}
    static void click(Button b){need(b.active,"Inactive control "+b.getMessage());need(mc().screen.mouseClicked(b.getX()+b.getWidth()/2d,b.getY()+b.getHeight()/2d,0),"Native click rejected "+b.getMessage());}
    static void click(String id){click(dashboard().actions.get(id));}
    static void preset(int index){int n=0;for(var child:mc().screen.children())if(child instanceof VehicleTheme.StateButton b){if(n++==index){click(b);return;}}throw new IllegalStateException("Radio preset missing");}
    static void bounds(){for(var child:mc().screen.children())if(child instanceof AbstractWidget b)need(b.getX()>=0&&b.getY()>=0&&b.getRight()<=mc().screen.width&&b.getBottom()<=mc().screen.height,"Widget outside screen "+b.getMessage());}
    static void shot(String name){pendingShot=name;delay=4;shots.add(name);}
    static void write(){try{report.addProperty("phase",phase);report.addProperty("owner_profile_used",false);report.add("screenshots",shots);Files.writeString(mc().gameDirectory.toPath().resolve("vehicle-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void finish(boolean ok,String error){if(closing)return;VoiceRadioComparison.stop();report.addProperty("passed",ok);report.addProperty("error",error);write();KeyMapping.releaseAll();if(mc().screen!=null)mc().screen.onClose();settling=new NativeChunkSettler.Session("vehicle-audio-shutdown",300);closing=true;}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){long now=System.nanoTime();if(lastFrame!=0){if(phase==9&&directStart>0)directFrames.add(now-lastFrame);if(phase==22&&voiceStart>0)voiceFrames.add(now-lastFrame);}lastFrame=now;if(pendingShot!=null&&--delay<=0){String name=pendingShot;pendingShot=null;Screenshot.grab(mc().gameDirectory,name,mc().getMainRenderTarget(),m->{});}}
    static JsonObject frameStats(List<Long> frames){var sorted=frames.stream().sorted().toList();var out=new JsonObject();out.addProperty("frames",sorted.size());out.addProperty("p50_ms",sorted.get(sorted.size()/2)/1e6);out.addProperty("p95_ms",sorted.get((int)(sorted.size()*.95))/1e6);out.addProperty("average_ms",sorted.stream().mapToLong(Long::longValue).average().orElseThrow()/1e6);return out;}
    @SubscribeEvent public static void server(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){if(settling!=null&&!done)settling.tick(e.getServer());}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){if(done)return;var mc=mc();try{
        if(closing){if(settling.ready()||settling.failed()){report.add("shutdown_settle",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}return;}
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
            need(mc.gameDirectory.getCanonicalPath().replace('\\','/').contains("/.verification/vehicle-native-audio-"),"Owned profile guard");
            need(ModList.get().isLoaded("distanthorizons"),"DH missing");need(ModList.get().getModContainerById(ClientUi.ID).orElseThrow().getModInfo().getVersion().toString().equals("0.4.0"),"Candidate version");
            Class.forName("javazoom.jl.decoder.Decoder");report.addProperty("nested_mp3_library_loaded",true);report.addProperty("dh_loaded",true);radioOnly=Files.exists(mc.gameDirectory.toPath().resolve("radio-only.json"));report.addProperty("radio_only",radioOnly);
            mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();
            long ownedWindow=mc.getWindow().getWindow();org.lwjgl.glfw.GLFW.glfwSetKeyCallback(ownedWindow,null);org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback(ownedWindow,null);org.lwjgl.glfw.GLFW.glfwSetScrollCallback(ownedWindow,null);
            report.addProperty("physical_input_disabled_in_owned_test_only",true);deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(10);started=true;
            need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/vehicle-audio-owned")),"Fresh world only");var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("vehicle-audio-owned",new LevelSettings("Owned audio check",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261031L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        if(mc.screen instanceof DisconnectedScreen){VoiceRadioComparison.stop();report.addProperty("passed",false);report.addProperty("error","Native connection lost at phase "+phase);write();done=true;mc.stop();return;}
        need(System.nanoTime()<deadline,"Native deadline at phase "+phase);
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;mc.mouseHandler.releaseMouse();
        if(work!=null){if(!work.isDone())return;work.join();work=null;}if(pendingShot!=null)return;ticks++;
        switch(phase){
            case 0 -> {if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);for(int x=-12;x<=12;x++)for(int z=-14;z<=14;z++){var pos=new BlockPos(x,99,z);level.getChunkAt(pos);level.setBlock(pos,Blocks.SMOOTH_STONE.defaultBlockState(),3);}player().teleportTo(level,8,101,0,Set.of(),90,0);});next();}
            case 1 -> {work=mc.getSingleplayerServer().submit(()->EitanAssembly.create(level,new BlockPos(0,100,0),player().getUUID())).thenCompose(f->f).thenAccept(body->{var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof EitanController c)serverEitan=c;need(serverEitan!=null,"Controller missing");need(EitanSeatEntity.mount(serverEitan,0,player()),"Real driver mount");});next();}
            case 2 -> {if(ticks<80||EitanClient.vehicle()==null)return;need(c().radioStation==0,"New vehicle radio must default off");mc.setScreen(new EitanScreen(c(),-1));bounds();engineBefore=c().engine;lightsBefore=c().lights;click("engine");click("lights");next();}
            case 3 -> {if(ticks<40)return;need(c().engine!=engineBefore&&c().lights!=lightsBefore,"Engine/light native click packet");need(c().powered(),"Fueled engine not running");need(VehicleAudio.soundingLoops()>=2,"OpenAL engine loops inactive");idleRpm=VehicleAudio.audioRpm(c());shotsBefore=VehicleAudio.oneShots;report.addProperty("engine_openal_loops",VehicleAudio.soundingLoops());report.addProperty("real_dashboard_clicks",true);if(radioOnly){click("radio");preset(1);phase=9;ticks=0;return;}click("ramp");next();}
            case 4 -> {if(ticks<10)return;need(c().target[0]>.5,"Ramp open click rejected");need(VehicleAudio.soundingLoops()>=3,"Hydraulic loop inactive during movement");report.addProperty("hydraulic_openal_loop",true);click("door");next();}
            case 5 -> {if(ticks<50)return;need(c().target[1]<.5,"Door/ramp interlock lost");need(VehicleFeedback.current()!=null&&!VehicleFeedback.current().isBlank(),"Server rejection hidden below panel");report.addProperty("inline_server_feedback",VehicleFeedback.current());shot("eitan-controls-feedback.png");click("ramp");next();}
            case 6 -> {if(ticks<90)return;need(c().progress[0]<.001&&c().target[0]<.001,"Ramp failed to close");need(c().speed<.3,"Vehicle moved during mechanism test: "+c().speed);submit(()->{serverEitan.target[2]=0;serverEitan.target[3]=0;serverEitan.target[4]=1;serverEitan.target[5]=0;serverEitan.setChanged();serverEitan.sync();});next();}
            case 7 -> {if(ticks<30)return;click("roof");next();}
            case 8 -> {if(ticks<60)return;for(int i=2;i<6;i++)need(c().target[i]<.001,"Mixed roof group not closed: "+Arrays.toString(c().target)+" speed="+c().speed+" blocked="+c().blockedMask);need(VehicleAudio.centeredInterior(c()),"Interior engine not centered");report.addProperty("centered_interior_engine",true);report.addProperty("mixed_roof_group_closes",true);need(VehicleAudio.oneShots>shotsBefore,"Manual hinge/latch effects absent");report.addProperty("mechanical_one_shots",VehicleAudio.oneShots);click("radio");need(mc.screen instanceof RadioScreen,"Radio panel absent");bounds();preset(1);next();}
            case 9 -> {if(ticks<30)return;if(VehicleAudio.radioSamples()<88200||!VehicleAudio.radioPlaying()){need(ticks<900,"Live OpenAL station failed: "+VehicleAudio.radioStatus());return;}if(directStart==0)directStart=ticks;if(ticks-directStart<300)return;need(c().radioStation==1,"Station packet unsynced");need(VehicleAudio.centeredRadio(),"Radio panned inside vehicle");report.addProperty("centered_interior_radio",true);report.addProperty("live_radio_samples",VehicleAudio.radioSamples());report.addProperty("radio_openal_active",true);report.add("direct_frame_times",frameStats(directFrames));shot("eitan-radio-playing.png");next();}
            case 10 -> {if(radioOnly){preset(0);mc.screen.onClose();phase=21;ticks=0;return;}if(ticks==1){preset(2);return;}if(ticks<50)return;if(VehicleAudio.radioSamples()<88200){need(ticks<900,"Second station decode");return;}need(c().radioStation==2&&VehicleAudio.radioPlaying(),"Second live station");report.addProperty("second_station_openal_active",true);preset(0);next();}
            case 11 -> {if(ticks<20)return;need(c().radioStation==0&&VehicleAudio.radioStatus().equals("off"),"Radio off did not stop stream");mc.screen.onClose();need(mc.screen instanceof EitanScreen,"Radio back navigation");click("door");next();}
            case 12 -> {if(ticks<60)return;need(c().target[1]>.5,"Rear door open");click("door");next();}
            case 13 -> {if(ticks<60)return;need(c().progress[1]<.001,"Rear door close");click("parking");((EitanScreen)mc.screen).keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_W,0,0);next();}
            case 14 -> {if(ticks<45)return;((EitanScreen)mc.screen).keyReleased(org.lwjgl.glfw.GLFW.GLFW_KEY_W,0,0);need(c().speed>.2,"Real vehicle driving input did not move");need(VehicleAudio.audioRpm(c())>idleRpm+80,"Engine audio RPM did not respond");report.addProperty("moving_speed_mps",c().speed);report.addProperty("idle_audio_rpm",idleRpm);report.addProperty("moving_audio_rpm",VehicleAudio.audioRpm(c()));click("parking");next();}
            case 15 -> {if(ticks<50)return;mc.screen.onClose();mc.options.setCameraType(CameraType.FIRST_PERSON);need(CockpitView.eitan()&&CockpitView.pilot(),"First-person driver context");need(!(Boolean)Class.forName("snownee.jade.overlay.OverlayRenderer").getMethod("shouldShow").invoke(null),"Jade tooltip still enabled in cockpit");shot("eitan-clean-cockpit.png");report.addProperty("cockpit_jade_suppressed",true);report.addProperty("duplicate_hud_and_aim_hint_suppressed",true);next();}
            case 16 -> {if(ticks<20)return;mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);need(!CockpitView.eitan(),"Third-person HUD context lost");shot("eitan-third-person.png");next();}
            case 17 -> {if(ticks<20)return;mc.options.setCameraType(CameraType.FIRST_PERSON);mc.setScreen(new EitanScreen(c(),-1));org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1024,768);mc.options.guiScale().set(4);mc.resizeDisplay();next();}
            case 18 -> {if(ticks<20)return;bounds();shot("eitan-controls-narrow.png");click("radio");bounds();next();}
            case 19 -> {if(ticks<20)return;shot("eitan-radio-narrow.png");report.addProperty("narrow_gui_width",mc.screen.width);next();}
            case 20 -> {if(ticks==1){mc.screen.onClose();click("engine");return;}if(ticks<30)return;need(!c().powered()&&VehicleAudio.soundingLoops()==0,"Engine shutdown leaked loops");need(VehicleAudio.activeVehicles()<=4&&VehicleAudio.maxActive<=4,"Audio vehicle cap");report.addProperty("loops_stop_on_shutdown",true);report.addProperty("maximum_audio_vehicles",VehicleAudio.maxActive);click("engine");org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();next();}
            case 21 -> {if(ticks<30)return;click("radio");submit(()->VoiceRadioComparison.start(serverEitan));next();}
            case 22 -> {if(ticks==20||ticks==80||ticks==400){submit(()->{report.add("svc_diagnostics",VoiceRadioComparison.diagnostics(serverEitan,player()));write();});return;}if(VoiceRadioComparison.nonzero<88200||VoiceRadioComparison.openal==0){need(ticks<900,"SVC live audio not received: "+VoiceRadioComparison.received+" packets / "+VoiceRadioComparison.openal+" sources");return;}if(voiceStart==0)voiceStart=ticks;if(ticks-voiceStart<300)return;report.add("svc_frame_times",frameStats(voiceFrames));report.addProperty("svc_received_pcm_samples",VoiceRadioComparison.nonzero);report.addProperty("svc_openal_sources",VoiceRadioComparison.openal);report.addProperty("svc_opus_kbit_per_sec",VoiceRadioComparison.encodedBytes*8d/(VoiceRadioComparison.encodedFrames*.02)/1000);report.addProperty("svc_encode_ms_per_second",VoiceRadioComparison.encodeNanos/1e6/(VoiceRadioComparison.encodedFrames*.02));report.addProperty("svc_first_packet_latency_ms",(VoiceRadioComparison.firstReceived-VoiceRadioComparison.firstSent)/1e6);need(VoiceRadioComparison.distance==24,"SVC range");submit(()->VoiceRadioComparison.location(serverEitan,true));next();}
            case 23 -> {if(ticks==30)awayBefore=VoiceRadioComparison.received;if(ticks<80)return;need(VoiceRadioComparison.received==awayBefore,"SVC range filtering failed");report.addProperty("svc_outside_range_packets_stop",true);submit(()->VoiceRadioComparison.location(serverEitan,false));next();}
            case 24 -> {if(ticks<80)return;need(VoiceRadioComparison.received>awayBefore+30,"SVC moved emitter did not resume");report.addProperty("svc_emitter_moves_and_resumes",true);VoiceRadioComparison.stop();mc.reloadResourcePacks();next();}
            case 25 -> {if(mc.getOverlay()!=null||ticks<60)return;need(VehicleAudio.soundingLoops()>=2,"Sound reload did not restart loops");report.addProperty("resource_reload_audio_recovered",true);report.addProperty("not_survival_or_server_capacity",true);finish(true,"");}
        }
    }catch(Throwable failure){failure.printStackTrace();finish(false,failure.toString());}}
}
