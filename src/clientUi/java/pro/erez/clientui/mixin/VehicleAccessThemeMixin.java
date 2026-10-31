package pro.erez.clientui.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.*;
import pro.erez.clientui.vehicle.*;
import pro.erez.interstice.vehicle.VehicleNetwork;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.VehicleAccessScreen",remap=false)
public abstract class VehicleAccessThemeMixin extends Screen {
    @Shadow @Final private VehicleNetwork.Panel data;
    private VehicleAccessThemeMixin(){super(Component.empty());}
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$render(GuiGraphics g,int mx,int my,float dt,CallbackInfo ci){
        if(!ClientUi.vehicleEnabled())return;ci.cancel();g.fill(0,0,width,height,0x9910151a);int x=width/2-135,y=height/2-100;VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,270,200));
        VehicleTheme.text(g,title.getString(),x+16,y+14,238,BrandAssets.ACCENT);VehicleTheme.text(g,Component.translatable(data.owner()?"interstice.vehicle.owner_hint":data.admitted()?"interstice.vehicle.crew_hint":data.configured()?"interstice.vehicle.pin_hint":"interstice.vehicle.unconfigured").getString(),x+16,y+37,238,BrandAssets.MUTED);
        for(var widget:renderables)widget.render(g,mx,my,dt);
    }
}
