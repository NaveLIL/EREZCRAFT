package pro.erez.familyplanning;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class ChildPanel {
    private ChildPanel() {}

    public enum Slot {
        HEAD(EquipmentSlot.HEAD), CHEST(EquipmentSlot.CHEST), LEGS(EquipmentSlot.LEGS), FEET(EquipmentSlot.FEET),
        MAINHAND(EquipmentSlot.MAINHAND), FOOD(null);

        private final EquipmentSlot equipment;

        Slot(EquipmentSlot equipment) {
            this.equipment = equipment;
        }

        public String key() {
            return equipment == null ? ChildEquipment.FOOD : equipment.getName();
        }
    }

    public enum Skin {
        STEVE, EFE, SUNNY, NOOR, BOY, GIRL;

        public String key() { return name().toLowerCase(Locale.ROOT); }

        public boolean custom() { return this == BOY || this == GIRL; }

        Skin legacy() { return this == BOY ? STEVE : this == GIRL ? EFE : this; }

        public static final ResourceLocation CUSTOM_CHANNEL =
            ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "child_custom_skin");

        static Skin defaultFor(UUID child) { return (child.hashCode() & 1) == 0 ? STEVE : EFE; }
    }

    public enum Activity { HOME, FOLLOWING, SLEEPING, PLAYING, DEFENDING, RECOVERING, DANGER, CRADLE, AWAY, ABOARD, ERRAND }
    public enum Mode { ROAM, HOME, FOLLOW, GUARD }
    public enum Age { INFANT, WALKING, HELPER }
    public enum Action {
        CLOSE, EQUIP, TAKE, HOME, FOLLOW, GUARD, PLAY, SKIN, SAFE_RETURN, SET_BED, SET_PLAY, SET_YARD, SET_GARDEN,
        GARDEN, BOARD, LAND, ROAM
    }

    public record Life(Age age, BlockPos position, String dimension, String leader, boolean nearby, int places,
                       int milestones, boolean hasHome, boolean parcel, boolean voyageAvailable, boolean aboard,
                       boolean guard, boolean transit, Component notice) {
        static final Life EMPTY = new Life(Age.INFANT, null, "", "", false, 0, 0, false, false, false, false, false, false, null);
    }

    public record View(UUID child, boolean open, boolean available, String name, float health, float maximumHealth,
                       Activity activity, Mode mode, Skin skin, List<ItemStack> slots, List<String> moments, Life life)
            implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "child_panel_v4"));
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.of(
            ChildPanel::writeView, ChildPanel::readView);

        @Override public Type<View> type() { return TYPE; }

        View(UUID child, boolean open, boolean available, String name, float health, float maximumHealth,
             Activity activity, Mode mode, Skin skin, List<ItemStack> slots, List<String> moments) {
            this(child, open, available, name, health, maximumHealth, activity, mode, skin, slots, moments, Life.EMPTY);
        }

        View withLife(Activity activity, Life life) {
            return new View(child, open, available, name, health, maximumHealth, activity, mode, skin, slots, moments, life);
        }

        View withSkin(Skin skin) {
            return new View(child, open, available, name, health, maximumHealth, activity, mode, skin, slots, moments, life);
        }
    }

    public record Input(UUID child, Action action, Slot slot, Skin skin) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "child_panel_input_v4"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeUUID(packet.child());
                buffer.writeEnum(packet.action());
                buffer.writeEnum(packet.slot());
                buffer.writeEnum(packet.skin());
            }, buffer -> new Input(buffer.readUUID(), buffer.readEnum(Action.class), buffer.readEnum(Slot.class), buffer.readEnum(Skin.class)));

        @Override public Type<Input> type() { return TYPE; }
    }

    private static void writeView(RegistryFriendlyByteBuf buffer, View view) {
        buffer.writeUUID(view.child());
        buffer.writeBoolean(view.open());
        buffer.writeBoolean(view.available());
        if (!view.available()) return;
        buffer.writeUtf(view.name(), 64);
        buffer.writeFloat(view.health());
        buffer.writeFloat(view.maximumHealth());
        buffer.writeEnum(view.activity());
        buffer.writeEnum(view.mode());
        buffer.writeEnum(view.skin());
        for (ItemStack stack : view.slots()) ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
        buffer.writeVarInt(view.moments().size());
        for (String caregiver : view.moments()) buffer.writeUtf(caregiver, 32);
        Life life = view.life();
        buffer.writeEnum(life.age());
        buffer.writeBoolean(life.position() != null);
        if (life.position() != null) {
            buffer.writeBlockPos(life.position());
            buffer.writeUtf(life.dimension(), 256);
        }
        buffer.writeUtf(life.leader(), 32);
        buffer.writeBoolean(life.nearby());
        buffer.writeVarInt(life.places());
        buffer.writeVarInt(life.milestones());
        buffer.writeBoolean(life.hasHome());
        buffer.writeBoolean(life.parcel());
        buffer.writeBoolean(life.voyageAvailable());
        buffer.writeBoolean(life.aboard());
        buffer.writeBoolean(life.guard());
        buffer.writeBoolean(life.transit());
        buffer.writeBoolean(life.notice() != null);
        if (life.notice() != null) ComponentSerialization.STREAM_CODEC.encode(buffer, life.notice());
    }

    private static View readView(RegistryFriendlyByteBuf buffer) {
        UUID id = buffer.readUUID();
        boolean open = buffer.readBoolean();
        if (!buffer.readBoolean()) return closed(id);
        String name = buffer.readUtf(64);
        float health = buffer.readFloat();
        float maximum = buffer.readFloat();
        Activity activity = buffer.readEnum(Activity.class);
        Mode mode = buffer.readEnum(Mode.class);
        Skin skin = buffer.readEnum(Skin.class);
        var slots = new ArrayList<ItemStack>(Slot.values().length);
        for (Slot slot : Slot.values()) slots.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));
        int count = buffer.readVarInt();
        if (count < 0 || count > 3) throw new IllegalArgumentException("Invalid family panel history");
        var moments = new ArrayList<String>(count);
        for (int index = 0; index < count; index++) moments.add(buffer.readUtf(32));
        Age age = buffer.readEnum(Age.class);
        boolean located = buffer.readBoolean();
        BlockPos position = located ? buffer.readBlockPos() : null;
        String dimension = located ? buffer.readUtf(256) : "";
        Life life = new Life(age, position, dimension, buffer.readUtf(32), buffer.readBoolean(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
            buffer.readBoolean(), buffer.readBoolean(),
            buffer.readBoolean() ? ComponentSerialization.STREAM_CODEC.decode(buffer) : null);
        return new View(id, open, true, name, health, maximum, activity, mode, skin, List.copyOf(slots), List.copyOf(moments), life);
    }

    static View closed(UUID id) {
        return new View(id, false, false, "", 0F, 0F, Activity.HOME, Mode.HOME, Skin.STEVE, List.of(), List.of());
    }
}
