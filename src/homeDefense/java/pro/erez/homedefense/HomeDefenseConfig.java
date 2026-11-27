package pro.erez.homedefense;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

record HomeDefenseConfig(
        UUID owner,
        List<UUID> trustedOwners,
        BlockPos radar,
        List<BlockPos> pads,
        BlockPos buffer,
        BlockPos relay,
        @Nullable BlockPos network,
        @Nullable BlockPos armLever,
        int minX, int minZ, int maxX, int maxZ,
        int minInterceptY,
        Set<Long> trustedLaunches,
        int reserve,
        boolean armed,
        boolean keepLoaded) {
    private static final int WORLD_LIMIT = 29_999_983;
    private static final int SITE_SPAN = 1024;

    static HomeDefenseConfig read(Path path) throws IOException {
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            var root = JsonParser.parseReader(reader).getAsJsonObject();
            UUID owner = uuid(root.get("owner"), "owner");
            var trustedOwners = new ArrayList<UUID>();
            for (var entry : optionalArray(root, "trustedOwners")) trustedOwners.add(uuid(entry, "trustedOwners"));
            BlockPos radar = position(root.get("radar"), "radar");
            BlockPos buffer = position(root.get("buffer"), "buffer");
            BlockPos relay = position(root.get("relay"), "relay");
            BlockPos network = optionalPosition(root, "network");
            BlockPos armLever = optionalPosition(root, "armLever");
            var padEntries = optionalArray(root, "pads");
            if (padEntries.size() < 2 || padEntries.size() > 4) throw new IllegalArgumentException("Expected 2 to 4 pads");
            var pads = new ArrayList<BlockPos>();
            for (var entry : padEntries) pads.add(position(entry, "pad"));
            var locations = new ArrayList<>(List.of(radar, buffer, relay));
            locations.addAll(pads);
            if (network != null) locations.add(network);
            if (armLever != null) locations.add(armLever);
            if (new HashSet<>(locations).size() != locations.size()) {
                throw new IllegalArgumentException("Home defense devices need distinct coordinates");
            }
            for (BlockPos location : locations) {
                if (Math.abs(location.getX() - radar.getX()) > SITE_SPAN
                        || Math.abs(location.getZ() - radar.getZ()) > SITE_SPAN) {
                    throw new IllegalArgumentException("Home defense device is outside the radar site");
                }
            }

            var bounds = array(root.get("bounds"), 4, "bounds");
            int minX = horizontal(bounds.get(0), "bounds minX");
            int minZ = horizontal(bounds.get(1), "bounds minZ");
            int maxX = horizontal(bounds.get(2), "bounds maxX");
            int maxZ = horizontal(bounds.get(3), "bounds maxZ");
            if (minX > maxX || minZ > maxZ || maxX - minX > SITE_SPAN || maxZ - minZ > SITE_SPAN) {
                throw new IllegalArgumentException("Home defense bounds must be ordered and limited to a single site");
            }
            int minY = integer(root.get("minInterceptY"), "minInterceptY");
            int highestDevice = Math.max(radar.getY(), pads.stream().mapToInt(BlockPos::getY).max().orElseThrow());
            if (minY <= highestDevice || minY >= 2000) {
                throw new IllegalArgumentException("minInterceptY needs to be above the radar and launch pads and below the interceptor ceiling");
            }

            var trustedLaunches = new HashSet<Long>();
            for (var entry : optionalArray(root, "trustedLaunches")) {
                var origin = array(entry, 2, "trustedLaunches");
                trustedLaunches.add(ChunkPos.asLong(
                        horizontal(origin.get(0), "trusted launch X"), horizontal(origin.get(1), "trusted launch Z")));
            }
            int reserve = root.has("reserve") ? integer(root.get("reserve"), "reserve") : 16;
            if (reserve < 0 || reserve > 27) throw new IllegalArgumentException("Reserve must fit in a single barrel");
            return new HomeDefenseConfig(owner, List.copyOf(trustedOwners), radar, List.copyOf(pads), buffer, relay,
                    network, armLever, minX, minZ, maxX, maxZ, minY, Set.copyOf(trustedLaunches), reserve,
                    bool(root, "armed"), bool(root, "keepLoaded"));
        } catch (IllegalArgumentException | IllegalStateException | JsonParseException exception) {
            throw new IOException("Invalid home defense configuration " + path.getFileName() + ": " + exception.getMessage(), exception);
        }
    }

    boolean covers(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    boolean trustedLaunch(int x, int z) {
        return trustedLaunches.contains(ChunkPos.asLong(x, z));
    }

    @Nullable
    private static BlockPos optionalPosition(JsonObject root, String key) {
        var value = root.get(key);
        return value == null || value.isJsonNull() ? null : position(value, key);
    }

    private static BlockPos position(JsonElement value, String key) {
        var coordinate = array(value, 3, key);
        int y = integer(coordinate.get(1), key + " Y");
        if (y < -64 || y >= 320) throw new IllegalArgumentException(key + " Y is outside the Overworld build height");
        return new BlockPos(horizontal(coordinate.get(0), key + " X"), y, horizontal(coordinate.get(2), key + " Z"));
    }

    private static int horizontal(JsonElement value, String label) {
        int coordinate = integer(value, label);
        if (coordinate < -WORLD_LIMIT || coordinate > WORLD_LIMIT) {
            throw new IllegalArgumentException(label + " is outside the Minecraft world limits");
        }
        return coordinate;
    }

    private static int integer(JsonElement value, String label) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(label + " must be a whole number");
        }
        try {
            return value.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(label + " must be a whole number", exception);
        }
    }

    private static JsonArray array(JsonElement value, int size, String label) {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().size() != size) {
            throw new IllegalArgumentException(label + " must contain exactly " + size + " entries");
        }
        return value.getAsJsonArray();
    }

    private static JsonArray optionalArray(JsonObject root, String key) {
        var value = root.get(key);
        if (value == null) return new JsonArray();
        if (!value.isJsonArray()) throw new IllegalArgumentException(key + " must be an array");
        return value.getAsJsonArray();
    }

    private static UUID uuid(JsonElement value, String key) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(key + " must contain a UUID string");
        }
        String text = value.getAsString();
        UUID parsed = UUID.fromString(text);
        if (!parsed.toString().equalsIgnoreCase(text)) throw new IllegalArgumentException(key + " must contain a UUID string");
        return parsed;
    }

    private static boolean bool(JsonObject root, String key) {
        var value = root.get(key);
        if (value == null) return false;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(key + " must be a boolean");
        }
        return value.getAsBoolean();
    }
}
