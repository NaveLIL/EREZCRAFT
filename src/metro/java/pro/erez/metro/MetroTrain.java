package pro.erez.metro;

import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** A native reversible Create carriage on a graph reserved for the two passenger stops. */
final class MetroTrain {
    static final String NAME = "М1 · Прилив";
    private static final int BOGEY_SPACING = 6;
    private static final int SEATS = 6;
    private static final int FIRST = -1;
    private static final int LAST = 9;
    private static final BlockState FLOOR = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    private static final BlockState FRAME = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final BlockState PAINT = Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState();
    private static final BlockState BELT = Blocks.WAXED_CUT_COPPER.defaultBlockState();
    private static final BlockState WINDOW = Blocks.GLASS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SEA_LANTERN.defaultBlockState();

    /** Create targets the assembly side, which points from each stop into the line. */
    record Stop(BlockPos station, BlockPos rail, boolean targetDirection, String name) {
        Stop {
            station = station.immutable();
            rail = rail.immutable();
            BlockPos offset = station.subtract(rail);
            if (offset.getY() != 0 || (offset.getX() == 0) == (offset.getZ() == 0) || name.isBlank()) {
                throw new IllegalArgumentException("Metro stop requires a lateral station block at rail height");
            }
        }

        Direction platformSide() {
            return Direction.getNearest(station.getX() - rail.getX(), 0, station.getZ() - rail.getZ());
        }

        Direction assemblyDirection() {
            Direction.Axis axis = platformSide().getClockWise().getAxis();
            return Direction.get(targetDirection ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE, axis);
        }
    }

    private MetroTrain() {}

    static void align(ServerLevel level, Stop stop) {
        StationBlockEntity station = requireStation(level, stop);
        TrackShape expected = stop.assemblyDirection().getAxis() == Direction.Axis.X ? TrackShape.XO : TrackShape.ZO;
        BlockState track = level.getBlockState(stop.rail());
        if (!(track.getBlock() instanceof TrackBlock) || track.getValue(TrackBlock.SHAPE) != expected) {
            throw new IllegalStateException("Metro station needs straight Create track at " + stop.rail().toShortString());
        }
        if (!stop.rail().equals(station.edgePoint.getGlobalPosition()) || !station.edgePoint.hasValidTrack()
                || station.edgePoint.getTargetDirection() != stop.assemblyDirection().getAxisDirection()) {
            var target = new CompoundTag();
            target.put("TargetTrack", NbtUtils.writeBlockPos(stop.rail().subtract(stop.station())));
            target.putBoolean("TargetDirection", stop.targetDirection());
            target.putBoolean("Ortho", true);
            station.edgePoint.read(target, level.registryAccess(), false);
            station.setChanged();
        }
        setDoors(level, stop, true);
    }

