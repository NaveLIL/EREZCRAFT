package pro.erez.ntmcompat.mixin;

import com.hbm.util.BulkSectionUpdates;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import pro.erez.ntmcompat.ClaimGuard;

/**
 * Clear a protected chunk's proposed edits before publication, while retaining the original
 * work-completion callbacks. Skipping published() would leak fallout pending counters/tickets.
 */
@Mixin(value=BulkSectionUpdates.class,remap=false)
public abstract class BulkClaimMixin {
    @Redirect(method="drain",at=@At(value="INVOKE",target="Lcom/hbm/util/BulkSectionUpdates$Work;readyToPublish(Lnet/minecraft/world/level/chunk/LevelChunk;)Z"),require=1)
    private boolean erez$protectClaim(BulkSectionUpdates.Work work,LevelChunk chunk){
        var access=(WorkAccess)work;
        if(!ClaimGuard.blocksExplosion(chunk))return access.erez$readyToPublish(chunk);
        access.erez$clearAttempt();
        ((SnapshotAccess)(Object)access.erez$snapshot()).erez$changed(0L);
        return true;
    }
}
