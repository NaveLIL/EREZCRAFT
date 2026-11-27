package pro.erez.portmarket;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PortMarketView(boolean open, long balance, List<Row> rows, Component feedback) implements CustomPacketPayload {
    public static final Type<PortMarketView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(PortMarket.ID, "board"));
    private static final int MAX_ROWS = 512;

    public enum Section { ORDERS, PLACES, PROJECT }

    public record Waypoint(ResourceLocation dimension, BlockPos pos) {}

    public record Row(Section section, Component title, Component detail, List<Action> actions, Waypoint waypoint) {
        public Row {
            actions = List.copyOf(actions);
        }
    }

    public record Action(Component label, String command) {}

    static final StreamCodec<RegistryFriendlyByteBuf, PortMarketView> CODEC = StreamCodec.of((buffer, view) -> {
        buffer.writeBoolean(view.open);
        buffer.writeVarLong(view.balance);
        buffer.writeCollection(view.rows, (b, row) -> writeRow((RegistryFriendlyByteBuf) b, row));
        buffer.writeBoolean(view.feedback != null);
        if (view.feedback != null) ComponentSerialization.STREAM_CODEC.encode(buffer, view.feedback);
    }, buffer -> new PortMarketView(buffer.readBoolean(), buffer.readVarLong(),
        buffer.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_ROWS),
            b -> readRow((RegistryFriendlyByteBuf) b)),
        buffer.readBoolean() ? ComponentSerialization.STREAM_CODEC.decode(buffer) : null));

    public PortMarketView {
        rows = List.copyOf(rows);
    }

    private static void writeRow(RegistryFriendlyByteBuf buffer, Row row) {
        buffer.writeEnum(row.section);
        ComponentSerialization.STREAM_CODEC.encode(buffer, row.title);
        ComponentSerialization.STREAM_CODEC.encode(buffer, row.detail);
        buffer.writeCollection(row.actions, (b, action) -> {
            ComponentSerialization.STREAM_CODEC.encode(buffer, action.label);
            b.writeUtf(action.command, 128);
        });
        buffer.writeBoolean(row.waypoint != null);
        if (row.waypoint != null) {
            buffer.writeResourceLocation(row.waypoint.dimension);
            buffer.writeBlockPos(row.waypoint.pos);
        }
    }

    private static Row readRow(RegistryFriendlyByteBuf buffer) {
        var section = buffer.readEnum(Section.class);
        var title = ComponentSerialization.STREAM_CODEC.decode(buffer);
        var detail = ComponentSerialization.STREAM_CODEC.decode(buffer);
        List<Action> actions = buffer.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 3),
            b -> new Action(ComponentSerialization.STREAM_CODEC.decode((RegistryFriendlyByteBuf) b), b.readUtf(128)));
        Waypoint target = buffer.readBoolean() ? new Waypoint(buffer.readResourceLocation(), buffer.readBlockPos()) : null;
        return new Row(section, title, detail, actions, target);
    }

    @Override
    public Type<PortMarketView> type() {
        return TYPE;
    }
}
