package pro.erez.familyplanning;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Owner-specific status and server-validated actions for the family screen. */
public record FamilyStatusView(boolean open, List<Component> overview, List<Entry> actions, List<Entry> settings)
        implements CustomPacketPayload {
    public record Entry(Component label, String action, boolean enabled, boolean destructive) {}

    public static final Type<FamilyStatusView> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "family_status"));
    private static final int MAX_ROWS = 64;
    private static final int MAX_ACTION_LENGTH = 192;
    public static final StreamCodec<RegistryFriendlyByteBuf, FamilyStatusView> CODEC =
        StreamCodec.of(FamilyStatusView::write, FamilyStatusView::read);

    public FamilyStatusView {
        overview = bounded(overview);
        actions = bounded(actions);
        settings = bounded(settings);
    }

    private static <T> List<T> bounded(List<T> rows) {
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("Too many family status rows");
        return List.copyOf(rows);
    }

    @Override public Type<FamilyStatusView> type() { return TYPE; }

    FamilyStatusView update() {
        return open ? new FamilyStatusView(false, overview, actions, settings) : this;
    }

    private static void write(RegistryFriendlyByteBuf buffer, FamilyStatusView view) {
        buffer.writeBoolean(view.open());
        buffer.writeVarInt(view.overview().size());
        for (Component line : view.overview()) ComponentSerialization.STREAM_CODEC.encode(buffer, line);
        writeEntries(buffer, view.actions());
        writeEntries(buffer, view.settings());
    }

    private static FamilyStatusView read(RegistryFriendlyByteBuf buffer) {
        boolean open = buffer.readBoolean();
        List<Component> overview = new ArrayList<>();
        for (int remaining = readCount(buffer); remaining > 0; remaining--) {
            overview.add(ComponentSerialization.STREAM_CODEC.decode(buffer));
        }
        return new FamilyStatusView(open, overview, readEntries(buffer), readEntries(buffer));
    }

    private static void writeEntries(RegistryFriendlyByteBuf buffer, List<Entry> entries) {
        buffer.writeVarInt(entries.size());
        for (Entry entry : entries) {
            ComponentSerialization.STREAM_CODEC.encode(buffer, entry.label());
            buffer.writeUtf(entry.action(), MAX_ACTION_LENGTH);
            buffer.writeBoolean(entry.enabled());
            buffer.writeBoolean(entry.destructive());
        }
    }

    private static List<Entry> readEntries(RegistryFriendlyByteBuf buffer) {
        List<Entry> entries = new ArrayList<>();
        for (int remaining = readCount(buffer); remaining > 0; remaining--) {
            entries.add(new Entry(ComponentSerialization.STREAM_CODEC.decode(buffer),
                buffer.readUtf(MAX_ACTION_LENGTH), buffer.readBoolean(), buffer.readBoolean()));
        }
        return entries;
    }

    private static int readCount(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ROWS) throw new IllegalArgumentException("Invalid family status row count");
        return count;
    }
}
