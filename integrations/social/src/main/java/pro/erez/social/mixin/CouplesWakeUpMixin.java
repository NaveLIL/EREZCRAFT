package pro.erez.social.mixin;

import com.linceros.couplesmod.events.InteractionEvents;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = InteractionEvents.class, remap = false)
public abstract class CouplesWakeUpMixin {
    @Inject(method = "onPlayerWakeUp", at = @At("HEAD"), cancellable = true)
    private static void erez$useSleepFinishedEvent(PlayerWakeUpEvent event, CallbackInfo ci) {
        ci.cancel();
    }
}
