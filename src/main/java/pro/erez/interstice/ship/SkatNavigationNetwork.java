package pro.erez.interstice.ship;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import pro.erez.interstice.Interstice;

public final class SkatNavigationNetwork {
    public static final int OPEN = 0;
    public static final int MARK = 1;
    public static final int CLEAR = 2;
    public static final int SEARCHLIGHT_ON = 3;
    public static final int SEARCHLIGHT_OFF = 4;

    public record Action(int seat, int action, int x, int z) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "skat_nav_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> STREAM = StreamCodec.of((buf, action) -> {
            buf.writeVarInt(action.seat);
            buf.writeByte(action.action);
            if (action.action == MARK) {
                buf.writeVarInt(action.x);
                buf.writeVarInt(action.z);
            }
        }, buf -> {
            int seat = buf.readVarInt(), action = buf.readUnsignedByte();
            return action == MARK ? new Action(seat, action, buf.readVarInt(), buf.readVarInt()) : new Action(seat, action, 0, 0);
        });

        @Override public Type<Action> type() { return TYPE; }
    }

    public record Status(int seat, boolean navigator, boolean open, int heading, boolean marked, int x, int z,
                         int bearing, int distance, int leftFuel, int rightFuel, boolean searchlight) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "skat_nav_status"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Status> STREAM = StreamCodec.of((buf, state) -> {
            buf.writeVarInt(state.seat);
            buf.writeBoolean(state.navigator);
            buf.writeBoolean(state.open);
            buf.writeShort(state.heading);
            buf.writeBoolean(state.marked);
            if (state.marked) {
                buf.writeVarInt(state.x);
                buf.writeVarInt(state.z);
                buf.writeShort(state.bearing);
                buf.writeVarInt(state.distance);
            }
            if (state.navigator) {
                buf.writeInt(state.leftFuel);
                buf.writeInt(state.rightFuel);
                buf.writeBoolean(state.searchlight);
            }
        }, buf -> {
            int seat = buf.readVarInt();
            boolean navigator = buf.readBoolean(), open = buf.readBoolean();
            int heading = buf.readShort();
            boolean marked = buf.readBoolean();
            int x = 0, z = 0, bearing = SkatNavigation.UNKNOWN, distance = SkatNavigation.UNKNOWN;
            if (marked) {
                x = buf.readVarInt();
                z = buf.readVarInt();
                bearing = buf.readShort();
                distance = buf.readVarInt();
            }
            int left = navigator ? buf.readInt() : SkatNavigation.UNKNOWN;
            int right = navigator ? buf.readInt() : SkatNavigation.UNKNOWN;
            boolean searchlight = navigator && buf.readBoolean();
            return new Status(seat, navigator, open, heading, marked, x, z, bearing, distance, left, right, searchlight);
        });

        @Override public Type<Status> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("skat-nav-v1").optional()
                .playToServer(Action.TYPE, Action.STREAM, (packet, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) SkatNavigation.receive(player, packet);
                }))
                .playToClient(Status.TYPE, Status.STREAM, (packet, context) -> context.enqueueWork(() ->
                        pro.erez.interstice.client.SkatNavigationClient.receive(packet)));
    }

    private SkatNavigationNetwork() { }
}
