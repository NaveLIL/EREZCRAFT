package pro.erez.metro;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

final class FleetStand {
    static final int DWELL_SECONDS = 6;
    static final List<MetroTrain.Stop> SOUTH = List.of(stop(0, 46, false, false, "М2 Юг 1"),
            stop(10, 46, false, true, "М2 Юг 2"));
    static final List<MetroTrain.Stop> NORTH = List.of(stop(32, -132, true, false, "М2 Север 1"),
            stop(42, -132, true, true, "М2 Север 2"));

    private FleetStand() {}

    static void build(ServerLevel level) {
        Stand.initializeWorld(level);
        Stand.platform(level, -12, -3, -5, 54, -3);
        Stand.platform(level, 13, 21, -5, 54, 13);
        Stand.platform(level, 21, 29, -141, -82, 29);
        Stand.platform(level, 45, 53, -141, -82, 45);
        Stand.stationHall(level, -3, 53);
        Stand.tracks(level, -146, 60);
        for (var stops : List.of(SOUTH, NORTH)) {
            for (var stop : stops) Stand.stop(level, stop);
        }
        Stand.buildLift(level);
    }

    private static MetroTrain.Stop stop(int x, int z, boolean positive, boolean east, String name) {
        return new MetroTrain.Stop(Stand.p(x + (east ? 5 : -5), 64, z), Stand.p(x, 64, z), positive, name);
    }

    static List<Run> assemble(ServerLevel level, ServerPlayer owner) {
        var first = assemble(level, owner, SOUTH.getFirst(), NORTH.getFirst(), false, "М2 · 01");
        var second = assemble(level, owner, NORTH.getLast(), SOUTH.getLast(), true, "М2 · 02");
        check(first.train.graph != second.train.graph, "The two bench paths must be independent rail graphs");
        Stand.lift.pulley().clicked();
        return List.of(first, second);
    }

    static Run assemble(ServerLevel level, ServerPlayer owner, MetroTrain.Stop origin, MetroTrain.Stop other,
                        boolean fromNorth, String name) {
        int x = origin.rail().getX();
        int z = origin.rail().getZ() - (fromNorth ? 0 : 10);
        var station = (StationBlockEntity) level.getBlockEntity(origin.station());
        check(station != null && station.getStation() != null && station.enterAssemblyMode(owner),
                "Create rejected assembly at " + origin.name());
        for (int i = 0; i < 3; i++) {
            boolean northCab = i == (fromNorth ? 0 : 2);
            boolean southCab = i == (fromNorth ? 2 : 0);
            Stand.buildCar(level, x, z + (fromNorth ? 16 : -16) * i, northCab, southCab,
                    fromNorth ? Blocks.ORANGE_TERRACOTTA : Blocks.CYAN_TERRACOTTA,
                    fromNorth ? DyeColor.ORANGE : DyeColor.CYAN);
        }
        station.assemble(owner.getUUID());
        Train train = station.getStation().getPresentTrain();
        check(train != null && train.carriages.size() == 3 && train.doubleEnded
                        && train.carriages.stream().allMatch(car -> car.isOnTwoBogeys()),
                "Create did not assemble three double-bogey cars with two driving directions at " + origin.name());
        station.exitAssemblyMode();
        for (var stop : List.of(origin, other)) {
            var platform = (StationBlockEntity) level.getBlockEntity(stop.station());
            check(platform != null && platform.updateName(stop.name()), "Could not name " + stop.name());
        }
        train.name = Component.literal(name);
        train.throttle = .45;
        Create.RAILWAYS.markTracksDirty();
        return new Run(train, origin, other);
    }

    static void start(ServerLevel level, Run run) {
        seatCrew(level, run);
        run.train.runtime.setSchedule(new Schedule(List.of(entry(run.origin), entry(run.other)), true, 0), false);
    }

    static void seatCrew(ServerLevel level, Run run) {
        int passengerSeats = 0;
        int conductors = 0;
        for (var entity : run.entities(level)) {
            var body = (CarriageContraption) entity.getContraption();
            passengerSeats += body.getSeats().size() - body.conductorSeats.size();
            for (var pos : body.conductorSeats.keySet()) {
                int seat = body.getSeats().indexOf(pos);
                var driver = EntityType.VILLAGER.create(level);
                check(driver != null && seat >= 0, "Missing conductor seat");
                var at = entity.toGlobalVector(Vec3.atCenterOf(pos), 1);
                driver.setPos(at.x, at.y, at.z);
                driver.setNoAi(true);
                driver.setSilent(true);
                driver.setPersistenceRequired();
                driver.setCustomName(Component.literal("Машинист " + run.train.name.getString()));
                check(level.addFreshEntity(driver), "Could not spawn conductor");
                entity.addSittingPassenger(driver, seat);
                check(driver.getVehicle() == entity, "Conductor did not take a cab seat");
                conductors++;
            }
        }
        check(passengerSeats == 20 && conductors == 2,
                "Wrong seat layout on " + run.train.name + ": " + passengerSeats + " passenger seats, " + conductors + " drivers");
        run.train.carriages.forEach(carriage -> carriage.updateConductors());
        check(run.train.hasForwardConductor() && run.train.hasBackwardConductor(),
                "Schedule needs a conductor in each direction");
        run.passengerSeats = passengerSeats;
        run.conductors = conductors;
    }

