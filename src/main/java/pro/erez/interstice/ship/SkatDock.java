package pro.erez.interstice.ship;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ocean.LowerToxinSurface;
import pro.erez.interstice.vehicle.VehicleAccess;

/** A shore line and, where there is a dry landing, a bridge from the stern. */
public final class SkatDock {
    public static final double APPROACH_SPEED = 2.2;
    public static final Vec3 HINGE = new Vec3(1.0, 4.04, 12.20);
    public static final Vec3 CLEAT = new Vec3(2.18, 4.16, 12.18);
    public static final Vec3 LADDER_TOP = new Vec3(1.0, 4.04, 12.64);
    public static final Vec3 LADDER_BOTTOM = new Vec3(1.0, -.4, 13.02);
    private static final Vec3 DECK = new Vec3(1.0, 4.04, 11.77);
    private static final double MAX_LINE = 7.0;
    private static final double MAX_BOARDING_SPEED = 1.3;
    private static final Map<UUID, Crossing> CROSSINGS = new HashMap<>();
    private record Crossing(SkatHelmEntity helm, boolean incoming, BlockPos shore, long start, Vec3 ladderPosition) {
        private boolean rescue() { return shore == null; }
    }

    private boolean approach;
    private BlockPos bollard;
    private BlockPos landing;
    private Vec3 hold = Vec3.ZERO;
    private double lineLength;
    private boolean ladder;

