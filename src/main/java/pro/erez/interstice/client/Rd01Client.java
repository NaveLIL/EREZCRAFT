package pro.erez.interstice.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.interstice.vehicle.*;

public final class Rd01Client {
    private static int lastSeat=-1;
    private static final KeyMapping PANEL=new KeyMapping("key.interstice.rd01_panel",InputConstants.KEY_V,"key.categories.interstice");
    public static void register(IEventBus bus){bus.addListener(Rd01Models::geometry);bus.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent e)->e.register(Rd01Vehicles.INVENTORY_MENU.get(),RoadInventoryScreen::new));bus.addListener(Rd01Models::additional);bus.addListener((RegisterKeyMappingsEvent e)->e.register(PANEL));bus.addListener((EntityRenderersEvent.RegisterRenderers e)->{e.registerBlockEntityRenderer(Rd01Vehicles.CONTROL_ENTITY.get(),Rd01Renderer::new);e.registerEntityRenderer(Rd01Vehicles.SEAT_ENTITY.get(),net.minecraft.client.renderer.entity.NoopRenderer::new);});NeoForge.EVENT_BUS.addListener(Rd01Client::tick);}
    public static Rd01Controller vehicle(){var mc=Minecraft.getInstance();return mc.player!=null&&mc.player.getVehicle() instanceof Rd01SeatEntity s?s.controller():null;}
    public static void action(Rd01Controller c,int action,int index){PacketDistributor.sendToServer(new Rd01Network.Action(c.getBlockPos(),action,index));}
    public static void open(Rd01Network.Panel p){var mc=Minecraft.getInstance();if(mc.level!=null&&mc.level.getBlockEntity(p.controller()) instanceof Rd01Controller c)mc.setScreen(new Rd01Screen(c));}
    public static void tick(ClientTickEvent.Post e){Rd01Effects.tick();var mc=Minecraft.getInstance();var c=vehicle();if(c==null){lastSeat=-1;return;}if(mc.player.getVehicle() instanceof Rd01SeatEntity seat&&lastSeat!=seat.getId()){lastSeat=seat.getId();mc.player.setYRot(seat.initialYaw());mc.player.yRotO=mc.player.getYRot();mc.player.setYHeadRot(mc.player.getYRot());mc.player.setXRot(10);mc.player.xRotO=10;}while(PANEL.consumeClick())mc.setScreen(new Rd01Screen(c));if(!c.pilot(mc.player)||mc.level.getGameTime()%2!=0)return;
        boolean driving=mc.screen==null;int f=driving?(mc.options.keyUp.isDown()?1:0)-(mc.options.keyDown.isDown()?1:0):0,t=driving?(mc.options.keyLeft.isDown()?1:0)-(mc.options.keyRight.isDown()?1:0):0;
        boolean brake=!driving||mc.options.keyJump.isDown();if(mc.screen instanceof Rd01Screen panel&&c.automatic){f=panel.forward();t=panel.turn();brake=panel.braking();}
        PacketDistributor.sendToServer(new Rd01Network.Input(c.getBlockPos(),f,t,brake,driving&&mc.options.keySprint.isDown()));
    }
    private Rd01Client(){}
}
