package pro.erez.metro;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.simibubi.create.AllBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Two extensions of the same railway. Lanes are listed looking away from the original M2. */
final class M2ThroughLayout {
    private static final int BASE_Y = -16;
    private static final int PLATFORM_HALF_LENGTH = 35;

    record Signal(BlockPos post, BlockPos rail, boolean positive) {}
    record Station(String name, BlockPos center, Direction outward, int surface, int liftOffset, boolean northern) {
        MetroTrain.Stop stop(boolean out) {
            Direction other = outward.getCounterClockWise();
            var towards = out ? outward : outward.getOpposite();
            var rail = center.relative(other, out ? -8 : 8).relative(towards, 10);
            var post = rail.relative(other, out ? 4 : -4);
            var direction = out ? outward.getOpposite() : outward;
            boolean towardsCity = out == northern;
            return new MetroTrain.Stop(post, rail, positive(direction), name + (towardsCity ? " · К спавну" : " · К дачам"));
        }

        M2MainlineLift.Site lift() {
            var shaft = center.relative(outward, liftOffset);
            return new M2MainlineLift.Site(name, shaft.getX(), shaft.getZ(), surface, center.getY() + 2, 3);
        }
    }

    private record Rail(BlockPos pos, Vec3 axis) {}
    private record Ramp(BlockPos from, BlockPos to) {}
    private record Column(int x, int z) {}
    private record Bed(int y, double distance) {}
    private record Lane(List<BlockPos> corners, List<Ramp> ramps, int endY) {
        BlockPos end() {
            var end = corners.getLast();
            return end.atY(endY);
        }

        Vec3 exit() {
            return axis(corners.get(corners.size() - 2), corners.getLast());
        }

        void plan(List<Rail> rails, List<NativeMetroTrack.Curve> curves) {
            var start = corners.getFirst().atY(BASE_Y);
            int rampIndex = 0;
            for (int i = 1; i < corners.size(); i++) {
                var destination = corners.get(i);
                var heading = axis(corners.get(i - 1), destination);
                int distance = length(corners.get(i - 1), destination);
                while (rampIndex < ramps.size()
                        && along(corners.get(i - 1), ramps.get(rampIndex).from, heading, distance)) {
                    var ramp = ramps.get(rampIndex++);
                    if (!along(corners.get(i - 1), ramp.to, heading, distance)
                            || ramp.from.getY() != start.getY() || diagonal(heading)) {
                        throw new IllegalArgumentException("Invalid metro grade near " + ramp.from);
                    }
                    straight(rails, start, ramp.from, heading);
                    curves.add(new NativeMetroTrack.Curve(ramp.from, ramp.to, heading, heading.reverse()));
                    start = ramp.to;
                }
                if (i == corners.size() - 1) {
                    straight(rails, start, destination.atY(start.getY()), heading);
                    if (rampIndex != ramps.size() || start.getY() != endY) {
                        throw new IllegalArgumentException("Metro grades do not reach the terminal level");
                    }
                    break;
                }
                var following = axis(destination, corners.get(i + 1));
                if (diagonal(heading) == diagonal(following) || heading.dot(following) != 1) {
                    throw new IllegalArgumentException("Metro turns must change direction by 45 degrees at " + destination);
                }
                var pivot = destination.atY(start.getY());
                var tail = move(pivot, heading, diagonal(heading) ? -5 : -7);
                var head = move(pivot, following, diagonal(following) ? 5 : 7);
                straight(rails, start, tail, heading);
                curves.add(new NativeMetroTrack.Curve(tail, head, heading, following.reverse()));
                start = head;
            }
        }

        private static void straight(List<Rail> rails, BlockPos from, BlockPos to, Vec3 along) {
            int n = length(from, to);
            if (!move(from, along, n).equals(to)) {
                throw new IllegalArgumentException("Metro straight runs out of room between " + from + " and " + to);
            }
            for (int i = 0; i <= n; i++) rails.add(new Rail(move(from, along, i), along));
        }
    }

    final List<NativeMetroTrack.Curve> curves = new ArrayList<>();
    final List<Station> stations;
    final List<M2MainlineLift> lifts;
    final List<MetroTrain.Stop> stops = new ArrayList<>();
    final List<Signal> signals = new ArrayList<>();
    private final List<Rail> rails = new ArrayList<>();
    private final List<Lane> lanes;
    private final MetroTrain.Stop northTurn;
    private final MetroTrain.Stop southTurn;

