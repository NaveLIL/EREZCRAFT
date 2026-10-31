package pro.erez.clientui.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.ClientUi;
import pro.erez.clientui.vehicle.EitanDashboard;
import pro.erez.interstice.vehicle.EitanController;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.EitanScreen",remap=false)
public abstract class EitanDashboardMixin extends Screen {
    @Shadow @Final private EitanController vehicle;
    @Shadow private int monitor;
    @Unique private EitanDashboard erez$dashboard;
    private EitanDashboardMixin(){super(Component.empty());}
    @Inject(method="init",at=@At("HEAD"),cancellable=true)
    private void erez$init(CallbackInfo ci){
        if(ClientUi.vehicleEnabled()){erez$dashboard=new EitanDashboard(this,vehicle,()->monitor,v->monitor=v,b->addRenderableWidget(b));ci.cancel();}
    }
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$render(GuiGraphics g,int x,int y,float partial,CallbackInfo ci){if(ClientUi.vehicleEnabled()&&erez$dashboard!=null){erez$dashboard.render(g,x,y,partial);ci.cancel();}}
}
