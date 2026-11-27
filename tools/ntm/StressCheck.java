package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.config.BombConfig;
import com.hbm.entity.logic.EntityNukeExplosionMK5;
import com.hbm.entity.effect.EntityFalloutRain;
import com.hbm.handler.radiation.RadiationSystemNT;
import com.hbm.util.ContaminationUtil;
import com.hbm.handler.threading.BombForkJoinPool;
import java.nio.file.*;
import java.util.*;
import jdk.jfr.Recording;
import jdk.jfr.Configuration;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Label;
import java.time.Duration;
import java.time.Instant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import xaero.pac.common.server.api.OpenPACServerAPI;

/** Bounded real-host stress test. No production worlds, ports or accounts. */
@Mod("erez_ntm_stress")
@EventBusSubscriber(modid="erez_ntm_stress")
public final class StressCheck {
    static final JsonObject report=new JsonObject();
    static final JsonArray cases=new JsonArray();
    static final List<Double> times=new ArrayList<>();
    static final List<EntityNukeExplosionMK5> blasts=new ArrayList<>();
    static final List<EntityFalloutRain> observedFallout=new ArrayList<>();
    static final UUID OWNER=UUID.fromString("c37d8398-e0ec-4601-84d2-37b40c4a3df7");
    static ServerLevel level;
    static int ticks,phase,quiet;
    static boolean done;
    static long tickStart,started,peakHeap;
    static double peakRadiation;
    static double peakDose;
    static Pig dosimeter;
    static String mode;
    static Recording recording;
    @Name("erez.NtmTick") @Label("NTM probe server tick")
    static final class ProbeTick extends Event {}
    static ProbeTick tickEvent;
    static final JsonArray peaks=new JsonArray();
    static void need(boolean ok,String name){var row=new JsonObject();row.addProperty("name",name);row.addProperty("passed",ok);cases.add(row);if(!ok)throw new IllegalStateException(name);}
    static int workerRefs()throws Exception{var f=BombForkJoinPool.class.getDeclaredField("refs");f.setAccessible(true);return f.getInt(null);}
    static long entities(Class<?> kind){long count=0;for(var e:level.getAllEntities())if(!e.isRemoved()&&kind.isInstance(e)){count++;if(e instanceof EntityFalloutRain rain&&!observedFallout.contains(rain))observedFallout.add(rain);}return count;}
    static Object field(Object target,String name)throws Exception{var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    static int size(Object value){return value instanceof java.util.Map<?,?> m?m.size():value instanceof java.util.Collection<?> c?c.size():-1;}
    static void save(){try{report.add("cases",cases);Files.writeString(Path.of("ntm-stress.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void metrics()throws Exception{
        long used=Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();peakHeap=Math.max(peakHeap,used);
        report.addProperty("mode",mode);report.addProperty("elapsed_seconds",(System.nanoTime()-started)/1e9);
        report.addProperty("peak_heap_bytes",peakHeap);report.addProperty("nukes_alive",entities(EntityNukeExplosionMK5.class));
        report.addProperty("fallout_alive",entities(EntityFalloutRain.class));report.addProperty("worker_refs",workerRefs());
        double radiation=Math.max(RadiationSystemNT.getRadForCoord(level,new BlockPos(128,108,0)),RadiationSystemNT.getRadForCoord(level,new BlockPos(136,108,8)));
        if(!Double.isFinite(radiation)||radiation<0)throw new IllegalStateException("Invalid observed radiation field "+radiation);
        peakRadiation=Math.max(peakRadiation,radiation);report.addProperty("origin_radiation",radiation);report.addProperty("peak_origin_radiation",peakRadiation);
        report.addProperty("radiation_half_life_seconds",com.hbm.data.RadiationData.RAD_HALF_LIFE_SECONDS.get());
        report.addProperty("radiation_enabled_from_data",com.hbm.data.RadiationData.ENABLE_CHUNK_RADS.get());
        if(dosimeter!=null)peakDose=Math.max(peakDose,ContaminationUtil.getRads(dosimeter));
        report.addProperty("peak_observed_nuclear_dose",peakDose);
        report.addProperty("contamination_enabled_from_data",com.hbm.data.RadiationData.ENABLE_CONTAMINATION.get());
        var fallout=new JsonArray();
        for(var entity:level.getAllEntities())if(entity instanceof EntityFalloutRain rain&&!rain.isRemoved()){
            var row=new JsonObject();
            for(String name:List.of("pendingChunks","innerCursor","outerCursor","workerInnerSize","workerOuterSize","activeWorkers","finished"))row.addProperty(name,((Number)field(rain,name)).intValue());
            for(String name:List.of("chunksInFlight","ticketedChunks","publishedChunks","relighting","readinessLoads","waitingRoom","workSet","mirror"))row.addProperty(name,size(field(rain,name)));
            row.addProperty("loaded_chunks",level.getChunkSource().getLoadedChunksCount());fallout.add(row);
            if(size(field(rain,"publishedChunks"))>0&&!report.has("first_fallout_publication_tickets")){
                int held=size(field(rain,"ticketedChunks"));report.addProperty("first_fallout_publication_tickets",held);
                need(held<512,"Fallout starts publishing before mass chunk retention");
            }
        }
        report.add("fallout_progress",fallout);
        if(!times.isEmpty()){var sorted=new ArrayList<>(times);Collections.sort(sorted);report.addProperty("tick_samples",sorted.size());report.addProperty("tick_event_p50_ms",sorted.get(sorted.size()/2));report.addProperty("tick_event_p95_ms",sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*.95))));report.addProperty("tick_event_max_ms",sorted.getLast());}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void pre(ServerTickEvent.Pre event){tickStart=System.nanoTime();if(recording!=null){tickEvent=new ProbeTick();tickEvent.begin();}}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void post(ServerTickEvent.Post event){
        if(tickEvent!=null){tickEvent.end();tickEvent.commit();tickEvent=null;}
        if(done)return;
        try{
            ticks++;var server=event.getServer();
            if(phase==0){
                if(ticks<100)return;
                need(Files.isRegularFile(Path.of(".owned-ntm-probe")),"Owned disposable root");
                mode=Files.readString(Path.of(".ntm-stress-case")).trim();need(Set.of("paired","tsar","tsarfull").contains(mode),"Explicit stress case");
                int chunks=Integer.parseInt(Files.readString(Path.of(".ntm-stress-chunks")).trim());
                need(BombConfig.mk5==8&&BombConfig.blastChunksInFlight==chunks&&BombConfig.maxThreads==1&&BombConfig.explosionAlgorithm==2,"Candidate explosion configuration loaded from TOML");report.addProperty("chunks_in_flight",chunks);
                level=server.overworld();level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false,server);
                // The same seed/normal generator as the functional scene; fresh terrain is part of the cost.
                int count=mode.equals("paired")?2:1;int radius=mode.equals("paired")?120:500;
                for(int i=0;i<count;i++){
                    int x=128+i*256;level.setChunkForced(x>>4,0,true);
                    level.setBlockAndUpdate(new BlockPos(x-14,100,0),Blocks.STONE.defaultBlockState());
                }
                var claims=OpenPACServerAPI.get(server).getServerClaimsManager();
                need(claims.claim(level.dimension().location(),OWNER,0,8,0,false)!=null,"Foreign protected chunk at first epicentre");
                var chest=new BlockPos(130,100,2);level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());((ChestBlockEntity)level.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,7));
                dosimeter=EntityType.PIG.create(level);dosimeter.setPos(132.5,108.5,4.5);dosimeter.setNoAi(true);dosimeter.setNoGravity(true);dosimeter.setInvulnerable(true);need(level.addFreshEntity(dosimeter),"Real living dosimeter with no seeded radiation");
                recording=new Recording(Configuration.getConfiguration("profile"));recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));recording.disable("jdk.ThreadSleep");recording.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(50));recording.enable("erez.NtmTick").withThreshold(Duration.ofMillis(250));recording.enable("jdk.GCPhasePause");recording.setMaxSize(128L*1024*1024);recording.start();
                started=System.nanoTime();report.addProperty("started_at",Instant.now().toString());report.addProperty("heap_max",Runtime.getRuntime().maxMemory());report.addProperty("available_processors",Runtime.getRuntime().availableProcessors());report.addProperty("garbage_collectors",java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().map(b->b.getName()).toList().toString());
                for(int i=0;i<count;i++){
                    var blast=!mode.equals("tsar")?EntityNukeExplosionMK5.statFac(level,radius,128.5+i*256,108.5,.5):EntityNukeExplosionMK5.statFacNoRad(level,radius,128.5,108.5,.5);
                    need(level.addFreshEntity(blast),"Actual nuclear computation spawned "+i+" radius "+radius);blasts.add(blast);
                }
                report.addProperty("radiation_and_fallout_enabled",!mode.equals("tsar"));phase=1;save();return;
            }
            double millis=(System.nanoTime()-tickStart)/1e6;times.add(millis);
            if(dosimeter!=null)peakDose=Math.max(peakDose,ContaminationUtil.getRads(dosimeter));
            if(millis>250&&peaks.size()<80){var peak=new JsonObject();peak.addProperty("ended_at",Instant.now().toString());peak.addProperty("duration_ms",millis);peak.addProperty("elapsed_seconds",(System.nanoTime()-started)/1e9);peak.addProperty("heap_used",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());peaks.add(peak);report.add("slow_ticks",peaks);}
            long limit=mode.startsWith("tsar")?3_600_000_000_000L:900_000_000_000L;
            if(System.nanoTime()-started>limit)throw new IllegalStateException("Bounded stress deadline "+limit/1_000_000_000L+" seconds");
            if(ticks%100==0){metrics();save();}
            boolean complete=blasts.stream().allMatch(Entity::isRemoved)&&entities(EntityFalloutRain.class)==0&&workerRefs()==0;
            quiet=complete?quiet+1:0;
            if(quiet<80)return;
            if(!mode.equals("tsar")){
                need(observedFallout.size()==blasts.size(),"One actual fallout job observed per completed nuclear computation");
                int completedChunks=0;for(var rain:observedFallout){need(rain.isRemoved()&&((Number)field(rain,"pendingChunks")).intValue()==0&&field(rain,"failure")==null,"Every observed fallout job completes all pending chunks without worker failure");completedChunks+=((Number)field(rain,"workerInnerSize")).intValue()+((Number)field(rain,"workerOuterSize")).intValue();}
                report.addProperty("completed_fallout_jobs",observedFallout.size());
                report.addProperty("completed_fallout_chunks",completedChunks);
            }
            need(level.getBlockState(new BlockPos(114,100,0)).isAir(),"First unclaimed terrain marker destroyed");
            if(mode.equals("paired"))need(level.getBlockState(new BlockPos(370,100,0)).isAir(),"Second unclaimed terrain marker destroyed");
            var chest=level.getBlockEntity(new BlockPos(130,100,2));
            need(chest instanceof ChestBlockEntity c&&c.getItem(0).is(Items.DIAMOND)&&c.getItem(0).getCount()==7,"Protected inventory survives complete workload");
            if(!mode.equals("tsar"))need(peakDose>0&&com.hbm.data.RadiationData.ENABLE_CHUNK_RADS.get()&&com.hbm.data.RadiationData.ENABLE_CONTAMINATION.get(),"Original MK5 radiation produces actual living dose; ambient radiation and contamination remain enabled");
            need(workerRefs()==0,"All worker references released after quiet interval");metrics();finishRecording();report.addProperty("passed",true);save();done=true;server.saveEverything(false,true,true);server.halt(false);
        }catch(Throwable failure){failure.printStackTrace();report.addProperty("passed",false);report.addProperty("error",failure.toString());try{metrics();finishRecording();}catch(Exception ignored){}save();done=true;for(var blast:blasts)if(!blast.isRemoved())blast.discard();event.getServer().halt(false);}
    }
    static void finishRecording()throws Exception{if(recording!=null){recording.stop();recording.dump(Path.of("ntm-stress.jfr"));recording.close();recording=null;}}
}