    String headwayReference() {
        return northTurn.name();
    }

    M2ThroughLayout(JsonObject config) {
        var rawLanes = config.getAsJsonArray("lanes");
        if (rawLanes.size() != 4) throw new IllegalArgumentException("M2 needs four extension lanes");
        var parsedLanes = new ArrayList<Lane>();
        rawLanes.forEach(raw -> {
            var row = raw.getAsJsonObject();
            var corners = new ArrayList<BlockPos>();
            row.getAsJsonArray("points").forEach(value -> {
                var xy = value.getAsJsonArray();
                corners.add(new BlockPos(xy.get(0).getAsInt(), BASE_Y, xy.get(1).getAsInt()));
            });
            var ramps = new ArrayList<Ramp>();
            row.getAsJsonArray("ramps").forEach(step -> {
                var ends = step.getAsJsonArray();
                ramps.add(new Ramp(position(ends.get(0).getAsJsonArray()), position(ends.get(1).getAsJsonArray())));
            });
            parsedLanes.add(new Lane(List.copyOf(corners), List.copyOf(ramps), row.get("high").getAsInt()));
        });
        lanes = List.copyOf(parsedLanes);
        lanes.forEach(lane -> lane.plan(rails, curves));
        var parsedStations = new ArrayList<Station>();
        config.getAsJsonArray("stations").forEach(raw -> {
            var row = raw.getAsJsonObject();
            var at = position(row.getAsJsonArray("center"));
            var direction = row.getAsJsonArray("direction");
            var along = Direction.getNearest(direction.get(0).getAsInt(), 0, direction.get(1).getAsInt());
            parsedStations.add(new Station(row.get("name").getAsString(), at, along,
                    row.get("surface").getAsInt(), row.has("liftOffset") ? row.get("liftOffset").getAsInt() : 0,
                    parsedStations.size() < 3));
        });
        if (parsedStations.size() != 5) throw new IllegalArgumentException("M2 needs five extension stations");
        stations = List.copyOf(parsedStations);
        lifts = stations.stream().map(station -> new M2MainlineLift(station.lift())).toList();
        for (var station : stations) {
            for (boolean out : new boolean[]{true, false}) {
                var stop = station.stop(out);
                stops.add(stop);
                var along = out ? station.outward : station.outward.getOpposite();
                var rail = stop.rail().relative(along, -36);
                var post = rail.relative(stop.platformSide().getOpposite(), 3);
                signals.add(new Signal(post, rail, positive(along.getOpposite())));
            }
        }
        northTurn = turnaround(lanes.get(0), lanes.get(1), "Городской спавн · Оборот");
        southTurn = turnaround(lanes.get(2), lanes.get(3), "Дача Кизи · Оборот");
        stops.add(northTurn);
        stops.add(southTurn);
        var positions = new HashMap<BlockPos, Rail>();
        rails.forEach(rail -> positions.put(rail.pos, rail));
        stops.forEach(stop -> requireRail(positions, stop.rail()));
        signals.forEach(signal -> requireRail(positions, signal.rail()));
    }

    private static void requireRail(Map<BlockPos, Rail> rails, BlockPos at) {
        Rail rail = rails.get(at);
        if (rail == null || diagonal(rail.axis)) throw new IllegalArgumentException("No straight platform track at " + at);
    }

    private MetroTrain.Stop turnaround(Lane departing, Lane returning, String name) {
        var heading = departing.exit();
        // The rearmost bogey must clear the turnout before a three-car train reverses.
        var from = move(departing.end(), heading, -61);
        var to = move(returning.end(), heading, -110);
        curves.add(new NativeMetroTrack.Curve(from, to, heading.reverse(), heading));
        var target = move(departing.end(), heading, -6);
        var outward = Direction.getNearest(heading.x, 0, heading.z);
        var post = target.relative(outward.getCounterClockWise(), 4);
        signals.add(new Signal(move(from, heading, -7).relative(outward.getClockWise(), 3),
                move(from, heading, -7), positive(outward.getOpposite())));
        signals.add(new Signal(move(to, heading, -7).relative(outward.getCounterClockWise(), 3),
                move(to, heading, -7), positive(outward)));
        return new MetroTrain.Stop(post, target, positive(outward.getOpposite()), name);
    }

