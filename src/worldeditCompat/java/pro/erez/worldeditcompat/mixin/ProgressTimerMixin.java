package pro.erez.worldeditcompat.mixin;

import java.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.sk89q.worldedit.command.util.FutureProgressListener", remap = false)
abstract class ProgressTimerMixin {
    @Redirect(method = "<clinit>", at = @At(value = "NEW", target = "()Ljava/util/Timer;"))
    private static Timer erez$createProgressTimer() {
        // This timer only displays progress messages. It must not keep a stopped dedicated server alive.
        return new Timer("WorldEdit progress", true);
    }
}
