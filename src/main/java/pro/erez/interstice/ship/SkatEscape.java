package pro.erez.interstice.ship;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.mixinhelpers.CanFallAtleastHelper;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ocean.LowerToxinSurface;

/** Resolve standing clearance in world space, including rotated Sable collision. */
public final class SkatEscape {
    private static final double[] EXIT_HEIGHTS = {.065, .145, .26, .42};
    // Leave additional clearance above a moving hull while the player's
    // collision frame catches up with the server teleport.
    private static final double[] RESCUE_HEIGHTS = {.30, .45, .62, .8};
    private static final double[][] COLUMNS = {{0, 0}, {0, 1.25}, {0, -1.25}, {1.25, 0}, {-1.25, 0},
        {1.25, 1.25}, {-1.25, 1.25}, {1.25, -1.25}, {-1.25, -1.25},
        {0, 3}, {0, -3}, {3, 0}, {-3, 0}};

    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 0
                || !player.isAlive() || player.isSpectator()) return;
        SubLevel body = trackedShip(player, false);
        if (body != null && player.isPassenger()) SkatEmergency.warn(player, body);
        if (body != null && capsized(body) && (player.isPassenger() || collides(player, player.getBoundingBox().deflate(.025)))) {
            evacuate(player, body);
        }
    }

    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezvehicle").then(Commands.literal("escape")
            .executes(context -> command(context.getSource().getPlayerOrException()))));
    }

    private static int command(ServerPlayer player) {
        SubLevel body = trackedShip(player, true);
        if (!player.isAlive() || player.isSpectator() || body == null
                || !capsized(body) && !collides(player, player.getBoundingBox())) {
            player.sendSystemMessage(Component.translatable("interstice.skat.escape_unavailable"));
            return 0;
        }
        if (evacuate(player, body)) return 1;
        player.sendSystemMessage(Component.translatable("interstice.skat.escape_blocked"));
        return 0;
    }

    public static SubLevel occupiedShip(ServerPlayer player) {
        return trackedShip(player, true);
    }

    private static SubLevel trackedShip(ServerPlayer player, boolean searchLocalHull) {
        if (player.getVehicle() instanceof SkatSeatEntity seat) {
            SubLevel body = seat.ship();
            return body == null || body.isRemoved() ? null : body;
        }
        if (player.isPassenger()) return null;
        SubLevel tracked = Sable.HELPER.getTrackingSubLevel(player);
        if (tracked != null && (searchLocalHull || capsized(tracked)) && aboard(player, tracked)) return tracked;
        if (!searchLocalHull) return null;
        // A wedged player can lose ground tracking while still inside the hull.
        for (SubLevel near : Sable.HELPER.getAllIntersecting(player.level(), new BoundingBox3d(player.getBoundingBox()))) {
            if (aboard(player, near)) return near;
        }
        return null;
    }

    private static boolean aboard(ServerPlayer player, SubLevel body) {
        if (body.isRemoved() || body.getLevel() != player.level()) return false;
        var local = body.logicalPose().transformPositionInverse(new Vector3d(player.getX(), player.getY() + .25, player.getZ()));
        var bounds = body.getPlot().getBoundingBox();
        if (local.x < bounds.minX() || local.x > bounds.maxX() + 1.0 || local.z < bounds.minZ()
                || local.z > bounds.maxZ() + 1.0 || local.y < bounds.minY() || local.y > bounds.maxY() + 1.25) return false;
        return SkatShips.helm(body) != null;
    }

    private static boolean capsized(SubLevel body) {
        return SkatEmergency.capsized(body);
    }

    static Vec3 dismount(LivingEntity rider, SubLevel body, BlockPos seat) {
        if (!capsized(body)) {
            var up = body.logicalPose().transformNormal(new Vector3d(0, 1, 0));
            var state = body.getLevel().getBlockState(seat);
            double inward = state.hasProperty(SkatData.CELL) && SkatData.cell(state.getValue(SkatData.CELL)).pos().getX() < 0 ? 1 : -1;
            double width = rider.getDimensions(Pose.STANDING).width();
            double lift = width * .5 * (Math.abs(up.x) + Math.abs(up.z)) / up.y;
            for (double side : new double[]{0, inward * .65, inward * 1.3}) {
                for (double back : new double[]{1.4, 1.8, .9}) {
                    var p = body.logicalPose().transformPosition(new Vector3d(seat.getX() + .5 + side,
                        seat.getY() + .1, seat.getZ() + back));
                    Vec3 foot = landing(rider, new Vec3(p.x, p.y + lift + .6, p.z), p.y - .7, EXIT_HEIGHTS, false);
                    if (foot != null) {
                        finish(rider, body);
                        return foot;
                    }
                }
            }
        }
        Vec3 foot = exterior(rider, body);
        if (foot != null) finish(rider, null);
        return foot;
    }

    /** Cast from just outside the top of the moving hull, never from inside a cabin pocket. */
    private static Vec3 exterior(LivingEntity rider, SubLevel body) {
        var bounds = body.boundingBox();
        double high = Math.min(rider.level().getMaxBuildHeight() - 2.1, bounds.maxY() + 1.5);
        double low = Math.max(rider.level().getMinBuildHeight(), Math.max(bounds.minY() - 2.5, high - 34));
        double centerX = (bounds.minX() + bounds.maxX()) * .5;
        double centerZ = (bounds.minZ() + bounds.maxZ()) * .5;
        Vec3 wet = null;
        for (double[] offset : COLUMNS) {
            double x = rider.getX() + offset[0], z = rider.getZ() + offset[1];
            Vec3 start = new Vec3(x, high, z);
            Vec3 dry = landing(rider, start, low, RESCUE_HEIGHTS, false);
            if (dry != null) return dry;
            if (wet == null) wet = landing(rider, start, low, RESCUE_HEIGHTS, true);
        }
        Vec3 center = landing(rider, new Vec3(centerX, high, centerZ), low, RESCUE_HEIGHTS, false);
        if (center != null) return center;
        for (Vec3 side : new Vec3[]{new Vec3(bounds.minX() - .9, high, centerZ), new Vec3(bounds.maxX() + .9, high, centerZ),
                new Vec3(centerX, high, bounds.minZ() - .9), new Vec3(centerX, high, bounds.maxZ() + .9)}) {
            if (side.distanceToSqr(new Vec3(rider.getX(), high, rider.getZ())) > 16 * 16) continue;
            Vec3 dry = landing(rider, side, low, RESCUE_HEIGHTS, false);
            if (dry != null) return dry;
            if (wet == null) wet = landing(rider, side, low, RESCUE_HEIGHTS, true);
        }
        return wet;
    }

    private static Vec3 landing(LivingEntity rider, Vec3 start, double bottom, double[] heights, boolean water) {
        Level level = rider.level();
        if (bottom >= start.y || !level.hasChunkAt(BlockPos.containing(start))) return null;
        var ray = new ClipContext(start, new Vec3(start.x, bottom, start.z), ClipContext.Block.COLLIDER,
            water ? ClipContext.Fluid.WATER : ClipContext.Fluid.NONE, rider);
        var hit = level.clip(ray);
        if (hit.getType() == HitResult.Type.MISS) return null;
        Vec3 surface = Sable.HELPER.projectOutOfSubLevel(level, hit.getLocation());
        var dimensions = rider.getDimensions(Pose.STANDING);
        for (double height : heights) {
            Vec3 feet = new Vec3(start.x, surface.y + height, start.z);
            AABB box = dimensions.makeBoundingBox(feet);
            if (box.minY < level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(box) || !level.hasChunksAt(
                        BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) continue;
            if (hazardous(level, box) || collides(rider, box)) continue;
            if (collides(rider, box.move(0, -height - .06, 0)) || water && level.getFluidState(BlockPos.containing(
                    start.x, surface.y - .08, start.z)).is(FluidTags.WATER)) {
                return feet;
            }
        }
        return null;
    }

    static boolean hazardous(Level level, AABB box) {
        for (double x : new double[]{box.minX, box.maxX}) for (double z : new double[]{box.minZ, box.maxZ}) {
            for (int y = (int) Math.floor(box.minY - .08); y <= (int) Math.floor(box.maxY); y++) {
                var fluid = level.getFluidState(BlockPos.containing(x, y, z));
                if (fluid.is(FluidTags.LAVA) || fluid.getFluidType() == Interstice.HEAVY_TYPE.get()) return true;
            }
        }
        return LowerToxinSurface.active(level) && LowerToxinSurface.overlap(level, box) > 0;
    }

    static boolean collides(LivingEntity rider, AABB box) {
        return !rider.level().noCollision(rider, box)
            || CanFallAtleastHelper.canFallAtleastWithSubLevels(rider.level(), box.inflate(.051, 0, .051)) != null;
    }

    private static boolean evacuate(ServerPlayer player, SubLevel body) {
        Vec3 destination = exterior(player, body);
        if (destination == null) return false;
        if (player.getVehicle() instanceof SkatSeatEntity seat) seat.exitAt(player, destination);
        finish(player, null);
        player.connection.teleport(destination.x, destination.y, destination.z, player.getYRot(), player.getXRot());
        player.displayClientMessage(Component.translatable("interstice.skat.escaped"), true);
        return true;
    }

    static void finish(LivingEntity rider, SubLevel tracking) {
        rider.setPose(Pose.STANDING);
        rider.setDeltaMovement(Vec3.ZERO);
        rider.resetFallDistance();
        var entity = (EntityMovementExtension) (Object) rider;
        entity.sable$setTrackingSubLevel(tracking);
        entity.sable$setLastTrackingSubLevelID(tracking == null ? null : tracking.getUniqueId());
    }

    private SkatEscape() {}
}
