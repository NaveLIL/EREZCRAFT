package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.interstice.client.VehicleQuadBatch;
import pro.erez.interstice.vehicle.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

/** Same-session A/B with three bodies, real driver input, atlas reload and Iris fallback. */
@Mod("erez_render_bench")
@EventBusSubscriber(modid="erez_render_bench",value=Dist.CLIENT)
public final class RenderFleetCheck {
    static final String[] STAGES={"empty","eitan3","hummer3_original","hummer3_batch","hummer3_reload","hummer_driver","hummer_open","hummer_closed","rd013_original","rd013_batch","rd01_driver","rd01_open","rd013_shaders","rd013_shader_off","rd013_reload"};
    static final JsonObject report=new JsonObject();static final JsonArray results=new JsonArray();
    static final List<ServerSubLevel> bodies=new ArrayList<>();static final ArrayList<Double> frames=new ArrayList<>();
    static boolean started,done,sampling,mechanismIssued;static int stage=-1;static long deadline,phaseAt,lastFrame,fastBefore,fallbackBefore,shaderBefore;static int finishing;static CompletableFuture<?> task;
    static net.minecraft.world.phys.Vec3 motionStart;static HummerController hummer;static Rd01Controller road;
    static Minecraft mc(){return Minecraft.getInstance();}static ServerLevel level(){return mc().getSingleplayerServer().overworld();}static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void need(boolean value,String why){if(!value)throw new IllegalStateException(why);}
    static void save(){try{report.add("samples",results);Files.writeString(mc().gameDirectory.toPath().resolve("renderbench-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static double percentile(double p){var a=new ArrayList<>(frames);Collections.sort(a);return a.get((int)((a.size()-1)*p));}
    static <T> T controller(ServerSubLevel body,Class<T> type){var box=body.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++){var c=level().getBlockEntity(new BlockPos(x,y,z));if(type.isInstance(c))return type.cast(c);}throw new IllegalStateException("Missing controller");}
    static String name(){return STAGES[stage];}
    static int centre(){return name().startsWith("hummer")?-32:name().startsWith("rd01")?-64:0;}
    static void camera(){var p=player();p.stopRiding();p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(level(),18,108,21+centre(),Set.of(),140,15);}
    static void serviceCamera(net.minecraft.world.phys.Vec3 at){var p=player();p.stopRiding();p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(level(),at.x,at.y,at.z,Set.of(),140,15);}
    static CompletableFuture<?> spawn(String type){
        var s=mc().getSingleplayerServer();return s.submit(()->{camera();for(var b:bodies)s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"sable remove "+b.getUniqueId());bodies.clear();
            CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
            for(int x:new int[]{0,-8,8}){var at=new BlockPos(x,102,centre());chain=chain.thenCompose(v->(type.equals("rd01")?Rd01Assembly.create(level(),at,player().getUUID()):type.equals("eitan")?EitanAssembly.create(level(),at,player().getUUID()):HummerAssembly.create(level(),at,player().getUUID())).thenAccept(bodies::add));}return chain;
        }).thenCompose(v->v);
    }
    static void shaders(boolean on)throws Exception{var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,on);config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);}
    static boolean shadersInUse()throws Exception{var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");return (boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));}
    static void next()throws Exception{stage++;lastFrame=0;phaseAt=0;mechanismIssued=false;KeyMapping.releaseAll();VehicleQuadBatch.fastDraws=VehicleQuadBatch.fallbackDraws=VehicleQuadBatch.shaderDraws=0;
        if(stage==STAGES.length)return;VehicleQuadBatch.enabled=!name().endsWith("_original");
        var s=mc().getSingleplayerServer();
        switch(name()){
            case "empty"->task=s.submit(()->{camera();for(int cx=-1;cx<=1;cx++)for(int cz=-19;cz<=1;cz++)level().setChunkForced(cx,cz,true);for(int x=-15;x<=15;x++)for(int z=-300;z<=10;z++){var p=new BlockPos(x,100,z);level().getChunkAt(p);level().setBlock(p,Blocks.STONE.defaultBlockState(),3);}level().setDayTime(6000);});
            case "eitan3"->task=spawn("eitan");
            case "hummer3_original"->task=spawn("hummer");
            case "hummer3_reload","rd013_reload"->task=mc().reloadResourcePacks().thenRun(()->{report.addProperty("reload_"+name(),true);});
            case "hummer_driver"->task=s.submit(()->{hummer=controller(bodies.getFirst(),HummerController.class);hummer.fuelTicks=60000;need(HummerSeatEntity.mount(hummer,0,player()),"Real H01 driver");motionStart=hummer.world(0,0,0);});
            case "hummer_open"->task=s.submit(()->{hummer=controller(bodies.getFirst(),HummerController.class);if(!hummer.parking())hummer.action(player(),4,0);serviceCamera(hummer.world(4,3,6));});
            case "hummer_closed"->task=s.submit(()->{hummer=controller(bodies.getFirst(),HummerController.class);for(int i=0;i<6;i++)need(hummer.mechanism(player(),i,false),"H01 close "+i);});
            case "rd013_original"->task=spawn("rd01");
            case "rd01_driver"->task=s.submit(()->{road=controller(bodies.getFirst(),Rd01Controller.class);road.fuelTicks=60000;need(Rd01SeatEntity.mount(road,0,player()),"Real RD01 driver");motionStart=road.world(0,0,0);});
            case "rd01_open"->task=s.submit(()->{road=controller(bodies.getFirst(),Rd01Controller.class);if(!road.parking())road.action(player(),4,0);serviceCamera(road.world(4,4,6));});
            case "rd013_shaders"->{task=s.submit(()->{road=controller(bodies.getFirst(),Rd01Controller.class);for(int i=0;i<4;i++)need(road.mechanism(player(),i,false),"RD01 close "+i);camera();});shaders(true);need(shadersInUse(),"Complementary actually enabled");}
            case "rd013_shader_off"->{shaders(false);need(!shadersInUse(),"Shaders actually disabled");}
            default->{}
        }
        if(task==null)phaseAt=System.nanoTime();
    }
    static void finishSample()throws Exception{
        sampling=false;need(frames.size()>30,"Too few real frames");var row=new JsonObject();row.addProperty("stage",STAGES[stage]);row.addProperty("frames",frames.size());row.addProperty("frame_p50_ms",percentile(.5));row.addProperty("frame_p95_ms",percentile(.95));row.addProperty("frame_p99_ms",percentile(.99));row.addProperty("fast_draws",VehicleQuadBatch.fastDraws-fastBefore);row.addProperty("fallback_draws",VehicleQuadBatch.fallbackDraws-fallbackBefore);row.addProperty("shader_draws",VehicleQuadBatch.shaderDraws-shaderBefore);row.addProperty("shaders",shadersInUse());
        if(name().endsWith("_original"))need(VehicleQuadBatch.fastDraws==0&&VehicleQuadBatch.fallbackDraws>0,"Original/fallback was not used");else if(name().equals("rd013_shaders"))need(VehicleQuadBatch.shaderDraws>0,"Shader path missing");else if(!name().equals("empty")&&!name().equals("eitan3"))need(VehicleQuadBatch.fastDraws>0,"Batch path missing "+STAGES[stage]);
        if(name().equals("hummer_driver")||name().equals("rd01_driver")){KeyMapping.releaseAll();double d=name().equals("hummer_driver")?hummer.world(0,0,0).distanceTo(motionStart):road.world(0,0,0).distanceTo(motionStart);row.addProperty("driven_metres",d);need(d>4,"Driver did not move "+d);}
        if(name().equals("hummer_open")||name().equals("hummer_closed"))for(float p:hummer.progress)need(name().equals("hummer_open")?p>.999:p<.001,"H01 mechanism incomplete");
        if(name().equals("rd01_open"))for(float p:road.progress)need(p>.999,"RD01 mechanism incomplete");
        results.add(row);save();Screenshot.grab(mc().gameDirectory,"fleet-"+STAGES[stage]+".png",mc().getMainRenderTarget(),m->{});next();
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(!sampling)return;long now=System.nanoTime();if(lastFrame!=0)frames.add((now-lastFrame)/1e6);lastFrame=now;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;var mc=mc();try{
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/renderbench-native-"),"Owned fleet profile");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(14);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);mc.createWorldOpenFlows().createFreshLevel("fleet-owned",new LevelSettings("Batch fleet verification",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261102,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
        need(System.nanoTime()<deadline,"Fleet deadline");if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;mc.mouseHandler.releaseMouse();mc.setScreen(null);
        if(task!=null){if(!task.isDone())return;task.join();task=null;phaseAt=System.nanoTime();}
        if(stage==-1){report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.add("vertex_parity",VertexBatchCheck.run());next();return;}
        if(stage==STAGES.length){
 if(finishing==0){finishing=1;task=mc.getSingleplayerServer().submit(()->{for(int x=-1;x<=1;x++)for(int z=-15;z<=-13;z++)level().getChunk(x,z);player().teleportTo(level(),6,108,-216,Set.of(),140,15);return HummerAssembly.create(level(),new BlockPos(0,102,-224),player().getUUID()).thenAccept(bodies::add);}).thenCompose(v->v);return;}
 if(finishing==1){finishing=2;task=mc.getSingleplayerServer().submit(()->{for(var b:bodies){var c=ColdFleetState.find(level(),b.getUniqueId().toString());if(c instanceof HummerController h){h.engine=false;h.fuelTicks=12345;h.lights=false;h.setChanged();}else if(c instanceof Rd01Controller r){r.engine=false;r.fuelTicks=23456;r.inventory.insertItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,17),false);r.setChanged();}}});return;}
 if(System.nanoTime()-phaseAt<TimeUnit.SECONDS.toNanos(6))return;
 if(finishing==2){finishing=3;task=mc.getSingleplayerServer().submit(()->{try{ColdFleetState.write(level(),bodies,mc.gameDirectory.toPath().resolve("cold-fleet.json"));}catch(Exception x){throw new RuntimeException(x);}});return;}
 var pages=new JsonArray();for(String lang:List.of("ru_ru","en_us")){var data=JsonParser.parseReader(new java.io.InputStreamReader(HummerController.class.getResourceAsStream("/assets/interstice/lang/"+lang+".json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();for(String key:List.of("industrial_start","industrial_workshop","industrial_supply","industrial_safety")){int lines=mc.font.split(net.minecraft.network.chat.Component.literal(data.get("journal.interstice."+key).getAsString()),114).size();need(lines*9<=128,"Handbook overflow "+lang+key+lines);var row=new JsonObject();row.addProperty("lang",lang);row.addProperty("key",key);row.addProperty("lines",lines);pages.add(row);}}report.add("handbook_pages",pages);report.addProperty("cold_snapshot_saved",true);report.addProperty("passed",true);save();done=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();return;}
        if(name().equals("hummer_driver")||name().equals("rd01_driver")){mc.options.keyUp.setDown(true);mc.player.setXRot(12);}else {mc.player.setYRot(140);mc.player.setXRot(15);}
        long elapsed=System.nanoTime()-phaseAt;
        if((name().equals("hummer_open")||name().equals("rd01_open"))&&!mechanismIssued&&elapsed>TimeUnit.SECONDS.toNanos(5)){mechanismIssued=true;task=mc.getSingleplayerServer().submit(()->{if(name().equals("hummer_open")){hummer=controller(bodies.getFirst(),HummerController.class);for(int i=0;i<6;i++)need(hummer.mechanism(player(),i,true),"H01 open "+i);}else {road=controller(bodies.getFirst(),Rd01Controller.class);for(int i=0;i<4;i++)need(road.mechanism(player(),i,true),"RD01 open "+i);}});return;}
        if(!sampling&&elapsed>TimeUnit.SECONDS.toNanos(5)){frames.clear();lastFrame=0;fastBefore=VehicleQuadBatch.fastDraws;fallbackBefore=VehicleQuadBatch.fallbackDraws;shaderBefore=VehicleQuadBatch.shaderDraws;sampling=true;}
        if(sampling&&elapsed>TimeUnit.SECONDS.toNanos(13))finishSample();
    }catch(Throwable t){t.printStackTrace();KeyMapping.releaseAll();sampling=false;report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;mc.stop();}}
}
