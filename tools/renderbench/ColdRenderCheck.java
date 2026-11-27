package pro.erez.launcher.ocean;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.interstice.client.VehicleQuadBatch;
@Mod("erez_render_bench")
@EventBusSubscriber(modid="erez_render_bench",value=Dist.CLIENT)
public final class ColdRenderCheck {
 static boolean started,done;static int phase,ticks;static long deadline;static CompletableFuture<?> task;static JsonArray saved;static final JsonObject report=new JsonObject();
 static Minecraft mc(){return Minecraft.getInstance();}
 static void need(boolean v,String why){if(!v)throw new IllegalStateException(why);}
 static void shaders(boolean on)throws Exception{var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,on);config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);}
 static boolean shadersInUse()throws Exception{var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");return (boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));}
 static void write(){try{Files.writeString(mc().gameDirectory.toPath().resolve("renderbench-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static void camera(String type){task=mc().getSingleplayerServer().submit(()->{var s=mc().getSingleplayerServer();var p=s.getPlayerList().getPlayers().getFirst();for(var r:saved){var row=r.getAsJsonObject();if(!row.get("type").getAsString().equals(type))continue;p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(s.overworld(),row.get("x").getAsDouble()+7,row.get("y").getAsDouble()+4,row.get("z").getAsDouble()+8,Set.of(),140,15);break;}});}
 @SubscribeEvent public static void tick(ClientTickEvent.Post e){if(done)return;var mc=mc();try{
  if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/renderbench-native-"),"Owned cold profile");saved=JsonParser.parseString(Files.readString(mc.gameDirectory.toPath().resolve("cold-fleet.json"))).getAsJsonArray();started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(8);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.createWorldOpenFlows().openWorld("fleet-owned",()->{});return;}
  need(System.nanoTime()<deadline,"Cold render deadline");if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();mc.setScreen(null);if(task!=null){if(!task.isDone())return;task.join();task=null;}
  ticks++;var s=mc.getSingleplayerServer();
  if(phase==0){phase=1;ticks=0;task=s.submit(()->ColdFleetState.loadChunks(s.overworld(),saved));return;}
  if(phase==1&&ticks>160){phase=2;ticks=0;task=s.submit(()->{try{ColdFleetState.verify(s.overworld(),saved);}catch(Exception x){throw new RuntimeException(x);}});report.addProperty("all_four_cold_state_checked",true);return;}
  if(phase==2){shaders(true);need(shadersInUse(),"Cold Complementary on");VehicleQuadBatch.shaderDraws=0;camera("hummer");phase=3;ticks=0;return;}
  if(phase==3&&ticks>100){need(VehicleQuadBatch.shaderDraws>0,"Cold H01 shader path");Screenshot.grab(mc.gameDirectory,"cold-hummer-shaders.png",mc.getMainRenderTarget(),m->{});report.addProperty("cold_hummer_shader",true);VehicleQuadBatch.shaderDraws=0;camera("rd01");phase=4;ticks=0;return;}
  if(phase==4&&ticks>100){need(VehicleQuadBatch.shaderDraws>0,"Cold RD01 shader path");Screenshot.grab(mc.gameDirectory,"cold-rd01-shaders.png",mc.getMainRenderTarget(),m->{});report.addProperty("cold_rd01_shader",true);shaders(false);need(!shadersInUse(),"Cold shaders off");VehicleQuadBatch.fastDraws=0;phase=5;ticks=0;return;}
  if(phase==5&&ticks>80){need(VehicleQuadBatch.fastDraws>0,"Cold fast path");phase=6;ticks=0;task=mc.reloadResourcePacks();return;}
  if(phase==6&&ticks>80){need(VehicleQuadBatch.fastDraws>0,"Reload fast path");report.addProperty("cold_reload_passed",true);report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("passed",true);write();done=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());write();done=true;mc.stop();}}
}
