package pro.erez.metro;

import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

final class LoopStand {
    static final int LAPS = 3;
    static final int OUT_NORTH_Z = -140;
    static final MetroTrain.Stop NORTH_POCKET = new MetroTrain.Stop(
            Stand.p(47, 64, -244), Stand.p(42, 64, -244), true, "М2 Север · Оборот");
    static final MetroTrain.Stop NORTH_OUT = new MetroTrain.Stop(
            Stand.p(27, 64, -86), Stand.p(32, 64, -86), false, "М2 Север · Отправление");
    static final List<MetroTrain.Stop> STOPS = List.of(TurnStand.APPROACH, TurnStand.POCKET, TurnStand.OUT,
            TurnStand.PARK, NORTH_POCKET, NORTH_OUT);
    static final List<BlockPos> SIGNALS = List.of(TurnStand.ENTRY_SIGNAL, TurnStand.EXIT_SIGNAL, TurnStand.PLATFORM_EXIT_SIGNAL,
            Stand.p(45, 64, -151), Stand.p(29, 64, OUT_NORTH_Z), Stand.p(29, 64, -76));

    private LoopStand() {}

    static Set<ChunkPos> build(ServerLevel level) {
        TurnStand.build(level);
        TurnStand.junction(level, Stand.p(42, 64, -176), Stand.p(32, 64, -146), -260);
        Stand.platform(level, 21, 29, -141, -79, 29);
        Stand.box(level, Blocks.POLISHED_DEEPSLATE, 45, 66, -254, 47, 66, -154);
        for (int z = -251; z <= -154; z += 8) {
            Stand.box(level, Blocks.YELLOW_CONCRETE, 45, 66, z, 45, 66, z + 1);
        }
        for (var stop : List.of(NORTH_POCKET, NORTH_OUT)) Stand.stop(level, stop);
        MetroTrain.setDoors(level, NORTH_POCKET, false);
        TurnStand.signal(level, SIGNALS.get(3), Stand.p(42, 64, -151), true);
        TurnStand.signal(level, SIGNALS.get(4), Stand.p(32, 64, OUT_NORTH_Z), false);
        TurnStand.signal(level, SIGNALS.get(5), Stand.p(32, 64, -76), false);

        var chunks = new LinkedHashSet<ChunkPos>();
        for (int z = -264; z <= 176; z += 8) {
            int x = Stand.roadbedX(z);
            for (int offset : new int[]{-3, 0, 5, 10, 15}) {
                chunks.add(new ChunkPos(Stand.p(x + offset, 64, z)));
            }
        }
        chunks.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, true));
        return chunks;
    }

    static List<FleetStand.Run> assemble(ServerLevel level, ServerPlayer owner) {
        var south = FleetStand.assemble(level, owner, STOPS.get(0), STOPS.get(2), false, "М2 · 01");
        var north = FleetStand.assemble(level, owner, STOPS.get(3), STOPS.get(5), true, "М2 · 02");
        FleetStand.check(south.train.graph == north.train.graph
                && south.train.graph.getPoints(EdgePointType.STATION).size() == STOPS.size(),
                "The six scheduled stops must be attached to one railway graph");
        for (var stop : STOPS) {
            var station = (StationBlockEntity) level.getBlockEntity(stop.station());
            FleetStand.check(station != null && station.updateName(stop.name()), "Could not label " + stop.name());
            MetroTrain.setDoors(level, stop, !isPocket(stop));
        }
        for (var signal : SIGNALS) {
            var boundary = TurnStand.readSignal(level, signal).getSignal();
            FleetStand.check(boundary != null && boundary.groups.getFirst() != null && boundary.groups.getSecond() != null
                    && !boundary.groups.getFirst().equals(boundary.groups.getSecond()),
                    "Signal is not separating the two sections at " + signal);
        }
        Stand.lift.pulley().clicked();
        return List.of(south, north);
    }

    static void start(ServerLevel level, List<FleetStand.Run> trains) {
        for (int index = 0; index < trains.size(); index++) {
            var run = trains.get(index);
            FleetStand.seatCrew(level, run);
            var itinerary = STOPS.stream().map(stop -> FleetStand.entry(stop, dwellSeconds(stop))).toList();
            run.train.throttle = .55;
            run.train.runtime.setSchedule(new Schedule(itinerary, true, index * 3), false);
        }
    }

    static boolean isPocket(MetroTrain.Stop stop) {
        return stop.equals(TurnStand.POCKET) || stop.equals(NORTH_POCKET);
    }

    static int dwellSeconds(MetroTrain.Stop stop) {
        return isPocket(stop) ? 3 : 6;
    }
}
