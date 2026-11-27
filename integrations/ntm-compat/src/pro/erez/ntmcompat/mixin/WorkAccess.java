package pro.erez.ntmcompat.mixin;

import com.hbm.util.BulkSectionUpdates;
import com.hbm.util.SectionSnapshot;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.*;

@Mixin(value=BulkSectionUpdates.Work.class,remap=false)
public interface WorkAccess {
    @Accessor("snapshot") SectionSnapshot erez$snapshot();
    @Invoker("clearAttempt") void erez$clearAttempt();
    @Invoker("readyToPublish") boolean erez$readyToPublish(LevelChunk chunk);
}
