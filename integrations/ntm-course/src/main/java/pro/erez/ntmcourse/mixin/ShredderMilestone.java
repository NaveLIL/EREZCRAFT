package pro.erez.ntmcourse.mixin;

import com.hbm.blockentity.machine.BlockEntityMachineShredder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.ntmcourse.NtmCourse;

@Mixin(value = BlockEntityMachineShredder.class, remap = false)
abstract class ShredderMilestone {
    @Unique private int erez$previousSugar;

    @Inject(method = "processItem", at = @At("HEAD"))
    private void erez$countSugar(CallbackInfo callback) {
        erez$previousSugar = NtmCourse.shredderSugar((BlockEntityMachineShredder) (Object) this);
    }

    @Inject(method = "processItem", at = @At("RETURN"))
    private void erez$recordSugar(CallbackInfo callback) {
        var machine = (BlockEntityMachineShredder) (Object) this;
        if (NtmCourse.shredderSugar(machine) > erez$previousSugar) NtmCourse.producedSugar(machine);
    }
}
