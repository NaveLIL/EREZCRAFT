package pro.erez.clientui.vehicle;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.clientui.BrandAssets;
import pro.erez.interstice.client.*;
import pro.erez.interstice.vehicle.*;
import pro.erez.clientui.audio.RadioScreen;
import net.minecraft.client.gui.components.Tooltip;

/** Presentation only. The existing EitanScreen still owns held driving keys and camera lifecycle. */
public final class EitanDashboard {
    public final Map<String,Button> actions=new LinkedHashMap<>();
    public final VehicleLayout.Dashboard layout;
    private final Screen screen;
    private final EitanController vehicle;
    private final IntSupplier monitor;
    private final List<Button> widgets=new ArrayList<>();
    private long sampled=-1;
    private String[] values={"—","—","—"};
    private String reason="";
    private final String[] keys={"engine","parking","lights","ramp","door","roof","radio","access","exit"};
    public EitanDashboard(Screen screen,EitanController vehicle,IntSupplier monitor,IntConsumer setMonitor,Consumer<Button> add){
        this.screen=screen;this.vehicle=vehicle;this.monitor=monitor;layout=VehicleLayout.dashboard(screen.width,screen.height);
        String[] views={"panorama","left","center","right","rear"};int[] indexes={-1,0,1,2,-2};
        for(int i=0;i<5;i++){int view=indexes[i];create("view_"+views[i],VehicleTheme.tr(views[i]),layout.views().get(i),b->setMonitor.accept(view),add);}
        for(int i=0;i<keys.length;i++){int action=i;create(keys[i],VehicleTheme.tr(keys[i]),layout.controls().get(i),b->act(action),add);}
        create("close","×",layout.close(),b->screen.onClose(),add);sample();
    }
    private void create(String id,String label,VehicleLayout.Rect r,Button.OnPress press,Consumer<Button> add){
        var b=new VehicleTheme.StateButton(r,Component.literal(label),press);actions.put(id,b);widgets.add(b);add.accept(b);
    }
    private void act(int action){
        switch(action){
            case 0 -> EitanClient.action(vehicle,0,0);
            case 1 -> EitanClient.action(vehicle,4,0);
            case 2 -> EitanClient.action(vehicle,1,0);
            case 3 -> mechanism(0,vehicle.target[0]<.5);
            case 4 -> mechanism(1,vehicle.target[1]<.5);
            case 5 -> {boolean open=true;for(int i=2;i<6;i++)if(vehicle.target[i]>.5||vehicle.progress[i]>.01)open=false;for(int i=2;i<6;i++)mechanism(i,open);}
            case 6 -> Minecraft.getInstance().setScreen(new RadioScreen(screen,vehicle));
            case 7 -> PacketDistributor.sendToServer(new VehicleNetwork.Request(vehicle.getBlockPos(),0,""));
            case 8 -> {EitanClient.action(vehicle,3,0);screen.onClose();}
        }
    }
    private void mechanism(int channel,boolean open){EitanClient.action(vehicle,5,channel+(open?16:0));}
    private void sample(){
        var mc=Minecraft.getInstance();long tick=mc.level==null?0:mc.level.getGameTime();if(sampled==tick)return;sampled=tick;
        if(tick%4==0||values[0].equals("—"))values=new String[]{VehicleTheme.speed(vehicle.speed)+" "+VehicleTheme.tr("kmh"),VehicleTelemetry.duration(vehicle.fuelTicks),Integer.bitCount(vehicle.occupiedMask)+" / "+EitanData.SEATS.size()};
        reason=Component.translatable("interstice.eitan."+vehicle.brakeStatus()).getString();
        var rider=mc.player==null?null:mc.player.getVehicle();boolean front=rider instanceof EitanSeatEntity seat&&seat.matches(vehicle)&&seat.seatIndex()<3;
        for(String id:new String[]{"engine","parking","lights"}){var b=actions.get(id);b.active=front;b.setTooltip(front?null:Tooltip.create(Component.translatable("vehicle.erezcraft_ui.front_seat_required")));}
        boolean[] on={vehicle.engine,vehicle.parking(),vehicle.lights,vehicle.target[0]>.5,vehicle.target[1]>.5,vehicle.target[2]>.5||vehicle.target[3]>.5||vehicle.target[4]>.5||vehicle.target[5]>.5};
        for(int i=0;i<6;i++){
            String state=VehicleTheme.tr(i>=3?(on[i]?"open":"closed"):i==1?(on[i]?"engaged":"released"):(on[i]?"on":"off"));
            if(i>=3){int start=i==3?0:i==4?1:2,end=i==5?6:start+1;boolean moving=false,blocked=false;for(int c=start;c<end;c++){moving|=Math.abs(vehicle.progress[c]-vehicle.target[c])>.001;blocked|=(vehicle.blockedMask&(1<<c))!=0;}if(blocked)state=VehicleTheme.tr("blocked");else if(moving)state=VehicleTheme.tr(on[i]?"opening":"closing");}
            String message=VehicleTheme.tr(keys[i])+"\n"+state;Button b=actions.get(keys[i]);if(!b.getMessage().getString().equals(message))b.setMessage(Component.literal(message));
            ((VehicleTheme.StateButton)b).selected=on[i];
        }
        actions.get("radio").setMessage(Component.literal(VehicleTheme.tr("radio")+" · "+RadioScreen.stationName(vehicle.radioStation)));
    }
    public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        sample();g.fill(0,0,screen.width,screen.height,0xf210151a);
        var mc=Minecraft.getInstance();VehicleTheme.header(g,VehicleTheme.tr("eitan_name")+" / E01",VehicleTheme.tr(mc.player!=null&&vehicle.pilot(mc.player)?"driver":"crew"),screen.width);
        VehicleTheme.panel(g,layout.left());if(layout.right()!=null)VehicleTheme.panel(g,layout.right());
        var r=layout.camera();g.fill(r.x(),r.y(),r.right(),r.bottom(),0xff0a1014);g.renderOutline(r.x(),r.y(),r.width(),r.height(),BrandAssets.EDGE);
        int view=monitor.getAsInt();double aspect=(view>=0&&view<3?1:3)*EitanCameraOptics.DISPLAY_ASPECT;
        String[] names={"panorama","left","center","right","rear"};int[] ids={-1,0,1,2,-2};for(int i=0;i<5;i++)((VehicleTheme.StateButton)actions.get("view_"+names[i])).selected=view==ids[i];
        int w=Math.min(r.width()-2,(int)((r.height()-2)*aspect)),h=(int)(w/aspect);
        if(w>1&&h>1)EitanCameras.gui(g,r.x()+(r.width()-w)/2,r.y()+(r.height()-h)/2,w,h,view,vehicle);
        var feedback=VehicleFeedback.current();VehicleTheme.text(g,feedback==null?reason:feedback,layout.status().x()+2,layout.status().y()+3,layout.status().width()-4,feedback==null&&vehicle.brakeStatus().equals("ready")?BrandAssets.ACCENT:0xffe2a48e);
        VehicleTheme.metrics(g,layout.metrics(),new String[]{VehicleTheme.tr("speed"),VehicleTheme.tr("fuel"),VehicleTheme.tr("aboard")},values);
        String controls=VehicleTheme.tr("close_hint");VehicleTheme.text(g,controls,10,screen.height-12,screen.width-20,BrandAssets.MUTED);
        for(var b:widgets)b.render(g,mouseX,mouseY,partial);
    }
}