    public boolean approach() { return approach; }
    public BlockPos bollard() { return bollard; }
    public BlockPos landing() { return landing; }
    public boolean ladder() { return ladder; }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putBoolean("Approach", approach);
        tag.putBoolean("Ladder", ladder);
        if (bollard != null) {
            tag.putLong("Bollard", bollard.asLong());
            tag.putDouble("X", hold.x);
            tag.putDouble("Y", hold.y);
            tag.putDouble("Z", hold.z);
            tag.putDouble("Length", lineLength);
        }
        if (landing != null) tag.putLong("Landing", landing.asLong());
        return tag;
    }

    void load(CompoundTag tag) {
        approach = tag.getBoolean("Approach");
        ladder = tag.getBoolean("Ladder");
        lineLength = tag.getDouble("Length");
        hold = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        bollard = tag.contains("Bollard") && lineLength > .1 && lineLength <= MAX_LINE
            && Double.isFinite(hold.lengthSqr()) ? BlockPos.of(tag.getLong("Bollard")) : null;
        landing = bollard != null && tag.contains("Landing") ? BlockPos.of(tag.getLong("Landing")) : null;
    }

    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezvehicle")
            .then(Commands.literal("dock").executes(c -> approach(c.getSource().getPlayerOrException())))
            .then(Commands.literal("ladder").executes(c -> stern(c.getSource().getPlayerOrException(), false)))
            .then(Commands.literal("rescue").executes(c -> stern(c.getSource().getPlayerOrException(), true))));
    }

    private static int approach(ServerPlayer player) {
        if (!(player.getVehicle() instanceof SkatSeatEntity seat)
            || !(seat.ship() instanceof ServerSubLevel body)) return tell(player, "pilot_required", 0);
        SkatHelmEntity helm = SkatShips.helm(body);
        if (helm == null || !seat.controls(helm) || !VehicleAccess.require(player, helm)) {
            return tell(player, "pilot_required", 0);
        }
        helm.dock.approach = !helm.dock.approach;
        changed(helm);
        return tell(player, helm.dock.approach ? "approach_on" : "approach_off", 1);
    }

    void tick(SkatHelmEntity helm, ServerLevel level) {
        if (bollard == null && !approach) return;
        if (!(Sable.HELPER.getContaining(helm) instanceof ServerSubLevel body)) return;
        var handle = RigidBodyHandle.of(body);
        if (!handle.isValid()) return;
        var velocity = handle.getLinearVelocity();
        if (bollard != null && level.hasChunkAt(bollard)) {
            Vec3 cleat = world(body, helm.origin(), CLEAT);
            if (!level.getBlockState(bollard).is(SkatShips.BOLLARD.get()) || !upright(body)
                || cleat.distanceToSqr(eye(bollard)) > Math.pow(lineLength + 2.2, 2)) {
                release(helm);
            } else {
                Vec3 offset = hold.subtract(cleat);
                var correction = new Vector3d(offset.x * .22 - velocity.x() * .27, 0,
                    offset.z * .22 - velocity.z() * .27);
                if (correction.lengthSquared() > .20 * .20) correction.normalize(.20);
                handle.addLinearAndAngularVelocity(correction, new Vector3d());
                return;
            }
        }
        if (approach) {
            double horizontal = Math.hypot(velocity.x(), velocity.z());
            if (horizontal > APPROACH_SPEED + .08) {
                double factor = -Math.min(.24, (horizontal - APPROACH_SPEED) * .15) / horizontal;
                handle.addLinearAndAngularVelocity(new Vector3d(velocity.x() * factor, 0, velocity.z() * factor), new Vector3d());
            }
        }
    }

    static int useBollard(ServerPlayer player, BlockPos at, boolean lead) {
        var level = player.serverLevel();
        if (player.isSpectator() || player.isPassenger() || !player.canInteractWithBlock(at, 0)
            || !level.mayInteract(player, at) || Sable.HELPER.getContaining(level, at) != null
            || !level.hasChunkAt(at) || !level.getBlockState(at).is(SkatShips.BOLLARD.get())) return 0;
        SkatHelmEntity attached = null;
        SkatHelmEntity nearby = null;
        double best = MAX_LINE * MAX_LINE;
        for (SubLevel body : vessels(level, eye(at), MAX_LINE + 3)) {
            SkatHelmEntity helm = SkatShips.helm(body);
            if (helm == null) continue;
            if (at.equals(helm.dock.bollard)) {
                attached = helm;
                break;
            }
            double distance = world(body, helm.origin(), CLEAT).distanceToSqr(eye(at));
            if (lead && helm.dock.bollard == null && VehicleAccess.allowed(player, helm) && distance < best) {
                best = distance;
                nearby = helm;
            }
        }
        if (attached != null) {
            if (!VehicleAccess.require(player, attached)) return 0;
            if (lead) {
                if (inTransit(attached)) return tell(player, "in_use", 0);
                attached.dock.release(attached);
                return tell(player, "released", 1);
            }
            return gangway(player, attached, player.isShiftKeyDown());
        }
        if (!lead || nearby == null || !VehicleAccess.require(player, nearby)) return tell(player, "no_berth", 0);
        if (!(Sable.HELPER.getContaining(nearby) instanceof ServerSubLevel body) || !steady(body)) {
            return tell(player, "slow_down", 0);
        }
        Vec3 cleat = world(body, nearby.origin(), CLEAT);
        if (!clearLine(player, cleat, eye(at))) return tell(player, "blocked", 0);
        nearby.dock.bollard = at.immutable();
        nearby.dock.hold = cleat;
        nearby.dock.lineLength = Math.sqrt(best);
        changed(nearby);
        return tell(player, "secured", 1);
    }

    private void release(SkatHelmEntity helm) {
        bollard = null;
        landing = null;
        lineLength = 0;
        changed(helm);
    }

    static boolean sternClick(ServerPlayer player, SkatHelmEntity helm) {
        if (helm.dock.bollard != null && !wet(player)) {
            if (VehicleAccess.require(player, helm)) gangway(player, helm, player.isShiftKeyDown());
        } else if (Sable.HELPER.getContaining(helm) instanceof ServerSubLevel body) {
            useStern(player, helm, body, player.isShiftKeyDown());
        }
        return true;
    }

    private static int stern(ServerPlayer player, boolean rescue) {
        for (SubLevel body : vessels(player.serverLevel(), player.position(), 6)) {
            if (!(body instanceof ServerSubLevel ship)) continue;
            SkatHelmEntity helm = SkatShips.helm(body);
            if (helm != null && player.position().distanceToSqr(world(body, helm.origin(), LADDER_TOP)) < 40) {
                return useStern(player, helm, ship, rescue);
            }
        }
        return tell(player, "stern_required", 0);
    }

    private static int useStern(ServerPlayer player, SkatHelmEntity helm, ServerSubLevel body, boolean rescue) {
        if (player.isSpectator() || player.isPassenger() || !player.isAlive() || !steady(body)) {
            return tell(player, "slow_down", 0);
        }
        Vec3 local = local(body, helm.origin(), player.position());
        if (Math.abs(local.x - LADDER_TOP.x) > 2.6 || local.z < 10.8 || local.z > 15.4) {
            return tell(player, "stern_required", 0);
        }
        if (wet(player) && local.z >= 12.45 && !rescue) {
            if (!helm.dock.ladder) return tell(player, "ladder_up", 0);
            return startRescue(player, helm, body) ? tell(player, "climbing", 1) : tell(player, "blocked", 0);
        }
        if (local.y < 3.5 || local.z > 13 || !VehicleAccess.require(player, helm)) return 0;
        if (!rescue) {
            if (helm.dock.ladder && inTransit(helm)) return tell(player, "in_use", 0);
            helm.dock.ladder = !helm.dock.ladder;
            changed(helm);
            return tell(player, helm.dock.ladder ? "ladder_down" : "ladder_up", 1);
        }
        var entry = world(body, helm.origin(), LADDER_BOTTOM);
        ServerPlayer nearest = null;
        double distance = 16;
        for (ServerPlayer target : player.serverLevel().players()) {
            double d = target.position().distanceToSqr(entry);
            if (d < distance && target != player && !target.isPassenger() && target.isAlive() && !target.isSpectator() && wet(target)) {
                var near = local(body, helm.origin(), target.position());
                if (near.z < 12.48 || near.z > 15.7 || Math.abs(near.x - LADDER_TOP.x) > 1.9) continue;
                nearest = target;
                distance = d;
            }
        }
        if (nearest == null) return tell(player, "nobody_in_water", 0);
        if (!startRescue(nearest, helm, body)) return tell(player, "blocked", 0);
        tell(nearest, "climbing", 1);
        return tell(player, "rescue_started", 1);
    }

    private static boolean startRescue(ServerPlayer player, SkatHelmEntity helm, ServerSubLevel body) {
        Vec3 deck = world(body, helm.origin(), DECK);
        if (!clear(player, deck, true)) return false;
        helm.dock.ladder = true;
        changed(helm);
        return CROSSINGS.putIfAbsent(player.getUUID(), new Crossing(helm, true, null,
            player.level().getGameTime(), player.position())) == null;
    }

    private static int gangway(ServerPlayer player, SkatHelmEntity helm, boolean toggle) {
        if (!(Sable.HELPER.getContaining(helm) instanceof ServerSubLevel body) || !steady(body)) {
            return tell(player, "slow_down", 0);
        }
        var dock = helm.dock;
        if (toggle && dock.landing != null) {
            if (inTransit(helm)) return tell(player, "in_use", 0);
            dock.landing = null;
            changed(helm);
            return tell(player, "gangway_up", 1);
        }
        Vec3 deck = world(body, helm.origin(), DECK);
        if (dock.landing == null) {
            Vec3 hinge = world(body, helm.origin(), HINGE);
            double best = 37;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                for (int y = 1; y >= -1; y--) {
                    BlockPos support = dock.bollard.relative(direction).above(y - 1);
                    Vec3 foot = shore(support);
                    if (local(body, helm.origin(), foot).z < 13.1 || Math.abs(foot.y - hinge.y) > 1.75
                        || foot.distanceToSqr(hinge) >= best || !clear(player, deck, true)
                        || !drySupport(player, support) || !routeClear(player, deck, foot, true)) continue;
                    best = foot.distanceToSqr(hinge);
                    dock.landing = support;
                }
            }
            if (dock.landing == null) return tell(player, "no_landing", 0);
            changed(helm);
            tell(player, "gangway_down", 1);
            if (toggle) return 1;
        }
        Vec3 foot = shore(dock.landing);
        boolean fromShore = player.position().distanceToSqr(foot) < player.position().distanceToSqr(deck);
        Vec3 start = fromShore ? foot : deck;
        double distance = player.position().distanceToSqr(start);
        if (distance > 6.25 || !drySupport(player, dock.landing) || !routeClear(player, foot, deck, true)
            || distance > .22 && !routeClear(player, player.position().add(0, .12, 0), start, true)) {
            return tell(player, "blocked", 0);
        }
        CROSSINGS.putIfAbsent(player.getUUID(), new Crossing(helm, fromShore, dock.landing,
            player.level().getGameTime(), null));
        return 1;
    }

    static void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Crossing transit = CROSSINGS.get(p.getUUID());
        if (transit == null) return;
        SkatHelmEntity helm = transit.helm;
        long elapsed = p.level().getGameTime() - transit.start;
        if (helm.isRemoved() || helm.getLevel() != p.level() || !p.isAlive() || p.isPassenger() || p.isSpectator()
            || elapsed > 90 || !transit.rescue() && !transit.shore.equals(helm.dock.landing)
            || transit.rescue() && !helm.dock.ladder || !(Sable.HELPER.getContaining(helm) instanceof ServerSubLevel body)
            || !steady(body)) {
            stop(p);
            return;
        }
        boolean incoming = transit.incoming;
        Vec3 deck = world(body, helm.origin(), DECK);
        Vec3 destination = incoming ? deck : shore(transit.shore);
        if (!transit.rescue()) {
            // Wait on the supported end while the bridge swings down, then check the whole
            // span again. The bridge connects a moving plot with stationary world geometry.
            if (elapsed < 10) return;
            Vec3 shore = shore(transit.shore);
            Vec3 start = incoming ? shore : deck;
            if (p.position().distanceToSqr(start) > 6.25 || !VehicleAccess.allowed(p, helm)
                || !drySupport(p, transit.shore) || !routeClear(p, shore, deck, true)) {
                stop(p);
                return;
            }
            move(p, destination, incoming ? body : null);
            CROSSINGS.remove(p.getUUID());
            tell(p, incoming ? "aboard" : "ashore", 1);
            return;
        }
        Vec3 cursor = transit.ladderPosition;
        if (!clear(p, destination, true) || p.position().distanceToSqr(cursor) > 2.25) {
            stop(p);
            return;
        }
        Vec3 next = destination;
        Vec3 at = local(body, helm.origin(), cursor);
        if (at.z > 12.55 && at.y < 4.00) {
            boolean onLadder = Math.abs(at.x - LADDER_BOTTOM.x) < .25 && Math.abs(at.z - LADDER_BOTTOM.z) < .25;
            double height = onLadder ? LADDER_TOP.y + .08 : Math.max(at.y, LADDER_BOTTOM.y + .06);
            next = world(body, helm.origin(), new Vec3(LADDER_BOTTOM.x, height, LADDER_BOTTOM.z));
        }
        Vec3 delta = next.subtract(cursor);
        if (delta.lengthSqr() < .25 * .25 && next == destination) {
            move(p, destination, body);
            CROSSINGS.remove(p.getUUID());
            tell(p, "rescued", 1);
            return;
        }
        if (delta.lengthSqr() > 70) {
            stop(p);
            return;
        }
        Vec3 step = delta.lengthSqr() < .000001 ? next
            : cursor.add(delta.normalize().scale(Math.min(delta.length(), .35)));
        if (!clear(p, step, false)) {
            stop(p);
            return;
        }
        move(p, step, null);
        CROSSINGS.put(p.getUUID(), new Crossing(helm, true, null, transit.start, step));
    }

    static void logout(PlayerEvent.PlayerLoggedOutEvent event) { CROSSINGS.remove(event.getEntity().getUUID()); }

    private static boolean inTransit(SkatHelmEntity helm) {
        return CROSSINGS.values().stream().anyMatch(crossing -> crossing.helm == helm);
    }

    private static void stop(ServerPlayer player) {
        CROSSINGS.remove(player.getUUID());
        tell(player, "blocked", 0);
    }

    private static void move(ServerPlayer player, Vec3 at, SubLevel track) {
        SkatEscape.finish(player, track);
        player.connection.teleport(at.x, at.y, at.z, player.getYRot(), player.getXRot());
    }

    private static boolean routeClear(ServerPlayer player, Vec3 a, Vec3 b, boolean dry) {
        int steps = Math.max(1, (int)Math.ceil(a.distanceTo(b) * 5));
        for (int i = 0; i <= steps; i++) if (!clear(player, a.lerp(b, (double)i / steps), dry)) return false;
        return true;
    }

    private static boolean clearLine(ServerPlayer player, Vec3 a, Vec3 b) {
        var ray = new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE, player);
        var hit = player.level().clip(ray);
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
            || Sable.HELPER.projectOutOfSubLevel(player.level(), hit.getLocation()).distanceToSqr(b) < .16;
    }

    private static boolean clear(ServerPlayer player, Vec3 foot, boolean dry) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(foot);
        Level level = player.level();
        return box.minY >= level.getMinBuildHeight() && box.maxY < level.getMaxBuildHeight()
            && level.getWorldBorder().isWithinBounds(box) && level.hasChunksAt(
                BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))
            && (!dry || !level.getFluidState(BlockPos.containing(foot)).is(FluidTags.WATER)
                && !SkatEscape.hazardous(level, box)) && !SkatEscape.collides(player, box);
    }

    private static boolean drySupport(ServerPlayer player, BlockPos support) {
        var level = player.serverLevel();
        return level.hasChunkAt(support) && level.mayInteract(player, support)
            && level.getFluidState(support).isEmpty() && level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)
            && clear(player, shore(support), true);
    }

    private static boolean wet(ServerPlayer player) {
        if (player.isInWater()) return true;
        var level = player.level();
        var fluid = level.getFluidState(player.blockPosition());
        return fluid.is(FluidTags.WATER) || fluid.getFluidType() == Interstice.HEAVY_TYPE.get()
            || LowerToxinSurface.active(level) && LowerToxinSurface.overlap(level, player.getBoundingBox()) > .06;
    }

    private static boolean steady(ServerSubLevel body) {
        if (!upright(body)) return false;
        var handle = RigidBodyHandle.of(body);
        return handle.isValid() && handle.getLinearVelocity().lengthSquared() < MAX_BOARDING_SPEED * MAX_BOARDING_SPEED
            && handle.getAngularVelocity().lengthSquared() < .14;
    }

    private static boolean upright(SubLevel body) { return body.logicalPose().transformNormal(new Vector3d(0, 1, 0)).y > .92; }

    private static Iterable<SubLevel> vessels(Level level, Vec3 at, double radius) {
        return Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(AABB.ofSize(at, radius * 2, radius * 2, radius * 2)));
    }

    public static Vec3 eye(BlockPos bollard) { return Vec3.atBottomCenterOf(bollard).add(0, .48, 0); }
    public static Vec3 shore(BlockPos support) { return Vec3.atBottomCenterOf(support).add(0, 1.08, 0); }

    private static Vec3 world(SubLevel body, BlockPos origin, Vec3 local) {
        var point = body.logicalPose().transformPosition(new Vector3d(origin.getX() + local.x,
            origin.getY() + local.y, origin.getZ() + local.z));
        return new Vec3(point.x, point.y, point.z);
    }

    private static Vec3 local(SubLevel body, BlockPos origin, Vec3 world) {
        var point = body.logicalPose().transformPositionInverse(new Vector3d(world.x, world.y, world.z));
        return new Vec3(point.x - origin.getX(), point.y - origin.getY(), point.z - origin.getZ());
    }

    private static void changed(SkatHelmEntity helm) {
        helm.setChanged();
        var state = helm.getBlockState();
        helm.getLevel().sendBlockUpdated(helm.getBlockPos(), state, state, 3);
    }

    private static int tell(ServerPlayer player, String key, int result) {
        player.displayClientMessage(Component.translatable("interstice.skat.dock." + key), true);
        return result;
    }
}
