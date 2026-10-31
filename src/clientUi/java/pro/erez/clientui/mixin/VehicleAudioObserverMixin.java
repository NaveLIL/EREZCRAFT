package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.interstice.vehicle.EitanController;
import pro.erez.clientui.audio.VehicleAudio;
@Pseudo
@Mixin(targets="pro.erez.interstice.vehicle.EitanController",remap=false)
public abstract class VehicleAudioObserverMixin {
    @Inject(method="tick",at=@At("RETURN"))
    private void erez$audio(CallbackInfo ci){var c=(EitanController)(Object)this;if(c.getLevel()!=null&&c.getLevel().isClientSide)VehicleAudio.observe(c);}
}
