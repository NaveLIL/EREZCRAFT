package pro.erez.clientui;

import earth.terrarium.heracles.client.HeraclesClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Initializes Heracles' upstream client registry supplier, including after leaving a local world. */
@EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT)
public final class HeraclesIntegration {
    private HeraclesIntegration() {}
    @SubscribeEvent public static void disconnected(ClientPlayerNetworkEvent.LoggingOut event) {
        if (ModList.get().isLoaded("heracles")) HeraclesClient.init();
    }
    @EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
            if (ModList.get().isLoaded("heracles")) event.enqueueWork(HeraclesClient::init);
        }
    }
}
