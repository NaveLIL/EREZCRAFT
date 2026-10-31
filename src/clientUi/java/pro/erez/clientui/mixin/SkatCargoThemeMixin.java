package pro.erez.clientui.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.*;
import pro.erez.clientui.vehicle.*;

@Pseudo
@Mixin(targets="pro.erez.interstice.client.SkatCargoPanelScreen",remap=false)
public abstract class SkatCargoThemeMixin extends Screen {
    private SkatCargoThemeMixin(){super(Component.empty());}
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$render(GuiGraphics g,int mx,int my,float dt,CallbackInfo ci){
        if(!ClientUi.vehicleEnabled())return;ci.cancel();g.fill(0,0,width,height,0x9910151a);int x=width/2-140,y=height/2-78;VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,280,154));
        VehicleTheme.text(g,title.getString(),x+14,y+12,252,BrandAssets.ACCENT);VehicleTheme.text(g,Component.translatable("interstice.skat.loading_hint").getString(),x+14,y+28,252,BrandAssets.MUTED);
        VehicleTheme.text(g,Component.translatable("interstice.skat.stairs_hint").getString(),x+14,y+130,252,BrandAssets.MUTED);for(var widget:renderables)widget.render(g,mx,my,dt);
    }
}
