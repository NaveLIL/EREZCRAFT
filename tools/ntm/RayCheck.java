package pro.erez.ntmprobe;

import com.google.gson.*;
import com.hbm.explosion.ExplosionNukeGeneric;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Real world chunk tickets and original NTM clipping/damage; no mocked chunk cache. */
@Mod("erez_ntm_ray") @EventBusSubscriber(modid="erez_ntm_ray")
public final class RayCheck {
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static ServerLevel level;static Pig target,ordinary,scoped;static int ticks,phase,waited;static boolean done;
    static Class<?> guard;static java.lang.reflect.Method scope,leave,clip;
    static void need(boolean v,String s){var r=new JsonObject();r.addProperty("name",s);r.addProperty("passed",v);cases.add(r);if(!v)throw new IllegalStateException(s);}
    static Pig pig(double x,double z){var p=EntityType.PIG.create(level);p.setPos(x,310.5,z);p.setNoAi(true);p.setNoGravity(true);p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);p.setHealth(1000);level.addFreshEntity(p);return p;}
    static boolean ray(boolean scoped,double x,double z,Pig p)throws Exception{
        boolean old=scoped&&(boolean)scope.invoke(null);
        try{return (boolean)clip.invoke(null,level,p,x,310.5,z,p.getX(),p.getEyeY(),p.getZ());}finally{if(scoped)leave.invoke(null,old);}
    }
    static void damage(boolean scoped,double x,double z)throws Exception{boolean old=scoped&&(boolean)scope.invoke(null);try{ExplosionNukeGeneric.dealDamage(level,x,310.5,z,16);}finally{if(scoped)leave.invoke(null,old);}}
    static void save(){try{report.add("cases",cases);Files.writeString(Path.of("ntm-ray.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    @SubscribeEvent public static void tick(ServerTickEvent.Post e){if(done)return;try{
        if(++ticks<100)return;if(ticks>700)throw new IllegalStateException("Ray deadline");
        if(phase==0){
            need(Files.exists(Path.of(".owned-ntm-probe")),"Disposable world only");level=e.getServer().overworld();
            guard=Class.forName("pro.erez.ntmcompat.NukeRayChunks");scope=guard.getMethod("enterMk5");leave=guard.getMethod("leaveMk5",boolean.class);
            clip=ExplosionNukeGeneric.class.getDeclaredMethod("isObstructed",net.minecraft.world.level.Level.class,Entity.class,double.class,double.class,double.class,double.class,double.class,double.class);clip.setAccessible(true);
            level.setChunkForced(0,0,true);level.setChunkForced(4,0,true);level.getChunk(0,0);level.getChunk(4,0);
            need(level.getChunkSource().getChunkNow(0,0)!=null&&level.getChunkSource().getChunkNow(4,0)!=null,"Both comparison scenes are actual FULL chunks");
            ordinary=pig(4.5,.5);scoped=pig(68.5,.5);phase=1;return;
        }
        if(phase==1){
            boolean ordinaryVisible=level.getEntities(null,ordinary.getBoundingBox().inflate(1)).contains(ordinary),scopedVisible=level.getEntities(null,scoped.getBoundingBox().inflate(1)).contains(scoped);
            report.addProperty("ordinary_in_entity_query",ordinaryVisible);report.addProperty("scoped_in_entity_query",scopedVisible);
            if(!ordinaryVisible||!scopedVisible){need(++waited<100,"Both forced scenes become entity-accessible");save();return;}
            need(!ray(false,.5,.5,ordinary)&&!ray(true,.5,.5,ordinary)&&!ray(true,64.5,.5,scoped),"Loaded clear ray matches unmodified NTM");
            damage(false,.5,.5);damage(true,64.5,.5);
            report.addProperty("ordinary_health",ordinary.getHealth());report.addProperty("scoped_health",scoped.getHealth());
            need(ordinary.getHealth()<1000&&Float.floatToIntBits(ordinary.getHealth())==Float.floatToIntBits(scoped.getHealth()),"Loaded nuclear damage bit-identical");
            need(ordinary.getDeltaMovement().equals(scoped.getDeltaMovement()),"Loaded nuclear impulse identical");
            need(ordinary.getRemainingFireTicks()==scoped.getRemainingFireTicks(),"Loaded ignition identical");
            com.hbm.util.ContaminationUtil.radiate(level,.5,310.5,.5,16,100);com.hbm.util.ContaminationUtil.radiate(level,64.5,310.5,.5,16,100);
            double ra=com.hbm.util.ContaminationUtil.getRads(ordinary),rb=com.hbm.util.ContaminationUtil.getRads(scoped);
            need(ra>0&&Double.doubleToLongBits(ra)==Double.doubleToLongBits(rb),"Loaded radiation dose identical between equivalent scenes");
            level.setBlockAndUpdate(new BlockPos(2,310,0),Blocks.STONE.defaultBlockState());level.setBlockAndUpdate(new BlockPos(2,311,0),Blocks.STONE.defaultBlockState());
            need(ray(false,.5,.5,ordinary)&&ray(true,.5,.5,ordinary),"Loaded solid shelter unchanged");
            // Far endpoints are loaded deliberately; the intervening FULL chunks are not.
            level.setChunkForced(64,64,true);level.getChunk(64,64);level.setChunkForced(72,64,true);level.getChunk(72,64);
            target=pig(1156.5,1024.5);need(level.getChunkSource().getChunkNow(68,64)==null,"Ray crosses an actual unloaded FULL chunk");
            long radAt=System.nanoTime();com.hbm.util.ContaminationUtil.radiate(level,1024.5,310.5,1024.5,160,100);
            double radMs=(System.nanoTime()-radAt)/1e6;report.addProperty("unloaded_radiation_ms",radMs);need(radMs<250,"Radiation shielding does not synchronously finish pending chunk holders");
            long at=System.nanoTime();need(ray(true,1024.5,1024.5,target),"Unknown terrain initially blocks exposure");double ms=(System.nanoTime()-at)/1e6;
            report.addProperty("initial_visibility_ms",ms);need(ms<250,"Visibility does not synchronously generate intervening chunks");phase=2;waited=0;save();return;
        }
        if(phase==2){
            waited++;if(ray(true,1024.5,1024.5,target)){need(waited<400,"Asynchronous ray chunks eventually finish");return;}
            need(!ray(false,1024.5,1024.5,target),"Deferred clear ray matches original after loading");
            report.addProperty("ticks_until_ready",waited);report.addProperty("requested_chunks",guard.getField("requestedChunks").getLong(null));
            need(guard.getField("requestedChunks").getLong(null)>0,"Actual expiring chunk tickets were requested");
            // Leaving the scope must restore ordinary world reads, never a fake barrier.
            need(level.getBlockState(new BlockPos(1024,310,1024)).isAir(),"No barrier written to actual world");
            report.addProperty("passed",true);save();done=true;e.getServer().saveEverything(false,true,true);e.getServer().halt(false);
        }
    }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;e.getServer().halt(false);}}
}
