package pro.erez.interstice.client;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import pro.erez.interstice.vehicle.RoadInventoryMenu;

/** Native inventory protocol; rows have the same filters as item automation. */
public final class RoadInventoryScreen extends AbstractContainerScreen<RoadInventoryMenu> {
    public RoadInventoryScreen(RoadInventoryMenu menu,Inventory player,Component title){super(menu,player,title);imageWidth=270;inventoryLabelX=102;imageHeight=222;inventoryLabelY=129;}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){g.fill(leftPos-1,topPos-1,leftPos+271,topPos+223,0xff506878);g.fill(leftPos,topPos,leftPos+270,topPos+222,0xff111b23);for(var slot:menu.slots){g.fill(leftPos+slot.x-1,topPos+slot.y-1,leftPos+slot.x+17,topPos+slot.y+17,0xff607582);g.fill(leftPos+slot.x,topPos+slot.y,leftPos+slot.x+16,topPos+slot.y+16,0xff26343e);}}
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){g.drawString(font,title,8,5,0xffd3e4e9,false);g.drawString(font,playerInventoryTitle,102,129,0xffb8cbd3,false);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){super.render(g,mx,my,partial);String[] labels={"fill","base","surface","bridge","fuel","output"};for(int row=0;row<6;row++)g.drawString(font,font.plainSubstrByWidth(Component.translatable("interstice.rd01.stock."+labels[row]).getString(),86),leftPos+8,topPos+22+row*18,0xffb8cbd3,false);renderTooltip(g,mx,my);}
}