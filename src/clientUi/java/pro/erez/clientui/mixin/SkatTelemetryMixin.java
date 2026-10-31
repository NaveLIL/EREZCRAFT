package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.vehicle.VehicleTelemetry;
import pro.erez.interstice.ship.SkatNetwork;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.SkatClient",remap=false)
public abstract class SkatTelemetryMixin {
    @Inject(method="status",at=@At("RETURN"))
    private static void erez$rememberStatus(SkatNetwork.Status status,CallbackInfo ci){VehicleTelemetry.accept(status);}
}
