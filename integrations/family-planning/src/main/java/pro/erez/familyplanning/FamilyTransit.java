package pro.erez.familyplanning;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import pro.erez.familyplanning.FamilyLedger.Ride;

final class FamilyTransit {
    static final int LIFT = -1;

    record Stop(BlockPos position, String name) {}
    record Departure(AbstractContraptionEntity vehicle, Ride ride, Stop stop) {}

    private FamilyTransit() {}

    static boolean available() {
        return ModList.get().isLoaded("create") && ModList.get().isLoaded("erez_metro");
    }

    static AbstractContraptionEntity vehicle(ServerPlayer leader) {
        if (!available()) return null;
        if (leader.getVehicle() instanceof CarriageContraptionEntity carriage && train(carriage) != null) return carriage;
        return leader.serverLevel().getEntitiesOfClass(AbstractContraptionEntity.class,
                leader.getBoundingBox().inflate(10, 4, 10), vehicle -> inside(vehicle, leader.position()))
            .stream().min(Comparator.comparingDouble(leader::distanceToSqr)).orElse(null);
    }

    private static boolean inside(AbstractContraptionEntity vehicle, Vec3 feet) {
        if (vehicle.getContraption() == null) return false;
        if (isMetroLift(vehicle)) {
            Vec3 at = vehicle.toLocalVector(feet, 1);
            return at.x > -0.95 && at.x < 1.95 && at.z > -0.95 && at.z < 0.95 && at.y > -2.15 && at.y < -0.7;
        }
        if (!(vehicle instanceof CarriageContraptionEntity carriage) || train(carriage) == null) return false;
        var at = BlockPos.containing(vehicle.toLocalVector(feet.add(0, 0.12, 0), 1));
        var blocks = vehicle.getContraption().getBlocks();
        return blocks.containsKey(at.below()) && !blocks.containsKey(at) && !blocks.containsKey(at.above());
    }

    private static boolean isMetroLift(AbstractContraptionEntity vehicle) {
        return vehicle.getContraption() instanceof ElevatorContraption lift && lift.getContactYOffset() == -3
            && lift.getBlocks().values().stream().anyMatch(piece -> piece.state().is(Blocks.CYAN_TERRACOTTA));
    }

    static Train train(CarriageContraptionEntity entity) {
        var carriage = entity.getCarriage();
        var train = carriage == null ? null : carriage.train;
        return train != null && train.name.getString().startsWith("М2 ·") ? train : null;
    }

    private static GlobalStation docked(Train train) {
        return train != null && Math.abs(train.speed) < 0.001 ? train.getCurrentStation() : null;
    }

    static AbstractContraptionEntity locate(ServerLevel level, Ride ride) {
        if (!available()) return null;
        if (ride.carriage() == LIFT) {
            var entity = level.getEntity(ride.vehicle());
            return entity instanceof AbstractContraptionEntity cabin && isMetroLift(cabin) ? cabin : null;
        }
        Train train = Create.RAILWAYS.trains.get(ride.vehicle());
        if (train == null || ride.carriage() < 0 || ride.carriage() >= train.carriages.size()) return null;
        var carriage = train.carriages.get(ride.carriage()).getDimensionalIfPresent(level.dimension());
        return carriage == null ? null : carriage.entity.get();
    }

    static boolean trainExists(Ride ride) {
        return available() && ride.carriage() != LIFT && Create.RAILWAYS.trains.containsKey(ride.vehicle());
    }

    static boolean validPassenger(FamilyChild child, AbstractContraptionEntity vehicle) {
        return vehicle != null && vehicle.isAlive() && child.getVehicle() == vehicle;
    }

    static boolean withLeader(AbstractContraptionEntity vehicle, ServerPlayer leader) {
        return leader != null && leader.level() == vehicle.level()
            && (leader.getVehicle() == vehicle || inside(vehicle, leader.position())
                || vehicle instanceof CarriageContraptionEntity carriage
                    && leader.getVehicle() instanceof CarriageContraptionEntity other && train(carriage) == train(other));
    }

    static Stop stop(AbstractContraptionEntity vehicle, UUID child, Vec3 origin) {
        if (!(vehicle.level() instanceof ServerLevel level)) return null;
        if (vehicle instanceof CarriageContraptionEntity carriage) {
            var station = docked(train(carriage));
            if (station == null || !level.dimension().equals(station.getBlockEntityDimension())) return null;
            var post = station.getBlockEntityPos();
            var door = openPlatformDoor(carriage, post, origin);
            return door == null ? null : new Stop(door, station.name);
        }
        if (!isMetroLift(vehicle) || !(vehicle.getContraption() instanceof ElevatorContraption lift) || !lift.arrived) return null;
        BlockPos gate = BlockPos.containing(vehicle.toGlobalVector(new Vec3(.5, -1.95, -1.5), 1));
        if (!level.hasChunkAt(gate)) return null;
        var state = level.getBlockState(gate);
        if (!(state.getBlock() instanceof DoorBlock) || !state.getValue(DoorBlock.OPEN)) return null;
        BlockPos landing = gate.north().north();
        return FamilyChild.safeFamilyGround(level, landing) ? new Stop(landing, "") : null;
    }

