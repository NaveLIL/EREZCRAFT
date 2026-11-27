package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import jdk.jfr.Recording;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.opengl.*;
import pro.erez.interstice.vehicle.*;

/** Same camera, floor, settings and 8s sample window; no owner worlds or accounts. */
@Mod("erez_render_bench")
@EventBusSubscriber(modid="erez_render_bench",value=Dist.CLIENT)
public final class RenderShaderCheck {
    static final String[] STAGES={"empty_before","eitan3_shaders","empty_between","hummer3_shaders","empty_rd","rd013_shaders","empty_after"};
    static final JsonObject report=new JsonObject();static final JsonArray results=new JsonArray();
    static boolean started,finished,sampling;static int stage=-1;static long deadline,phaseAt,lastFrame;static CompletableFuture<?> task;static final List<UUID> bodies=new ArrayList<>();
    static final ArrayList<Double> frames=new ArrayList<>(),gpu=new ArrayList<>();static Recording recording;
    static final int[] queries=new int[32];static final boolean[] pending=new boolean[16];static int cursor,active=-1;
    static Minecraft mc(){return Minecraft.getInstance();}static ServerLevel level(){return mc().getSingleplayerServer().overworld();}
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static void save(){try{report.add("samples",results);Files.writeString(mc().gameDirectory.toPath().resolve("renderbench-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static double percentile(ArrayList<Double> values,double p){if(values.isEmpty())return -1;var a=new ArrayList<>(values);Collections.sort(a);return a.get((int)((a.size()-1)*p));}
    static void finishSample()throws Exception{
        sampling=false;recording.stop();recording.dump(mc().gameDirectory.toPath().resolve("render-"+STAGES[stage]+".jfr"));recording.close();recording=null;
        var row=new JsonObject();row.addProperty("stage",STAGES[stage]);row.addProperty("frames",frames.size());row.addProperty("frame_p50_ms",percentile(frames,.5));row.addProperty("frame_p95_ms",percentile(frames,.95));row.addProperty("frame_p99_ms",percentile(frames,.99));row.addProperty("gpu_samples",gpu.size());row.addProperty("gpu_p50_ms",percentile(gpu,.5));row.addProperty("gpu_p95_ms",percentile(gpu,.95));try{var c=Class.forName("pro.erez.interstice.client.VehicleQuadBatch");row.addProperty("fast_draws",c.getField("fastDraws").getLong(null));row.addProperty("fallback_draws",c.getField("fallbackDraws").getLong(null));}catch(ClassNotFoundException baseline){}try{var c=Class.forName("pro.erez.interstice.client.VehicleQuadBatch");row.addProperty("shader_draws",c.getField("shaderDraws").getLong(null));}catch(NoSuchFieldException baseline){}results.add(row);need(frames.size()>30,"Enough actual frames");save();
    }
    static void next(){stage++;phaseAt=0;lastFrame=0;if(stage==STAGES.length)return;
        var server=mc().getSingleplayerServer();task=server.submit(()->{
            var p=server.getPlayerList().getPlayers().getFirst();p.stopRiding();p.getAbilities().flying=true;p.onUpdateAbilities();
            for(var id:bodies)server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"sable remove "+id);bodies.clear();int centre=stage<3?0:stage<5?-32:-64;
            for(int x=-15;x<=15;x++)for(int z=-12;z<=12;z++){level().getChunkAt(new BlockPos(x,100,z+centre));level().setBlock(new BlockPos(x,100,z+centre),Blocks.STONE.defaultBlockState(),3);}
            p.teleportTo(level(),18,108,21+centre,Set.of(),140,15);level().setDayTime(6000);
            CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
            if(stage==1||stage==3||stage==5)for(int x:new int[]{0,-8,8}){var at=new BlockPos(x,102,centre);chain=chain.thenCompose(v->(stage==1?EitanAssembly.create(level(),at,p.getUUID()):stage==3?HummerAssembly.create(level(),at,p.getUUID()):Rd01Assembly.create(level(),at,p.getUUID())).thenAccept(bdy->bodies.add(bdy.getUniqueId())));}
            return chain;
        }).thenCompose(v->v);
    }

    @SubscribeEvent public static void pre(RenderFrameEvent.Pre e){if(!sampling)return;
        if(queries[0]==0)for(int i=0;i<queries.length;i++)queries[i]=GL15.glGenQueries();
        active=-1;
        for(int i=0;i<16;i++)if(pending[i]&&GL15.glGetQueryObjecti(queries[i*2+1],GL15.GL_QUERY_RESULT_AVAILABLE)!=0){double dt=(GL33.glGetQueryObjectui64(queries[i*2+1],GL15.GL_QUERY_RESULT)-GL33.glGetQueryObjectui64(queries[i*2],GL15.GL_QUERY_RESULT))/1e6;gpu.add(dt);pending[i]=false;}
        if(!pending[cursor]){active=cursor;GL33.glQueryCounter(queries[active*2],GL33.GL_TIMESTAMP);}
    }
    @SubscribeEvent public static void post(RenderFrameEvent.Post e){if(!sampling)return;long now=System.nanoTime();if(lastFrame!=0)frames.add((now-lastFrame)/1e6);lastFrame=now;
        if(active>=0){GL33.glQueryCounter(queries[active*2+1],GL33.GL_TIMESTAMP);pending[active]=true;cursor=(active+1)%16;active=-1;}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(finished)return;var mc=mc();try{
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/renderbench-native-"),"Owned benchmark profile");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("bench-owned",new LevelSettings("Vehicle render benchmark",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        need(System.nanoTime()<deadline,"Render benchmark deadline");if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();mc.setScreen(null);mc.player.setYRot(140);mc.player.setXRot(15);
        if(task!=null){if(!task.isDone())return;task.join();task=null;phaseAt=System.nanoTime();}
        if(stage==-1){var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,true);config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");need((boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)),"Real shader pack required");report.addProperty("shaders",true);try{var check=Class.forName("pro.erez.launcher.ocean.ShaderVertexCheck");report.add("shader_vertex_parity",(JsonObject)check.getMethod("run").invoke(null));}catch(ClassNotFoundException baseline){}try{var check=Class.forName("pro.erez.launcher.ocean.VertexBatchCheck");report.add("vertex_parity",(JsonObject)check.getMethod("run").invoke(null));}catch(ClassNotFoundException baseline){}report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("window","1280x800");report.addProperty("fov",mc.options.fov().get());report.addProperty("render_distance",mc.options.renderDistance().get());report.addProperty("vsync",mc.options.enableVsync().get());report.addProperty("max_fps",mc.options.framerateLimit().get());next();return;}
        if(stage==STAGES.length){try{var c=Class.forName("pro.erez.interstice.client.VehicleQuadBatch");report.addProperty("first_fallback",(String)c.getField("firstFallback").get(null));need(c.getField("fallbackDraws").getLong(null)>0||c.getField("shaderDraws").getLong(null)>0,"Shader route was not exercised");}catch(ClassNotFoundException baseline){}report.addProperty("passed",true);save();finished=true;for(int q:queries)if(q!=0)GL15.glDeleteQueries(q);mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();return;}
        long elapsed=System.nanoTime()-phaseAt;
        if(!sampling&&elapsed>TimeUnit.SECONDS.toNanos(5)){frames.clear();gpu.clear();Arrays.fill(pending,false);lastFrame=0;recording=new Recording();recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(2));recording.enable("jdk.GarbageCollection");recording.start();sampling=true;}
        if(sampling&&elapsed>TimeUnit.SECONDS.toNanos(13)){finishSample();Screenshot.grab(mc.gameDirectory,"bench-"+STAGES[stage]+".png",mc.getMainRenderTarget(),m->{});next();}
    }catch(Throwable t){t.printStackTrace();sampling=false;if(recording!=null)recording.close();report.addProperty("passed",false);report.addProperty("error",t.toString());save();finished=true;mc.stop();}}
}
