package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.blocks.multiblock.*;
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
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** Disposable actual client, including DH, Sodium, Iris, existing mods and NTM. */
@Mod("erez_ntm_native")
@EventBusSubscriber(modid="erez_ntm_native",value=Dist.CLIENT)
public final class NativeCheck {
    static final JsonObject report=new JsonObject();
    static final JsonArray cases=new JsonArray();
    static CompletableFuture<?> task;
    static boolean started,done,measure,cold;
    static int stage;
    static long at,deadline,lastFrame;
    static final List<Double> frames=new ArrayList<>();
    static Minecraft mc(){return Minecraft.getInstance();}
    static ServerLevel level(){return mc().getSingleplayerServer().overworld();}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void need(boolean value,String name){var row=new JsonObject();row.addProperty("name",name);row.addProperty("passed",value);cases.add(row);if(!value)throw new IllegalStateException(name);}
    static void save(){try{report.add("cases",cases);Files.writeString(mc().gameDirectory.toPath().resolve("ntm-native-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void capture(String name){Screenshot.grab(mc().gameDirectory,"ntm-"+name+".png",mc().getMainRenderTarget(),m->{});save();}
    static boolean after(int millis){return System.nanoTime()-at>TimeUnit.MILLISECONDS.toNanos(millis);}
    static void next(){stage++;at=System.nanoTime();}
    static void shaders(boolean enabled)throws Exception{
        var iris=Class.forName("net.irisshaders.iris.Iris");var cfg=iris.getMethod("getIrisConfig").invoke(null);
        cfg.getClass().getMethod("setShadersEnabled",boolean.class).invoke(cfg,enabled);cfg.getClass().getMethod("save").invoke(cfg);iris.getMethod("reload").invoke(null);
        var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");need((boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null))==enabled,"Actual Iris state "+enabled);
    }
    static void place(BlockPos pos,String key){var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(key));need(b!=Blocks.AIR,"Block registered "+key);if(b instanceof BlockMultiblockCore core)MultiblockHandlerXR.placeAssembled(level(),pos,core,Direction.NORTH);else level().setBlockAndUpdate(pos,b.defaultBlockState());}
    static void beginFrames(){frames.clear();lastFrame=0;measure=true;}
    static void endFrames(String name){measure=false;need(frames.size()>30,"Measured actual frames "+name);var a=new ArrayList<>(frames);Collections.sort(a);var v=new JsonObject();v.addProperty("frames",a.size());v.addProperty("p50_ms",a.get(a.size()/2));v.addProperty("p95_ms",a.get(Math.min(a.size()-1,(int)(a.size()*.95))));report.add(name,v);}
    @SubscribeEvent public static void render(RenderFrameEvent.Post event){if(!measure)return;long now=System.nanoTime();if(lastFrame!=0)frames.add((now-lastFrame)/1e6);lastFrame=now;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;try{
        var mc=mc();
        if(!started){
            if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
            need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/ntm-native-"),"Owned isolated profile");
            started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);
            var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            cold=Files.exists(mc.gameDirectory.toPath().resolve(".ntm-cold"));report.addProperty("cold",cold);
            if(cold){need(Files.exists(mc.gameDirectory.toPath().resolve("saves/ntm-owned/level.dat")),"Saved owned world exists");mc.createWorldOpenFlows().openWorld("ntm-owned",()->{});return;}
            need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/ntm-owned")),"Fresh disposable world");
            mc.createWorldOpenFlows().createFreshLevel("ntm-owned",new LevelSettings("NTM isolated compatibility",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261105,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        needDeadline();if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;
        mc.mouseHandler.releaseMouse();
        if(task!=null){if(!task.isDone())return;task.join();task=null;at=System.nanoTime();}
        switch(stage){
            case 0->{
                for(String id:List.of("hbm","erez_ntm_compat","chipped","create","sable","distanthorizons","jei","iris","sodium","colorwheel","erez_social"))need(net.neoforged.fml.ModList.get().isLoaded(id),"Full native loaded "+id);
                task=mc.getSingleplayerServer().submit(()->{
                    var l=level();
                    if(cold){need(l.getBlockEntity(new BlockPos(0,101,0)) instanceof com.hbm.blockentity.machine.BlockEntityReactorZirnox,"Cold actual reactor retained");need(l.getBlockEntity(new BlockPos(10,101,0)) instanceof com.hbm.blockentity.machine.BlockEntityMachineShredder,"Cold actual shredder retained");}
                    else {for(int x=-12;x<=48;x++)for(int z=-12;z<=20;z++)l.setBlock(new BlockPos(x,100,z),Blocks.SMOOTH_STONE.defaultBlockState(),2);
                    place(new BlockPos(0,101,0),"hbm:reactor_zirnox");place(new BlockPos(10,101,0),"hbm:machine_shredder");
                    // Known upstream large-model bounds issue: exercise the actual model with our Sodium.
                    place(new BlockPos(32,101,0),"hbm:launchpad_soyuz");
                    }
                    l.setDayTime(6000);player().teleportTo(l,18,108,21,Set.of(),165,12);
                });mc.options.hideGui=true;mc.setScreen(null);next();
            }
            case 1->{if(after(12000)){capture("machines-sodium");beginFrames();next();}}
            case 2->{if(after(8000)){endFrames("machines_sodium");task=mc.getSingleplayerServer().submit(()->player().teleportTo(level(),0,102,-4,Set.of(),0,15));mc.options.hideGui=false;next();}}
            case 3->{if(after(1200)){var at=new BlockPos(0,101,0);mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.NORTH,at,false));next();}}
            case 4->{if(after(1800)){need(mc.screen!=null&&mc.screen.getClass().getName().contains("com.hbm"),"NTM reactor GUI across real client packet");report.addProperty("reactor_screen",mc.screen.getClass().getName());capture("reactor-menu");mc.setScreen(null);mc.options.hideGui=true;task=mc.getSingleplayerServer().submit(()->player().teleportTo(level(),18,108,21,Set.of(),165,12));next();}}
            case 5->{if(after(1200)){shaders(true);next();}}
            case 6->{if(after(15000)){capture("machines-complementary");beginFrames();next();}}
            case 7->{if(after(8000)){endFrames("machines_complementary");shaders(false);next();}}
            case 8->{if(after(3000)){task=mc.reloadResourcePacks();next();}}
            case 9->{if(after(5000)){capture("machines-reload");report.addProperty("passed",true);report.addProperty("owner_settings_written",false);report.addProperty("heap_max",Runtime.getRuntime().maxMemory());save();done=true;mc.stop();}}
        }
    }catch(Throwable failure){failure.printStackTrace();report.addProperty("passed",false);report.addProperty("error",failure.toString());save();done=true;mc().stop();}}
    static void needDeadline(){if(System.nanoTime()>deadline)throw new IllegalStateException("Native deadline at stage "+stage);}
}
