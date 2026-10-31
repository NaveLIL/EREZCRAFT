package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.clientui.ClientUi;
import pro.erez.clientui.vehicle.CockpitView;

@Pseudo
@Mixin(targets="snownee.jade.overlay.OverlayRenderer",remap=false)
public abstract class CockpitJadeMixin {
    @Inject(method="shouldShow",at=@At("HEAD"),cancellable=true)
    private static void erez$cockpit(CallbackInfoReturnable<Boolean> ci){if(ClientUi.vehicleEnabled()&&CockpitView.eitan())ci.setReturnValue(false);}
}
