package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

/** Full client with DH, normal world and an observer outside the work corridors. */
@EventBusSubscriber(modid="erez_rd01_dedicated_check",value=Dist.CLIENT)
public final class Rd01FleetClient {
    static boolean started,closing,done,observer,finishedShot;static long deadline;static String pending;static int frames,follow;
    static CompletableFuture<?> task;static NativeChunkSettler.Session settling;
    static Minecraft mc(){return Minecraft.getInstance();}
    static void save(){try{Files.writeString(mc().gameDirectory.toPath().resolve("rd01-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(Rd01FleetCheck.report));}catch(Exception e){throw new RuntimeException(e);}}
    static void shot(String name){pending=name;frames=8;}
    static void camera(){task=mc().getSingleplayerServer().submit(()->{double x=0,y=0,z=0;for(var c:Rd01FleetCheck.cars){var at=c.world(0,0,0);x+=at.x/3;y+=at.y/3;z+=at.z/3;}var p=mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();double px=x+33,py=y+23,pz=z+18,dx=x-px,dy=y+2-py-p.getEyeHeight(),dz=z-12-pz;p.teleportTo(Rd01FleetCheck.level,px,py,pz,Set.of(),(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));p.getAbilities().flying=true;p.onUpdateAbilities();});}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pending!=null&&--frames<=0){Screenshot.grab(mc().gameDirectory,"rd01-"+pending+".png",mc().getMainRenderTarget(),m->{});pending=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){var mc=mc();try{
        if(done)return;
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;Rd01FleetCheck.need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/rd01-native-"),"Owned native fleet root");Files.writeString(mc.gameDirectory.toPath().resolve(".owned-rd01-fleet"),"Owned normal-world three builder check");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(19);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            if(Files.exists(mc.gameDirectory.toPath().resolve(".rd01-fleet-cold.json"))){if(!Files.exists(mc.gameDirectory.toPath().resolve("rd01-warm-validation.json")))Files.copy(mc.gameDirectory.toPath().resolve("rd01-validation.json"),mc.gameDirectory.toPath().resolve("rd01-warm-validation.json"));mc.createWorldOpenFlows().openWorld("rd01-owned-normal",()->{});return;}
            if(Files.exists(mc.gameDirectory.toPath().resolve(".rd01-inspect-only"))){mc.createWorldOpenFlows().openWorld("rd01-owned-normal",()->{});return;}
            if(Files.exists(mc.gameDirectory.toPath().resolve("saves/rd01-owned-normal"))){var latest=mc.gameDirectory.toPath().resolve("rd01-server-validation.json");if(!Files.exists(latest))latest=mc.gameDirectory.toPath().resolve("rd01-validation.json");var old=JsonParser.parseString(Files.readString(latest)).getAsJsonObject();Rd01FleetCheck.need(!old.get("passed").getAsBoolean()&&old.get("max_road_placements_per_tick").getAsInt()==0&&(old.get("error").getAsString().contains("No three natural corridors")||((old.get("error").getAsString().contains("Natural survey blocked")||(old.get("error").getAsString().contains("Natural profiles all blocked")||old.get("error").getAsString().contains("Empty nest relocation site")))||old.get("error").getAsString().contains("Automatic selection"))),"Only unworked owned fixtures may be reused");if(((old.get("error").getAsString().contains("Natural survey blocked")||(old.get("error").getAsString().contains("Natural profiles all blocked")||old.get("error").getAsString().contains("Empty nest relocation site")))||old.get("error").getAsString().contains("Automatic selection"))){var stage=mc.gameDirectory.toPath().resolve("rd01-staging-before-retry.json");if(!Files.exists(stage))Files.writeString(stage,old.toString());Files.writeString(mc.gameDirectory.toPath().resolve(".rd01-staged-retry"),"Reuse three unworked owned chassis only");}var receipt=mc.gameDirectory.toPath().resolve("rd01-initial-scout-failure.json");if(!Files.exists(receipt))Files.writeString(receipt,old.toString());mc.createWorldOpenFlows().openWorld("rd01-owned-normal",()->{});return;}
            Rd01FleetCheck.need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/rd01-owned-normal")),"Fresh normal world");mc.createWorldOpenFlows().createFreshLevel("rd01-owned-normal",new LevelSettings("RD01 three natural roads",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,true,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),mc.screen);return;}
        if(!closing)Rd01FleetCheck.need(System.nanoTime()<deadline,"Native fleet timeout");
        if(mc.screen instanceof BackupConfirmScreen&&mc.screen.getTitle().getContents() instanceof TranslatableContents t&&t.getKey().equals("selectWorld.backupQuestion.experimental"))for(var child:mc.screen.children())if(child instanceof Button b&&b.getMessage().getContents() instanceof TranslatableContents text&&text.getKey().equals("selectWorld.backupJoinSkipButton")){b.onPress();return;}
        if(mc.getSingleplayerServer()==null||mc.player==null)return;mc.mouseHandler.releaseMouse();
        if(task!=null){if(!task.isDone())return;task.join();task=null;}
        if(closing){if(pending!=null)return;if(settling.ready()||settling.failed()){Rd01FleetCheck.report.add("shutdown",settling.report());save();done=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}else task=mc.getSingleplayerServer().submit(()->settling.tick(mc.getSingleplayerServer()));return;}
        if(Rd01FleetCheck.phase>=3&&!Rd01FleetCheck.cold&&Arrays.stream(Rd01FleetCheck.cars).allMatch(Objects::nonNull)){if(!observer){observer=true;camera();return;}if(++follow%160==0&&Rd01FleetCheck.phase==5){camera();return;}if(Rd01FleetCheck.threeMoving>30&&!Files.exists(mc.gameDirectory.toPath().resolve("screenshots/rd01-three-normal-working.png"))&&pending==null)shot("three-normal-working");}
        if(Rd01FleetCheck.done){if(!finishedShot){finishedShot=true;if(Rd01FleetCheck.cars[0]!=null){camera();return;}}shot(Rd01FleetCheck.cold?"three-normal-cold":"three-normal-finished");save();settling=new NativeChunkSettler.Session("rd01-three-normal-shutdown",300);closing=true;}
    }catch(Throwable error){error.printStackTrace();Rd01FleetCheck.report.addProperty("passed",false);Rd01FleetCheck.report.addProperty("error",error.toString());Rd01FleetCheck.done=true;save();settling=new NativeChunkSettler.Session("rd01-three-normal-error-shutdown",300);closing=true;}}
}
