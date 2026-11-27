package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

/** Bootstrap and observer for the same V6 physics check; isolated client only. */
@EventBusSubscriber(modid="erez_rd01_dedicated_check",value=Dist.CLIENT)
public final class Rd01ToxinClient {
    static boolean started,observer,closing,done;static long deadline;static String pending;static int frames;
    static CompletableFuture<?> work;static NativeChunkSettler.Session settling;
    static Minecraft mc(){return Minecraft.getInstance();}
    static void save(){try{Files.writeString(mc().gameDirectory.toPath().resolve("rd01-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(Rd01ToxinCheck.report));}catch(Exception e){throw new RuntimeException(e);}}
    static void shot(String name){pending=name;frames=8;}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pending!=null&&--frames<=0){Screenshot.grab(mc().gameDirectory,"rd01-"+pending+".png",mc().getMainRenderTarget(),m->{});pending=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){var mc=mc();try{
        if(done)return;
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;Rd01ToxinCheck.need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/rd01-native-"),"Owned native root");Files.writeString(mc.gameDirectory.toPath().resolve(".owned-rd01-probe"),"Isolated native V6 check; no owner worlds");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(13);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);if(Files.exists(mc.gameDirectory.toPath().resolve(".rd01-cold.json"))){if(!Files.exists(mc.gameDirectory.toPath().resolve("rd01-warm-validation.json")))Files.copy(mc.gameDirectory.toPath().resolve("rd01-validation.json"),mc.gameDirectory.toPath().resolve("rd01-warm-validation.json"));mc.createWorldOpenFlows().openWorld("rd01-owned-v6",()->{});return;}Rd01ToxinCheck.need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/rd01-owned-v6")),"Fresh V6 owned world");mc.createWorldOpenFlows().createFreshLevel("rd01-owned-v6",new LevelSettings("RD01 V6 toxin acceptance",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
        if(!closing)Rd01ToxinCheck.need(System.nanoTime()<deadline,"Native V6 timeout");
        if(mc.screen instanceof BackupConfirmScreen&&mc.screen.getTitle().getContents() instanceof TranslatableContents title&&title.getKey().equals("selectWorld.backupQuestion.experimental")){
            for(var child:mc.screen.children())if(child instanceof Button button&&button.getMessage().getContents() instanceof TranslatableContents text&&text.getKey().equals("selectWorld.backupJoinSkipButton")){button.onPress();return;}
        }
        if(mc.getSingleplayerServer()==null||mc.player==null)return;
        if(work!=null){if(!work.isDone())return;work.join();work=null;}
        if(closing){if(pending!=null)return;if(settling.ready()||settling.failed()){Rd01ToxinCheck.report.add("shutdown",settling.report());save();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}else work=mc.getSingleplayerServer().submit(()->settling.tick(mc.getSingleplayerServer()));return;}
        Rd01ToxinCheck.need(System.nanoTime()<deadline,"Native V6 timeout");mc.mouseHandler.releaseMouse();
        if(!observer&&Rd01ToxinCheck.c!=null){observer=true;work=mc.getSingleplayerServer().submit(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();var level=Rd01ToxinCheck.level;level.setDayTime(6000);p.teleportTo(level,Rd01ToxinCheck.X+11,Rd01ToxinCheck.sea+9,-15,Set.of(),90,27);p.getAbilities().flying=true;p.onUpdateAbilities();});return;}
        if(Rd01ToxinCheck.phase==5&&Rd01ToxinCheck.c.prepared>=28&&pending==null&&!Files.exists(mc.gameDirectory.toPath().resolve("screenshots/rd01-v6-bridge-work.png")))shot("v6-bridge-work");
        if(Rd01ToxinCheck.done){shot(Rd01ToxinCheck.cold?"v6-bridge-cold":"v6-bridge-finished");save();settling=new NativeChunkSettler.Session("rd01-v6-shutdown",300);closing=true;}
    }catch(Throwable error){error.printStackTrace();Rd01ToxinCheck.report.addProperty("passed",false);Rd01ToxinCheck.report.addProperty("error",error.toString());Rd01ToxinCheck.done=true;save();settling=new NativeChunkSettler.Session("rd01-v6-error-shutdown",300);closing=true;}}
}
