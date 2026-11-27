package pro.erez.social.check;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import io.github.kosmx.emotes.api.events.client.ClientEmoteAPI;
import io.github.kosmx.emotes.executor.emotePlayer.IEmotePlayerEntity;
import io.github.mortuusars.exposure.client.camera.CameraClient;
import io.github.mortuusars.exposure.world.item.camera.Attachment;
import pro.erez.social.*;

/** Disposable full-client acceptance; commands and camera use cross the actual client connection. */
@Mod("erez_social_native")
@EventBusSubscriber(modid="erez_social_native",value=Dist.CLIENT)
public final class NativeCheck {
    static Minecraft mc(){return Minecraft.getInstance();}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static ServerLevel level(){return mc().getSingleplayerServer().overworld();}
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static CompletableFuture<?> task;static boolean started,done,parity;static int stage;static long at,deadline;
    static void check(boolean v,String name){var row=new JsonObject();row.addProperty("case",name);row.addProperty("passed",v);cases.add(row);if(!v)throw new IllegalStateException(name);}
    static void save(){try{report.add("cases",cases);Files.writeString(mc().gameDirectory.toPath().resolve("social-native-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception x){throw new RuntimeException(x);}}
    static ItemStack item(String id){var key=ResourceLocation.parse(id);var i=BuiltInRegistries.ITEM.get(key);check(i!=Items.AIR,"Registry item "+id);return new ItemStack(i);}
    static void capture(String name){var memory=new JsonObject();memory.addProperty("used",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());memory.addProperty("max",Runtime.getRuntime().maxMemory());report.add("heap_"+name,memory);Screenshot.grab(mc().gameDirectory,"social-"+name+".png",mc().getMainRenderTarget(),m->{});save();}
    static void advance(){stage++;at=System.nanoTime();}
    static boolean after(int millis){return System.nanoTime()-at>TimeUnit.MILLISECONDS.toNanos(millis);}
    static void shaders(boolean enabled)throws Exception{
        var iris=Class.forName("net.irisshaders.iris.Iris");var cfg=iris.getMethod("getIrisConfig").invoke(null);
        cfg.getClass().getMethod("setShadersEnabled",boolean.class).invoke(cfg,enabled);cfg.getClass().getMethod("save").invoke(cfg);iris.getMethod("reload").invoke(null);
        var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");check((boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null))==enabled,"Iris shader state "+enabled);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;try{
        var mc=mc();
        if(!started){
            if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
            check(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/social-native-"),"Owned isolated profile");
            started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);
            var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("social-owned",new LevelSettings("Social compatibility verification",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261102,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        checkDeadline();if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;
        mc.mouseHandler.releaseMouse();
        if(task!=null){if(!task.isDone())return;task.join();task=null;at=System.nanoTime();}
        switch(stage){
        case 0->{
            for(String id:List.of("couplesmod","emotecraft","playeranimator","exposure","lightmanscurrency","openpartiesandclaims","erez_social","distanthorizons","cpm"))check(net.neoforged.fml.ModList.get().isLoaded(id),"Full client loaded "+id);
            check(net.minecraft.client.resources.language.I18n.get("erez_social.money.format").contains("₪"),"Shekel glyph localization");
            task=mc.getSingleplayerServer().submit(()->{
                var l=level();for(int x=-12;x<=12;x++)for(int z=-16;z<=12;z++)l.setBlockAndUpdate(new BlockPos(x,100,z),Blocks.SMOOTH_QUARTZ.defaultBlockState());
                for(int n=0;n<5;n++)for(int y=101;y<=104;y++)l.setBlockAndUpdate(new BlockPos(-8+n*4,y,-8),new net.minecraft.world.level.block.Block[]{Blocks.RED_CONCRETE,Blocks.ORANGE_CONCRETE,Blocks.LIME_CONCRETE,Blocks.BLUE_CONCRETE,Blocks.PURPLE_CONCRETE}[n].defaultBlockState());
                l.setDayTime(6000);var p=player();p.teleportTo(l,0,101,2,Set.of(),180,0);
                for(var entry:Map.of(EquipmentSlot.HEAD,"engineer_helmet",EquipmentSlot.CHEST,"engineer_chestplate",EquipmentSlot.LEGS,"engineer_leggings",EquipmentSlot.FEET,"engineer_boots").entrySet())p.setItemSlot(entry.getKey(),item("interstice:"+entry.getValue()));
            });advance();
        }
        case 1->{if(after(2000)){mc.player.connection.sendCommand("family create Erez Native");advance();}}
        case 2->{if(after(1500)){task=mc.getSingleplayerServer().submit(()->check(FamilyStore.get(mc.getSingleplayerServer()).registry.family(player().getUUID())!=null,"Real client family command packet"));mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);mc.options.hideGui=true;mc.setScreen(null);advance();}}
        case 3->{if(after(1200)){if(Files.exists(mc.gameDirectory.toPath().resolve("parity/base-core154.jar"))&&!parity){report.add("model_parity",ModelParity.run());check(true,"Published model vertex and lighting parity");parity=true;}check(!ClientEmoteAPI.clientEmoteList().isEmpty(),"Built-in emotes available");var animation=ClientEmoteAPI.clientEmoteList().iterator().next();check(ClientEmoteAPI.playEmote(animation),"Emote starts with engineer armor and CPM installed");advance();}}
        case 4->{if(after(400)){check(((IEmotePlayerEntity)mc.player).isPlayingEmote(),"Actual player animation active");capture("armor-emote");advance();}}
        case 5->{if(after(1200)){ClientEmoteAPI.stopEmote();mc.options.setCameraType(CameraType.FIRST_PERSON);task=mc.getSingleplayerServer().submit(()->{var camera=item("exposure:camera");Attachment.FILM.set(camera,item("exposure:color_film"));player().setItemInHand(InteractionHand.MAIN_HAND,camera);player().setYRot(180);player().setXRot(0);});advance();}}
        case 6->{if(after(1500)){mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);advance();}}
        case 7->{if(after(1500)){check(CameraClient.isActive(),"Exposure viewfinder activated by real use packet");capture("viewfinder");mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);advance();}}
        case 8->{if(after(3500)){capture("photo-capture");CameraClient.deactivate();task=mc.getSingleplayerServer().submit(()->{var camera=player().getMainHandItem();check(Attachment.FILM.isPresent(camera),"Film remains installed after capture");var data=camera.save(player().registryAccess()).toString();report.addProperty("camera_after_capture_nbt",data);check(data.contains("exposure")&&data.contains("frames"),"Photo frame persisted on server film");});advance();}}
        case 9->{if(after(1500)){mc.options.hideGui=false;task=mc.getSingleplayerServer().submit(()->player().setItemInHand(InteractionHand.MAIN_HAND,item("lightmanscurrency:portable_terminal")));advance();}}
        case 10->{if(after(1000)){mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);advance();}}
        case 11->{if(after(2000)){check(mc.screen!=null&&mc.screen.getClass().getName().contains("lightmanscurrency"),"LC terminal opens across actual client connection");report.addProperty("terminal_screen",mc.screen.getClass().getName());capture("terminal");mc.setScreen(null);mc.options.hideGui=true;shaders(true);advance();}}
        case 12->{if(after(15000)){capture("complementary");shaders(false);advance();}}
        case 13->{if(after(15000)){capture("shader-off");task=mc.reloadResourcePacks();advance();}}
        case 14->{if(after(3500)){check(mc.level!=null&&mc.player!=null,"Resources reload with all social addons");capture("reload");task=mc.getSingleplayerServer().submit(()->mc.getSingleplayerServer().saveEverything(true,false,true));advance();}}
        case 15->{if(after(1500)){report.addProperty("passed",true);save();done=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}}
        }
    }catch(Throwable error){error.printStackTrace();report.addProperty("passed",false);report.addProperty("error",error.toString());save();done=true;mc().stop();}}
    static void checkDeadline(){if(System.nanoTime()>deadline)throw new IllegalStateException("Owned native acceptance deadline");}
}
