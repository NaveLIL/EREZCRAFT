package pro.erez.clientui.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import pro.erez.clientui.BrandAssets;
import pro.erez.interstice.client.SkatClient;
import pro.erez.interstice.vehicle.EitanController;

/** Small cached telemetry card above vanilla vitals; no camera work and no packets. */
public final class VehicleHud {
    private static long sampled=-1;
    private static Object source;
    private static String speed="—",fuel="",status="";
    public static void reset(){sampled=-1;source=null;speed="—";fuel=status="";}
    public static void eitan(GuiGraphics g,EitanController c){
        if(c==null)return;var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null||mc.screen!=null||mc.options.hideGui||CockpitView.eitan())return;
        long tick=mc.level.getGameTime();if(source!=c||sampled!=tick&&tick%4==0){source=c;sampled=tick;speed=VehicleTheme.speed(c.speed);fuel=VehicleTheme.tr("fuel")+" "+VehicleTelemetry.duration(c.fuelTicks);status=net.minecraft.network.chat.Component.translatable("interstice.eitan."+c.brakeStatus()).getString();}
        draw(g,VehicleTheme.tr("eitan_name"),speed,fuel,status,!c.brakeStatus().equals("ready"));
    }
    public static void skat(GuiGraphics g){
        var mc=Minecraft.getInstance();var state=VehicleTelemetry.skat();if(state==null||mc.player==null||mc.level==null||mc.screen!=null||mc.options.hideGui)return;
        long tick=mc.level.getGameTime();if(!(source instanceof net.minecraft.core.BlockPos p)||!p.equals(state.helm())||sampled!=tick&&tick%4==0){source=state.helm();sampled=tick;speed=VehicleTheme.speed(SkatClient.displayedSpeed());fuel=VehicleTheme.tr("port_short")+" "+VehicleTelemetry.duration(state.leftFuel())+"   "+VehicleTheme.tr("starboard_short")+" "+VehicleTelemetry.duration(state.rightFuel());status=VehicleTheme.tr(state.leftFuel()==0||state.rightFuel()==0?"ship_no_fuel":state.rpm()!=0?"under_power":"neutral");}
        draw(g,VehicleTheme.tr("skat_name"),speed,fuel,status,state.leftFuel()==0||state.rightFuel()==0);
    }
    private static void draw(GuiGraphics g,String name,String speed,String fuel,String status,boolean warning){
        int w=Math.min(158,g.guiWidth()-20),x=g.guiWidth()-w-9,y=Math.max(8,g.guiHeight()-105);VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,w,57));
        VehicleTheme.text(g,name,x+7,y+5,w-14,BrandAssets.ACCENT);
        BrandAssets.text(g,speed,x+7,y+16,1.7f,BrandAssets.TEXT);int numeric=Minecraft.getInstance().font.width(speed);VehicleTheme.text(g,VehicleTheme.tr("kmh"),x+10+(int)(numeric*1.7),y+22,45,BrandAssets.MUTED);
        VehicleTheme.text(g,fuel,x+7,y+36,w-14,BrandAssets.MUTED);VehicleTheme.text(g,status,x+7,y+47,w-14,warning?0xffe2a48e:BrandAssets.TEXT);
    }
    private VehicleHud(){}
}
