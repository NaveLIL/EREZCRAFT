package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import pro.erez.clientui.ClientUi;
import pro.erez.clientui.vehicle.VehicleHud;
import pro.erez.interstice.client.EitanClient;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.EitanClient",remap=false)
public abstract class EitanHudMixin {
    @Inject(method="hud",at=@At("HEAD"),cancellable=true)
    private static void erez$hud(RenderGuiEvent.Post event,CallbackInfo ci){if(ClientUi.vehicleEnabled()){VehicleHud.eitan(event.getGuiGraphics(),EitanClient.vehicle());ci.cancel();}}
}
