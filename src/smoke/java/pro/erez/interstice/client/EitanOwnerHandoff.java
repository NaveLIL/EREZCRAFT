package pro.erez.interstice.client;

import com.google.gson.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.vehicle.*;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;

/** One-time preparation explicitly requested by the owner. Never drives, exits or closes the game. */
@EventBusSubscriber(modid=Interstice.ID,value=Dist.CLIENT)
public final class EitanOwnerHandoff {
 static final boolean ACTIVE=Boolean.getBoolean("interstice.eitanOwnerHandoff")&&System.getProperty("interstice.eitanPhase","").equals("review");
 static boolean opened,done,prepared;static int ticks;static CompletableFuture<?> work;
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){
  if(!ACTIVE||done)return;var mc=Minecraft.getInstance();var dir=mc.gameDirectory.toPath();
  try{
   if(!Files.isRegularFile(dir.resolve("eitan-owner-profile")))return;
   if(!opened&&mc.screen instanceof TitleScreen&&mc.getOverlay()==null){opened=true;mc.createWorldOpenFlows().openWorld("eitan-driving-owned",()->{});return;}
   if(!opened||SmokeWorldPrompts.advance(mc)||mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;
   if(Files.isRegularFile(dir.resolve("eitan-owner-ready.json"))){done=true;return;}
   if(work!=null&&!work.isDone())return;if(work!=null){work.join();work=null;}
   if(!prepared){
    if(++ticks<80)return;var c=EitanClient.vehicle();if(c==null)return;
    prepared=true;ticks=0;mc.options.hideGui=false;mc.options.setCameraType(CameraType.FIRST_PERSON);
    work=mc.getSingleplayerServer().submit(()->{
     var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
     if(!(p.getVehicle() instanceof EitanSeatEntity seat)||seat.seatIndex()!=0)throw new IllegalStateException("Saved driver required");
     var controller=seat.controller();if(controller==null)throw new IllegalStateException("Controller missing");
     controller.fuelTicks=Math.max(controller.fuelTicks,20*3600);controller.engine=true;controller.lights=true;
     if(controller.parking())controller.action(p,4,0);
     for(int channel=0;channel<=5;channel++)controller.mechanism(p,channel,false);
     controller.sync();var target=controller.world(-.60,2.00,-2.56);var eye=p.getEyePosition();var d=target.subtract(eye);
     float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z)),pitch=(float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z)));
     p.connection.teleport(p.getX(),p.getY(),p.getZ(),yaw,pitch);p.setYHeadRot(yaw);
    });return;
   }
   if(++ticks<100)return;var c=EitanClient.vehicle();if(c==null||!EitanCameras.matches(c)||!EitanCameras.failure.isEmpty())return;
   var out=new JsonObject();out.addProperty("ready",true);out.addProperty("geometry_sha256",EitanData.SHA256);out.addProperty("automatic_driving",false);out.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));out.addProperty("camera_captures",EitanCameras.captures);out.addProperty("fuel_seconds",c.fuelTicks/20);out.addProperty("parking",c.parking());out.addProperty("position",mc.player.position().toString());
   Files.writeString(dir.resolve("eitan-owner-ready.json"),new GsonBuilder().setPrettyPrinting().create().toJson(out));done=true;System.out.println("EITAN_OWNER_HANDOFF_READY "+out);
  }catch(Throwable e){done=true;e.printStackTrace();}
 }
 private EitanOwnerHandoff(){}
}
