package pro.erez.clientui.audio;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pro.erez.clientui.*;
import pro.erez.clientui.vehicle.*;
import pro.erez.interstice.client.EitanClient;
import pro.erez.interstice.vehicle.*;

public final class RadioScreen extends Screen {
    private final Screen parent;private final EitanController vehicle;private final Button[] presets=new Button[3];
    public RadioScreen(Screen parent,EitanController vehicle){super(Component.translatable("vehicle.erezcraft_ui.radio"));this.parent=parent;this.vehicle=vehicle;}
    public static String stationName(int station){return station==1?"Galgalatz":station==2?"Galei Tzahal":VehicleTheme.tr("off");}
    @Override protected void init(){int w=Math.min(360,width-24),x=(width-w)/2,y=Math.max(12,(height-214)/2);for(int i=0;i<3;i++){int station=i;var b=new VehicleTheme.StateButton(new VehicleLayout.Rect(x+12,y+36+i*31,w-24,25),Component.literal(stationName(i)),button->EitanClient.action(vehicle,7,station));presets[i]=addRenderableWidget(b);}
        addRenderableWidget(new AbstractSliderButton(x+12,y+135,w-24,20,Component.empty(),ClientUi.RADIO_VOLUME.get()){
            {updateMessage();}
            @Override protected void updateMessage(){setMessage(Component.translatable("vehicle.erezcraft_ui.radio_volume",Math.round(value*100)));}
            @Override protected void applyValue(){ClientUi.RADIO_VOLUME.set(value);}
        });
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+12,y+182,w-24,22).build());}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){g.fill(0,0,width,height,0xf210151a);int w=Math.min(360,width-24),x=(width-w)/2,y=Math.max(12,(height-214)/2);VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,w,214));VehicleTheme.text(g,title.getString(),x+12,y+12,w-24,BrandAssets.ACCENT);
        boolean front=minecraft.player!=null&&minecraft.player.getVehicle() instanceof EitanSeatEntity seat&&seat.matches(vehicle)&&seat.seatIndex()<3;
        for(int i=0;i<3;i++){presets[i].active=front;((VehicleTheme.StateButton)presets[i]).selected=vehicle.radioStation==i;}
        String status=!ClientUi.VEHICLE_RADIO.get()?"disabled":vehicle.radioStation==0?"off":!vehicle.powered()?"engine_off":VehicleAudio.hosted(vehicle)?VoiceRadioClient.status():VehicleAudio.radioStatus();if(VehicleAudio.hosted(vehicle)&&status.equals("playing"))status="shared_playing";
        VehicleTheme.text(g,Component.translatable("vehicle.erezcraft_ui.radio_"+status).getString(),x+12,y+166,w-24,BrandAssets.MUTED);for(var widget:renderables)widget.render(g,mx,my,dt);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){ClientUi.SPEC.save();minecraft.setScreen(parent);}
}
