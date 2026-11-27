package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.core.BlockPos;
import pro.erez.interstice.vehicle.*;

/** Real controller classes, one publishing writer and four asynchronous shape readers. */
final class CollisionSnapshotCheck {
    static JsonObject run()throws Exception{
        var result=new JsonObject();long reads=0;
        for(boolean hummer:new boolean[]{true,false}){
            Object c=hummer?new HummerController(BlockPos.ZERO,HummerVehicles.CONTROL.get().defaultBlockState()):new EitanController(BlockPos.ZERO,EitanVehicles.CONTROL.get().defaultBlockState());
            var type=c.getClass();var publish=type.getDeclaredMethod("publishCollisionStates");publish.setAccessible(true);var get=type.getMethod("collisionStates");
            var progress=(float[])type.getField("progress").get(c);var target=(float[])type.getField("target").get(c);
            int steps=hummer?HummerData.STEPS:EitanData.STEPS,size=hummer?6:EitanData.GROUPS.size();
            var pool=Executors.newFixedThreadPool(4);var failure=new AtomicReference<Throwable>();var count=new AtomicLong();var begin=new CountDownLatch(1);var tasks=new ArrayList<Future<?>>();
            try{
                for(int reader=0;reader<4;reader++)tasks.add(pool.submit(()->{try{begin.await();for(int k=0;k<250000;k++){
                    int[] snapshot=(int[])get.invoke(c);if(snapshot==null||snapshot.length!=size)throw new AssertionError("Null/invalid snapshot");int value=snapshot[0];if(value!=0&&value!=steps)throw new AssertionError("Incomplete pose");for(int v:snapshot)if(v!=value)throw new AssertionError("Mixed publication");
                    if((k&1023)==0)Thread.yield();for(int v:snapshot)if(v!=value)throw new AssertionError("Published array mutated");count.incrementAndGet();
                }}catch(Throwable e){failure.compareAndSet(null,e);}}));
                begin.countDown();for(int k=0;k<40000;k++){float value=(k&1);Arrays.fill(progress,value);Arrays.fill(target,value);if(!hummer){progress[1]=0;target[1]=0;}publish.invoke(c);}
                for(var task:tasks)task.get(15,TimeUnit.SECONDS);
                if(failure.get()!=null)throw new AssertionError("Concurrent "+type.getSimpleName(),failure.get());
                result.addProperty(type.getSimpleName()+"_reads",count.get());reads+=count.get();
            }finally{pool.shutdownNow();}
        }
        result.addProperty("passed",true);result.addProperty("stable_snapshot_reads",reads);return result;
    }
}