    List<String> schedule(M2MainlineLayout main) {
        var route = new ArrayList<String>();
        route.add(stations.get(4).stop(false).name());
        route.add(stations.get(3).stop(false).name());
        route.add(main.stops.get(2).name());
        route.add(main.stops.get(3).name());
        for (int i = 0; i < 3; i++) route.add(stations.get(i).stop(true).name());
        route.add(northTurn.name());
        for (int i = 2; i >= 0; i--) route.add(stations.get(i).stop(false).name());
        route.add(main.stops.get(5).name());
        route.add(main.stops.get(0).name());
        for (int i = 3; i < 5; i++) route.add(stations.get(i).stop(true).name());
        route.add(southTurn.name());
        return route;
    }

    Map<BlockPos, BlockState> blueprint() {
        var beds = new LinkedHashMap<Column, Bed>();
        var main = M2MainlineLayout.overworld();
        for (var rail : rails) stamp(beds, Vec3.atBottomCenterOf(rail.pos));
        for (var curve : curves) {
            var connection = curve.connection();
            for (int i = 0; i <= connection.getSegmentCount(); i++) {
                stamp(beds, connection.getPosition((double) i / connection.getSegmentCount()));
            }
        }
        var out = new LinkedHashMap<BlockPos, BlockState>();
        for (var entry : beds.entrySet()) {
            var p = entry.getKey();
            var b = entry.getValue();
            if (insideMainline(p, main) && b.y == BASE_Y) continue;
            boolean wall = !beds.containsKey(new Column(p.x - 1, p.z)) || !beds.containsKey(new Column(p.x + 1, p.z))
                    || !beds.containsKey(new Column(p.x, p.z - 1)) || !beds.containsKey(new Column(p.x, p.z + 1));
            for (int dy = -2; dy <= 8; dy++) {
                var block = dy == -2 ? Blocks.DEEPSLATE_BRICKS : dy == -1 ? Blocks.POLISHED_DEEPSLATE
                        : dy == 8 && b.distance < 2 && (p.x + p.z) % 9 == 0 ? Blocks.PEARLESCENT_FROGLIGHT
                        : dy == 8 || wall ? Blocks.POLISHED_TUFF : Blocks.AIR;
                put(out, new BlockPos(p.x, b.y + dy, p.z), block.defaultBlockState());
            }
        }
        for (var station : stations) {
            stationRoom(out, station);
            for (boolean outward : new boolean[]{true, false}) {
                var stop = station.stop(outward);
                var backing = boardWall(station, stop);
                var along = stop.assemblyDirection();
                for (int i = -2; i <= 2; i++) {
                    var panel = backing.relative(along, i);
                    put(out, panel, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
                    put(out, panel.above(), Blocks.TUFF_BRICKS.defaultBlockState());
                    if (i == 0 || Math.abs(i) == 2) put(out, panel.above(2), Blocks.VERDANT_FROGLIGHT.defaultBlockState());
                }
            }
        }
        for (var lift : lifts) lift.site.plan(out);
        for (var rail : rails) {
            if (!existingRail(rail.pos)) {
                put(out, rail.pos, NativeMetroTrack.straight(rail.axis));
            }
        }
        for (var stop : stops) put(out, stop.station(), AllBlocks.TRACK_STATION.getDefaultState());
        for (var signal : signals) put(out, signal.post, AllBlocks.TRACK_SIGNAL.getDefaultState());
        return out;
    }

    static BlockPos boardWall(Station station, MetroTrain.Stop stop) {
        var wall = FamilyMetroBoard.wallAt(stop, M2MainlineLayout.BOARD_HEIGHT);
        var shaft = station.lift();
        if (Math.abs(wall.getX() - shaft.x()) <= 3 && Math.abs(wall.getZ() - shaft.z()) <= 6) {
            return wall.relative(stop.assemblyDirection(), 11);
        }
        return wall;
    }

    private static boolean insideMainline(Column p, M2MainlineLayout main) {
        return p.z >= main.bunkerZ - 174 && p.z <= main.bunkerZ - 60 && p.x >= -92 && p.x <= -82
                || p.z >= main.bunkerZ - 108 && p.z <= main.bunkerZ - 50 && p.x >= -108 && p.x <= -82
                || p.z <= main.homeZ + 169 && p.z >= main.homeZ + 100 && p.x >= -800 && p.x <= -790
                || p.z <= main.homeZ + 103 && p.z >= main.homeZ + 50 && p.x >= -800 && p.x <= -774;
    }

    private static boolean existingRail(BlockPos at) {
        if (at.getY() != BASE_Y) return false;
        int x = at.getX(), z = at.getZ();
        return x == -87 && z >= 1414 || x == -103 && z >= 1528 && z < 1600
                || x == -795 && z <= 3171 && z > 3000 || x == -779 && z <= 3057 && z > 3000;
    }

    static boolean originalJunction(BlockPos at) {
        int x = at.getX(), y = at.getY(), z = at.getZ();
        return y >= -18 && y <= -8 && (z == 1413 && x >= -92 && x <= -82
                || z == 3172 && x >= -800 && x <= -790
                || z >= 1479 && z <= 1528 && x >= -108 && x <= -98
                || z >= 3057 && z <= 3110 && x >= -784 && x <= -774);
    }

    private static void stamp(Map<Column, Bed> beds, Vec3 rail) {
        var p = BlockPos.containing(rail);
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                int x = p.getX() + dx, z = p.getZ() + dz;
                double distance = Math.pow(x + .5 - rail.x, 2) + Math.pow(z + .5 - rail.z, 2);
                if (distance > 24) continue;
                var column = new Column(x, z);
                var existing = beds.get(column);
                if (existing == null || distance < existing.distance) beds.put(column, new Bed(p.getY(), distance));
            }
        }
    }

    private static void stationRoom(Map<BlockPos, BlockState> plan, Station station) {
        var along = station.outward;
        var across = along.getCounterClockWise();
        for (int distance = -PLATFORM_HALF_LENGTH; distance <= PLATFORM_HALF_LENGTH; distance++) {
            for (int offset = -6; offset <= 6; offset++) {
                var p = station.center.relative(along, distance).relative(across, offset);
                for (int dy = -2; dy <= 8; dy++) {
                    var block = switch (dy) {
                        case -2, 0, 1 -> Blocks.DEEPSLATE_BRICKS;
                        case -1 -> Blocks.POLISHED_DEEPSLATE;
                        case 2 -> Math.abs(offset) >= 5 ? Blocks.YELLOW_CONCRETE : Blocks.POLISHED_ANDESITE;
                        case 8 -> distance % 6 == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.POLISHED_TUFF;
                        default -> Math.abs(distance) == PLATFORM_HALF_LENGTH && Math.abs(offset) < 5
                                ? Blocks.TUFF_BRICKS : Blocks.AIR;
                    };
                    put(plan, p.above(dy), block.defaultBlockState());
                }
            }
        }
    }

    private static void put(Map<BlockPos, BlockState> plan, BlockPos at, BlockState block) {
        plan.put(at, block);
    }

    private static BlockPos position(JsonArray p) {
        return new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt());
    }

    private static boolean positive(Direction direction) {
        return direction.getAxisDirection() == Direction.AxisDirection.POSITIVE;
    }

    private static BlockPos move(BlockPos start, Vec3 heading, int steps) {
        return start.offset((int) heading.x * steps, 0, (int) heading.z * steps);
    }

    private static boolean along(BlockPos start, BlockPos p, Vec3 heading, int limit) {
        int n = length(start, p);
        return n > 0 && n < limit && move(start, heading, n).equals(p.atY(start.getY()));
    }

    private static int length(BlockPos start, BlockPos end) {
        return Math.max(Math.abs(end.getX() - start.getX()), Math.abs(end.getZ() - start.getZ()));
    }

    private static Vec3 axis(BlockPos from, BlockPos to) {
        int x = to.getX() - from.getX(), z = to.getZ() - from.getZ();
        if (x == 0 && z == 0 || x != 0 && z != 0 && Math.abs(x) != Math.abs(z)) {
            throw new IllegalArgumentException("Invalid metro heading at " + from);
        }
        return new Vec3(Integer.signum(x), 0, Integer.signum(z));
    }

    private static boolean diagonal(Vec3 direction) {
        return direction.x != 0 && direction.z != 0;
    }
}
