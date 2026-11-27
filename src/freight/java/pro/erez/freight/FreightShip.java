package pro.erez.freight;

import java.util.UUID;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatSeatEntity;
import pro.erez.interstice.vehicle.VehicleAccess;

record FreightShip(SubLevel body, SkatHelmEntity helm) {
    static FreightShip aboard(ServerPlayer player) {
        return player.getVehicle() instanceof SkatSeatEntity seat ? resolve(player.serverLevel(), seat.ship()) : null;
    }

    static FreightShip find(ServerLevel level, UUID id) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        return container == null || id == null ? null : resolve(level, container.getSubLevel(id));
    }

    private static FreightShip resolve(ServerLevel level, SubLevel body) {
        if (body == null || body.isRemoved()) return null;
        if (!(VehicleAccess.anchor(level, body.getPlot().getCenterBlock()) instanceof SkatHelmEntity helm)) return null;
        return new FreightShip(body, helm);
    }

    boolean hasAccess(ServerPlayer player) {
        return VehicleAccess.allowed(player, helm);
    }

    Vec3 cargoPosition() {
        var deck = SkatData.CARGO.getLast();
        var origin = helm.origin();
        return body.logicalPose().transformPosition(new Vec3(origin.getX() + deck.x(),
                origin.getY() + deck.y() + .5, origin.getZ() + deck.z()));
    }

    boolean atBerth(FreightData.Route route) {
        Vec3 position = cargoPosition();
        Vec3 berth = Vec3.atCenterOf(route.berth());
        return body instanceof ServerSubLevel ship
                && Math.abs(position.x - berth.x) <= 2.5 && Math.abs(position.z - berth.z) <= 1.5
                && Math.abs(position.y - berth.y) <= 4 && ship.latestLinearVelocity.lengthSquared() < .45 * .45;
    }
}
