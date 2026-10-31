package pro.erez.clientui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
public final class BrandButton extends Button{
    public final String action;private final boolean primary;
    public BrandButton(String action,String label,int x,int y,int w,int h,boolean primary,OnPress press){super(x,y,w,h,Component.literal(label),press,DEFAULT_NARRATION);this.action=action;this.primary=primary;}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){boolean focus=isHoveredOrFocused();int bg=primary?(focus?0xFFC2D8DE:BrandAssets.ACCENT):(focus?0xFF29333C:0xFF222A30);g.fill(getX(),getY(),getX()+width,getY()+height,bg);int edge=focus?BrandAssets.SAND:BrandAssets.EDGE;g.renderOutline(getX(),getY(),width,height,edge);int color=!active?0xFF78858D:primary?BrandAssets.BG:BrandAssets.TEXT;BrandAssets.fitted(g,getMessage().getString(),getX()+7,getY()+(height-8)/2,width-14,color);}
}
