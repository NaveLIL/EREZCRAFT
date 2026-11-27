package pro.erez.familyperimeter.mixin;

import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretMaxwell;
import com.hbm.blockentity.turret.BlockEntityTurretTauon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.familyperimeter.FamilyPerimeter;

@Mixin(value = {BlockEntityTurretMaxwell.class, BlockEntityTurretTauon.class}, remap = false)
abstract class FamilyTurretFireMixin {
    @Inject(method = "updateFiringTick", at = @At("HEAD"), cancellable = true)
    private void erez$requireEligibleTarget(CallbackInfo callback) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (FamilyPerimeter.manages(turret) && (turret.target == null || !turret.entityInLOS(turret.target))) {
            callback.cancel();
        }
    }
}
