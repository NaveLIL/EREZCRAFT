package pro.erez.ntmcompat;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import com.hbm.backport.SubLevelSpace;

/**
 * MK5 repeats entity exposure each tick. An unknown ray cell is opaque until a
 * bounded, expiring FULL-chunk ticket makes it available. Never generate terrain
 * synchronously on the damage/visibility path, and never raycast through unknown
 * terrain as air. No block or fluid in the actual world is changed.
 */
public final class NukeRayChunks {
    private NukeRayChunks() {}
    private static final TicketType<ChunkPos> TICKET=TicketType.create("erez_ntm_ray",Comparator.comparingLong(ChunkPos::toLong),200);
    private static final WeakHashMap<ServerLevel,Pending> PENDING=new WeakHashMap<>();
    private static final ThreadLocal<Boolean> MK5=ThreadLocal.withInitial(()->false);
    private static volatile ServerLevel rayLevel;
    private static Thread rayThread;
    public static long deferredCells,requestedChunks;
    private static final class Pending {final Map<ChunkPos,Long> chunks=new HashMap<>();long tick=Long.MIN_VALUE;int requested;}
    public static boolean enterMk5(){boolean old=MK5.get();MK5.set(true);return old;}
    public static void leaveMk5(boolean old){MK5.set(old);}
    public static boolean enterRay(net.minecraft.world.level.Level level){
        if(!MK5.get()||!(level instanceof ServerLevel server)||!server.getServer().isSameThread())return false;
        if(rayLevel!=null)throw new IllegalStateException("Nested nuclear visibility ray");
        rayThread=Thread.currentThread();rayLevel=server;return true;
    }
    public static void leaveRay(){rayLevel=null;rayThread=null;}
    public static boolean unknown(net.minecraft.world.level.Level level,BlockPos pos){
        ServerLevel server=rayLevel;
        if(server!=level||server==null||Thread.currentThread()!=rayThread||server.isOutsideBuildHeight(pos))return false;
        int x=pos.getX()>>4,z=pos.getZ()>>4;
        if(server.getChunkSource().getChunkNow(x,z)!=null)return false;
        // Sable owns its distant storage plots; do not treat them as world chunks.
        if(SubLevelSpace.inSubLevel(level,pos.getX(),pos.getZ()))return false;
        deferredCells++;
        var state=PENDING.computeIfAbsent(server,k->new Pending());long tick=server.getGameTime();
        state.chunks.entrySet().removeIf(e->tick-e.getValue()>200||server.getChunkSource().getChunkNow(e.getKey().x,e.getKey().z)!=null);
        if(state.tick!=tick){state.tick=tick;state.requested=0;}
        var chunk=new ChunkPos(x,z);
        if(!state.chunks.containsKey(chunk)&&state.chunks.size()<8&&state.requested<2){
            // Unlike ServerChunkCache.getChunkFuture on the main thread, adding
            // a ticket does not managedBlock waiting for terrain generation.
            server.getChunkSource().addRegionTicket(TICKET,chunk,0,chunk);
            state.chunks.put(chunk,tick);state.requested++;requestedChunks++;
        }
        return true;
    }
}