    static ScheduleEntry entry(MetroTrain.Stop stop) {
        return entry(stop, DWELL_SECONDS);
    }

    static ScheduleEntry entry(MetroTrain.Stop stop, int seconds) {
        var destination = new DestinationInstruction();
        destination.getData().putString("Text", stop.name());
        var delay = new ScheduledDelay();
        delay.getData().putInt("Value", seconds);
        return new ScheduleEntry(destination, List.of(List.of(delay)));
    }

    static void check(boolean condition, String error) {
        if (!condition) throw new IllegalStateException(error);
    }

    static final class Run {
        final Train train;
        final MetroTrain.Stop origin;
        final MetroTrain.Stop other;
        final List<Map<String, Object>> stops = new ArrayList<>();
        final List<List<Integer>> doorCycles = new ArrayList<>();
        long parkedAt;
        String parked;
        List<Integer> doorsThisStop;
        long movingSamples;
        int passengerSeats;
        int conductors;

        Run(Train train, MetroTrain.Stop origin, MetroTrain.Stop other) {
            this.train = train;
            this.origin = origin;
            this.other = other;
        }

        List<CarriageContraptionEntity> entities(ServerLevel level) {
            var result = new ArrayList<CarriageContraptionEntity>();
            for (var car : train.carriages) {
                var dim = car.getDimensionalIfPresent(level.dimension());
                var entity = dim == null ? null : dim.entity.get();
                if (entity != null && entity.isAlive()) result.add(entity);
            }
            return result;
        }

        void sample(ServerLevel level, List<CarriageContraptionEntity> entities) {
            check(!train.derailed && !train.invalid, "Train failed on track: " + train.name.getString());
            for (var stop : List.of(origin, other)) {
                var target = MetroTrain.station(level, stop);
                if (target != null) MetroTrain.refreshDestination(train, target);
            }
            GlobalStation station = train.getCurrentStation();
            long tick = level.getGameTime();
            boolean moving = Math.abs(train.speed) > .06;
            if (moving) {
                movingSamples++;
                for (var car : entities) {
                    check(countDoors(car, Double.NaN, false) == 0,
                            "A passenger door was open on the run: " + train.name.getString());
                }
            }
            if (parked != null && (station == null || !station.name.equals(parked))) {
                check(doorsThisStop != null, "Doors did not open on every car during " + parked);
                long dwell = tick - parkedAt;
                check(dwell >= 20 * DWELL_SECONDS, "The train left before its scheduled dwell: " + dwell);
                var observed = new LinkedHashMap<String, Object>();
                observed.put("station", parked);
                observed.put("arrivedTick", parkedAt);
                observed.put("departedTick", tick);
                observed.put("dwellTicks", dwell);
                stops.add(observed);
                doorCycles.add(doorsThisStop);
                parked = null;
                doorsThisStop = null;
            }
            if (station == null || moving) return;
            var stop = station.name.equals(origin.name()) ? origin : other;
            check(station.name.equals(stop.name()), "Unexpected stop: " + station.name);
            if (parked == null) {
                parked = station.name;
                parkedAt = tick;
            }
            if (entities.size() != 3) return;
            var open = new ArrayList<Integer>();
            int side = stop.platformSide().getStepX();
            for (var car : entities) {
                check(countDoors(car, side, true) == 0,
                        "Door opened away from the platform at " + parked);
                open.add(countDoors(car, side, false));
            }
            if (open.equals(List.of(4, 4, 4))) doorsThisStop = List.copyOf(open);
        }

        private int countDoors(CarriageContraptionEntity car, double side, boolean wrongSide) {
            int doors = 0;
            for (var entry : car.getContraption().getBlocks().entrySet()) {
                var state = entry.getValue().state();
                if (!state.hasProperty(DoorBlock.OPEN) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER
                        || !state.getValue(DoorBlock.OPEN)) continue;
                if (Double.isNaN(side)) {
                    doors++;
                    continue;
                }
                var center = car.toGlobalVector(car.getContraption().bounds.getCenter(), 1);
                var door = car.toGlobalVector(Vec3.atCenterOf(entry.getKey()), 1);
                if (((door.x - center.x) * side < 0) == wrongSide) doors++;
            }
            return doors;
        }
    }
}
