package pro.erez.clientui.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.ClientUi;
import pro.erez.clientui.vehicle.SkatDashboard;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.SkatLightingScreen",remap=false)
public abstract class SkatDashboardMixin extends Screen {
    @Shadow @Final public BlockPos helm;
    @Shadow private int mask;
    @Shadow @Final private java.util.Map<Integer,net.minecraft.client.gui.components.Button> switches;
    @Unique private SkatDashboard erez$dashboard;
    private SkatDashboardMixin(){super(Component.empty());}
    @Inject(method="init",at=@At("HEAD"),cancellable=true)
    private void erez$init(CallbackInfo ci){if(ClientUi.vehicleEnabled()){switches.clear();erez$dashboard=new SkatDashboard(this,helm,()->mask,b->addRenderableWidget(b));switches.putAll(erez$dashboard.switches);ci.cancel();}}
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$render(GuiGraphics g,int x,int y,float partial,CallbackInfo ci){if(ClientUi.vehicleEnabled()&&erez$dashboard!=null){erez$dashboard.render(g,x,y,partial);ci.cancel();}}
}
