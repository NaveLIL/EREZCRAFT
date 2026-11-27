package pro.erez.quadsilo;

import com.mojang.math.Transformation;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.joml.Vector3f;

/** Read-only displays for the four commissioned positions in the main dispatch hall. */
final class DispatchHall {
    static final int SIZE = 4;
    private static final int SPACING = 5;
    private static final int CYAN = 0xA8E8E5;
    private static final int AMBER = 0xFFC56A;
    private static final int STEEL = 0xB9C8D8;
    private static final int DANGER = 0xFF856D;
    private static final String TAG = "erez_silo_dispatch_panel";
    private static final String RESET_TEXT = "Обновление данных…";

    record Status(String hatch, String lift, String supply, String unavailable, boolean fault) {
        static Status live(String hatch, String lift, String supply) {
            return new Status(hatch, lift, supply, null, false);
        }

        static Status unavailable(String text, boolean fault) {
            return new Status(null, null, null, text, fault);
        }

        Component text(String name) {
            var text = Component.empty().append(Component.literal("ЯЧЕЙКА " + name)
                    .withStyle(style -> style.withBold(true).withColor(CYAN)));
            if (unavailable != null) {
                text.append("\n").append(colored(unavailable, fault ? DANGER : STEEL));
            } else {
                text.append("\nКрышка  ").append(colored(hatch, AMBER))
                        .append("\nПодъёмник  ").append(colored(lift, CYAN))
                        .append("\n").append(colored(supply, STEEL));
            }
            return text;
        }
    }

    private static final class Slot {
        final String name;
        final BlockPos anchor;
        final UUID id;
        TextDisplay lastDisplay;
        Status lastStatus;

        Slot(int index, BlockPos first) {
            name = String.valueOf((char) ('A' + index));
            anchor = first.east(index * SPACING);
            id = UUID.nameUUIDFromBytes(("erez/silo/dispatch/" + name + "/" + anchor.asLong())
                    .getBytes(StandardCharsets.UTF_8));
        }

        void update(ServerLevel level, Status status) {
            var chunk = new ChunkPos(anchor);
            if (!level.areEntitiesLoaded(chunk.toLong())) {
                clearCache();
                return;
            }
            var entity = level.getEntity(id);
            if (entity != null && (!(entity instanceof TextDisplay) || !entity.getTags().contains(TAG))) return;
            var previous = (TextDisplay) entity;
            var backing = anchor.north();
            if (!level.hasChunkAt(anchor) || !level.hasChunkAt(backing)) return;
            if (!level.isEmptyBlock(anchor)
                    || !level.getBlockState(backing).isFaceSturdy(level, backing, Direction.SOUTH)) {
                if (previous != null) previous.discard();
                clearCache();
                return;
            }
            if (previous != null && previous == lastDisplay && status.equals(lastStatus)) return;
            var display = previous != null ? previous : create(level);
            if (display == null) return;
            setText(level, display, status.text(name), previous == null);
            if (previous == null && !level.addFreshEntity(display)) return;
            lastDisplay = display;
            lastStatus = status;
        }

        private TextDisplay create(ServerLevel level) {
            var display = EntityType.TEXT_DISPLAY.create(level);
            if (display == null) return null;
            display.setUUID(id);
            display.addTag(TAG);
            display.moveTo(anchor.getX() + .5, anchor.getY() + .18, anchor.getZ() + .06,
                    Direction.SOUTH.toYRot(), 0);
            display.setInvulnerable(true);
            display.setNoGravity(true);
            return display;
        }

        void clearCache() {
            lastDisplay = null;
            lastStatus = null;
        }
    }

    private final List<Slot> slots;

    DispatchHall(BlockPos first) {
        slots = IntStream.range(0, SIZE).mapToObj(index -> new Slot(index, first)).toList();
    }

    void update(ServerLevel level, Function<String, Status> status) {
        for (var slot : slots) slot.update(level, status.apply(slot.name));
    }

    void stop(ServerLevel level) {
        for (var slot : slots) {
            if (level.getEntity(slot.id) instanceof TextDisplay display && display.getTags().contains(TAG)) {
                setText(level, display, colored(RESET_TEXT, STEEL), false);
            }
            slot.clearCache();
        }
    }

    static void prepareLoadedDisplay(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof TextDisplay display && display.getTags().contains(TAG)) {
            setText(level, display, colored(RESET_TEXT, STEEL), false);
        }
    }

    private static Component colored(String text, int color) {
        return Component.literal(text).withStyle(style -> style.withColor(color));
    }

    private static void setText(ServerLevel level, TextDisplay display, Component text, boolean style) {
        var data = display.saveWithoutId(new CompoundTag());
        data.putString("text", Component.Serializer.toJson(text, level.registryAccess()));
        if (style) {
            var size = new Transformation(null, null, new Vector3f(.72F), null);
            data.put("transformation", Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, size).getOrThrow());
            data.put("brightness", Brightness.CODEC.encodeStart(NbtOps.INSTANCE, new Brightness(15, 15)).getOrThrow());
            data.putString("billboard", "fixed");
            data.putString("alignment", "left");
            data.putInt("line_width", 163);
            data.putInt("background", 0xFF142121);
            data.putBoolean("shadow", true);
            data.putFloat("width", 3.1F);
            data.putFloat("height", 2F);
        }
        display.load(data);
    }
}
