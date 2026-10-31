package pro.erez.clientui.mixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.vehicle.VehicleTheme;

@Mixin(AbstractButton.class)
public abstract class VehicleButtonMixin {
    @Inject(method="renderWidget",at=@At("HEAD"),cancellable=true)
    private void erez$vehicleButton(GuiGraphics g,int x,int y,float partial,CallbackInfo ci){if((Object)this instanceof Button button&&VehicleTheme.managed(Minecraft.getInstance().screen)){VehicleTheme.button(g,button);ci.cancel();}}
}
