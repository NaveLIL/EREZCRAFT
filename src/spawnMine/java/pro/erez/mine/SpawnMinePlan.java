package pro.erez.mine;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

record SpawnMinePlan(ZoneId displayZone, long seed, Map<MineCyclePolicy.Horizon, Level> levels,
                     List<Box> protection) {
    record Box(BlockPos low, BlockPos high) {
        Box {
            if (low.getX() > high.getX() || low.getY() > high.getY() || low.getZ() > high.getZ()) {
                throw new IllegalArgumentException("Inverted mine bounds");
            }
        }

        boolean contains(BlockPos pos) {
            return within(pos, 0);
        }

        boolean within(BlockPos pos, int margin) {
            return inside(pos.getX(), low.getX() - margin, high.getX() + margin)
                && inside(pos.getY(), low.getY() - margin, high.getY() + margin)
                && inside(pos.getZ(), low.getZ() - margin, high.getZ() + margin);
        }

        private static boolean inside(int value, int low, int high) {
            return low <= value && value <= high;
        }

        AABB volume() {
            return new AABB(low.getX(), low.getY(), low.getZ(),
                high.getX() + 1.0, high.getY() + 1.0, high.getZ() + 1.0);
        }

        boolean chunksLoaded(ServerLevel world) {
            for (int x = low.getX() >> 4; x <= high.getX() >> 4; x++) {
                for (int z = low.getZ() >> 4; z <= high.getZ() >> 4; z++) {
                    if (!world.hasChunk(x, z)) return false;
                }
            }
            return true;
        }
    }

    record Level(Box deposit, Box withdrawal, List<BlockPos> gate, Block gateMaterial) {
        boolean protects(BlockPos pos) {
            return withdrawal.contains(pos) || gate.contains(pos);
        }

        boolean gateLoaded(ServerLevel world) {
            return gate.stream().map(ChunkPos::new).distinct().allMatch(chunk -> world.hasChunk(chunk.x, chunk.z));
        }
    }

    static SpawnMinePlan load(Path file) throws IOException {
        try (var reader = Files.newBufferedReader(file)) {
            var root = JsonParser.parseReader(reader).getAsJsonObject();
            var zones = root.getAsJsonObject("levels");
            var levels = new EnumMap<MineCyclePolicy.Horizon, Level>(MineCyclePolicy.Horizon.class);
            var gatePositions = new HashSet<BlockPos>();
            for (var horizon : MineCyclePolicy.Horizon.values()) {
                if (!zones.has(horizon.name())) continue;
                var entry = zones.getAsJsonObject(horizon.name());
                var volume = box(entry.getAsJsonObject("deposit"));
                var retreat = box(entry.getAsJsonObject("withdrawal"));
                var gate = new ArrayList<BlockPos>();
                for (var item : entry.getAsJsonArray("gate")) {
                    var pos = point(item.getAsJsonArray());
                    if (volume.contains(pos) || !gatePositions.add(pos)) {
                        throw new IllegalArgumentException("Mine gate overlaps a deposit or another gate: " + pos);
                    }
                    gate.add(pos);
                }
                if (gate.size() != 9 || !retreat.contains(volume.low()) || !retreat.contains(volume.high())
                        || !volume.high().equals(volume.low().offset(horizon.width() - 1, horizon.height() - 1,
                            horizon.length() - 1))) {
                    throw new IllegalArgumentException("Invalid gate or deposit for " + horizon);
                }
                // Only permit a tangible, harmless fallback block for the sealed opening.
                var gateKey = ResourceLocation.parse(entry.get("gateBlock").getAsString());
                if (!gateKey.equals(ResourceLocation.parse("create:tiled_glass"))) {
                    throw new IllegalArgumentException("Expected the surveyed tiled glass gate");
                }
                var gateBlock = BuiltInRegistries.BLOCK.getOptional(gateKey)
                    .orElseThrow(() -> new IllegalArgumentException("Mine gate block is unavailable"));
                levels.put(horizon, new Level(volume, retreat, List.copyOf(gate), gateBlock));
            }
            for (var left : levels.entrySet()) {
                for (var right : levels.entrySet()) {
                    if (left.getKey() != right.getKey() && (left.getValue().withdrawal().volume()
                            .intersects(right.getValue().withdrawal().volume())
                            || left.getValue().gate().stream().anyMatch(right.getValue().deposit()::contains))) {
                        throw new IllegalArgumentException("Mine horizons touch");
                    }
                }
            }
            if (!root.has("protection") || !root.get("protection").isJsonArray()) {
                throw new IllegalArgumentException("Mine plan requires a protection array");
            }
            var protection = new ArrayList<Box>();
            for (var item : root.getAsJsonArray("protection")) {
                protection.add(box(item.getAsJsonObject()));
            }
            return new SpawnMinePlan(ZoneId.of(root.get("zone").getAsString()), root.get("seed").getAsLong(),
                Map.copyOf(levels), List.copyOf(protection));
        }
    }

    private static Box box(JsonObject object) {
        return new Box(point(object.getAsJsonArray("low")), point(object.getAsJsonArray("high")));
    }

    private static BlockPos point(JsonArray values) {
        if (values.size() != 3) throw new IllegalArgumentException("Expected a block position");
        return new BlockPos(values.get(0).getAsInt(), values.get(1).getAsInt(), values.get(2).getAsInt());
    }
}
