package pro.erez.interstice.vehicle;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A player's own listening preference; never a station URL or another player's rights. */
@EventBusSubscriber(modid="interstice",bus=EventBusSubscriber.Bus.MOD)
public final class VehicleRadioNetwork {
    public record Listen(boolean enabled) implements CustomPacketPayload {
        public static final Type<Listen> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("interstice","vehicle_radio_listen"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Listen> STREAM=StreamCodec.of((b,p)->b.writeBoolean(p.enabled),b->new Listen(b.readBoolean()));
        @Override public Type<Listen> type(){return TYPE;}
    }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){event.registrar("vehicle-radio-v1").optional().playToServer(Listen.TYPE,Listen.STREAM,(p,c)->c.enqueueWork(()->{if(net.neoforged.fml.ModList.get().isLoaded("voicechat"))VehicleRadio.listening(c.player().getUUID(),p.enabled);}));}
    private VehicleRadioNetwork(){}
}
