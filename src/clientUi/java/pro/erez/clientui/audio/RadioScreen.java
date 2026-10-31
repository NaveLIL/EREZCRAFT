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
    private final Screen parent;private final Button[] presets=new Button[3];
    private final java.util.function.IntSupplier station;private final java.util.function.BooleanSupplier powered,front,hosted;private final java.util.function.IntConsumer select;
    public RadioScreen(Screen parent,EitanController c){super(Component.translatable("vehicle.erezcraft_ui.radio"));this.parent=parent;station=()->c.radioStation;powered=c::powered;hosted=()->VehicleAudio.hosted(c);front=()->minecraft.player!=null&&minecraft.player.getVehicle() instanceof EitanSeatEntity seat&&seat.matches(c)&&seat.seatIndex()<3;select=s->EitanClient.action(c,7,s);}
    public RadioScreen(Screen parent,pro.erez.interstice.ship.SkatHelmEntity h){super(Component.translatable("vehicle.erezcraft_ui.radio"));this.parent=parent;station=()->h.radioStation;powered=h::radioPowered;hosted=()->h.radioHosted&&net.neoforged.fml.ModList.get().isLoaded("voicechat");front=()->minecraft.getConnection()!=null&&minecraft.getConnection().hasChannel(VehicleRadioNetwork.SkatStation.TYPE)&&minecraft.player!=null&&minecraft.player.getVehicle() instanceof pro.erez.interstice.ship.SkatSeatEntity seat&&seat.controls(h);select=s->net.neoforged.neoforge.network.PacketDistributor.sendToServer(new VehicleRadioNetwork.SkatStation(h.getBlockPos(),s));}
    public static String stationName(int station){return station==1?"Galgalatz":station==2?"Galei Tzahal":VehicleTheme.tr("off");}
    @Override protected void init(){int w=Math.min(360,width-24),x=(width-w)/2,y=Math.max(12,(height-214)/2);for(int i=0;i<3;i++){int value=i;var b=new VehicleTheme.StateButton(new VehicleLayout.Rect(x+12,y+36+i*31,w-24,25),Component.literal(stationName(i)),button->select.accept(value));presets[i]=addRenderableWidget(b);}
        addRenderableWidget(new AbstractSliderButton(x+12,y+135,w-24,20,Component.empty(),ClientUi.RADIO_VOLUME.get()){
            {updateMessage();}
            @Override protected void updateMessage(){setMessage(Component.translatable("vehicle.erezcraft_ui.radio_volume",Math.round(value*100)));}
            @Override protected void applyValue(){ClientUi.RADIO_VOLUME.set(value);}
        });
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+12,y+182,w-24,22).build());}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){g.fill(0,0,width,height,0xf210151a);int w=Math.min(360,width-24),x=(width-w)/2,y=Math.max(12,(height-214)/2);VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,w,214));VehicleTheme.text(g,title.getString(),x+12,y+12,w-24,BrandAssets.ACCENT);
        for(int i=0;i<3;i++){presets[i].active=front.getAsBoolean();((VehicleTheme.StateButton)presets[i]).selected=station.getAsInt()==i;}
        String status=!ClientUi.VEHICLE_RADIO.get()?"disabled":station.getAsInt()==0?"off":!powered.getAsBoolean()?"engine_off":hosted.getAsBoolean()?VoiceRadioClient.status():VehicleAudio.radioStatus();if(hosted.getAsBoolean()&&status.equals("playing"))status=DirectRadio.enabled()?"direct_playing":"shared_playing";
        VehicleTheme.text(g,Component.translatable("vehicle.erezcraft_ui.radio_"+status).getString(),x+12,y+166,w-24,BrandAssets.MUTED);for(var widget:renderables)widget.render(g,mx,my,dt);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){ClientUi.SPEC.save();minecraft.setScreen(parent);}
}
