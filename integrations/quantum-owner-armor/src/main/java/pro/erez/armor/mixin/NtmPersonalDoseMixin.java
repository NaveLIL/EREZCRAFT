package pro.erez.armor.mixin;

import com.hbm.extprop.ContaminationEffect;
import com.hbm.extprop.HbmLivingProps;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.armor.QuantumOwnerArmor;

@Mixin(value = HbmLivingProps.class, remap = false)
abstract class NtmPersonalDoseMixin {
    @Inject(method = "incrementRadiation(Lnet/minecraft/world/entity/LivingEntity;D)V", at = @At("HEAD"), cancellable = true)
    private static void erez$blockDoseIncrease(LivingEntity entity, double amount, CallbackInfo callback) {
        if (amount > 0 && QuantumOwnerArmor.protects(entity)) callback.cancel();
    }

    @Inject(method = "setRadiation(Lnet/minecraft/world/entity/LivingEntity;D)V", at = @At("HEAD"), cancellable = true)
    private static void erez$preserveLoweringDose(LivingEntity entity, double amount, CallbackInfo callback) {
        if (amount > 0 && QuantumOwnerArmor.protects(entity) && amount > HbmLivingProps.getRadiation(entity)) {
            callback.cancel();
        }
    }

    @Inject(method = "addCont(Lnet/minecraft/world/entity/LivingEntity;Lcom/hbm/extprop/ContaminationEffect;)V",
            at = @At("HEAD"), cancellable = true)
    private static void erez$blockNewContamination(LivingEntity entity, ContaminationEffect effect, CallbackInfo callback) {
        if (effect.maxRad > 0 && QuantumOwnerArmor.protects(entity)) callback.cancel();
    }
}