    static void prepare(ServerLevel level, Stop start) {
        StationBlockEntity station = requireStation(level, start);
        GlobalStation global = station.getStation();
        if (global == null || !station.edgePoint.hasValidTrack() || station.getAssemblyDirection() != start.assemblyDirection()) {
            throw new IllegalStateException("Metro start track and station are still linking");
        }
        if (global.getPresentTrain() != null || global.getImminentTrain() != null) {
            throw new IllegalStateException("Metro commissioning requires an empty starting track");
        }
        Direction along = start.assemblyDirection();
        Direction across = along.getClockWise();
        var car = body(start.rail(), along, across);
        BlockPos a = at(start.rail(), along, across, FIRST, -2, 1);
        BlockPos b = at(start.rail(), along, across, LAST, 2, 5);
        for (BlockPos pos : BlockPos.betweenClosed(a, b)) {
            if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
                throw new IllegalStateException("Unloaded metro assembly block " + pos.toShortString());
            }
            BlockState existing = level.getBlockState(pos);
            if (!existing.isAir() && existing != car.get(pos)) {
                throw new IllegalStateException("Occupied metro assembly block " + pos.toShortString());
            }
        }
        if (!station.isAssembling() && !station.enterAssemblyMode(null)) {
            throw new IllegalStateException("Create rejected metro assembly mode");
        }
        car.forEach((pos, state) -> {
            if (level.getBlockState(pos) != state
                    && !level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                throw new IllegalStateException("Could not place metro carriage block " + pos.toShortString());
            }
        });
        var glue = SuperGlueEntity.span(a, b);
        if (level.getEntitiesOfClass(SuperGlueEntity.class, glue, entity -> entity.getBoundingBox().equals(glue)).isEmpty()
                && !level.addFreshEntity(new SuperGlueEntity(level, glue))) {
            throw new IllegalStateException("Could not secure the metro carriage for assembly");
        }
    }

    static Train assemble(ServerLevel level, Stop start, Stop end, UUID owner) {
        return assemble(level, start, end, owner, NAME);
    }

    static Train assemble(ServerLevel level, Stop start, Stop end, UUID owner, String name) {
        var startBlock = requireStation(level, start);
        var startPoint = startBlock.getStation();
        var endPoint = station(level, end);
        TrackGraph graph = metroGraph(startPoint, endPoint);
        if (graph == null) throw new IllegalStateException("Metro stops must form a single independent Create graph");

        Train train = startPoint.getPresentTrain();
        for (Train other : Create.RAILWAYS.trains.values()) {
            if (other.graph == graph && other != train) {
                throw new IllegalStateException("An unrelated Create train occupies the metro graph");
            }
        }
        if (train == null) {
            if (!startBlock.isAssembling()) throw new IllegalStateException("Prepare the metro carriage first");
            startBlock.assemble(owner);
            train = startPoint.getPresentTrain();
        } else if (!name.equals(train.name.getString())) {
            throw new IllegalStateException("An unrelated Create train is parked at the metro station");
        }
        if (!suitable(train, owner) || train.graph != graph || train.getCurrentStation() != startPoint) {
            throw new IllegalStateException("Create did not assemble the reversible metro carriage. Check the station assembly status.");
        }
        startBlock.exitAssemblyMode();
        startBlock.updateName(start.name());
        requireStation(level, end).updateName(end.name());
        train.name = Component.literal(name);
        // Keep the service speed modest enough to enjoy the gallery and stop within the platforms.
        train.throttle = .65;
        Create.RAILWAYS.markTracksDirty();
        return train;
    }

    static Train bound(UUID trainId, UUID owner) {
        Train train = trainId == null ? null : Create.RAILWAYS.trains.get(trainId);
        return suitable(train, owner) ? train : null;
    }

    private static boolean suitable(Train train, UUID owner) {
        return train != null && owner.equals(train.owner) && train.doubleEnded && !train.invalid && !train.derailed
                && train.graph != null && train.carriages.size() == 1
                && train.carriages.getFirst().isOnTwoBogeys()
                && (train.runtime.getSchedule() == null || train.runtime.paused);
    }

    private static TrackGraph metroGraph(GlobalStation start, GlobalStation end) {
        if (start == null || end == null || start == end) return null;
        for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values()) {
            var stations = graph.getPoints(EdgePointType.STATION);
            if (stations.size() == 2 && stations.contains(start) && stations.contains(end)) return graph;
        }
        return null;
    }

    static GlobalStation station(ServerLevel level, Stop stop) {
        var block = stationBlock(level, stop);
        return block == null ? null : block.getStation();
    }

    static boolean arrived(Train train, GlobalStation station) {
        return train != null && station != null && train.getCurrentStation() == station && Math.abs(train.speed) < .01;
    }

    static void refreshDestination(Train train, GlobalStation station) {
        var destination = train.navigation.destination;
        // A station can be replaced when its chunk ticks again. Create compares the destination by identity at arrival.
        if (destination != null && destination != station && destination.getId().equals(station.getId())
                && train.graph.getPoints(EdgePointType.STATION).contains(station)) {
            train.navigation.destination = station;
        }
    }

    static boolean send(Train train, GlobalStation station) {
        if (train == null || station == null) return false;
        var stations = train.graph.getPoints(EdgePointType.STATION);
        if (stations.size() != 2 || !stations.contains(station)) return false;
        if (arrived(train, station)) return true;
        if (train.navigation.isActive()) return train.navigation.destination == station;
        var path = train.navigation.findPathTo(station, Double.MAX_VALUE);
        return path != null && train.navigation.startNavigation(path) >= 0;
    }

    static CarriageContraptionEntity carriage(ServerLevel level, Train train) {
        if (train == null || train.carriages.isEmpty()) return null;
        var dim = train.carriages.getFirst().getDimensionalIfPresent(level.dimension());
        return dim == null ? null : dim.entity.get();
    }

    static boolean readyForPassengers(ServerLevel level, Train train) {
        var entity = carriage(level, train);
        return entity != null && entity.isAlive() && entity.getContraption() != null
                && entity.getContraption().getSeats().size() == SEATS;
    }

    static void setDoors(ServerLevel level, Stop stop, boolean open) {
        var station = stationBlock(level, stop);
        if (station == null) return;
        DoorControl mode = open ? DoorControl.valueOf(stop.platformSide().name()) : DoorControl.NONE;
        if (station.doorControls.mode != mode) {
            station.doorControls.set(mode);
            station.setChanged();
        }
    }

    private static StationBlockEntity stationBlock(ServerLevel level, Stop stop) {
        if (!level.hasChunkAt(stop.station())) return null;
        return level.getBlockEntity(stop.station()) instanceof StationBlockEntity station ? station : null;
    }

    private static StationBlockEntity requireStation(ServerLevel level, Stop stop) {
        var station = stationBlock(level, stop);
        if (station == null) throw new IllegalStateException("Missing Create metro station " + stop.station().toShortString());
        return station;
    }

    private static Map<BlockPos, BlockState> body(BlockPos rail, Direction along, Direction across) {
        var car = new LinkedHashMap<BlockPos, BlockState>();
        BlockState bogey = block("small_bogey").setValue(AbstractBogeyBlock.AXIS, along.getAxis());
        car.put(at(rail, along, across, 1, 0, 1), bogey);
        car.put(at(rail, along, across, 1 + BOGEY_SPACING, 0, 1), bogey);
        for (int step = FIRST; step <= LAST; step++) {
            for (int side = -2; side <= 2; side++) {
                car.put(at(rail, along, across, step, side, 2), Math.abs(side) == 2 ? BELT : FLOOR);
                car.put(at(rail, along, across, step, side, 5), side == 0 && step % 3 == 2 ? LIGHT : FRAME);
            }
            for (int side : new int[]{-2, 2}) {
                boolean pillar = step == FIRST || step == LAST || step == 1 || step == 7;
                car.put(at(rail, along, across, step, side, 3), pillar ? PAINT : WINDOW);
                car.put(at(rail, along, across, step, side, 4), pillar ? PAINT : WINDOW);
            }
        }
        for (int end : new int[]{FIRST, LAST}) {
            for (int side = -1; side <= 1; side++) {
                car.put(at(rail, along, across, end, side, 3), PAINT);
                car.put(at(rail, along, across, end, side, 4), side == 0 ? WINDOW : LIGHT);
            }
        }
        for (int bulkhead : new int[]{1, 7}) {
            for (int side = -1; side <= 1; side++) {
                car.put(at(rail, along, across, bulkhead, side, 3), PAINT);
                car.put(at(rail, along, across, bulkhead, side, 4), WINDOW);
            }
        }
        BlockState controls = block("controls");
        car.put(at(rail, along, across, 0, 0, 3), controls.setValue(HorizontalDirectionalBlock.FACING, along.getOpposite()));
        car.put(at(rail, along, across, 8, 0, 3), controls.setValue(HorizontalDirectionalBlock.FACING, along));
        BlockState seat = block("cyan_seat");
        for (int step : new int[]{2, 4, 6}) {
            car.put(at(rail, along, across, step, -1, 3), seat);
            car.put(at(rail, along, across, step, 1, 3), seat);
        }
        for (int side : new int[]{-2, 2}) {
            Direction outward = side > 0 ? across : across.getOpposite();
            BlockState door = block("train_door").setValue(DoorBlock.FACING, outward);
            for (int step : new int[]{3, 5}) {
                BlockState panel = door.setValue(DoorBlock.HINGE, step == 3 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
                car.put(at(rail, along, across, step, side, 3), panel.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                car.put(at(rail, along, across, step, side, 4), panel.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            }
        }
        return car;
    }

    private static BlockPos at(BlockPos rail, Direction along, Direction across, int step, int side, int height) {
        return rail.relative(along, step).relative(across, side).above(height);
    }

    private static BlockState block(String path) {
        var id = ResourceLocation.fromNamespaceAndPath("create", path);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new IllegalStateException("Missing Create block " + id);
        return BuiltInRegistries.BLOCK.get(id).defaultBlockState();
    }
}
