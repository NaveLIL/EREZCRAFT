package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.blockentity.machine.BlockEntityMachineShredder;
import com.hbm.blockentity.machine.BlockEntityReactorZirnox;
import com.hbm.blocks.multiblock.BlockMultiblockCore;
import com.hbm.blocks.multiblock.MultiblockHandlerXR;
import com.hbm.config.*;
import com.hbm.entity.logic.EntityNukeExplosionMK5;
import com.hbm.entity.effect.EntityFalloutRain;
import com.hbm.handler.radiation.RadiationSystemNT;
import com.hbm.items.machine.ItemZirnoxRod;
import java.nio.file.*;
import java.util.*;
import java.time.Duration;
import jdk.jfr.Recording;
import jdk.jfr.Configuration;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions;

/** Bounded real-host machine/blast probe. All blocks and claims belong to its disposable world. */
@Mod("erez_ntm_runtime")
@EventBusSubscriber(modid="erez_ntm_runtime")
public final class RuntimeCheck {
    static final BlockPos REACTOR = new BlockPos(0, 110, 0), SHREDDER = new BlockPos(-10, 110, 0), RAD = new BlockPos(40, 110, 0);
    static final BlockPos BLAST = new BlockPos(128, 100, 0);
    static final UUID FOREIGN = UUID.fromString("c37d8398-e0ec-4601-84d2-37b40c4a3df7");
    static final JsonObject report = new JsonObject();
    static final JsonArray cases = new JsonArray(), samples = new JsonArray();
    static final List<Double> times = new ArrayList<>();
    static ServerLevel level;
    static BlockEntityReactorZirnox reactor;
    static BlockEntityMachineShredder shredder;
    static EntityNukeExplosionMK5 explosion;
    static boolean done, cold;
    static int ticks, phase, phaseTick, fillIndex, initialLife, maxHeat, steamProduced, initialShredCount;
    static int reactorLifeBeforeStop, heatBeforeStop, beforeStone;
    static long startNanos;
    static Recording recording;
    static boolean requireClaims;
    static Pig protectedPig;
    static Pig exposedPig;
    static EntityFalloutRain rain;
    static long largeStart;
    static void need(boolean value, String name) {
        var row = new JsonObject(); row.addProperty("name", name); row.addProperty("passed", value); cases.add(row);
        if (!value) throw new IllegalStateException(name);
    }
    static Item item(String key) { var i = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key)); if (i == Items.AIR) throw new IllegalStateException(key); return i; }
    static Block block(String key) { var b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(key)); if (b == Blocks.AIR) throw new IllegalStateException(key); return b; }
    static void place(BlockPos at, String key) {
        var b = block(key);
        if (b instanceof BlockMultiblockCore core) MultiblockHandlerXR.placeAssembled(level, at, core, Direction.NORTH);
        else level.setBlockAndUpdate(at, b.defaultBlockState());
    }
    static void write(boolean passed, String error) {
        report.addProperty("passed", passed); report.addProperty("error", error); report.add("cases", cases); report.add("blast_samples", samples);
        try { Files.writeString(Path.of("ntm-runtime.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report)); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    static void next(int value) { phase=value; phaseTick=0; }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void pre(ServerTickEvent.Pre event) { startNanos=System.nanoTime(); }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void post(ServerTickEvent.Post event) {
        if (done) return;
        try {
            ticks++; phaseTick++;
            var server=event.getServer();
            if (ticks>2600) throw new IllegalStateException("Bounded 2600 tick deadline, phase "+phase);
            if (phase==0) {
                if(ticks<80) return;
                need(Files.isRegularFile(Path.of(".owned-ntm-probe")), "Owned disposable root");
                cold=Files.exists(Path.of("ntm-runtime.json")); report.addProperty("cold",cold);
                requireClaims=Files.exists(Path.of(".require-ntm-claims"));
                level=server.overworld();
                for(int x=-1;x<=10;x++) for(int z=-2;z<=2;z++) level.setChunkForced(x,z,true);
                need(server.getRecipeManager().byKey(ResourceLocation.parse("mekanism:digital_miner")).isPresent(),"Original Mekanism digital miner recipe retained");
                if(cold) {
                    reactor=(BlockEntityReactorZirnox)level.getBlockEntity(REACTOR);
                    shredder=(BlockEntityMachineShredder)level.getBlockEntity(SHREDDER);
                    need(reactor!=null&&shredder!=null,"Cold machine block entities");
                    need(ItemZirnoxRod.getLifeTime(reactor.getItem(0))>0&&!reactor.isOn,"Cold fuel wear and stopped reactor");
                    need(RadiationSystemNT.getRadForCoord(level,RAD)>0,"Cold radiation field retained");
                    var claims=OpenPACServerAPI.get(server).getServerClaimsManager();
                    need(claims.get(level.dimension().location(),BLAST.getX()>>4,BLAST.getZ()>>4)!=null,"Cold disposable claim retained");
                    next(99);return;
                }
                place(REACTOR,"hbm:reactor_zirnox");
                place(SHREDDER,"hbm:machine_shredder");
                reactor=(BlockEntityReactorZirnox)level.getBlockEntity(REACTOR);
                shredder=(BlockEntityMachineShredder)level.getBlockEntity(SHREDDER);
                need(reactor!=null&&shredder!=null,"Real assembled NTM machines");
                for(int i=0;i<24;i++)reactor.setItem(i,new ItemStack(item("hbm:rod_zirnox_natural_uranium_fuel")));
                reactor.water.setFill(32000);reactor.carbonDioxide.setFill(8000);reactor.isOn=true;reactor.setChanged();
                shredder.setItem(0,new ItemStack(Items.APPLE,8));
                shredder.setItem(27,new ItemStack(item("hbm:blades_steel")));
                shredder.setItem(28,new ItemStack(item("hbm:blades_steel")));shredder.setPower(10000);shredder.setChanged();
                RadiationSystemNT.setRadForCoord(level,RAD,1000);
                report.addProperty("reactor_cooling_fixture","Tanks supplied externally and output drained each tick; not a complete Survival plant");
                next(1);return;
            }
            if(phase==1) {
                maxHeat=Math.max(maxHeat,reactor.heat);steamProduced+=reactor.steam.getFill();
                reactor.steam.setFill(0);reactor.water.setFill(32000);
                if(phaseTick<300)return;
                need(ItemZirnoxRod.getLifeTime(reactor.getItem(0))>100,"Fuel consumption under actual reactor ticks");
                need(maxHeat>10256&&maxHeat<100000&&steamProduced>0,"Reactor heats and produces steam without meltdown");
                need(shredder.getItem(0).getCount()<8&&shredder.getPower()<10000,"Shredder consumes input and power");
                int sugar=0;for(int i=9;i<27;i++)if(shredder.getItem(i).is(Items.SUGAR))sugar+=shredder.getItem(i).getCount();
                need(sugar>0,"Real shredder recipe output");
                need(RadiationSystemNT.getRadForCoord(level,RAD)>0,"Radiation simulation remains enabled");
                report.addProperty("reactor_peak_heat",maxHeat);report.addProperty("steam_produced",steamProduced);report.addProperty("shredder_sugar",sugar);
                reactor.isOn=false;reactor.setChanged();reactorLifeBeforeStop=ItemZirnoxRod.getLifeTime(reactor.getItem(0));heatBeforeStop=reactor.heat;
                next(2);return;
            }
            if(phase==2) {
                reactor.steam.setFill(0);reactor.water.setFill(32000);
                if(phaseTick<60)return;
                need(ItemZirnoxRod.getLifeTime(reactor.getItem(0))==reactorLifeBeforeStop&&reactor.heat<heatBeforeStop,"Stopped reactor no longer burns fuel and cools");
                var claim=OpenPACServerAPI.get(server).getServerClaimsManager().claim(level.dimension().location(),FOREIGN,0,BLAST.getX()>>4,BLAST.getZ()>>4,false);
                need(claim!=null,"Real foreign OPAC claim at blast centre");
                var config=OpenPACServerAPI.get(server).getChunkProtection().getConfig(claim,level.dimension().location());
                need(config.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS)&&!config.getEffective(PlayerConfigOptions.CLAIM_EXCEPTION_BLOCKS_BY_EXPLOSIONS),"Effective OPAC explosion protection enabled");
                protectedPig=EntityType.PIG.create(level);protectedPig.setNoAi(true);protectedPig.setNoGravity(true);protectedPig.setPersistenceRequired();protectedPig.setPos(130.5,106,3.5);level.addFreshEntity(protectedPig);
                exposedPig=EntityType.PIG.create(level);exposedPig.setNoAi(true);exposedPig.setNoGravity(true);exposedPig.setPersistenceRequired();exposedPig.setPos(126.5,106,3.5);level.addFreshEntity(exposedPig);
                recording=new Recording(Configuration.getConfiguration("profile"));
                recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));
                recording.setMaxSize(64L*1024*1024);recording.start();
                next(3);return;
            }
            if(phase==3||phase==5) {
                // Same 49 x 9 x 49 stone fixture for both budgets, filled outside measurement.
                int end=Math.min(49*9*49,fillIndex+1024);
                for(;fillIndex<end;fillIndex++) {
                    int x=fillIndex%49-24,z=fillIndex/49%49-24,y=fillIndex/(49*49)-4;
                    level.setBlock(BLAST.offset(x,y,z),Blocks.STONE.defaultBlockState(),2);
                }
                if(fillIndex<49*9*49)return;
                if(phaseTick<50)return;
                times.clear();beforeStone=stoneCount();
                var chestAt=BLAST.offset(2,0,2);level.setBlockAndUpdate(chestAt,Blocks.CHEST.defaultBlockState());
                ((ChestBlockEntity)level.getBlockEntity(chestAt)).setItem(0,new ItemStack(Items.DIAMOND,7));
                NeoForgeHbmConfig.set(ConfigSchema.MK5_BLAST_TIME,phase==3?50:8);
                NeoForgeHbmConfig.set(ConfigSchema.BLAST_CHUNKS_IN_FLIGHT,phase==3?0:8);
                NeoForgeHbmConfig.set(ConfigSchema.BOMB_MAX_THREADS,1);
                explosion=EntityNukeExplosionMK5.statFacNoRad(level,32,BLAST.getX()+.5,BLAST.getY()+8.5,BLAST.getZ()+.5);
                need(level.addFreshEntity(explosion),"Controlled blast spawned for budget "+BombConfig.mk5);
                next(phase+1);return;
            }
            if(phase==4||phase==6) {
                times.add((System.nanoTime()-startNanos)/1e6);
                if(!explosion.isRemoved()) {
                    if(phaseTick>650) { explosion.discard(); throw new IllegalStateException("Blast did not finish within 650 ticks"); }
                    return;
                }
                int after=stoneCount();need(after<beforeStone,"Blast actually changes terrain");
                var sorted=new ArrayList<>(times);Collections.sort(sorted);var sample=new JsonObject();
                sample.addProperty("budget_ms",BombConfig.mk5);sample.addProperty("ticks",phaseTick);sample.addProperty("removed_stone",beforeStone-after);
                sample.addProperty("tick_event_p50_ms",sorted.get(sorted.size()/2));sample.addProperty("tick_event_p95_ms",sorted.get(Math.min(sorted.size()-1,(int)Math.floor(sorted.size()*.95))));sample.addProperty("tick_event_max_ms",sorted.get(sorted.size()-1));samples.add(sample);
                sample.add("tick_event_ms",new Gson().toJsonTree(times));
                report.addProperty("foreign_claim_marker_survived",level.getBlockState(BLAST).is(Blocks.STONE));
                report.addProperty("foreign_claim_pig_survived",protectedPig.isAlive());
                if(requireClaims){
                    need(level.getBlockState(BLAST).is(Blocks.STONE),"Protected terrain survives actual threaded blast");
                    var chest=level.getBlockEntity(BLAST.offset(2,0,2));
                    need(chest instanceof ChestBlockEntity c&&c.getItem(0).is(Items.DIAMOND)&&c.getItem(0).getCount()==7,"Protected chest and inventory survive actual blast");
                    need(protectedPig.isAlive()&&!protectedPig.isOnFire(),"Protected creature survives nuclear damage and ignition");
                    need(!exposedPig.isAlive(),"Unprotected creature still takes nuclear damage through open air");
                }
                if(phase==4){fillIndex=0;next(5);}else next(requireClaims?7:99);
                return;
            }
            if(phase==7){
                var api=OpenPACServerAPI.get(server);var claim=api.getServerClaimsManager().get(level.dimension().location(),BLAST.getX()>>4,BLAST.getZ()>>4);
                api.getServerClaimsManager().unclaim(level.dimension().location(),BLAST.getX()>>4,BLAST.getZ()>>4);
                need(api.getServerClaimsManager().get(level.dimension().location(),BLAST.getX()>>4,BLAST.getZ()>>4)==null,"Disposable claim removed for unclaimed terrain control");
                explosion=EntityNukeExplosionMK5.statFacNoRad(level,8,BLAST.getX()+.5,BLAST.getY()+.5,BLAST.getZ()+.5);level.addFreshEntity(explosion);next(8);return;
            }
            if(phase==8){
                if(!explosion.isRemoved()){if(phaseTick>300)throw new IllegalStateException("Opt-in explosion completion");return;}
                need(level.getBlockState(BLAST).isAir(),"Unclaimed terrain retains nuclear destruction");
                var api=OpenPACServerAPI.get(server);
                need(api.getServerClaimsManager().claim(level.dimension().location(),FOREIGN,0,BLAST.getX()>>4,BLAST.getZ()>>4,false)!=null,"Disposable claim restored for cold persistence");
                next(Files.exists(Path.of(".require-ntm-large"))?11:Files.exists(Path.of(".require-ntm-fallout"))?9:99);return;
            }
            if(phase==11){
                var marker=BLAST.offset(-12,0,0);level.setBlockAndUpdate(marker,Blocks.STONE.defaultBlockState());
                explosion=EntityNukeExplosionMK5.statFacNoRad(level,120,BLAST.getX()+.5,BLAST.getY()+8.5,BLAST.getZ()+.5);
                need(explosion.getRadius()==120&&level.addFreshEntity(explosion),"Default Little Boy radius-120 computation spawned");
                times.clear();largeStart=System.nanoTime();next(12);return;
            }
            if(phase==12){
                times.add((System.nanoTime()-startNanos)/1e6);
                if(!explosion.isRemoved()){
                    if(System.nanoTime()-largeStart>180_000_000_000L){explosion.discard();throw new IllegalStateException("Bounded radius-120 completion deadline");}return;
                }
                need(level.getBlockState(BLAST.offset(-12,0,0)).isAir(),"Radius-120 job actually carves unclaimed terrain");
                var sorted=new ArrayList<>(times);Collections.sort(sorted);var sample=new JsonObject();sample.addProperty("radius",120);sample.addProperty("ticks",phaseTick);sample.addProperty("elapsed_seconds",(System.nanoTime()-largeStart)/1e9);sample.addProperty("tick_event_p50_ms",sorted.get(sorted.size()/2));sample.addProperty("tick_event_p95_ms",sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*.95))));sample.addProperty("tick_event_max_ms",sorted.get(sorted.size()-1));report.add("large_blast",sample);
                next(Files.exists(Path.of(".require-ntm-fallout"))?9:99);return;
            }
            if(phase==9){
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    level.setBlockAndUpdate(BLAST.offset(5+dx,100,5+dz),Blocks.GRASS_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(BLAST.offset(-5+dx,100,5+dz),Blocks.GRASS_BLOCK.defaultBlockState());
                }
                rain=EntityFalloutRain.statFac(level,32,BLAST.getX()+.5,BLAST.getY()+8.5,BLAST.getZ()+.5);
                need(level.addFreshEntity(rain),"Actual fallout job spawned");rain.holdGenerationTracking();next(10);return;
            }
            if(phase==10){
                if(!rain.isRemoved()){if(phaseTick>600)throw new IllegalStateException("Fallout completion deadline");return;}
                var refs=com.hbm.handler.threading.BombForkJoinPool.class.getDeclaredField("refs");refs.setAccessible(true);
                if(refs.getInt(null)!=0&&phaseTick<600)return;
                need(refs.getInt(null)==0,"All nuclear/fallout worker references released");
                int changed=0;
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    need(level.getBlockState(BLAST.offset(5+dx,100,5+dz)).is(Blocks.GRASS_BLOCK),"Fallout preserves protected grass "+dx+","+dz);
                    if(!level.getBlockState(BLAST.offset(-5+dx,100,5+dz)).is(Blocks.GRASS_BLOCK)||!level.getBlockState(BLAST.offset(-5+dx,101,5+dz)).isAir())changed++;
                }
                need(changed>0,"Fallout still changes unclaimed terrain");
                report.addProperty("fallout_changed_control_cells",changed);
                next(99);return;
            }
            if(phase==99) {
                if(recording!=null){recording.stop();recording.dump(Path.of("ntm-blasts.jfr"));recording.close();recording=null;}
                RadiationSystemNT.setRadForCoord(level,RAD,1000);
                server.saveEverything(false,true,true);write(true,"");done=true;server.halt(false);
            }
        }catch(Throwable failure) {
            failure.printStackTrace();if(explosion!=null&&!explosion.isRemoved())explosion.discard();
            if(recording!=null)try{recording.stop();recording.dump(Path.of("ntm-failure.jfr"));recording.close();}catch(Exception ignored){}
            write(false,failure.toString());done=true;event.getServer().halt(false);
        }
    }
    static int stoneCount(){int count=0;for(int x=-24;x<=24;x++)for(int y=-4;y<=4;y++)for(int z=-24;z<=24;z++)if(level.getBlockState(BLAST.offset(x,y,z)).is(Blocks.STONE))count++;return count;}
}
