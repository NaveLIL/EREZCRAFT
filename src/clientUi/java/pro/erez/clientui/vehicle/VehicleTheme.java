package pro.erez.clientui.vehicle;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import pro.erez.clientui.*;
import pro.erez.interstice.client.*;

public final class VehicleTheme {
    public static String tr(String key,Object... args){return I18n.get("vehicle.erezcraft_ui."+key,args);}
    public static boolean managed(Screen s){
        return ClientUi.vehicleEnabled()&&(s instanceof EitanScreen||s instanceof pro.erez.clientui.audio.RadioScreen||s instanceof SkatLightingScreen||s instanceof SkatCargoPanelScreen||s instanceof VehicleAccessScreen);
    }
    public static void panel(GuiGraphics g,VehicleLayout.Rect r){panel(g,r,BrandAssets.PANEL);}
    public static void panel(GuiGraphics g,VehicleLayout.Rect r,int fill){g.fill(r.x(),r.y(),r.right(),r.bottom(),fill);g.renderOutline(r.x(),r.y(),r.width(),r.height(),BrandAssets.EDGE);}
    public static void text(GuiGraphics g,String text,int x,int y,int width,int color){BrandAssets.fitted(g,text,x,y,width,color);}
    public static void button(GuiGraphics g,Button b){
        boolean focus=b.isHoveredOrFocused();int x=b.getX(),y=b.getY(),w=b.getWidth(),h=b.getHeight();
        boolean selected=b instanceof StateButton state&&state.selected;
        g.fill(x,y,x+w,y+h,selected?BrandAssets.ACCENT:focus?0xff29333c:0xff222a30);g.renderOutline(x,y,w,h,focus?BrandAssets.SAND:BrandAssets.EDGE);
        var font=Minecraft.getInstance().font;String value=b.getMessage().getString();String[] lines=value.split("\n",-1);
        int lineHeight=9,start=y+(h-lines.length*lineHeight)/2;
        for(int i=0;i<lines.length;i++)text(g,lines[i],x+5,start+i*lineHeight,w-10,!b.active?0xff78858d:selected?BrandAssets.BG:i==0?BrandAssets.TEXT:BrandAssets.MUTED);
    }
    public static final class StateButton extends Button {
        public boolean selected;
        public StateButton(VehicleLayout.Rect r,Component label,OnPress press){super(r.x(),r.y(),r.width(),r.height(),label,press,DEFAULT_NARRATION);}
    }
    public static void header(GuiGraphics g,String title,String role,int width){
        text(g,title,10,9,Math.max(80,width/2),BrandAssets.ACCENT);
        if(width>=450)text(g,role,width/2,9,width/2-38,BrandAssets.MUTED);
    }
    public static void metrics(GuiGraphics g,VehicleLayout.Rect r,String[] labels,String[] values){
        int gap=3,w=(r.width()-2*gap)/3;
        for(int i=0;i<3;i++){int x=r.x()+i*(w+gap);g.fill(x,r.y(),x+w,r.bottom(),0xff222a30);g.renderOutline(x,r.y(),w,r.height(),BrandAssets.EDGE);text(g,labels[i],x+5,r.y()+4,w-10,BrandAssets.MUTED);text(g,values[i],x+5,r.y()+16,w-10,BrandAssets.TEXT);}
    }
    public static String speed(float meters){return Float.isFinite(meters)&&meters>=0?String.format(Locale.ROOT,"%.1f",meters*3.6F):"—";}
    private VehicleTheme(){}
}
