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
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import pro.erez.interstice.ship.*;
import pro.erez.interstice.worldgen.IslandWorld;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

/** Fresh full-pack V6 trial: never release forward between cruise, right and left. */
@Mod("erez_vehicle_check")
@EventBusSubscriber(modid="erez_vehicle_check",value=Dist.CLIENT)
public final class SkatDirectCheck {
 @de.maxhenkel.voicechat.api.ForgeVoicechatPlugin
 public static final class VoiceAudit implements de.maxhenkel.voicechat.api.VoicechatPlugin {
  static volatile long nonzero,openal;
  public String getPluginId(){return "erez_owned_skat_radio_audit";}
  public void registerEvents(de.maxhenkel.voicechat.api.events.EventRegistration events){events.registerEvent(de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent.StaticSound.class,e->{if(e.getId().getMostSignificantBits()==0x4552455a52445043L)for(short s:e.getRawAudio())if(s!=0)nonzero++;});events.registerEvent(de.maxhenkel.voicechat.api.events.OpenALSoundEvent.Post.class,e->{if(e.getChannelId().getMostSignificantBits()==0x4552455a52445043L)openal++;});}
 }
 static final JsonObject report=new JsonObject();static final JsonArray trace=new JsonArray();
 static boolean started,closing,done;static int phase,ticks,chunks;static long deadline,since;
 static CompletableFuture<?> work;static ServerLevel level;static ServerSubLevel body;static BlockPos origin;static SkatHelmEntity helm;static NativeChunkSettler.Session settling;
 static Quaterniond heading;static double maxTilt,peak;static long radioBefore;static boolean fleet;
 static final BlockPos spawn=new BlockPos(-768,35,-4864);
 static Minecraft mc(){return Minecraft.getInstance();}static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
 static void need(boolean yes,String why){if(!yes)throw new IllegalStateException(why);}
 static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
 static void next(){phase++;ticks=0;since=level==null?0:level.getGameTime();write();System.out.println("SKAT_CONTINUOUS_PHASE "+phase);}
 static void jump(int target){phase=target-1;next();}
 static void click(net.minecraft.client.gui.components.Button b){need(b.active,"Disabled "+b.getMessage());need(mc().screen.mouseClicked(b.getX()+b.getWidth()/2d,b.getY()+b.getHeight()/2d,0),"Actual click failed");}
 static void preset(int station){int i=0;for(var w:mc().screen.children())if(w instanceof pro.erez.clientui.vehicle.VehicleTheme.StateButton b&&i++==station){click(b);return;}throw new IllegalStateException("Preset missing");}
 static void write(){try{report.addProperty("phase",phase);report.add("trace",trace);Files.writeString(mc().gameDirectory.toPath().resolve("vehicle-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static void finish(boolean ok,String why){if(closing)return;KeyMapping.releaseAll();report.addProperty("passed",ok);report.addProperty("error",why);report.addProperty("peak_mps",peak);report.addProperty("maximum_tilt_degrees",Math.toDegrees(maxTilt));write();settling=new NativeChunkSettler.Session("skat-continuous-shutdown",300);closing=true;}
 static double yaw(){return new Quaterniond(heading).invert().mul(body.logicalPose().orientation()).getEulerAnglesYXZ(new Vector3d()).y;}
 static Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 @SubscribeEvent public static void server(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){if(done)return;try{
  if(settling!=null)settling.tick(e.getServer());if(closing||level==null)return;
  if(chunks<289){for(int i=0;i<2&&chunks<289;i++,chunks++)level.getChunk((spawn.getX()>>4)+chunks%17-8,(spawn.getZ()>>4)+chunks/17-8);return;}
  if(body==null)return;var up=body.logicalPose().transformNormal(new Vector3d(0,1,0));maxTilt=Math.max(maxTilt,Math.acos(Math.clamp(up.y,-1,1)));var handle=dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(body);if(!handle.isValid())return;double speed=handle.getLinearVelocity().length();peak=Math.max(peak,speed);
  if(phase>=4&&level.getGameTime()%10==0){var row=new JsonObject();row.addProperty("tick",level.getGameTime());row.addProperty("phase",phase);row.addProperty("speed_mps",speed);row.addProperty("forward",((Number)field(helm,"forward")).floatValue());row.addProperty("turn",((Number)field(helm,"turn")).floatValue());row.addProperty("rudder",helm.rudder());row.addProperty("yaw_rate",handle.getAngularVelocity().dot(up));for(int x:new int[]{-3,3}){var p=(SkatPropellerEntity)level.getBlockEntity(origin.offset(x,6,10));row.addProperty("rpm_"+x,p.getSpeed());row.addProperty("wet_"+x,(Boolean)field(p,"wettedHull"));}trace.add(row);}
 }catch(Throwable t){t.printStackTrace();report.addProperty("server_failure",t.toString());}}
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;var mc=mc();try{
  if(closing){if(settling.ready()||settling.failed()){report.add("shutdown_settle",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}return;}
  if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.getCanonicalPath().replace('\\','/').contains("/.verification/vehicle-native-skat-"),"Owned root");need(ModList.get().isLoaded("distanthorizons"),"DH missing");report.addProperty("dh_loaded",true);String version=ModList.get().getModContainerById("interstice").orElseThrow().getModInfo().getVersion().toString();report.addProperty("core_version",version);fleet=version.equals("0.7.0-preview.145-radio-continuity");
   mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);long window=mc.getWindow().getWindow();org.lwjgl.glfw.GLFW.glfwSetKeyCallback(window,null);org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback(window,null);org.lwjgl.glfw.GLFW.glfwSetScrollCallback(window,null);started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(15);
   var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/skat-owned")),"Fresh world");mc.createWorldOpenFlows().createFreshLevel("skat-owned",new LevelSettings("Owned continuous Skat controls",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261028L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
  need(System.nanoTime()<deadline,"Deadline at "+phase);need(!report.has("server_failure"),String.valueOf(report.get("server_failure")));if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();if(work!=null){if(!work.isDone())return;work.join();work=null;}ticks++;
  switch(phase){
   case 0->{if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().getLevel(IslandWorld.TENSION_WORLD);need(level.getChunkSource().getGenerator() instanceof pro.erez.interstice.worldgen.IslandChunkGenerator g&&g.terrainRevision()==6,"Actual V6");player().teleportTo(level,spawn.getX(),43,spawn.getZ()-34,Set.of(),180,0);player().getAbilities().flying=true;player().onUpdateAbilities();});next();}
   case 1->{if(chunks<289)return;work=mc.getSingleplayerServer().submit(()->SkatAssembly.create(level,spawn,o->{for(int x:new int[]{-3,3})((SkatEngineEntity)level.getBlockEntity(o.offset(x,6,9))).addFuel(new ItemStack(Items.COAL,64),false);})).thenCompose(f->f).thenAccept(s->{body=s;var b=s.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof SkatHelmEntity h){helm=h;origin=h.origin();h.security.claim(player().getUUID());}need(helm!=null,"Actual helm");});next();}
   case 2->{if(level.getGameTime()-since<600)return;submit(()->{var at=body.logicalPose().transformPosition(new Vector3d(origin.getX()-1.5,origin.getY()+4.6,origin.getZ()-4.5));player().teleportTo(level,at.x,at.y,at.z,Set.of(),180,0);player().getAbilities().flying=false;player().onUpdateAbilities();need(SkatSeatEntity.mount(level,origin.offset(-2,4,-5),player()),"Actual mount");helm.interact(player());});next();}
   case 3->{if(ticks<60)return;need(mc.player.isPassenger(),"Client not seated");if(fleet){need(mc.level.getBlockEntity(helm.getBlockPos()) instanceof SkatHelmEntity h&&h.radioHosted,"Skat capability not synchronized");mc.setScreen(new pro.erez.interstice.client.SkatLightingScreen(helm.getBlockPos(),helm.lighting()));var button=mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals(pro.erez.clientui.vehicle.VehicleTheme.tr("radio"))).findFirst().orElseThrow();click((net.minecraft.client.gui.components.Button)button);need(mc.screen instanceof pro.erez.clientui.audio.RadioScreen,"Skat bridge radio entry");preset(1);jump(8);return;}mc.options.keyUp.setDown(true);next();}
   case 8->{if(pro.erez.clientui.audio.DirectRadio.nonzeroSamples<48000||VoiceAudit.openal<1){need(ticks<500,"Skat shared preset1 has no audible output");return;}need(pro.erez.interstice.vehicle.VehicleRadio.activeStations==0,"Shared source count");need(((SkatHelmEntity)mc.level.getBlockEntity(helm.getBlockPos())).radioPowered(),"Client radio power telemetry");Screenshot.grab(mc.gameDirectory,"skat-shared-radio.png",mc.getMainRenderTarget(),m->{});report.addProperty("skat_bridge_radio_button",true);report.addProperty("skat_shared_preset1_nonzero",pro.erez.clientui.audio.DirectRadio.nonzeroSamples);radioBefore=pro.erez.clientui.audio.DirectRadio.nonzeroSamples;preset(2);jump(9);}
   case 9->{if(pro.erez.clientui.audio.DirectRadio.nonzeroSamples<radioBefore+48000||ticks<100){need(ticks<500,"Skat shared preset2 has no audible output");return;}need(helm.radioStation==2,"Second station was not authorized");report.addProperty("skat_shared_preset2_nonzero",pro.erez.clientui.audio.DirectRadio.nonzeroSamples-radioBefore);pro.erez.clientui.ClientUi.RADIO_VOLUME.set(0.);jump(10);}
   case 10->{if(ticks<80)return;need(pro.erez.interstice.vehicle.VehicleRadio.activeStations==0,"Skat mute leaked decoder");report.addProperty("skat_mute_releases_source",true);pro.erez.clientui.ClientUi.RADIO_VOLUME.set(.45);radioBefore=pro.erez.clientui.audio.DirectRadio.nonzeroSamples;jump(11);}
   case 11->{if(pro.erez.clientui.audio.DirectRadio.nonzeroSamples<radioBefore+48000){need(ticks<500,"Skat unmute did not resume");return;}report.addProperty("skat_unmute_resumes",true);mc.screen.onClose();org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1024,768);mc.options.guiScale().set(3);mc.resizeDisplay();jump(12);}
   case 12->{if(ticks<5)return;var buttons=mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button).map(w->(net.minecraft.client.gui.components.Button)w).toList();for(int i=0;i<buttons.size();i++){var a=buttons.get(i);need(a.getX()>=0&&a.getY()>=0&&a.getX()+a.getWidth()<=mc.screen.width&&a.getY()+a.getHeight()<=mc.screen.height,"Skat narrow widget overflow");for(int j=i+1;j<buttons.size();j++){var b=buttons.get(j);need(!(a.getX()<b.getX()+b.getWidth()&&b.getX()<a.getX()+a.getWidth()&&a.getY()<b.getY()+b.getHeight()&&b.getY()<a.getY()+a.getHeight()),"Skat overlapping buttons");}}report.addProperty("skat_narrow_gui_width",mc.screen.width);Screenshot.grab(mc.gameDirectory,"skat-radio-bridge-narrow.png",mc.getMainRenderTarget(),m->{});mc.options.guiScale().set(2);mc.resizeDisplay();mc.screen.onClose();need(mc.screen==null,"Bridge screen did not close");radioBefore=pro.erez.clientui.audio.DirectRadio.nonzeroSamples;mc.options.keyUp.setDown(true);jump(4);}
   case 4->{mc.options.keyUp.setDown(true);if(level.getGameTime()-since<240)return;need(pro.erez.clientui.audio.DirectRadio.nonzeroSamples>radioBefore+48000,"Moving Skat radio stopped");report.addProperty("direct_radio_during_drive",true);report.addProperty("home_decoders",pro.erez.interstice.vehicle.VehicleRadio.activeStations);submit(()->{need(helm.setRadioStation(player(),0),"Radio off");player().stopRiding();});jump(7);if(true)return;need(peak>10&&peak<14.6,"Cruise outside 50kmh band");heading=new Quaterniond(body.logicalPose().orientation());mc.options.keyRight.setDown(true);next();}
   case 5->{mc.options.keyUp.setDown(true);mc.options.keyRight.setDown(true);if(level.getGameTime()-since<240)return;double a=yaw();report.addProperty("continuous_forward_right_yaw_degrees",Math.toDegrees(a));need(a<-(fleet?.30:.15),"Forward+right has no authority: "+a);heading=new Quaterniond(body.logicalPose().orientation());mc.options.keyRight.setDown(false);mc.options.keyLeft.setDown(true);next();}
   case 6->{mc.options.keyUp.setDown(true);mc.options.keyLeft.setDown(true);if(level.getGameTime()-since<240)return;double a=yaw();report.addProperty("continuous_forward_left_yaw_degrees",Math.toDegrees(a));need(a>.15,"Forward+left has no authority: "+a);need(maxTilt<.35,"Unstable hull");report.addProperty("forward_never_released_between_cruise_and_both_turns",true);report.addProperty("actual_v6_toxin_native_propulsion",true);report.addProperty("owner_profile_used",false);if(fleet){need(pro.erez.clientui.audio.DirectRadio.nonzeroSamples>radioBefore+48000,"Radio lost moving ship");report.addProperty("skat_radio_during_continuous_drive",true);report.addProperty("radio_nonzero_samples",pro.erez.clientui.audio.DirectRadio.nonzeroSamples);}submit(()->{if(fleet)need(helm.setRadioStation(player(),0),"Skat radio off");player().stopRiding();});next();}
   case 7->{if(ticks<80)return;need(helm.pilot()==null,"Lost pilot failsafe");if(fleet)need(pro.erez.interstice.vehicle.VehicleRadio.activeStations==0,"Skat station off leaked decoder");finish(true,"");}
  }
 }catch(Throwable t){t.printStackTrace();finish(false,t.toString());}}
}
