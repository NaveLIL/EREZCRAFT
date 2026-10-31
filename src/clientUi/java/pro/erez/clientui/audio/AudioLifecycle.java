package pro.erez.clientui.audio;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import pro.erez.clientui.ClientUi;
@EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class AudioLifecycle {
    @SubscribeEvent public static void reloaded(SoundEngineLoadEvent event){Minecraft.getInstance().execute(VehicleAudio::reset);}
    private AudioLifecycle(){}
}
