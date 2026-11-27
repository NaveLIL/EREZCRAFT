package pro.erez.interstice.vehicle;
import java.util.*;
import java.lang.ref.WeakReference;
import net.minecraft.server.MinecraftServer;
/** One rotating bounded slice per tick, shared by all dimensions/builders.
 * Time between block-entity ticks is not road work. One block update may exceed the slice. */
public final class RoadBudget {
    private static final Map<MinecraftServer,Frame> FRAMES=new WeakHashMap<>();
    private static final class Job {final WeakReference<Object> owner;int seen;Job(Object owner,int tick){this.owner=new WeakReference<>(owner);seen=tick;}}
    private static final class Frame {int tick=Integer.MIN_VALUE,writes;long started,spent;WeakReference<Object> chosen;Object active;final List<Job> jobs=new ArrayList<>();}
    public static boolean begin(MinecraftServer server,Object job){
        var f=FRAMES.computeIfAbsent(server,k->new Frame());int tick=server.getTickCount();
        var known=f.jobs.stream().filter(p->p.owner.get()==job).findFirst();if(known.isPresent())known.get().seen=tick;else f.jobs.add(new Job(job,tick));f.jobs.removeIf(p->p.owner.get()==null||tick-p.seen>3);
        if(f.tick!=tick){f.tick=tick;f.writes=0;f.spent=0;f.active=null;f.chosen=f.jobs.get(Math.floorMod(tick,f.jobs.size())).owner;}
        if(f.chosen.get()!=job||f.active!=null||f.spent>=1_500_000)return false;
        f.active=job;f.started=System.nanoTime();return true;
    }
    public static void end(MinecraftServer server,Object job){var f=FRAMES.get(server);if(f!=null&&f.active==job){f.spent+=System.nanoTime()-f.started;f.active=null;}}
    public static boolean available(MinecraftServer server){var f=FRAMES.get(server);return f!=null&&f.active!=null&&f.writes<48&&f.spent+System.nanoTime()-f.started<1_500_000;}
    public static boolean write(MinecraftServer server){if(!available(server))return false;FRAMES.get(server).writes++;return true;}
    private RoadBudget(){}
}
