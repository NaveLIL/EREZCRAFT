package pro.erez.familyperimeter.mixin;

import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretArty;
import com.hbm.blockentity.turret.BlockEntityTurretHIMARS;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.familyperimeter.FamilyArtillery;

@Mixin(value={BlockEntityTurretArty.class,BlockEntityTurretHIMARS.class},remap=false)
abstract class FamilyArtilleryFireMixin {
    @Inject(method="updateFiringTick",at=@At("HEAD"),cancellable=true)
    private void erez$checkTarget(CallbackInfo ci) {
        var gun=(BlockEntityTurretBaseNT)(Object)this;
        if (FamilyArtillery.manages(gun) && !FamilyArtillery.permits(gun,gun.target)) ci.cancel();
    }
}
