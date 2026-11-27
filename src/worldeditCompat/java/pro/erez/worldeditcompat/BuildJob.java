package pro.erez.worldeditcompat;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.function.RegionFunction;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.neoforge.NeoForgePlayer;
import com.sk89q.worldedit.session.request.Request;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

final class BuildJob {
    private static final TicketType<ChunkPos> BUILD_CHUNK = TicketType.create("erez_build", Comparator.comparingLong(ChunkPos::toLong));
    private static final long WORK_NANOS = 2_000_000;
    private static final long BATCH_TARGET_NANOS = 5_000_000;
    private static final int SCANS_PER_TICK = 8192;
    private static final int MAX_EDITS_PER_TICK = 768;
    private static final int MAX_CHUNK_WAIT_TICKS = 600;
    private static final int MAX_TICKETS = 8;

    private final ServerLevel level;
    private final UUID owner;
    private final NeoForgePlayer actor;
    private final LocalSession session;
    private final EditSession edit;
    private final QueuedBuilds.BuildPlan plan;
    private final CuboidCursor cursor;
    private final RegionFunction apply;
    private final long total;
    private final Set<ChunkPos> tickets = new LinkedHashSet<>();
    private ChunkPos lastChunk;
    private int chunkWaitTicks;
    private int editBudget = 256;
    private long scanned;
    private long changed;

    BuildJob(ServerLevel level, UUID owner, NeoForgePlayer actor, LocalSession session, EditSession edit,
             QueuedBuilds.BuildPlan plan) {
        this.level = level;
        this.owner = owner;
        this.actor = actor;
        this.session = session;
        this.edit = edit;
        this.plan = plan;
        cursor = new CuboidCursor(plan.region().getMinimumPoint(), plan.region().getMaximumPoint());
        apply = plan.apply().apply(edit);
        total = plan.volume();
    }

    ServerLevel level() {
        return level;
    }

    UUID owner() {
        return owner;
    }

    long scanned() {
        return scanned;
    }

    boolean done() {
        return cursor.current() == null;
    }

    String describe() {
        return plan.name() + " · " + (scanned * 100 / total) + "% · " + scanned + " из " + total
            + " ячеек · записано изменений " + changed
            + (chunkWaitTicks == 0 ? "" : " · загрузка чанка");
    }

    void handleTick() throws WorldEditException {
        long started = System.nanoTime();
        long scanEnd = scanned + SCANS_PER_TICK;
        int attempted = 0;
        enterRequest();
        try {
            while (!done() && scanned < scanEnd && attempted < editBudget) {
                BlockVector3 position = cursor.current();
                if (plan.includes().test(position)) {
                    if (!chunkReady(plan.target().apply(position))) {
                        break;
                    }
                    attempted++;
                    if (apply.apply(position)) {
                        changed++;
                    }
                }
                cursor.advance();
                scanned++;
                if (System.nanoTime() - started >= WORK_NANOS) {
                    break;
                }
            }
            if (attempted > 0) {
                edit.flushSession();
                long elapsed = System.nanoTime() - started;
                if (elapsed > BATCH_TARGET_NANOS) {
                    editBudget = Math.max(8, editBudget / 2);
                } else if (attempted == editBudget) {
                    editBudget = Math.min(MAX_EDITS_PER_TICK, editBudget + 32);
                }
            }
        } finally {
            Request.reset();
        }
    }

    private boolean chunkReady(BlockVector3 target) {
        int chunkX = target.x() >> 4;
        int chunkZ = target.z() >> 4;
        if (lastChunk == null || lastChunk.x != chunkX || lastChunk.z != chunkZ) {
            lastChunk = new ChunkPos(chunkX, chunkZ);
            if (tickets.remove(lastChunk)) {
                tickets.add(lastChunk);
            } else {
                if (tickets.size() == MAX_TICKETS) {
                    var oldest = tickets.iterator();
                    removeTicket(oldest.next());
                    oldest.remove();
                }
                tickets.add(lastChunk);
                level.getChunkSource().addRegionTicket(BUILD_CHUNK, lastChunk, 0, lastChunk);
            }
            chunkWaitTicks = 0;
        }
        if (level.getChunkSource().getChunkNow(chunkX, chunkZ) != null) {
            chunkWaitTicks = 0;
            return true;
        }
        if (++chunkWaitTicks > MAX_CHUNK_WAIT_TICKS) {
            throw new IllegalStateException("Не удалось загрузить чанк " + chunkX + ", " + chunkZ + ".");
        }
        return false;
    }

    void close() {
        enterRequest();
        try {
            try {
                edit.close();
            } finally {
                session.remember(edit);
                WorldEdit.getInstance().flushBlockBag(actor, edit);
            }
        } finally {
            tickets.forEach(this::removeTicket);
            tickets.clear();
            Request.reset();
        }
    }

    private void enterRequest() {
        Request.request().setWorld(edit.getWorld());
        Request.request().setSession(session);
        Request.request().setEditSession(edit);
    }

    private void removeTicket(ChunkPos chunk) {
        level.getChunkSource().removeRegionTicket(BUILD_CHUNK, chunk, 0, chunk);
    }
}
