package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.blockentity.bomb.BlockEntityNukeBoy;
import com.hbm.blocks.ModBlocks;
import com.hbm.interfaces.IBomb.BombReturnCode;
import com.hbm.entity.effect.EntityFalloutRain;
import com.hbm.entity.effect.EntityNukeTorex;
import com.hbm.entity.logic.EntityNukeExplosionMK5;
import com.hbm.items.ModItems;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.Duration;
import jdk.jfr.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;

/** Actual normal bomb block, components, visual effects and complete fallout. */
@Mod("erez_ntm_blast_native")
@EventBusSubscriber(modid="erez_ntm_blast_native",value=Dist.CLIENT)
public final class NativeBlastCheck {
 static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
 static final List<Double> frames=new ArrayList<>();static final List<EntityFalloutRain> rains=new ArrayList<>();
 static CompletableFuture<?> task;static boolean started,done,measure,sawFx,sawShaderFx,sawSodiumFx,sawLogic,detonated;static int stage,quiet;
 static long deadline,at,lastFrame;static BlockPos bomb;static EntityNukeExplosionMK5 logic;static int round;
 static Recording recording;static FrameInterval frameInterval;
 @Name("erez.NtmFrameInterval") @Label("Actual interval between displayed frames")
 static final class FrameInterval extends Event {int round;int stage;}
 static String prefix(){return round==0?"first_":"repeat_";}
 static void profile()throws Exception{if(recording!=null)return;recording=new Recording(Configuration.getConfiguration("profile"));recording.setMaxSize(128L*1024*1024);recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(5));recording.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(50));recording.enable("erez.NtmFrameInterval").withThreshold(Duration.ofMillis(100));recording.start();}
 static Minecraft mc(){return Minecraft.getInstance();}static ServerLevel level(){return mc().getSingleplayerServer().overworld();}
 static void need(boolean v,String name){var row=new JsonObject();row.addProperty("name",name);row.addProperty("passed",v);cases.add(row);if(!v)throw new IllegalStateException(name);}
 static void save()throws Exception{report.add("cases",cases);Files.writeString(mc().gameDirectory.toPath().resolve("ntm-native-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}
 static void next(){stage++;at=System.nanoTime();}static boolean after(int ms){return System.nanoTime()-at>ms*1_000_000L;}
 static void capture(String name){Screenshot.grab(mc().gameDirectory,"blast-"+prefix()+name+".png",mc().getMainRenderTarget(),m->{});}
 static void begin(){frames.clear();lastFrame=0;measure=true;}
 static void end(String name){measure=false;need(frames.size()>30,"Measured real frames "+name);var sorted=new ArrayList<>(frames);Collections.sort(sorted);var row=new JsonObject();row.addProperty("frames",sorted.size());row.addProperty("p50_ms",sorted.get(sorted.size()/2));row.addProperty("p95_ms",sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*.95))));row.addProperty("p99_ms",sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*.99))));row.addProperty("max_ms",sorted.getLast());report.add(prefix()+name,row);}
 static void shaders(boolean on)throws Exception{var iris=Class.forName("net.irisshaders.iris.Iris");var cfg=iris.getMethod("getIrisConfig").invoke(null);cfg.getClass().getMethod("setShadersEnabled",boolean.class).invoke(cfg,on);cfg.getClass().getMethod("save").invoke(cfg);iris.getMethod("reload").invoke(null);need(shaderState()==on,"Actual shader state "+on);}
 static boolean shaderState()throws Exception{var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");return (boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));}
 @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(recording!=null){if(frameInterval!=null){frameInterval.end();frameInterval.commit();}frameInterval=new FrameInterval();frameInterval.round=round;frameInterval.stage=stage;frameInterval.begin();}if(!measure)return;long now=System.nanoTime();if(lastFrame!=0)frames.add((now-lastFrame)/1e6);lastFrame=now;}
 static Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;try{
  var mc=mc();
  if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/ntm-native-"),"Owned synthetic blast profile");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);mc.createWorldOpenFlows().createFreshLevel("blast-owned",new LevelSettings("NTM actual bomb visual test",GameType.SPECTATOR,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261105,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
  needDeadline();if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();mc.setScreen(null);
  if(task!=null){if(!task.isDone())return;task.join();task=null;at=System.nanoTime();}
  if(detonated){for(var e:mc.level.entitiesForRendering())if(e instanceof EntityNukeTorex&&!e.isRemoved()){sawFx=true;if(shaderState())sawShaderFx=true;else sawSodiumFx=true;}}
  switch(stage){
   case 0->{task=mc.getSingleplayerServer().submit(()->{var l=level();int x=round*512;int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,0);bomb=new BlockPos(x,y,0);l.setBlockAndUpdate(bomb,ModBlocks.NUKE_BOY.get().defaultBlockState());need(l.getBlockEntity(bomb) instanceof BlockEntityNukeBoy,"Real normal Little Boy block entity");need(ModBlocks.NUKE_BOY.get().explode(l,bomb,null)==BombReturnCode.ERROR_MISSING_COMPONENT,"Unloaded bomb refuses detonation");var b=(BlockEntityNukeBoy)l.getBlockEntity(bomb);var parts=List.of(ModItems.BOY_SHIELDING.get(),ModItems.BOY_TARGET.get(),ModItems.BOY_BULLET.get(),ModItems.BOY_PROPELLANT.get(),ModItems.BOY_IGNITER.get());for(int i=0;i<parts.size();i++)b.setItem(i,new ItemStack(parts.get(i)));need(b.isReady()&&b.yield()==120,"All original bomb components give default radius120");var p=l.getServer().getPlayerList().getPlayers().getFirst();p.teleportTo(l,x,y+45,-64,Set.of(),0,14);l.setDayTime(6000);});next();}
   case 1->{if(after(10000)){shaders(true);next();}}
   case 2->{if(after(8000)){profile();capture("before");begin();next();}}
   case 3->{if(after(6000)){end("baseline_complementary");begin();task=mc.getSingleplayerServer().submit(()->{need(ModBlocks.NUKE_BOY.get().explode(level(),bomb,null)==BombReturnCode.DETONATED,"Original armed bomb detonation pathway");for(var e:level().getAllEntities())if(e instanceof EntityNukeExplosionMK5 b){logic=b;sawLogic=true;}need(sawLogic,"Original block spawns actual MK5 computation");});detonated=true;next();}}
   case 4->{if(after(8000)){end("explosion_complementary");need(sawShaderFx,"Actual cloud and particles tracked with Complementary");capture("complementary");shaders(false);begin();next();}}
   case 5->{if(after(10000)){end("explosion_sodium");need(sawSodiumFx&&sawFx,"Actual cloud and particles tracked without shaders");capture("sodium");next();}}
   case 6->{task=mc.getSingleplayerServer().submit(()->{long alive=0;for(var e:level().getAllEntities()){if(e instanceof EntityFalloutRain r){if(!rains.contains(r))rains.add(r);if(!e.isRemoved())alive++;}if(e instanceof EntityNukeExplosionMK5&&!e.isRemoved())alive++;}quiet=alive==0&&logic!=null&&logic.isRemoved()?quiet+1:0;});next();}
   case 7->{if(quiet<60){stage=6;break;}need(rains.size()==1,"One original fallout job observed");for(var r:rains)need(r.isRemoved()&&((Number)field(r,"pendingChunks")).intValue()==0&&field(r,"failure")==null,"All fallout chunks finish without asynchronous failure");var f=com.hbm.handler.threading.BombForkJoinPool.class.getDeclaredField("refs");f.setAccessible(true);need(f.getInt(null)==0,"All nuclear worker references released");capture("completed");need(!Files.readString(mc.gameDirectory.toPath().resolve("logs/latest.log")).contains("CCL has caught an exception whilst rendering a block"),"No swallowed block rendering error");if(round==0){round=1;stage=0;quiet=0;rains.clear();logic=null;detonated=sawFx=sawShaderFx=sawSodiumFx=sawLogic=false;save();break;}recording.stop();recording.dump(mc.gameDirectory.toPath().resolve("ntm-blast-profile.jfr"));recording.close();report.addProperty("passed",true);report.addProperty("actual_bomb_radius",120);report.addProperty("actual_bombs",2);report.addProperty("full_fallout_completed",true);report.addProperty("heap_max",Runtime.getRuntime().maxMemory());report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));save();done=true;mc.stop();}
  }
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());try{save();}catch(Exception ignored){}done=true;mc().stop();}}
 static void needDeadline(){if(System.nanoTime()>deadline)throw new IllegalStateException("Native actual bomb deadline stage "+stage);}
}
