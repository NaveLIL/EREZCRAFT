package pro.erez.interstice.client;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.interstice.vehicle.*;

/** Telemetry and controls only. No scene capture, remote camera or render target. */
public final class HummerScreen extends Screen {
    private final HummerController vehicle;
    public HummerScreen(HummerController c){super(Component.literal("EREZ H01"));vehicle=c;}
    private void button(String text,int x,int y,int action,int index){addRenderableWidget(Button.builder(Component.literal(text),b->HummerClient.action(vehicle,action,index)).bounds(x,y,144,23).build());}
    @Override protected void init(){int x=width/2-152,y=height/2-70;button("Двигатель",x,y,0,0);button("Освещение",x+160,y,1,0);button("Ручник",x,y+29,4,0);button("Капот",x+160,y+29,2,4);String[] names={"Дверь водителя","Передняя правая","Задняя левая","Задняя правая"};for(int i=0;i<4;i++)button(names[i],x+i%2*160,y+58+i/2*29,2,i);button("Задний борт",x,y+116,2,5);button("Покинуть место",x+160,y+116,3,0);
        addRenderableWidget(Button.builder(Component.literal("Доступ к машине"),b->PacketDistributor.sendToServer(new VehicleNetwork.Request(vehicle.getBlockPos(),0,""))).bounds(x,y+145,144,23).build());addRenderableWidget(Button.builder(Component.literal("Готово"),b->onClose()).bounds(x+160,y+145,144,23).build());}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){int x=width/2-164,y=height/2-111;g.fill(x-1,y-1,x+329,y+224,0xff718b94);g.fill(x,y,x+328,y+223,0xff111b22);g.drawString(font,"EREZ H01 · "+String.format(java.util.Locale.ROOT,"%.1f км/ч",vehicle.speed*3.6),x+12,y+10,0xffbad4d5,false);g.drawString(font,"Топливо "+vehicle.fuelTicks/20+" с · "+vehicle.brakeStatus(),x+12,y+25,0xffe3cc99,false);super.render(g,mx,my,partial);}
    @Override public boolean isPauseScreen(){return false;}
}
