package pro.erez.interstice.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.interstice.vehicle.Rd01SeatEntity;
import pro.erez.interstice.vehicle.Rd01SeatedPose;

/** Keep camera interpolation, picking and server eye rays at the same seat height. */
@Mixin(Entity.class)
public abstract class Rd01SeatedEyeMixin {
    @Inject(method = "getEyeHeight()F", at = @At("RETURN"), cancellable = true)
    private void interstice$rd01seatedEye(CallbackInfoReturnable<Float> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof Rd01SeatEntity)
            result.setReturnValue(Rd01SeatedPose.EYE_HEIGHT);
    }
    @Inject(method = "getEyeY()D", at = @At("RETURN"), cancellable = true)
    private void interstice$rd01seatedEyeY(CallbackInfoReturnable<Double> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof Rd01SeatEntity)
            result.setReturnValue(player.getY() + Rd01SeatedPose.EYE_HEIGHT);
    }
}
