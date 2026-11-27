package pro.erez.metro;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

final class FamilyMetroPlan {
    static final String VERSION = "m2-overworld-1";
    static final String NAME = "Рубеж";
    static final String PREVIOUS_NAME = "Семейный дом — Шахта NTM";

    record Curve(BlockPos start, BlockPos end) {}
    private record Platform(MetroTrain.Stop stop, BlockPos control) {}

    final UUID owner;
    final Map<MetroData.Stop, MetroTrain.Stop> stops;
    final Map<BlockPos, MetroData.Stop> controls;
    final List<ChunkPos> routeChunks;
    final List<Curve> curves;
    private final LongOpenHashSet cells;
    private final LongOpenHashSet chunks;
    private final int minY;
    private final int maxY;

    private FamilyMetroPlan(JsonObject source) {
        if (!VERSION.equals(source.get("version").getAsString())) throw new IllegalArgumentException("Unknown M2 plan");
        owner = UUID.fromString(source.get("owner").getAsString());
        var first = platform(source.getAsJsonObject("home"));
        var last = platform(source.getAsJsonObject("silo"));
        stops = Map.of(MetroData.Stop.NS01, first.stop(), MetroData.Stop.COAST, last.stop());
        controls = Map.of(first.control(), MetroData.Stop.NS01, last.control(), MetroData.Stop.COAST);
        var centerline = source.getAsJsonArray("centers").asList().stream()
                .map(value -> pos(value.getAsJsonArray())).toList();
        if (centerline.size() != 4 || !centerline.getFirst().equals(first.stop().rail())
                || !centerline.getLast().equals(last.stop().rail())) throw new IllegalArgumentException("M2 stop and rail data differ");
        routeChunks = chunksAlong(centerline);
        curves = source.getAsJsonArray("curves").asList().stream().map(value -> {
            var endpoints = value.getAsJsonArray();
            if (endpoints.size() != 2) throw new IllegalArgumentException("An M2 curve has two endpoints");
            return new Curve(pos(endpoints.get(0).getAsJsonArray()), pos(endpoints.get(1).getAsJsonArray()));
        }).toList();
        if (curves.size() != 2) throw new IllegalArgumentException("M2 expects two native curves");

        cells = new LongOpenHashSet();
        chunks = new LongOpenHashSet();
        int bottom = Integer.MAX_VALUE;
        int top = Integer.MIN_VALUE;
        for (var entry : source.getAsJsonArray("protection")) {
            var row = entry.getAsJsonArray();
            if (row.size() != 4) throw new IllegalArgumentException("Invalid M2 protected span");
            int x0 = row.get(0).getAsInt();
            int x1 = row.get(1).getAsInt();
            int y = row.get(2).getAsInt();
            int z = row.get(3).getAsInt();
            if (x1 < x0 || x1 - x0 > 48 || y < -64 || y >= 320) throw new IllegalArgumentException("Invalid M2 protected bounds");
            for (int x = x0; x <= x1; x++) {
                cells.add(BlockPos.asLong(x, y, z));
                chunks.add(ChunkPos.asLong(x >> 4, z >> 4));
            }
            bottom = Math.min(bottom, y);
            top = Math.max(top, y);
            if (cells.size() > 240_000) throw new IllegalArgumentException("M2 protection exceeds the surveyed corridor");
        }
        minY = bottom;
        maxY = top;
        for (var stop : stops.values()) {
            if (!protects(stop.rail()) || !protects(stop.station()))
                throw new IllegalArgumentException("M2 station lies outside the protected footprint");
        }
        if (!controls.keySet().stream().allMatch(this::protects))
            throw new IllegalArgumentException("M2 control lies outside the protected footprint");
        for (Curve curve : curves) {
            if (!protects(curve.start()) || !protects(curve.end()))
                throw new IllegalArgumentException("M2 curve lies outside the protected footprint");
        }
    }

    static FamilyMetroPlan read(Path path) throws IOException {
        try (var input = Files.newBufferedReader(path)) {
            return new FamilyMetroPlan(JsonParser.parseReader(input).getAsJsonObject());
        }
    }

    boolean protects(BlockPos at) { return cells.contains(at.asLong()); }

    boolean near(BlockPos at) {
        if (at.getY() < minY - 13 || at.getY() > maxY + 13) return false;
        return ChunkPos.rangeClosed(new ChunkPos(at), 1).anyMatch(chunk -> chunks.contains(chunk.toLong()));
    }

    private static Platform platform(JsonObject row) {
        return new Platform(new MetroTrain.Stop(pos(row.getAsJsonArray("station")), pos(row.getAsJsonArray("rail")),
                row.get("targetPositive").getAsBoolean(), row.get("name").getAsString()),
                pos(row.getAsJsonArray("control")));
    }

    private static BlockPos pos(JsonArray row) {
        if (row.size() != 3) throw new IllegalArgumentException("Expected a position in the M2 plan");
        return new BlockPos(row.get(0).getAsInt(), row.get(1).getAsInt(), row.get(2).getAsInt());
    }

    private static List<ChunkPos> chunksAlong(List<BlockPos> points) {
        var chunks = new LinkedHashSet<ChunkPos>();
        for (int segment = 1; segment < points.size(); segment++) {
            var a = points.get(segment - 1);
            var b = points.get(segment);
            int x = b.getX() - a.getX();
            int z = b.getZ() - a.getZ();
            int length = Math.max(Math.abs(x), Math.abs(z));
            if (a.getY() != b.getY() || length < 1 || length > 2_000
                    || (x != 0 && z != 0 && Math.abs(x) != Math.abs(z))) {
                throw new IllegalArgumentException("Expected a level, straight or diagonal M2 segment");
            }
            for (int step = 0; step <= length; step++) {
                chunks.add(new ChunkPos(a.offset(Integer.signum(x) * step, 0, Integer.signum(z) * step)));
            }
        }
        return List.copyOf(chunks);
    }
}
