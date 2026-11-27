package pro.erez.interstice.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import pro.erez.interstice.Interstice;

public final class HummerNetwork {
    public record Input(BlockPos controller,int forward,int turn,boolean brake,boolean boost) implements CustomPacketPayload {
        public static final Type<Input> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Interstice.ID,"hummer_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Input> STREAM=StreamCodec.of((b,p)->{b.writeBlockPos(p.controller);b.writeByte(p.forward);b.writeByte(p.turn);b.writeBoolean(p.brake);b.writeBoolean(p.boost);},b->new Input(b.readBlockPos(),b.readByte(),b.readByte(),b.readBoolean(),b.readBoolean()));
        public Type<Input> type(){return TYPE;}
    }
    public record Action(BlockPos controller,int action,int index) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Interstice.ID,"hummer_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Action> STREAM=StreamCodec.of((b,p)->{b.writeBlockPos(p.controller);b.writeByte(p.action);b.writeByte(p.index);},b->new Action(b.readBlockPos(),b.readUnsignedByte(),b.readUnsignedByte()));
        public Type<Action> type(){return TYPE;}
    }
    public record Panel(BlockPos controller,int monitor) implements CustomPacketPayload {
        public static final Type<Panel> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Interstice.ID,"hummer_panel"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Panel> STREAM=StreamCodec.of((b,p)->{b.writeBlockPos(p.controller);b.writeByte(p.monitor);},b->new Panel(b.readBlockPos(),b.readByte()));
        public Type<Panel> type(){return TYPE;}
    }
    public static void register(RegisterPayloadHandlersEvent event){event.registrar("hummer-v1")
        .playToServer(Input.TYPE,Input.STREAM,(p,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player&&player.serverLevel().hasChunkAt(p.controller)&&player.serverLevel().getBlockEntity(p.controller) instanceof HummerController vehicle)vehicle.input(player,p.forward,p.turn,p.brake,p.boost);}))
        .playToServer(Action.TYPE,Action.STREAM,(p,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player&&player.serverLevel().hasChunkAt(p.controller)&&player.serverLevel().getBlockEntity(p.controller) instanceof HummerController vehicle)vehicle.action(player,p.action,p.index);}))
        .playToClient(Panel.TYPE,Panel.STREAM,(p,c)->c.enqueueWork(()->pro.erez.interstice.client.HummerClient.open(p)));
    }
    public static void open(ServerPlayer p,HummerController vehicle,int monitor){vehicle.sync();PacketDistributor.sendToPlayer(p,new Panel(vehicle.getBlockPos(),monitor));}
    private HummerNetwork(){}
}
