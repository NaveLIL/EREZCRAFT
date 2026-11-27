package pro.erez.shaderprobe;
import com.google.gson.*;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
@Mod("erez_shader_probe")
@EventBusSubscriber(modid="erez_shader_probe",value=Dist.CLIENT)
public class NativeCheck {
 static int stage,ticks;static boolean done;static CompletableFuture<?> reload;
 static JsonArray cases=new JsonArray();
 static void need(boolean v,String name){if(!v)throw new IllegalStateException(name);cases.add(name);}
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){
  if(done)return;var mc=Minecraft.getInstance();
  if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
  if(++ticks<40)return;
  try{
   need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/ntm-native-shader-"),"Owned profile");
   if(stage==0){
    need(mc.level==null,"Cold shader startup before world");
    for(String id:new String[]{"interstice","iris","colorwheel","flywheel","hbm","create","distanthorizons"})
     need(net.neoforged.fml.ModList.get().isLoaded(id),"Loaded "+id);
    var iris=Class.forName("net.irisshaders.iris.Iris");
    need("ComplementaryReimagined_r5.9.3.zip".equals(iris.getMethod("getCurrentPackName").invoke(null)),"Same enabled shader pack as reported crash");
    need(((java.util.Optional<?>)iris.getMethod("getCurrentPack").invoke(null)).isPresent(),"Actual shader pack loaded");
    iris.getMethod("reload").invoke(null);stage++;ticks=0;
   }else if(stage==1){
    need(mc.level==null,"Shader reload without world");
    reload=mc.reloadResourcePacks();stage++;ticks=0;
   }else{
    if(!reload.isDone())return;reload.join();
    need(mc.level==null,"Full resource reload without world");
    Screenshot.grab(mc.gameDirectory,"shader-startup-menu.png",mc.getMainRenderTarget(),m->{});
    var report=new JsonObject();report.addProperty("passed",true);report.addProperty("startup_shaders_enabled",true);
    report.addProperty("shader_reload_before_world",true);report.addProperty("resource_reload_before_world",true);
    report.add("cases",cases);Files.writeString(mc.gameDirectory.toPath().resolve("ntm-native-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));
    done=true;mc.stop();
   }
  }catch(Throwable e){done=true;try{Files.writeString(mc.gameDirectory.toPath().resolve("shader-failure.txt"),e.toString());}catch(Exception ignored){}e.printStackTrace();mc.stop();}
 }
}
