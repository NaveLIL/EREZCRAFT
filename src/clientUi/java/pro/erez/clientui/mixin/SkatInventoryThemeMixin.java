package pro.erez.clientui.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.*;
import pro.erez.clientui.vehicle.*;
import pro.erez.interstice.ship.SkatCargoMenu;

/** Keep the real menu, slots, transfer rules and tooltip handling. */
@Pseudo
@Mixin(targets="pro.erez.interstice.client.SkatCargoScreen",remap=false)
public abstract class SkatInventoryThemeMixin extends AbstractContainerScreen<SkatCargoMenu> {
    private SkatInventoryThemeMixin(SkatCargoMenu menu,Inventory inventory,Component title){super(menu,inventory,title);}
    @Inject(method="renderBg",at=@At("HEAD"),cancellable=true)
    private void erez$background(GuiGraphics g,float partial,int mx,int my,CallbackInfo ci){
        if(!ClientUi.vehicleEnabled())return;ci.cancel();VehicleTheme.panel(g,new VehicleLayout.Rect(leftPos,topPos,imageWidth,imageHeight));
        for(var slot:menu.slots){int x=leftPos+slot.x,y=topPos+slot.y;g.fill(x-1,y-1,x+17,y+17,BrandAssets.EDGE);g.fill(x,y,x+16,y+16,0xff10151a);}
    }
    @Inject(method="renderLabels",at=@At("HEAD"),cancellable=true)
    private void erez$labels(GuiGraphics g,int mx,int my,CallbackInfo ci){if(!ClientUi.vehicleEnabled())return;ci.cancel();VehicleTheme.text(g,title.getString(),titleLabelX,titleLabelY,imageWidth-titleLabelX-62,BrandAssets.ACCENT);g.drawString(font,playerInventoryTitle,inventoryLabelX,inventoryLabelY,BrandAssets.MUTED,false);}
}
