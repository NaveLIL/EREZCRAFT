package pro.erez.freight;

import java.util.UUID;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Uses Create's train, track graph, reservations and station arrival instead of a second rail simulation. */
final class FreightRail {
    private FreightRail() {}

    static Train boundTrain(FreightData data) {
        UUID id = data.trainId();
        if (id == null) return null;
        Train train = Create.RAILWAYS.trains.get(id);
        return suitable(train, data.route().owner()) ? train : null;
    }

    static boolean suitable(Train train, UUID owner) {
        return train != null && owner.equals(train.owner) && train.doubleEnded && !train.invalid && !train.derailed
                && train.graph != null && !train.carriages.isEmpty()
                && (train.runtime.getSchedule() == null || train.runtime.paused);
    }

    static GlobalStation station(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof StationBlockEntity block)) return null;
        return block.getStation();
    }

    static boolean arrived(Train train, GlobalStation station) {
        return station != null && train.getCurrentStation() == station && Math.abs(train.speed) < .01;
    }

    static boolean send(Train train, GlobalStation station) {
        if (arrived(train, station)) return true;
        if (train.navigation.isActive()) return train.navigation.destination == station;
        var path = train.navigation.findPathTo(station, Double.MAX_VALUE);
        return path != null && train.navigation.startNavigation(path) >= 0;
    }

    static Vec3 cargoPosition(ServerLevel level, Train train) {
        var carriage = train.carriages.getLast().getDimensionalIfPresent(level.dimension());
        var entity = carriage == null ? null : carriage.entity.get();
        if (entity != null) return entity.position().add(0, 2.1, 0);
        return train.getPositionInDimension(level.dimension()).map(Vec3::atBottomCenterOf).map(p -> p.add(0, 2.7, 0)).orElse(null);
    }
}
