package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import pro.erez.interstice.gear.FieldJournal;

@EventBusSubscriber(modid="erez_industrial_check",value=Dist.CLIENT)
public final class IndustrialClientCheck {
    static boolean started,finished;static long deadline;static int phase,ticks,shotDelay;static String shot;static CompletableFuture<?> task;static ItemStack book;
    static final JsonObject report=new JsonObject();static final JsonArray pages=new JsonArray();
    static Minecraft mc(){return Minecraft.getInstance();}
    static void save(){try{report.add("page_checks",pages);Files.writeString(mc().gameDirectory.toPath().resolve("industrial-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void pageCheck()throws Exception{
        var content=book.get(DataComponents.WRITTEN_BOOK_CONTENT);IndustrialCheck.need(content!=null&&content.pages().size()==26,"Guide with five marine pages and 26 milestones");
        for(String lang:List.of("ru_ru","en_us")){
            var json=JsonParser.parseReader(new java.io.InputStreamReader(FieldJournal.class.getResourceAsStream("/assets/interstice/lang/"+lang+".json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(String key:List.of("industrial_start","industrial_workshop","industrial_supply","industrial_safety")){
                String value=json.get("journal.interstice."+key).getAsString();int lines=mc().font.split(Component.literal(value),114).size();var row=new JsonObject();row.addProperty("lang",lang);row.addProperty("key",key);row.addProperty("lines",lines);pages.add(row);IndustrialCheck.need(lines*9<=128,"Guide page overflow "+lang+" "+key+": "+lines);
            }
        }
        report.addProperty("guide_page_count",content.pages().size());report.addProperty("milestones",FieldJournal.MILESTONES.size());
    }
    @SubscribeEvent public static void render(RenderFrameEvent.Post e){if(shot!=null&&--shotDelay<=0){Screenshot.grab(mc().gameDirectory,shot,mc().getMainRenderTarget(),m->{});shot=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(finished)return;var mc=mc();try{
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;IndustrialCheck.need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/industrial-native-"),"Owned native profile");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);mc.options.guiScale().set(2);mc.resizeDisplay();var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("industrial-owned",new LevelSettings("Industrial workshop acceptance",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        IndustrialCheck.need(System.nanoTime()<deadline,"Native industrial deadline");if(mc.player==null||mc.getSingleplayerServer()==null)return;mc.mouseHandler.releaseMouse();
        if(task!=null){if(!task.isDone())return;task.join();task=null;}
        if(phase==0){phase=1;task=mc.getSingleplayerServer().submit(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(IndustrialCheck.level,16,105,17,Set.of(),140,23);});return;}
        if(!IndustrialCheck.done)return;IndustrialCheck.need(IndustrialCheck.passed,"Machine acceptance failed: "+IndustrialCheck.report);
        if(phase==1){phase=2;task=mc.getSingleplayerServer().submit(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();book=FieldJournal.create(p);for(String key:List.of("industrial_materials","industrial_coating","industrial_supply"))IndustrialCheck.need(mc.getSingleplayerServer().getAdvancements().get(IndustrialCheck.id("trials/"+key))!=null,"Loaded milestone "+key);});return;}
        if(phase==2){pageCheck();report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("jei_loaded",net.neoforged.fml.ModList.get().isLoaded("jei"));var screen=new BookViewScreen(BookViewScreen.BookAccess.fromItem(book));mc.setScreen(screen);screen.setPage(11);shot="industrial-handbook.png";shotDelay=12;phase=3;ticks=0;return;}
        if(phase==3){if(shot!=null||++ticks<20)return;mc.setScreen(null);phase=4;task=mc.reloadResourcePacks();return;}
        if(phase==4){report.addProperty("resource_reload_passed",true);pageCheck();shot="industrial-workshop.png";shotDelay=15;phase=5;return;}
        if(phase==5&&shot==null){report.addProperty("passed",true);save();finished=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}
    }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();finished=true;mc.stop();}}
}
