package pro.erez.interstice.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.interstice.vehicle.HummerSeatEntity;
import pro.erez.interstice.vehicle.HummerSeatedPose;

/** Keep camera interpolation, picking and server eye rays at the same seat height. */
@Mixin(Entity.class)
public abstract class HummerSeatedEyeMixin {
    @Inject(method = "getEyeHeight()F", at = @At("RETURN"), cancellable = true)
    private void interstice$h01seatedEye(CallbackInfoReturnable<Float> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof HummerSeatEntity)
            result.setReturnValue(HummerSeatedPose.EYE_HEIGHT);
    }
    @Inject(method = "getEyeY()D", at = @At("RETURN"), cancellable = true)
    private void interstice$h01seatedEyeY(CallbackInfoReturnable<Double> result) {
        if ((Object)this instanceof Player player && player.getVehicle() instanceof HummerSeatEntity)
            result.setReturnValue(player.getY() + HummerSeatedPose.EYE_HEIGHT);
    }
}
