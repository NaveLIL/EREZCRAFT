package pro.erez.expedition;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.vehicle.VehicleAccess;

record ExpeditionBerth(ServerSubLevel body, SkatHelmEntity helm) {
    static ExpeditionBerth authorized(ServerPlayer player, BlockPos anchor) {
        var container = SubLevelContainer.getContainer(player.serverLevel());
        if (container == null) return null;
        for (var part : container.getAllSubLevels()) {
            if (!(part instanceof ServerSubLevel ship) || !nearPort(ship, anchor)) continue;
            var at = ship.getPlot().getCenterBlock();
            if (VehicleAccess.anchor(player.serverLevel(), at) instanceof SkatHelmEntity helm) {
                var vessel = new ExpeditionBerth(ship, helm);
                if (vessel.canCollect(player, anchor)) return vessel;
            }
        }
        return null;
    }

    private static boolean nearPort(ServerSubLevel body, BlockPos anchor) {
        if (body.isRemoved()) return false;
        var center = body.logicalPose().position();
        return Math.abs(center.x() - anchor.getX() - 30) < 36 && Math.abs(center.z() - anchor.getZ()) < 35;
    }

    boolean canCollect(ServerPlayer player, BlockPos anchor) {
        return !body.isRemoved() && !helm.isRemoved() && helm.getLevel() == player.level()
                && VehicleAccess.allowed(player, helm) && atBerth(anchor);
    }

    private boolean atBerth(BlockPos anchor) {
        var deck = SkatData.CARGO.getLast();
        var pivot = helm.origin();
        var point = body.logicalPose().transformPosition(new Vec3(pivot.getX() + deck.x(),
                pivot.getY() + deck.y() + .5, pivot.getZ() + deck.z()));
        var mooring = anchor.offset(OffshoreArchitecture.SKAT_ORIGIN);
        return Math.abs(point.x - (mooring.getX() + deck.x())) <= 2.6
                && Math.abs(point.z - (mooring.getZ() + deck.z())) <= 4.0
                && Math.abs(point.y - (mooring.getY() + deck.y() + .5)) <= 2.25
                && body.latestLinearVelocity.lengthSquared() < .55 * .55;
    }
}
