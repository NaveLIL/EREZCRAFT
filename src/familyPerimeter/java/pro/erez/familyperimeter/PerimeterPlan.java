package pro.erez.familyperimeter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

record PerimeterPlan(UUID owner, Bounds boundary, Set<BlockPos> turrets, Map<String, Gate> gates,
                     Map<BlockPos, Gate> controls, boolean tauonReserves) {
    static PerimeterPlan read(Path path) throws IOException {
        try (var reader = Files.newBufferedReader(path)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            UUID owner = UUID.fromString(root.get("owner").getAsString());
            JsonArray rectangle = root.getAsJsonArray("interior");
            if (rectangle.size() != 4) throw new IllegalArgumentException("Invalid family wall bounds");
            Bounds boundary = new Bounds(integer(rectangle.get(0)), integer(rectangle.get(1)),
                    integer(rectangle.get(2)), integer(rectangle.get(3)));
            if (boundary.minX > boundary.maxX || boundary.minZ > boundary.maxZ
                    || !withinClaim(boundary.minX, boundary.minZ) || !withinClaim(boundary.maxX, boundary.maxZ)) {
                throw new IllegalArgumentException("The wall interior is outside the family claim rectangle");
            }
            var turrets = new HashSet<BlockPos>();
            for (var item : root.getAsJsonArray("turrets")) {
                BlockPos point = position(item);
                if (!boundary.contains(point) || !turrets.add(point)) {
                    throw new IllegalArgumentException("Invalid or duplicate turret location " + point);
                }
            }
            if (turrets.isEmpty() || turrets.size() > 32) throw new IllegalArgumentException("Invalid turret count");
            var gates = new HashMap<String, Gate>();
            var controls = new HashMap<BlockPos, Gate>();
            var allPanels = new HashSet<BlockPos>();
            for (var item : root.getAsJsonArray("gates")) {
                var entry = item.getAsJsonObject();
                String id = entry.get("id").getAsString();
                if (!id.matches("[a-z]{3,12}") || gates.containsKey(id)) {
                    throw new IllegalArgumentException("Invalid or duplicate gate name " + id);
                }
                var closed = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(entry.get("closed").getAsString()))
                        .orElseThrow().defaultBlockState();
                if (closed.isAir()) throw new IllegalArgumentException("Gate panels need a solid block");
                int waterline = entry.has("waterline") ? integer(entry.get("waterline")) : -65;
                var panels = new ArrayList<Panel>();
                for (var panel : entry.getAsJsonArray("panels")) {
                    BlockPos point = position(panel);
                    if (!allPanels.add(point) || turrets.contains(point) || controls.containsKey(point)) {
                        throw new IllegalArgumentException("Overlapping gate location " + point);
                    }
                    panels.add(new Panel(point, point.getY() <= waterline ? Blocks.WATER.defaultBlockState()
                            : Blocks.AIR.defaultBlockState()));
                }
                if (panels.isEmpty() || panels.size() > 512) throw new IllegalArgumentException("Invalid gate panel count");
                AABB sweep = new AABB(panels.getFirst().point());
                for (var panel : panels) sweep = sweep.minmax(new AABB(panel.point()));
                var gate = new Gate(id, closed, List.copyOf(panels), sweep);
                gates.put(id, gate);
                for (var control : entry.getAsJsonArray("buttons")) {
                    BlockPos point = position(control);
                    if (allPanels.contains(point) || turrets.contains(point) || controls.putIfAbsent(point, gate) != null) {
                        throw new IllegalArgumentException("Overlapping gate control " + point);
                    }
                }
            }
            if (gates.isEmpty() || gates.size() > 8) throw new IllegalArgumentException("Invalid family gate count");
            boolean tauonReserves = root.has("tauonReserves") && root.get("tauonReserves").getAsBoolean();
            return new PerimeterPlan(owner, boundary, Set.copyOf(turrets), Map.copyOf(gates), Map.copyOf(controls),
                    tauonReserves);
        }
    }

    Gate controlAt(BlockPos at) {
        return controls.get(at);
    }

    boolean inside(BlockPos at) {
        return boundary.contains(at);
    }

    private static boolean withinClaim(int x, int z) {
        return FamilyClaim.EXPANDED.contains(x >> 4, z >> 4);
    }

    private static int integer(JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected a whole block coordinate");
        }
        return element.getAsBigDecimal().intValueExact();
    }

    private static BlockPos position(JsonElement entry) {
        var data = entry.getAsJsonArray();
        if (data.size() != 3) throw new IllegalArgumentException("Expected x, y, z");
        int x = integer(data.get(0));
        int y = integer(data.get(1));
        int z = integer(data.get(2));
        if (y < -64 || y >= 320 || !withinClaim(x, z)) throw new IllegalArgumentException("Position is outside the family claim");
        return new BlockPos(x, y, z);
    }

    private record Bounds(int minX, int minZ, int maxX, int maxZ) {
        boolean contains(BlockPos at) {
            return at.getX() >= minX && at.getX() <= maxX && at.getZ() >= minZ && at.getZ() <= maxZ;
        }
    }

    record Panel(BlockPos point, BlockState open) {}

    record Gate(String id, BlockState closed, List<Panel> panels, AABB sweep) {
        Response toggle(ServerLevel level, FamilyClaim.Access access) {
            if (access == null || panels.stream().anyMatch(panel -> !level.hasChunkAt(panel.point())
                    || !access.contains(panel.point()))) return Response.failure("Ворота пока недоступны.");

            boolean opening = panels.stream().allMatch(panel -> level.getBlockState(panel.point()).is(closed.getBlock()));
            if (!opening && panels.stream().anyMatch(panel -> !isOpen(level.getBlockState(panel.point()), panel))) {
                return Response.failure("Полотно ворот перекрыто посторонним блоком.");
            }
            if (!opening && !level.getEntities((Entity) null, sweep, entity -> entity.isAlive() && !entity.isSpectator()
                    && !entity.noPhysics).isEmpty()) return Response.failure("Проём занят. Освободите его для закрытия.");
            if (!opening && shipInOpening(level)) return Response.failure("Судно находится в проёме шлюза.");

            for (var panel : panels) {
                level.setBlock(panel.point(), opening ? panel.open() : closedState(panel), Block.UPDATE_ALL);
            }
            level.playSound(null, panels.getFirst().point(), opening ? SoundEvents.IRON_DOOR_OPEN
                    : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.1F, 0.8F);
            return new Response(true, Component.literal(opening ? "Ворота открыты." : "Ворота закрыты."));
        }

        private static boolean isOpen(BlockState state, Panel panel) {
            return panel.open().isAir() ? state.isAir() : state.is(Blocks.WATER);
        }

        private boolean shipInOpening(ServerLevel level) {
            if (panels.stream().allMatch(panel -> panel.open().isAir())) return false;
            var container = SubLevelContainer.getContainer(level);
            if (container == null) return false;
            AABB clearance = sweep.inflate(0.75, 0.25, 0.75);
            for (var ship : container.getAllSubLevels()) {
                if (ship.isRemoved()) continue;
                var bounds = ship.boundingBox();
                if (clearance.intersects(bounds.minX(), bounds.minY(), bounds.minZ(),
                         bounds.maxX(), bounds.maxY(), bounds.maxZ())) return true;
            }
            return false;
        }

        private BlockState closedState(Panel panel) {
            BlockState state = closed;
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                state = state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                        sweep.getXsize() < sweep.getZsize() ? Direction.EAST : Direction.NORTH);
            }
            if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
                state = state.setValue(BlockStateProperties.WATERLOGGED, panel.open().is(Blocks.WATER));
            }
            return state;
        }
    }

    record Response(boolean changed, Component message) {
        static Response failure(String message) {
            return new Response(false, Component.literal(message));
        }
    }
}
