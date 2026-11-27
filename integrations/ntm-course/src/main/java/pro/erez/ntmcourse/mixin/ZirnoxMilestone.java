package pro.erez.ntmcourse.mixin;

import com.hbm.blockentity.machine.BlockEntityReactorZirnox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.ntmcourse.NtmCourse;

@Mixin(value = BlockEntityReactorZirnox.class, remap = false)
abstract class ZirnoxMilestone {
    @Unique private int erez$previousSteam;

    @Inject(method = "generateSteam", at = @At("HEAD"))
    private void erez$countSteam(CallbackInfo callback) {
        erez$previousSteam = ((BlockEntityReactorZirnox) (Object) this).steam.getFill();
    }

    @Inject(method = "generateSteam", at = @At("RETURN"))
    private void erez$recordSteam(CallbackInfo callback) {
        var machine = (BlockEntityReactorZirnox) (Object) this;
        if (machine.steam.getFill() > erez$previousSteam) NtmCourse.producedSteam(machine);
    }
}
