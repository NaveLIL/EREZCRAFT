package pro.erez.armor.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.armor.QuantumOwnerArmor;

@Mixin(targets = "mekanism.common.lib.radiation.capability.RadiationEntity", remap = false)
abstract class MekanismRadiationEntityMixin {
    @Shadow @Final private LivingEntity entity;

    @Inject(method = "radiate(D)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void erez$preventPersonalExposure(double dose, CallbackInfo callback) {
        if (dose > 0 && QuantumOwnerArmor.protects(entity)) {
            callback.cancel();
        }
    }

    @Inject(method = "update()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void erez$suppressRadiationSymptoms(CallbackInfo callback) {
        if (QuantumOwnerArmor.protects(entity)) {
            callback.cancel();
        }
    }
}
