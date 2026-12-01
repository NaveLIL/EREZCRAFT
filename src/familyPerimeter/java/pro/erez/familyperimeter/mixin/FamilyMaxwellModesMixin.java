package pro.erez.familyperimeter.mixin;

import com.hbm.blockentity.turret.BlockEntityTurretMaxwell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.familyperimeter.FamilyPerimeter;
import pro.erez.familyperimeter.QuarryDefense;

@Mixin(value = BlockEntityTurretMaxwell.class, remap = false)
abstract class FamilyMaxwellModesMixin {
    @Shadow
    private int pinkLevel;
    @Shadow
    private boolean fiveG;
    @Shadow
    private boolean screm;

    @Inject(method = "tickServer", at = @At(value = "INVOKE", target =
            "Lcom/hbm/blockentity/turret/BlockEntityTurretBaseNT;tickServer()V"))
    private void erez$restrictModesBeforeTick(CallbackInfo callback) {
        erez$clearModes();
    }

    @Inject(method = "updateFiringTick", at = @At("HEAD"))
    private void erez$restrictModesBeforeFire(CallbackInfo callback) {
        erez$clearModes();
    }

    @Unique
    private void erez$clearModes() {
        var turret = (BlockEntityTurretMaxwell) (Object) this;
        if (!FamilyPerimeter.manages(turret) && !QuarryDefense.manages(turret)) return;
        pinkLevel = 0;
        fiveG = false;
        screm = false;
    }
}
