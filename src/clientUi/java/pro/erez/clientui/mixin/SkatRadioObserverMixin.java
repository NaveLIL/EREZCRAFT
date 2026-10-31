package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Pseudo
@Mixin(targets="pro.erez.interstice.ship.SkatHelmEntity",remap=false)
public abstract class SkatRadioObserverMixin {
    @Inject(method="<init>",at=@At("RETURN"))
    private void erez$radio(CallbackInfo ci){pro.erez.clientui.audio.DirectRadio.observe((net.minecraft.world.level.block.entity.BlockEntity)(Object)this);}
}
