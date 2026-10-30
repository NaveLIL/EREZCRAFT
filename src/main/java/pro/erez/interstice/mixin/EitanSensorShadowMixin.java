package pro.erez.interstice.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.interstice.client.EitanCameras;

/** The shared Sable sky-shadow framebuffer belongs to the main world view.
 * Our sensor calls GameRenderer directly, outside Veil's perspective guard.
 * Do not overwrite that framebuffer or its camera transform from a sensor.
 */
@Pseudo
@Mixin(targets="dev.ryanhcode.sable.render.sky_light_shadow.SableSkyLightShadows",remap=false)
public abstract class EitanSensorShadowMixin {
    @Inject(method="renderShadowMap",at=@At("HEAD"),cancellable=true)
    private static void interstice$preserveWorldShadowMap(CallbackInfo ci) {
        if (EitanCameras.CAPTURING) ci.cancel();
    }
}
