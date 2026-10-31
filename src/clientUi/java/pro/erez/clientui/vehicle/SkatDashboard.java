package pro.erez.clientui.vehicle;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.clientui.BrandAssets;
import pro.erez.interstice.client.SkatClient;
import pro.erez.interstice.ship.SkatNetwork;
import pro.erez.interstice.vehicle.VehicleNetwork;

/** The left view is the already rendered world, not a second camera or a simulated scene. */
public final class SkatDashboard {
    public final Map<Integer,Button> switches=new LinkedHashMap<>();
    private final List<Button> widgets=new ArrayList<>();
    private final Screen screen;private final Button radioButton;
    private final BlockPos helm;
    private final IntSupplier mask;
    private final VehicleLayout.Rect frame,view,metrics,controls;
    private final boolean wide;
    private long sampled=-1;
    private int lastMask=-1,left=-1,right=-1;
    private String[] values={"—","—","—"};
    public SkatDashboard(Screen screen,BlockPos helm,IntSupplier mask,Consumer<Button> add){
        this.screen=screen;this.helm=helm;this.mask=mask;wide=screen.width>=520&&screen.height>=290;
        int leftWidth=screen.width-16-(wide?140:0),bottom=screen.height-18;
        frame=new VehicleLayout.Rect(8,29,leftWidth,bottom-29);controls=wide?new VehicleLayout.Rect(leftWidth+16,29,screen.width-leftWidth-24,bottom-29):new VehicleLayout.Rect(14,bottom-71,leftWidth-12,65);
        metrics=new VehicleLayout.Rect(14,wide?bottom-47:controls.y()-35,leftWidth-12,28);view=new VehicleLayout.Rect(14,35,leftWidth-12,Math.max(20,metrics.y()-54));
        int i=0;
        for(int channel:new int[]{2,1,4}){
            int c=channel;var r=wide?new VehicleLayout.Rect(controls.x()+6,controls.y()+23+36*i++,controls.width()-12,30):new VehicleLayout.Rect(controls.x()+i++*(controls.width()/3),controls.y(),controls.width()/3-3,30);
            var b=new VehicleTheme.StateButton(r,Component.empty(),button->PacketDistributor.sendToServer(new SkatNetwork.Lighting(helm,c,(mask.getAsInt()&c)==0)));switches.put(c,b);widgets.add(b);add.accept(b);
        }
        var radio=wide?new VehicleLayout.Rect(controls.x()+6,controls.y()+135,controls.width()-12,22):new VehicleLayout.Rect(controls.x(),controls.y()+37,controls.width()/2-2,20);
        radioButton=addButton(radio,VehicleTheme.tr("radio"),b->{var mc=Minecraft.getInstance();if(mc.level!=null&&mc.level.getBlockEntity(helm) instanceof pro.erez.interstice.ship.SkatHelmEntity h)mc.setScreen(new pro.erez.clientui.audio.RadioScreen(screen,h));},add);
        var access=wide?new VehicleLayout.Rect(controls.x()+6,controls.y()+164,controls.width()-12,22):new VehicleLayout.Rect(controls.x()+controls.width()/2+2,controls.y()+37,controls.width()/2-2,20);
        addButton(access,VehicleTheme.tr("access"),b->PacketDistributor.sendToServer(new VehicleNetwork.Request(helm,0,"")),add);
        addButton(new VehicleLayout.Rect(screen.width-28,6,20,17),"×",b->screen.onClose(),add);sample();
    }
    private Button addButton(VehicleLayout.Rect r,String label,Button.OnPress press,Consumer<Button> add){var b=new VehicleTheme.StateButton(r,Component.literal(label),press);widgets.add(b);add.accept(b);return b;}
    private void sample(){
        var connection=Minecraft.getInstance().getConnection();radioButton.active=connection!=null&&connection.hasChannel(pro.erez.interstice.vehicle.VehicleRadioNetwork.SkatStation.TYPE);
        int now=mask.getAsInt();if(now!=lastMask){lastMask=now;switches.forEach((channel,b)->{boolean on=(now&channel)!=0;((VehicleTheme.StateButton)b).selected=on;b.setMessage(Component.literal(Component.translatable("screen.interstice.skat_light_"+channel).getString()+"\n"+VehicleTheme.tr(on?"on":"off")));});}
        var mc=Minecraft.getInstance();long tick=mc.level==null?0:mc.level.getGameTime();if(sampled==tick||tick%4!=0&&sampled>=0)return;sampled=tick;
        left=VehicleTelemetry.shipFuel(helm,true);right=VehicleTelemetry.shipFuel(helm,false);
        values=new String[]{VehicleTheme.speed(SkatClient.displayedSpeed())+" "+VehicleTheme.tr("kmh"),VehicleTelemetry.duration(left),VehicleTelemetry.duration(right)};
    }
    public void render(GuiGraphics g,int x,int y,float partial){
        sample();g.fill(0,0,screen.width,screen.height,0x7710151a);VehicleTheme.header(g,VehicleTheme.tr("skat_name")+" / SK05",VehicleTheme.tr("bridge"),screen.width);
        VehicleTheme.panel(g,frame,0x50181c22);if(wide)VehicleTheme.panel(g,controls);
        g.renderOutline(view.x(),view.y(),view.width(),view.height(),BrandAssets.EDGE);VehicleTheme.text(g,VehicleTheme.tr("bridge_view"),view.x()+6,view.y()+6,view.width()-12,BrandAssets.ACCENT);
        String status=left<0||right<0?VehicleTheme.tr("telemetry_wait"):left==0||right==0?VehicleTheme.tr("ship_no_fuel"):VehicleTheme.tr("ship_fueled");
        VehicleTheme.text(g,status,metrics.x()+3,metrics.y()-14,metrics.width()-6,left==0||right==0?0xffe2a48e:BrandAssets.ACCENT);
        VehicleTheme.metrics(g,metrics,new String[]{VehicleTheme.tr("speed"),VehicleTheme.tr("port_engine"),VehicleTheme.tr("starboard_engine")},values);
        if(wide){VehicleTheme.text(g,VehicleTheme.tr("lighting"),controls.x()+6,controls.y()+8,controls.width()-12,BrandAssets.ACCENT);var lines=Minecraft.getInstance().font.split(Component.literal(VehicleTheme.tr("bunker_hint")),controls.width()-14);int yy=controls.y()+198;for(var line:lines){if(yy+9>controls.bottom()-8)break;g.drawString(Minecraft.getInstance().font,line,controls.x()+7,yy,BrandAssets.MUTED,false);yy+=10;}}
        VehicleTheme.text(g,VehicleTheme.tr("ship_close_hint"),10,screen.height-12,screen.width-20,BrandAssets.MUTED);
        for(var b:widgets)b.render(g,x,y,partial);
    }
}
