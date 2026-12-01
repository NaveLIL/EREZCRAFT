package pro.erez.metro;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Stand.ID)
final class WideStand {
    static final String TITLE = "М2 · Поездка";
    static final String WORLD = "m2-passenger";
    static final int SPACING = 16;
    static final int WALL_FIRST_Z = -75;
    static final int WALL_LAST_Z = -13;
    static final MetroTrain.Stop SOUTH_IN = TurnStand.APPROACH;
    static final MetroTrain.Stop SOUTH_POCKET = TurnStand.POCKET;
    static final MetroTrain.Stop SOUTH_OUT = new MetroTrain.Stop(
            Stand.p(21, 64, 5), Stand.p(16, 64, 5), true, "Юг · Отправление");
    static final MetroTrain.Stop NORTH_IN = new MetroTrain.Stop(
            Stand.p(53, 64, -132), Stand.p(48, 64, -132), true, "Север · Прибытие");
    static final MetroTrain.Stop NORTH_POCKET = new MetroTrain.Stop(
            Stand.p(53, 64, -244), Stand.p(48, 64, -244), true, "Север · Оборот");
    static final MetroTrain.Stop NORTH_OUT = LoopStand.NORTH_OUT;
    static final List<MetroTrain.Stop> STOPS = List.of(SOUTH_IN, SOUTH_POCKET, SOUTH_OUT, NORTH_IN, NORTH_POCKET, NORTH_OUT);
    static final List<MetroTrain.Stop> PLATFORMS = List.of(SOUTH_IN, SOUTH_OUT, NORTH_IN, NORTH_OUT);
    static final List<BlockPos> SIGNALS = List.of(Stand.p(-3, 64, 65), Stand.p(19, 64, 54),
            Stand.p(19, 64, -9), Stand.p(51, 64, -151), Stand.p(29, 64, -140), Stand.p(29, 64, -76));

    record WallRow(int z, int west, int east) {}

    private WideStand() {}

    static List<WallRow> build(ServerLevel level) {
        Stand.initializeWorld(level);
        Stand.tracks(level, -146, 60, SPACING);
        extend(level, 0, 61, 174);
        extend(level, 48, -260, -147);
        Stand.track(level, 8, 84, TrackShape.ZO);
        Stand.track(level, 40, -170, TrackShape.ZO);
        TurnStand.buildBranch(level, Stand.p(0, 64, 108), Stand.p(8, 64, 84));
        TurnStand.buildBranch(level, Stand.p(8, 64, 84), Stand.p(16, 64, 60));
        TurnStand.buildBranch(level, Stand.p(48, 64, -194), Stand.p(40, 64, -170));
        TurnStand.buildBranch(level, Stand.p(40, 64, -170), Stand.p(32, 64, -146));
        Stand.platform(level, -12, -3, -5, 54, -3);
        Stand.platform(level, 19, 27, -5, 54, 19);
        Stand.platform(level, 21, 29, -141, -79, 29);
        Stand.platform(level, 51, 59, -141, -82, 51);
        Stand.stationHall(level, -3, 53, 27);
        bridge(level);
        Stand.buildLift(level);
        for (var stop : STOPS) Stand.stop(level, stop);
        for (var stop : PLATFORMS) {
            var wall = stop.rail().relative(stop.platformSide(), 7)
                    .relative(stop.assemblyDirection().getOpposite(), stop.targetDirection() ? 3 : 5).above(3);
            Stand.box(level, Blocks.POLISHED_DEEPSLATE, wall.getX(), 67, wall.getZ() - 2,
                    wall.getX(), 69, wall.getZ() + 2);
        }
        TurnStand.signal(level, SIGNALS.get(0), Stand.p(0, 64, 65), false);
        TurnStand.signal(level, SIGNALS.get(1), Stand.p(16, 64, 54), true);
        TurnStand.signal(level, SIGNALS.get(2), Stand.p(16, 64, -9), true);
        TurnStand.signal(level, SIGNALS.get(3), Stand.p(48, 64, -151), true);
        TurnStand.signal(level, SIGNALS.get(4), Stand.p(32, 64, -140), false);
        TurnStand.signal(level, SIGNALS.get(5), Stand.p(32, 64, -76), false);
        return buildWall(level);
    }

    private static void extend(ServerLevel level, int x, int min, int max) {
        for (int z = min; z <= max; z++) Stand.track(level, x, z, TrackShape.ZO);
        Stand.box(level, Blocks.POLISHED_DEEPSLATE, x - 2, 62, min, x + 2, 63, max);
    }

