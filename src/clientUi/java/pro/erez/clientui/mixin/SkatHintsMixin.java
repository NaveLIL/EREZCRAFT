package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import pro.erez.clientui.ClientUi;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.SkatInteractionHints",remap=false)
public abstract class SkatHintsMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private static void erez$replaceHint(RenderGuiEvent.Post event,CallbackInfo ci){if(ClientUi.vehicleEnabled())ci.cancel();}
}
