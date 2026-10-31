package pro.erez.clientui.mixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.vehicle.VehicleFeedback;
import pro.erez.interstice.client.EitanScreen;

@Mixin(Gui.class)
public abstract class VehicleFeedbackMixin {
    @Inject(method="setOverlayMessage",at=@At("HEAD"))
    private void erez$feedback(Component text,boolean animate,CallbackInfo ci){if(Minecraft.getInstance().screen instanceof EitanScreen)VehicleFeedback.accept(text);}
}
