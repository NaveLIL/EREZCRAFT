package pro.erez.ntmcompat.mixin;

import com.hbm.entity.effect.EntityFalloutRain;
import com.hbm.lib.queues.MpscUnboundedXaddArrayLongQueue;
import com.hbm.util.ChunkUtil;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import java.util.concurrent.CompletableFuture;

/** Main-thread scheduling only. The original fallout calculations remain intact. */
@Mixin(value=EntityFalloutRain.class,remap=false)
public abstract class FalloutPriorityChunksMixin {
    @Shadow @Final private LongOpenHashSet publishedChunks;
    @Shadow @Final private LongArrayList ticketsPendingFlush;
    @Shadow @Final private Long2ObjectOpenHashMap<CompletableFuture<ChunkResult<LevelChunk>>> chunksInFlight;
    @Unique private final LongLinkedOpenHashSet erez$priorityNeighbours=new LongLinkedOpenHashSet();

    @Redirect(method="neighbourhoodReady",at=@At(value="INVOKE",target="Lcom/hbm/util/ChunkUtil;liveChunkNow(Lnet/minecraft/server/level/ServerLevel;J)Lnet/minecraft/world/level/chunk/LevelChunk;"),require=1)
    private LevelChunk erez$rememberMissingNeighbour(ServerLevel level,long packed) {
        LevelChunk chunk=ChunkUtil.liveChunkNow(level,packed);
        if(chunk==null)erez$priorityNeighbours.add(packed);
        return chunk;
    }

    @Redirect(method="loadMissingChunksUntil",at=@At(value="INVOKE",target="Lcom/hbm/lib/queues/MpscUnboundedXaddArrayLongQueue;relaxedPoll()J"),require=1)
    private long erez$pollNeededNeighbourFirst(MpscUnboundedXaddArrayLongQueue queue,ServerLevel level,long deadline) {
        // At most the neighbourhoods of the retained snapshots accumulate here.
        // Requests already in flight retain the original future/ticket ownership.
        var neighbours=erez$priorityNeighbours.iterator();
        while(neighbours.hasNext()) {
            long packed=neighbours.nextLong();neighbours.remove();
            if(ChunkUtil.liveChunkNow(level,packed)!=null||chunksInFlight.containsKey(packed)||ticketsPendingFlush.contains(packed))continue;
            return packed;
        }
        long packed;
        do {
            packed=queue.relaxedPoll();
            // A prioritized request also remains in the upstream FIFO. Once its
            // work is published, that stale entry must not reacquire a ticket.
        } while(packed!=MpscUnboundedXaddArrayLongQueue.EMPTY&&publishedChunks.contains(packed));
        return packed;
    }
}
