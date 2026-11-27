package pro.erez.ntmprobe;
import com.google.gson.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="erez_ntm_network",value=Dist.CLIENT)
public final class NativeNetworkCheck {
 static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
 static boolean started,done;static int stage,rodSlot;static long at,deadline;
 static Minecraft mc(){return Minecraft.getInstance();}
 static void need(boolean ok,String name){var r=new JsonObject();r.addProperty("name",name);r.addProperty("passed",ok);cases.add(r);if(!ok)throw new IllegalStateException(name);}
 static void next(){stage++;at=System.nanoTime();}static boolean after(long ms){return System.nanoTime()-at>ms*1_000_000L;}
 static void save()throws Exception{report.add("cases",cases);Files.writeString(mc().gameDirectory.toPath().resolve("ntm-native-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}
 static void capture(String n){Screenshot.grab(mc().gameDirectory,"network-"+n+".png",mc().getMainRenderTarget(),m->{});}
 static void use(BlockPos p){mc().gameMode.useItemOn(mc().player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),Direction.NORTH,p,false));}
 @SubscribeEvent public static void tick(ClientTickEvent.Post e){if(done)return;try{var mc=mc();
  if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;var root=mc.gameDirectory.toPath();need(root.toString().replace('\\','/').contains("/.verification/ntm-native-")&&Files.isRegularFile(root.resolve(".owned-ntm-native")),"Owned native network profile");String address=Files.readString(root.resolve(".ntm-network-address")).trim();need(address.equals("127.0.0.1:26749"),"Only owned loopback SSH tunnel");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(8);mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);var data=new ServerData("Owned NTM network acceptance",address,ServerData.Type.OTHER);ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString(address),data,false,null);at=System.nanoTime();return;}
  if(System.nanoTime()>deadline)throw new IllegalStateException("Native TCP deadline stage "+stage+" screen "+(mc.screen==null?null:mc.screen.getClass().getName()));
  if(mc.screen instanceof DisconnectedScreen screen)throw new IllegalStateException("Dedicated connection rejected: "+screen.getNarrationMessage().getString());
  if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();
  switch(stage){
   case 0->{if(!after(8000)||mc.level.getBlockEntity(new BlockPos(0,101,0))==null)return;need(mc.getSingleplayerServer()==null&&!mc.player.connection.getConnection().isMemoryConnection(),"Actual remote dedicated TCP connection");need(mc.player.connection.getConnectionType().toString().contains("NEOFORGE"),"Actual NeoForge configuration handshake");report.addProperty("connection_type",mc.player.connection.getConnectionType().toString());need(mc.level.getBlockEntity(new BlockPos(0,101,0)) instanceof com.hbm.blockentity.machine.BlockEntityReactorZirnox,"Dedicated NTM chunk and block entity decoded");mc.setScreen(null);use(new BlockPos(0,101,0));next();}
   case 1->{if(!after(1800))return;need(mc.screen!=null&&mc.screen.getClass().getName().startsWith("com.hbm."),"Dedicated reactor menu decoded and rendered");report.addProperty("reactor_screen",mc.screen.getClass().getName());rodSlot=-1;for(var slot:mc.player.containerMenu.slots)if(BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString().equals("hbm:rod_zirnox_natural_uranium_fuel")){rodSlot=slot.index;break;}need(rodSlot>=0,"Server fuel inventory synced to client");capture("reactor");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,rodSlot,0,ClickType.PICKUP,mc.player);next();}
   case 2->{if(!after(700))return;need(!mc.player.containerMenu.getCarried().isEmpty(),"Fuel pickup acknowledged over TCP");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,rodSlot,0,ClickType.PICKUP,mc.player);next();}
   case 3->{if(!after(700))return;need(mc.player.containerMenu.getCarried().isEmpty(),"Fuel return acknowledged over TCP");mc.player.closeContainer();mc.player.connection.sendCommand("erez_ntm_network shredder");next();}
   case 4->{if(after(1800)&&Math.abs(mc.player.getX()-10)<1){use(new BlockPos(10,101,0));next();}}
   case 5->{if(!after(1800))return;need(mc.screen!=null&&mc.screen.getClass().getName().startsWith("com.hbm."),"Dedicated shredder menu decoded and rendered");report.addProperty("shredder_screen",mc.screen.getClass().getName());need(mc.player.containerMenu.slots.stream().anyMatch(s->s.getItem().is(net.minecraft.world.item.Items.SUGAR)),"Real dedicated recipe output synced to menu");capture("shredder");mc.player.closeContainer();mc.player.connection.sendCommand("erez_ntm_network done");next();}
   case 6->{if(!after(1000))return;report.addProperty("passed",true);report.addProperty("dedicated_tcp",true);report.addProperty("heap_max",Runtime.getRuntime().maxMemory());report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));save();done=true;mc.getConnection().getConnection().disconnect(net.minecraft.network.chat.Component.literal("Owned network check complete"));mc.stop();}
  }
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());try{save();}catch(Exception ignored){}done=true;mc().stop();}}
}
