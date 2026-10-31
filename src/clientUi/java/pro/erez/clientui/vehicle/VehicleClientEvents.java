package pro.erez.clientui.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import pro.erez.clientui.ClientUi;

@EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT)
public final class VehicleClientEvents {
    private static ClientLevel level;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var current=Minecraft.getInstance().level;
        if(current!=level){level=current;VehicleFeedback.reset();if(ModList.get().isLoaded("interstice")){VehicleHud.reset();VehicleTelemetry.reset();VehicleHints.reset();}}
        if(ModList.get().isLoaded("interstice"))pro.erez.clientui.audio.VehicleAudio.tick();
    }
    @SubscribeEvent public static void hints(RenderGuiEvent.Post event){if(ClientUi.vehicleEnabled())VehicleHints.render(event.getGuiGraphics());}
    private VehicleClientEvents(){}
}
