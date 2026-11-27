package pro.erez.quadsilo;

import com.mojang.math.Transformation;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/** A stock text display driven by each cell's physical and native inventory state. */
final class CellPanel {
    private static final int CYAN = 0xa8e8e5;
    private static final int AMBER = 0xffc56a;
    private static final int STEEL = 0xb9c8d8;
    private static final String TAG = "erez_silo_cell_panel";
    private static final String LABEL_TAG = "erez_silo_control_label";
    private static final List<String> CONTROLS = List.of("Крышка", "−2", "−1", "0", "Заказ");
    private final String name;
    private final BlockPos anchor;
    private final UUID id;
    private final List<ControlLabel> labels;
    private String lastText = "";

    private record ControlLabel(BlockPos button, UUID id, Component text, boolean hatch) {}

    CellPanel(String name, BlockPos anchor) {
        this.name = name;
        this.anchor = anchor;
        this.id = displayId("panel", name, anchor);
        List<ControlLabel> controls = new ArrayList<>(CONTROLS.size());
        for (int i = 0; i < CONTROLS.size(); i++) {
            BlockPos button = anchor.below().offset(0, 0, i - 2);
            int color = i == 0 ? AMBER : i == 4 ? CYAN : STEEL;
            var text = Component.literal(CONTROLS.get(i)).withStyle(style -> style.withColor(color));
            controls.add(new ControlLabel(button, displayId("control", name, button), text, i == 0));
        }
        labels = List.copyOf(controls);
    }

    void update(ServerLevel level, String hatch, String lift, String supply) {
        for (var label : labels) installLabel(level, label);
        var previous = level.getEntity(id);
        if (previous != null && (!(previous instanceof TextDisplay) || !previous.getTags().contains(TAG))) return;
        String displayText = hatch + "\n" + lift + "\n" + supply;
        if (displayText.equals(lastText) && previous != null) return;
        var text = Component.empty()
                .append(Component.literal("Ячейка " + name)
                        .withStyle(style -> style.withBold(true).withColor(CYAN)))
                .append("\nКрышка · ").append(Component.literal(hatch).withStyle(style -> style.withColor(AMBER)))
                .append("\nПодъёмник · ").append(Component.literal(lift).withStyle(style -> style.withColor(CYAN)))
                .append("\n").append(Component.literal(supply).withStyle(style -> style.withColor(STEEL)));
        var display = previous == null ? create(level, id, TAG, anchor, .22) : (TextDisplay) previous;
        if (display == null) return;
        var data = display.saveWithoutId(new CompoundTag());
        data.putString("text", Component.Serializer.toJson(text, level.registryAccess()));
        if (previous == null) applyStyle(data, .84F, 253, 0xff142121, 5.6F, 2F);
        display.load(data);
        if (previous == null && !level.addFreshEntity(display)) return;
        lastText = displayText;
    }

    private static void installLabel(ServerLevel level, ControlLabel label) {
        var existing = level.getEntity(label.id());
        if (existing != null) {
            if (label.hatch() && existing instanceof TextDisplay display && display.getTags().contains(LABEL_TAG)) {
                alignHatchLabel(display, label.button());
            }
            return;
        }
        var display = create(level, label.id(), LABEL_TAG, label.button(), .78);
        if (display == null) return;
        if (label.hatch()) alignHatchLabel(display, label.button());
        var data = display.saveWithoutId(new CompoundTag());
        data.putString("text", Component.Serializer.toJson(label.text(), level.registryAccess()));
        applyStyle(data, .66F, 72, 0x00142121, 1F, .5F);
        display.load(data);
        level.addFreshEntity(display);
    }

    private static void alignHatchLabel(TextDisplay text, BlockPos button) {
        double x = button.getX() + .38;
        double y = button.getY() + 1.02;
        double z = button.getZ() + .5;
        if (text.distanceToSqr(x, y, z) > .0001) {
            text.moveTo(x, y, z, text.getYRot(), text.getXRot());
        }
    }

    private static UUID displayId(String kind, String name, BlockPos position) {
        return UUID.nameUUIDFromBytes(("erez/silo/" + kind + "/" + name + "/" + position.asLong())
                .getBytes(StandardCharsets.UTF_8));
    }

    private static TextDisplay create(ServerLevel level, UUID id, String tag, BlockPos position, double height) {
        var display = EntityType.TEXT_DISPLAY.create(level);
        if (display == null) return null;
        display.setUUID(id);
        display.addTag(tag);
        display.moveTo(position.getX() + .06, position.getY() + height, position.getZ() + .5,
                Direction.EAST.toYRot(), 0);
        display.setNoGravity(true);
        display.setInvulnerable(true);
        return display;
    }

    private static void applyStyle(CompoundTag data, float scale, int lineWidth, int background, float width, float height) {
        data.putString("billboard", "fixed");
        data.putInt("line_width", lineWidth);
        data.putInt("background", background);
        data.putBoolean("shadow", true);
        data.putFloat("width", width);
        data.putFloat("height", height);
        data.put("brightness", Brightness.CODEC.encodeStart(NbtOps.INSTANCE, new Brightness(15, 15)).getOrThrow());
        var transform = new Transformation(null, null, new Vector3f(scale), null);
        data.put("transformation", Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, transform).getOrThrow());
    }
}