    private static BlockPos openPlatformDoor(CarriageContraptionEntity entity, BlockPos post, Vec3 origin) {
        var level = (ServerLevel) entity.level();
        BlockPos closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var piece : entity.getContraption().getBlocks().values()) {
            var state = piece.state();
            if (!AllBlocks.TRAIN_DOOR.has(state) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER
                    || !state.getValue(DoorBlock.OPEN)) continue;
            Direction face = state.getValue(DoorBlock.FACING);
            Vec3 center = Vec3.atBottomCenterOf(piece.pos());
            Vec3 out = entity.toGlobalVector(center.relative(face, 1.3), 1);
            Vec3 in = entity.toGlobalVector(center.relative(face.getOpposite(), 1.3), 1);
            if (out.distanceToSqr(post.getCenter()) >= in.distanceToSqr(post.getCenter())) continue;
            BlockPos position = BlockPos.containing(out.add(0, 0.4, 0));
            if (!FamilyChild.safeFamilyGround(level, position)) {
                position = position.below();
                if (!FamilyChild.safeFamilyGround(level, position)) continue;
            }
            double gap = position.getBottomCenter().distanceToSqr(origin);
            if (gap < distance) {
                distance = gap;
                closest = position.immutable();
            }
        }
        return closest;
    }

    static Departure departure(FamilyChild child, ServerPlayer leader, AbstractContraptionEntity vehicle) {
        if (child.level() != leader.level() || !child.canResumeEscort() || child.isPassenger()) return null;
        var stop = stop(vehicle, child.getUUID(), child.position());
        if (stop == null || child.distanceToSqr(stop.position().getBottomCenter()) > 16
                || !CradleAccess.allowed(leader, child.blockPosition()) || !CradleAccess.allowed(leader, stop.position())
                || !child.moveToTransit(stop.position())) return null;
        if (child.distanceToSqr(stop.position().getBottomCenter()) > 2.25
                && !inside(vehicle, child.position())) return null;
        if (vehicle instanceof CarriageContraptionEntity car) {
            var train = train(car);
            int seat = freeSeat(car, child.getUUID(), -1);
            if (seat < 0) return null;
            return new Departure(car, new Ride(train.id, train.carriages.indexOf(car.getCarriage()), seat, stop.name()), stop);
        }
        int cell = freeLiftCell(vehicle, child, -1);
        return cell < 0 ? null : new Departure(vehicle, new Ride(vehicle.getUUID(), LIFT, cell, stop.name()), stop);
    }

    static boolean mount(FamilyChild child, AbstractContraptionEntity vehicle, Ride ride) {
        if (vehicle == null || vehicle.isRemoved() || !vehicle.level().equals(child.level())) return false;
        if (child.getVehicle() == vehicle) return true;
        child.prepareVoyage();
        if (ride.carriage() == LIFT) {
            int cell = freeLiftCell(vehicle, child, ride.seat());
            if (cell != ride.seat() || !child.startRiding(vehicle, true)) return false;
            child.setLiftCell(cell);
            alignLiftPassenger(child);
            return true;
        }
        if (freeSeat(vehicle, child.getUUID(), ride.seat()) != ride.seat()) return false;
        vehicle.addSittingPassenger(child, ride.seat());
        return child.getVehicle() == vehicle;
    }

    static void alignLiftPassenger(FamilyChild child) {
        int cell = child.liftCell();
        if (cell >= 0 && child.getVehicle() instanceof AbstractContraptionEntity vehicle && isMetroLift(vehicle)) {
            child.setPos(liftPoint(vehicle, cell));
        }
    }

    private static Vec3 liftPoint(AbstractContraptionEntity vehicle, int cell) {
        return vehicle.toGlobalVector(new Vec3(cell % 3 - .5, -1.998, cell < 3 ? -.5 : .5), 1);
    }

    private static int freeLiftCell(AbstractContraptionEntity vehicle, FamilyChild child, int preferred) {
        int first = preferred < 0 ? 0 : preferred;
        int end = preferred < 0 ? 6 : preferred + 1;
        for (int cell = first; cell < end && cell < 6; cell++) {
            Vec3 pos = liftPoint(vehicle, cell);
            boolean occupied = vehicle.level().getEntities(child, child.getDimensions(child.getPose()).makeBoundingBox(pos)
                .inflate(.12, 0, .12), entity -> entity.isAlive() && entity != vehicle).size() > 0;
            if (!occupied) return cell;
        }
        return -1;
    }

    private static int freeSeat(AbstractContraptionEntity vehicle, UUID child, int preferred) {
        var contraption = vehicle.getContraption();
        var seats = contraption.getSeatMapping();
        // The family entity is serialized by the ledger. Create may retain its old seat index after a world reload.
        if (!vehicle.getPassengers().stream().anyMatch(passenger -> passenger.getUUID().equals(child))) seats.remove(child);
        int count = contraption.getSeats().size();
        if (preferred >= 0) return preferred < count && !seats.containsValue(preferred) ? preferred : -1;
        for (int i = 0; i < count; i++) if (!seats.containsValue(i)) return i;
        return -1;
    }
}
