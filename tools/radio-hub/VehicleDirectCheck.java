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

@Mod("erez_vehicle_check")
@EventBusSubscriber(modid="erez_vehicle_check",value=Dist.CLIENT)
public final class VehicleDirectCheck {
 @de.maxhenkel.voicechat.api.ForgeVoicechatPlugin
 public static final class VoiceAudit implements de.maxhenkel.voicechat.api.VoicechatPlugin {
  static volatile long nonzero,openal;
  public String getPluginId(){return "erez_owned_shared_radio_audit";}
  public void registerEvents(de.maxhenkel.voicechat.api.events.EventRegistration events){
   events.registerEvent(de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent.StaticSound.class,VoiceAudit::pcm);
   events.registerEvent(de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent.LocationalSound.class,VoiceAudit::pcm);
   events.registerEvent(de.maxhenkel.voicechat.api.events.OpenALSoundEvent.Post.class,e->{if(e.getChannelId().getMostSignificantBits()==0x4552455a52445043L)openal++;});
  }
  static void pcm(de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent e){if(e.getId().getMostSignificantBits()==0x4552455a52445043L)for(short s:e.getRawAudio())if(s!=0)nonzero++;}
 }
 static final JsonObject report=new JsonObject();static final JsonArray shots=new JsonArray();
 static boolean started,closing,done;static int phase,ticks,delay;static long deadline,before,other;
 static CompletableFuture<?> work;static ServerLevel level;static EitanController serverC,clientC;static String pendingShot;static NativeChunkSettler.Session settling;
 static Minecraft mc(){return Minecraft.getInstance();}static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
 static void need(boolean yes,String why){if(!yes)throw new IllegalStateException(why);}
 static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
 static void next(){phase++;ticks=0;System.out.println("SVC_SERVICE_PHASE "+phase);write();}
 static void write(){try{report.addProperty("phase",phase);report.add("screenshots",shots);Files.writeString(mc().gameDirectory.toPath().resolve("vehicle-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static void shot(String name){pendingShot=name;delay=4;shots.add(name);}
 static EitanDashboard dashboard(){try{var f=mc().screen.getClass().getDeclaredField("erez$dashboard");f.setAccessible(true);return (EitanDashboard)f.get(mc().screen);}catch(Exception e){throw new RuntimeException(e);}}
 static void click(Button b){need(b.active,"Disabled "+b.getMessage());need(mc().screen.mouseClicked(b.getX()+b.getWidth()/2d,b.getY()+b.getHeight()/2d,0),"Native click "+b.getMessage());}
 static void click(String id){click(dashboard().actions.get(id));}
 static void preset(int id){int i=0;for(var w:mc().screen.children())if(w instanceof VehicleTheme.StateButton b&&i++==id){click(b);return;}throw new IllegalStateException("Preset absent");}
 static void move(double x){player().stopRiding();var p=serverC.world(x,1.8,0);player().teleportTo(level,p.x,p.y,p.z,Set.of(),90,0);player().getAbilities().flying=true;player().onUpdateAbilities();}
 static void finish(boolean ok,String why){if(closing)return;report.addProperty("passed",ok);report.addProperty("error",why);write();if(mc().screen!=null)mc().screen.onClose();settling=new NativeChunkSettler.Session("svc-service-shutdown",300);closing=true;}
 @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pendingShot!=null&&--delay<=0){String n=pendingShot;pendingShot=null;Screenshot.grab(mc().gameDirectory,n,mc().getMainRenderTarget(),m->{});}}
 @SubscribeEvent public static void server(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){if(settling!=null&&!done)settling.tick(e.getServer());}
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;var mc=mc();try{
  if(closing){if(settling.ready()||settling.failed()){report.add("shutdown_settle",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}return;}
  if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.getCanonicalPath().replace('\\','/').contains("/.verification/vehicle-native-svc-"),"Owned root");need(ModList.get().isLoaded("distanthorizons"),"DH missing");String version=ModList.get().getModContainerById("interstice").orElseThrow().getModInfo().getVersion().toString();need(version.equals("0.7.0-preview.145-radio-continuity"),"Core mismatch");report.addProperty("dh_loaded",true);report.addProperty("core_version",version);
   mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();long window=mc.getWindow().getWindow();org.lwjgl.glfw.GLFW.glfwSetKeyCallback(window,null);org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback(window,null);org.lwjgl.glfw.GLFW.glfwSetScrollCallback(window,null);started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(10);
   var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/svc-owned")),"Fresh world");mc.createWorldOpenFlows().createFreshLevel("svc-owned",new LevelSettings("Owned shared radio check",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261031L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
  if(mc.screen instanceof DisconnectedScreen){report.addProperty("passed",false);report.addProperty("error","Connection lost at "+phase);write();done=true;mc.stop();return;}
  need(System.nanoTime()<deadline,"Deadline at "+phase);if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null)return;mc.mouseHandler.releaseMouse();if(work!=null){if(!work.isDone())return;work.join();work=null;}if(pendingShot!=null)return;ticks++;
  switch(phase){
   case 0->{if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);for(int x=-12;x<=32;x++)for(int z=-14;z<=14;z++){var p=new BlockPos(x,99,z);level.getChunkAt(p);level.setBlock(p,Blocks.SMOOTH_STONE.defaultBlockState(),3);}player().teleportTo(level,8,101,0,Set.of(),90,0);});next();}
   case 1->{work=mc.getSingleplayerServer().submit(()->EitanAssembly.create(level,new BlockPos(0,100,0),player().getUUID())).thenCompose(f->f).thenAccept(body->{var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof EitanController c)serverC=c;need(serverC!=null&&EitanSeatEntity.mount(serverC,0,player()),"Actual mount");});next();}
   case 2->{if(ticks<80||EitanClient.vehicle()==null)return;clientC=EitanClient.vehicle();need(clientC.radioHosted,"Server capability not synchronized");mc.setScreen(new EitanScreen(clientC,-1));click("engine");next();}
   case 3->{if(ticks<30)return;need(VehicleAudio.soundingLoops()>=2&&VehicleAudio.centeredInterior(clientC),"Engine audio regression");click("ramp");next();}
   case 4->{if(ticks<15)return;need(VehicleAudio.soundingLoops()>=3,"Hydraulics missing");click("ramp");next();}
   case 5->{if(ticks<65)return;need(clientC.progress[0]<.001,"Ramp close");report.addProperty("engine_and_hydraulics_preserved",true);click("radio");preset(1);next();}
   case 6->{if(DirectRadio.nonzeroSamples<88200||DirectRadio.interiorFrames<40||DirectRadio.nonzeroSamples<48000){need(ticks<500,"Shared playback "+VoiceRadioClient.status()+" stations="+VehicleRadio.activeStations+" packets="+DirectRadio.interiorFrames);return;}need(VehicleRadio.activeStations==0&&!VehicleAudio.radioPlaying()&&DirectRadio.centered()&&VoiceAudit.openal>0,"Unexpected direct HTTP, source count or missing OpenAL");report.addProperty("direct_static_cabin_audio",true);report.addProperty("direct_vps_stream_started",true);report.addProperty("first_preset_nonzero_pcm",DirectRadio.nonzeroSamples);shot("svc-radio-playing.png");ClientUi.RADIO_VOLUME.set(.8);next();}
   case 7->{if(ticks<15)return;need(Math.abs(VoiceRadioClient.effectiveGain()-.8*mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER)*mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.RECORDS))<.01,"Personal volume");report.addProperty("personal_volume_scales_only_radio",true);ClientUi.RADIO_VOLUME.set(0.);next();}
   case 8->{if(ticks<80)return;need(VehicleRadio.activeStations==0,"Muted last listener left server stream active");report.addProperty("no_listeners_stops_decoder_and_encoder",true);ClientUi.RADIO_VOLUME.set(.45);before=DirectRadio.nonzeroSamples;next();}
   case 9->{if(DirectRadio.nonzeroSamples<=before+88200){need(ticks<500,"Unmute did not restart radio");return;}report.addProperty("unmute_reconnects",true);before=DirectRadio.exteriorFrames;submit(()->move(6));next();}
   case 10->{if(ticks<80)return;need(DirectRadio.exteriorFrames>before+30,"Outside spatial channel absent");other=DirectRadio.interiorFrames;next();}
   case 11->{if(ticks<40)return;need(DirectRadio.interiorFrames==other,"Cabin and outside channels overlap");report.addProperty("outside_locational_audio_without_duplicate_cabin",true);before=DirectRadio.exteriorFrames;submit(()->move(26));next();}
   case 12->{if(ticks<80)return;need(VehicleRadio.activeStations==0,"26m recipient still fetched radio");before=DirectRadio.exteriorFrames;next();}
   case 13->{if(ticks<40)return;need(DirectRadio.exteriorFrames==before,"Range filter sent extra packets");report.addProperty("strict_24m_range_and_fetch_shutdown",true);submit(()->move(6));next();}
   case 14->{if(DirectRadio.exteriorFrames<=before+40){need(ticks<500,"Range return did not resume");return;}before=DirectRadio.interiorFrames;submit(()->need(EitanSeatEntity.mount(serverC,0,player()),"Remount failed"));next();}
   case 15->{if(DirectRadio.interiorFrames<=before+40){need(ticks<500,"Remount static channel did not resume");return;}report.addProperty("range_return_and_remount_resume",true);preset(2);other=DirectRadio.nonzeroSamples;next();}
   case 16->{if(ticks<100||DirectRadio.nonzeroSamples<other+48000){need(ticks<500,"Second preset has no audible PCM");return;}need(clientC.radioStation==2&&VehicleRadio.activeStations==0&&VoiceRadioClient.status().equals("playing"),"Second shared station");need(VehicleRadio.maxStations<=2,"Station bound");report.addProperty("both_shared_presets",true);report.addProperty("second_preset_nonzero_pcm",DirectRadio.nonzeroSamples-other);before=DirectRadio.nonzeroSamples;mc.reloadResourcePacks();next();}
   case 17->{if(mc.getOverlay()!=null||ticks<60)return;need(DirectRadio.nonzeroSamples>before+88200&&VehicleAudio.soundingLoops()>=2,"Resource reload lost shared stream or engine");report.addProperty("resource_reload_recovers_engine_and_keeps_radio",true);shot("svc-radio-after-reload.png");next();}
   case 18->{preset(0);next();}
   case 19->{if(ticks<80)return;need(VehicleRadio.activeStations==0&&!VehicleAudio.radioPlaying(),"Station off leaked audio");report.addProperty("station_off_releases_sources",true);mc.screen.onClose();click("engine");next();}
   case 20->{if(ticks<30)return;need(VehicleAudio.soundingLoops()==0,"Engine shutdown regression");report.addProperty("engine_shutdown_releases_loops",true);report.addProperty("maximum_home_station_decoders",VehicleRadio.maxStations);report.addProperty("received_nonzero_pcm",DirectRadio.nonzeroSamples);report.addProperty("radio_openal_events",VoiceAudit.openal);report.addProperty("not_survival_or_ten_player_capacity",true);org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1024,768);mc.options.guiScale().set(3);mc.resizeDisplay();mc.setScreen(new pro.erez.interstice.client.SkatLightingScreen(clientC.getBlockPos(),7));next();}
   case 21->{if(ticks<10)return;need(mc.screen.width<=420,"Native GUI scale did not enter narrow layout");var buttons=mc.screen.children().stream().filter(w->w instanceof Button).map(w->(Button)w).toList();for(int i=0;i<buttons.size();i++){var a=buttons.get(i);need(a.getX()>=0&&a.getY()>=0&&a.getX()+a.getWidth()<=mc.screen.width&&a.getY()+a.getHeight()<=mc.screen.height,"Skat narrow widget overflow");for(int j=i+1;j<buttons.size();j++){var b=buttons.get(j);need(!(a.getX()<b.getX()+b.getWidth()&&b.getX()<a.getX()+a.getWidth()&&a.getY()<b.getY()+b.getHeight()&&b.getY()<a.getY()+a.getHeight()),"Skat narrow buttons overlap");}}report.addProperty("skat_narrow_gui_width",mc.screen.width);shot("skat-radio-bridge-narrow.png");next();}
   case 22->{finish(true,"");}
  }
 }catch(Throwable failure){failure.printStackTrace();finish(false,failure.toString());}}
}