    private static void bridge(ServerLevel level) {
        for (int x : new int[]{-9, 22}) {
            Stand.box(level, Blocks.AIR, x, 69, 19, x + 1, 73, 29);
            for (int step = 0; step <= 10; step++) {
                int z = 19 + step;
                int y = 66 + (step + 1) / 2;
                var slab = Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,
                        step % 2 == 0 ? SlabType.TOP : SlabType.BOTTOM);
                for (int across = 0; across <= 1; across++) Stand.place(level, Stand.p(x + across, y, z), slab);
            }
        }
        Stand.box(level, Blocks.AIR, -9, 72, 30, 23, 73, 32);
        Stand.box(level, Blocks.POLISHED_ANDESITE, -9, 71, 30, 23, 71, 32);
        Stand.box(level, Blocks.IRON_BARS, -7, 72, 29, 21, 72, 29);
        Stand.box(level, Blocks.IRON_BARS, -9, 72, 33, 23, 72, 33);
    }

    private static List<WallRow> buildWall(ServerLevel level) {
        double[] centers = new double[WALL_LAST_Z - WALL_FIRST_Z + 1];
        double[] error = new double[centers.length];
        Arrays.fill(error, Double.POSITIVE_INFINITY);
        for (int z = WALL_FIRST_Z; z <= WALL_LAST_Z; z++) {
            for (int x = 0; x <= 32; x++) {
                var block = level.getBlockState(Stand.p(x, 64, z));
                if (block.hasProperty(com.simibubi.create.content.trains.track.TrackBlock.SHAPE)) {
                    sample(centers, error, new Vec3(x + .5, 64, z + .5));
                }
                if (!(level.getBlockEntity(Stand.p(x, 64, z)) instanceof TrackBlockEntity rail)) continue;
                for (var curve : rail.getConnections().values()) {
                    if (!curve.isPrimary()) continue;
                    for (int i = 0; i <= 180; i++) sample(centers, error, curve.getPosition(i / 180.0));
                }
            }
        }
        var rows = new ArrayList<WallRow>();
        int previous = (int) Math.floor(centers[0] + SPACING / 2.0);
        for (int i = 0; i < centers.length; i++) {
            FleetStand.check(error[i] < .28, "No rail center surveyed for wall row Z " + (i + WALL_FIRST_Z));
            int x = (int) Math.floor(centers[i] + SPACING / 2.0);
            int z = i + WALL_FIRST_Z;
            var row = new WallRow(z, Math.min(previous, x), Math.max(previous, x));
            Stand.box(level, Blocks.POLISHED_TUFF, row.west, 63, z, row.east, 71, z);
            rows.add(row);
            previous = x;
        }
        return List.copyOf(rows);
    }

    private static void sample(double[] centers, double[] error, Vec3 point) {
        int z = (int) Math.floor(point.z);
        int index = z - WALL_FIRST_Z;
        if (index < 0 || index >= centers.length) return;
        double difference = Math.abs(point.z - z - .5);
        if (difference >= error[index]) return;
        error[index] = difference;
        centers[index] = point.x;
    }

    static List<FleetStand.Run> assemble(ServerLevel level, ServerPlayer owner) {
        var passenger = FleetStand.assemble(level, owner, SOUTH_OUT, NORTH_IN, true, "М2 · 01");
        var opposite = FleetStand.assemble(level, owner, NORTH_OUT, SOUTH_IN, false, "М2 · 02");
        FleetStand.check(passenger.train.graph == opposite.train.graph
                && passenger.train.graph.getPoints(EdgePointType.STATION).size() == STOPS.size(),
                "Widened line is not a closed schedule graph");
        for (var stop : STOPS) {
            var station = (StationBlockEntity) level.getBlockEntity(stop.station());
            FleetStand.check(station != null && station.updateName(stop.name()), "Station name unavailable");
            MetroTrain.setDoors(level, stop, PLATFORMS.contains(stop));
        }
        for (var signal : SIGNALS) {
            var boundary = TurnStand.readSignal(level, signal).getSignal();
            FleetStand.check(boundary != null && boundary.groups.getFirst() != null && boundary.groups.getSecond() != null
                    && !boundary.groups.getFirst().equals(boundary.groups.getSecond()), "Signal is not dividing the track at " + signal);
        }
        Stand.lift.pulley().clicked();
        return List.of(passenger, opposite);
    }

    static void start(ServerLevel level, List<FleetStand.Run> trains) {
        var entries = STOPS.stream().map(stop -> FleetStand.entry(stop, PLATFORMS.contains(stop) ? 6 : 3)).toList();
        for (int i = 0; i < trains.size(); i++) {
            var train = trains.get(i);
            FleetStand.seatCrew(level, train);
            train.train.throttle = .55;
            train.train.runtime.setSchedule(new Schedule(entries, true, i == 0 ? 2 : 5), false);
        }
    }

    @SubscribeEvent
    public static void boards(ServerTickEvent.Post event) {
        if (!TITLE.equals(event.getServer().getWorldData().getLevelName())) return;
        var level = event.getServer().overworld();
        if (level.getGameTime() % 5 != 0) return;
        for (var platform : PLATFORMS) {
            var target = MetroTrain.station(level, platform);
            if (target == null) continue;
            Train present = target.getPresentTrain();
            Train approaching = null;
            for (var train : Create.RAILWAYS.trains.values()) {
                if (train.navigation.destination != null && target.getId().equals(train.navigation.destination.getId())) {
                    approaching = train;
                    break;
                }
            }
            var visible = present != null ? present : approaching;
            String status = present != null ? "Посадка" : approaching == null ? "Ожидайте поезд"
                    : approaching.navigation.waitingForSignal != null ? "Ожидает сигнала" : "В пути";
            String detail = approaching != null && present == null
                    ? "До платформы " + Math.max(0, Math.round(approaching.navigation.distanceToDestination)) + " бл."
                    : platform.equals(SOUTH_OUT) ? "В сторону Северной конечной"
                    : platform.equals(NORTH_OUT) ? "В сторону Южной конечной" : "Прибытие";
            FamilyMetroBoard.update(level, platform, visible == null ? "Маршрут М2" : visible.name.getString(),
                    Component.literal(status).withStyle(style -> style.withColor(0x9DECC7)), Component.literal(detail));
        }
    }
}
