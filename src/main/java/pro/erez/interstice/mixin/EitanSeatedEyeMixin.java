package pro.erez.interstice.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.interstice.vehicle.EitanSeatEntity;
import pro.erez.interstice.vehicle.EitanSeatedPose;

/** Keep camera interpolation, picking and server eye rays at the same seat height. */
@Mixin(Entity.class)
public abstract class EitanSeatedEyeMixin {
    @Inject(method = "getEyeHeight()F", at = @At("RETURN"), cancellable = true)
    private void interstice$seatedEye(CallbackInfoReturnable<Float> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof EitanSeatEntity)
            result.setReturnValue(EitanSeatedPose.EYE_HEIGHT);
    }
    @Inject(method = "getEyeY()D", at = @At("RETURN"), cancellable = true)
    private void interstice$seatedEyeY(CallbackInfoReturnable<Double> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof EitanSeatEntity)
            result.setReturnValue(player.getY() + EitanSeatedPose.EYE_HEIGHT);
    }
}
