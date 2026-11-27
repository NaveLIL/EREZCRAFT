package pro.erez.armor.mixin;

import com.hbm.util.ContaminationUtil;
import com.hbm.util.ContaminationUtil.ContaminationType;
import com.hbm.util.ContaminationUtil.HazardType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.armor.QuantumOwnerArmor;

@Mixin(value = ContaminationUtil.class, remap = false)
abstract class NtmContaminationMixin {
    @Inject(method = "isRadImmune(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private static void erez$recognizeArmor(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (QuantumOwnerArmor.protects(entity)) callback.setReturnValue(true);
    }

    @Inject(method = "contaminate(Lnet/minecraft/world/entity/LivingEntity;Lcom/hbm/util/ContaminationUtil$HazardType;Lcom/hbm/util/ContaminationUtil$ContaminationType;D)Z",
            at = @At("HEAD"), cancellable = true)
    private static void erez$blockExposure(LivingEntity entity, HazardType hazard, ContaminationType contamination,
            double amount, CallbackInfoReturnable<Boolean> callback) {
        // The native method records exposure before consulting its immunity predicate.
        if ((hazard == HazardType.RADIATION || hazard == HazardType.NEUTRON) && QuantumOwnerArmor.protects(entity)) {
            callback.setReturnValue(false);
        }
    }
}
