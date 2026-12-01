package pro.erez.metro;

import com.mojang.math.Transformation;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Native Minecraft display entities on the passenger side of the M2 platforms. */
final class FamilyMetroBoard {
    private static final String TAG = "erez_m2_board";
    private static final int TITLE_COLOR = 0xA2E6D6;
    private static final int TRAIN_COLOR = 0xEEF3F7;
    private static final int BOARD_COLOR = 0xF0142027;
    private static final Tag TRANSFORM = Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE,
            new Transformation(null, null, new Vector3f(0.83F), null)).getOrThrow();
    private static final Tag LIGHT = Brightness.CODEC.encodeStart(NbtOps.INSTANCE, new Brightness(15, 15)).getOrThrow();

    private FamilyMetroBoard() {}

    static UUID id(MetroTrain.Stop platform) {
        String key = "erez-metro/m2/station-board/" + platform.rail().asLong();
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    static TextDisplay update(ServerLevel level, MetroTrain.Stop platform, String trainName, Component status,
                              Component detail) {
        return update(level, platform, trainName, status, detail, 3);
    }

    static BlockPos wallAt(MetroTrain.Stop platform, int height) {
        return platform.rail().relative(platform.platformSide(), 7)
                .relative(platform.assemblyDirection().getOpposite(), platform.targetDirection() ? 3 : 5).above(height);
    }

    static TextDisplay update(ServerLevel level, MetroTrain.Stop platform, String trainName, Component status,
                              Component detail, int height) {
        return update(level, platform, trainName, status, detail, height, "М2");
    }

    static TextDisplay update(ServerLevel level, MetroTrain.Stop platform, String trainName, Component status,
                              Component detail, int height, String line) {
        return update(level, platform, trainName, status, detail, wallAt(platform, height), line);
    }

    static TextDisplay update(ServerLevel level, MetroTrain.Stop platform, String trainName, Component status,
                              Component detail, BlockPos wall, String line) {
        var facing = platform.platformSide().getOpposite();
        var position = Vec3.atBottomCenterOf(wall).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.56));
        BlockPos anchor = BlockPos.containing(position);
        if (!level.isPositionEntityTicking(anchor) || !level.areEntitiesLoaded(ChunkPos.asLong(anchor))
                || level.getBlockState(wall).isAir()) return null;

        UUID id = id(platform);
        var existing = level.getEntity(id);
        if (existing != null && (!(existing instanceof TextDisplay) || !existing.getTags().contains(TAG))) return null;
        var display = existing == null ? EntityType.TEXT_DISPLAY.create(level) : (TextDisplay) existing;
        if (display == null) return null;

        var text = Component.empty();
        appendLine(text, Component.literal(line + "  ·  " + platform.name())
                .withStyle(style -> style.withColor(TITLE_COLOR).withBold(true)));
        appendLine(text, Component.literal(trainName).withStyle(style -> style.withColor(TRAIN_COLOR)));
        appendLine(text, status);
        appendLine(text, detail);
        String serialized = Component.Serializer.toJson(text, level.registryAccess());

        if (existing == null) {
            display.setUUID(id);
            display.addTag(TAG);
            display.moveTo(position, facing.toYRot(), 0);
            display.setInvulnerable(true);
            display.setNoGravity(true);
        }

        // Vanilla keeps TextDisplay setters private. Its persisted display data is also its public configuration API.
        CompoundTag data = display.saveWithoutId(new CompoundTag());
        if (existing == null) {
            data.put("transformation", TRANSFORM.copy());
            data.put("brightness", LIGHT.copy());
            data.putFloat("width", 5.2F);
            data.putFloat("height", 1.6F);
            data.putFloat("view_range", 0.65F);
            data.putInt("line_width", 240);
            data.putInt("background", BOARD_COLOR);
            data.putBoolean("shadow", true);
            data.putBoolean("see_through", false);
            data.putString("billboard", "fixed");
        }
        if (existing == null || !serialized.equals(data.getString("text"))) {
            data.putString("text", serialized);
            display.load(data);
        }
        if (existing == null && !level.addFreshEntity(display)) return null;
        return display;
    }

    private static void appendLine(MutableComponent text, Component row) {
        if (!text.getSiblings().isEmpty()) text.append("\n");
        text.append("\u00a0\u00a0").append(row).append("\u00a0\u00a0");
    }
}
