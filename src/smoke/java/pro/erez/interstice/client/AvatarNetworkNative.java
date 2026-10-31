package pro.erez.interstice.client;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pro.erez.interstice.Interstice;
import pro.erez.avatar.AvatarCompatibility;

@EventBusSubscriber(modid=Interstice.ID,value=Dist.CLIENT)
public final class AvatarNetworkNative {
    static final boolean ACTIVE=System.getProperty("interstice.studioSmoke","").equals("avatarnetwork");static final JsonObject REPORT=new JsonObject();static boolean started,done;static int phase,ticks,quiet;static long deadline;
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,"avatar-tcp-"+name+".png",mc.getMainRenderTarget(),m->{});}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){if(!ACTIVE)return;var mc=Minecraft.getInstance();try{
        if(done){if(mc.level==null&&++quiet>30)mc.stop();return;}
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(Files.readString(mc.gameDirectory.toPath().resolve("avatar-owned-profile")).trim().equals("kizya-pk03-disposable"),"Owned client marker");started=true;deadline=System.nanoTime()+600_000_000_000L;ConnectScreen.startConnecting(new TitleScreen(),mc,ServerAddress.parseString("127.0.0.1:25577"),new ServerData("Avatar isolated TCP","127.0.0.1:25577",ServerData.Type.OTHER),false,null);return;}
        need(System.nanoTime()<deadline,"Avatar TCP deadline at "+phase);if(mc.screen instanceof DisconnectedScreen){String why=mc.screen.getNarrationMessage().getString();for(var f:DisconnectedScreen.class.getDeclaredFields()){f.setAccessible(true);Object value=f.get(mc.screen);if(value instanceof net.minecraft.network.chat.Component c)why+=" / "+f.getName()+": "+c.getString();else if(f.getName().equals("details"))why+=" / "+value;}throw new IllegalStateException(why);}if(mc.player==null||mc.level==null)return;need(mc.getSingleplayerServer()==null,"Dedicated TCP required");mc.mouseHandler.releaseMouse();mc.options.hideGui=true;mc.player.setYRot(0);mc.player.setXRot(0);KeyMapping.releaseAll();
        var actor=mc.level.getPlayerByUUID(AvatarCompatibility.KIZYA);if(actor==null){need(++ticks<500,"Assigned test actor not tracked");return;}
        var loader=com.tom.cpm.shared.MinecraftClientAccess.get().getDefinitionLoader();var loaded=loader.getLoadedPlayer(actor.getGameProfile());var model=loaded==null?null:loaded.getModelDefinition();if(model==null||!model.doRender()){need(++ticks<600,"Automatic server model not rendered");return;}
        need(Arrays.equals(AvatarCompatibility.MODEL,loader.getModel(actor.getGameProfile())),"Model bytes received over TCP differ");
        if(phase==0){if(++ticks<80)return;REPORT.addProperty("automatic_model_received_tcp",true);REPORT.addProperty("model_payload_bytes",AvatarCompatibility.MODEL.length);REPORT.addProperty("slim",actor instanceof net.minecraft.client.player.AbstractClientPlayer p&&p.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM);shot(mc,"front");mc.getConnection().sendCommand("avatarprobe walk");phase=1;ticks=0;}
        else if(phase==1){if(++ticks<70)return;shot(mc,"walk");mc.getConnection().sendCommand("avatarprobe crouch");phase=2;ticks=0;}
        else if(phase==2){if(++ticks<40)return;need(actor.isCrouching(),"Crouch state not synchronized");shot(mc,"crouch");mc.getConnection().sendCommand("avatarprobe armor");phase=3;ticks=0;}
        else if(phase==3){if(++ticks<60)return;need(!actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),"Armor not synchronized");shot(mc,"armor");REPORT.addProperty("armor_rendered",true);mc.getConnection().sendCommand("avatarprobe elytra");phase=4;ticks=0;}
        else if(phase==4){if(++ticks<60)return;need(actor.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA),"Elytra not synchronized");shot(mc,"elytra");mc.getConnection().sendCommand("avatarprobe bare");phase=5;ticks=0;}
        else if(phase==5){if(++ticks<60)return;mc.delayTextureReload();phase=6;ticks=0;}
        else if(phase==6){if(mc.getOverlay()!=null||++ticks<80)return;shot(mc,"resource-reload");REPORT.addProperty("resource_reload_passed",true);var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");boolean shaders=(boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));need(shaders==Boolean.getBoolean("interstice.vehicleShaders"),"Unexpected shader mode");REPORT.addProperty("shaders",shaders);mc.getConnection().sendCommand("avatarprobe back");phase=7;ticks=0;}
        else if(phase==7){if(++ticks<60)return;shot(mc,"back");mc.getConnection().sendCommand("avatarprobe done");finish(mc,true,"");}
    }catch(Throwable t){t.printStackTrace();finish(mc,false,t.toString());}}
    static void finish(Minecraft mc,boolean pass,String error){done=true;REPORT.addProperty("passed",pass);REPORT.addProperty("error",error);REPORT.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));REPORT.addProperty("owner_profile_used",false);REPORT.addProperty("real_kizya_login",false);try{Files.writeString(mc.gameDirectory.toPath().resolve("avatar-network-client.json"),new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));}catch(Exception e){throw new IllegalStateException(e);}if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());}
}
