package pro.erez.interstice.ship;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.tether.RiftTethers;
import pro.erez.interstice.tether.WinchBlockEntity;
import pro.erez.interstice.tether.WinchLinks;

/** Bridge interlock and a shore-operated righting cable for the SK03 hull. */
final class SkatEmergency {
    private static final double WARN_AT = Math.cos(Math.toRadians(35));
    private static final double NEUTRAL_AT = .5;
    private static final double RESET_AT = Math.cos(Math.toRadians(45));
    private static final double RIGHTED_AT = Math.cos(Math.toRadians(12));
    private static final double RANGE = 24;
    private static final double MAX_LATCH_SPEED = 1.5;
    private static final double MAX_SIDEWAYS_SPEED = 4;
    private static final double MAX_VERTICAL_SPEED = 5;
    private static final double MAX_HEEL_RATE = 1.5;
    private static final double MAX_HORIZONTAL_CORRECTION = 1.45;
    private static final int TIMEOUT = 300;
    private static final int MAX_RECOVERIES = 4;
    private static final DustParticleOptions CABLE = new DustParticleOptions(new Vector3f(.4F, .43F, .47F), .75F);
    private static final Map<ServerLevel, Map<UUID, Recovery>> RECOVERIES = new WeakHashMap<>();

    private record Recovery(UUID operator, UUID anchor, BlockPos winch, BlockPos helm,
                            double holdX, double holdZ, long expires) {}
    private record Candidate(ServerSubLevel body, SkatHelmEntity helm, double distance) {}

    static double uprightDot(SubLevel body) {
        var q = body.logicalPose().orientation();
        return 1 - 2 * (q.x() * q.x() + q.z() * q.z());
    }

    static boolean capsized(SubLevel body) {
        return uprightDot(body) < NEUTRAL_AT;
    }

    static boolean mustNeutral(SubLevel body) {
        if (body == null) return false;
        double dot = uprightDot(body);
        return !Double.isFinite(dot) || dot < NEUTRAL_AT || recovering(body);
    }

    static boolean canReset(SubLevel body) {
        return body != null && uprightDot(body) >= RESET_AT && !recovering(body);
    }

    private static boolean recovering(SubLevel body) {
        return RECOVERIES.getOrDefault(body.getLevel(), Map.of()).containsKey(body.getUniqueId());
    }

    static void warn(ServerPlayer player, SubLevel body) {
        double dot = uprightDot(body);
        if (dot >= WARN_AT || !Double.isFinite(dot) || dot >= NEUTRAL_AT && player.tickCount % 20 != 0) return;
        int degrees = (int)Math.round(Math.toDegrees(Math.acos(Math.clamp(dot, -1.0, 1.0))));
        feedback(player, dot < NEUTRAL_AT ? "neutral" : "heel", degrees);
        if (player.tickCount % 40 == 0) {
            player.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, .55F,
                dot < NEUTRAL_AT ? .8F : 1.25F);
        }
    }

    static void useWinch(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(Items.LEAD)
                || !event.getLevel().getBlockState(event.getPos()).is(RiftTethers.WINCH.get())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getEntity() instanceof ServerPlayer player) startOrStop(player, event.getPos());
    }

    private static void startOrStop(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        var winch = WinchLinks.loaded(level, pos);
        if (winch == null || !shoreControl(player, winch)) {
            feedback(player, "stand_ashore");
            return;
        }
        var active = RECOVERIES.getOrDefault(level, Map.of());
        var entries = active.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (!entry.getValue().winch().equals(pos)) continue;
            if (!entry.getValue().operator().equals(player.getUUID())) {
                feedback(player, "busy");
                return;
            }
            entries.remove();
            finish(player, pos, "cancelled");
            return;
        }
        if (active.size() >= MAX_RECOVERIES) {
            feedback(player, "busy");
            return;
        }
        Candidate candidate = findCandidate(player, cableStart(winch));
        if (candidate == null) {
            feedback(player, "no_target");
            return;
        }
        if (active.containsKey(candidate.body().getUniqueId())) {
            feedback(player, "busy");
            return;
        }
        if (occupied(level, candidate.body())) {
            feedback(player, "occupied");
            return;
        }
        var hold = candidate.body().logicalPose().position();
        RECOVERIES.computeIfAbsent(level, ignored -> new HashMap<>()).put(candidate.body().getUniqueId(),
            new Recovery(player.getUUID(), winch.anchorId(), pos.immutable(), candidate.helm().getBlockPos(),
                hold.x(), hold.z(), level.getGameTime() + TIMEOUT));
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, .8F, .85F);
        feedback(player, "started");
    }

    private static Vec3 cableStart(WinchBlockEntity winch) {
        return Vec3.atBottomCenterOf(winch.getBlockPos()).add(0, .82, 0);
    }

    private static boolean shoreControl(ServerPlayer player, WinchBlockEntity winch) {
        var level = player.serverLevel();
        var pos = winch.getBlockPos();
        var container = SubLevelContainer.getContainer(level);
        return player.isAlive() && !player.isSpectator() && !player.isPassenger() && player.onGround()
            && !player.isInWater() && !player.isInLava() && !player.getAbilities().flying
            && Sable.HELPER.getTrackingSubLevel(player) == null
            && container != null && !container.inBounds(pos)
            && player.canInteractWithBlock(pos, .5) && level.mayInteract(player, pos)
            && level.getFluidState(pos).isEmpty() && level.getFluidState(pos.below()).isEmpty()
            && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    private static Candidate findCandidate(ServerPlayer player, Vec3 source) {
        var level = player.serverLevel();
        var search = new BoundingBox3d(new AABB(source, source).inflate(RANGE));
        Candidate nearest = null;
        for (SubLevel found : Sable.HELPER.getAllIntersecting(level, search)) {
            if (!(found instanceof ServerSubLevel body) || body.isRemoved() || !capsized(body)) continue;
            SkatHelmEntity helm = SkatShips.helm(body);
            if (helm == null || !helm.security.allowed(player) || !afloat(level, body)) continue;
            var handle = RigidBodyHandle.of(body);
            if (!handle.isValid() || !recoverableMotion(handle.getLinearVelocity(), handle.getAngularVelocity(), MAX_LATCH_SPEED)) continue;
            Vec3 end = cableEnd(player, body, source);
            if (end == null) continue;
            double distance = end.distanceToSqr(source);
            if (nearest == null || distance < nearest.distance()) nearest = new Candidate(body, helm, distance);
        }
        return nearest;
    }

    private static boolean occupied(ServerLevel level, ServerSubLevel body) {
        var global = body.boundingBox();
        var local = body.getPlot().getBoundingBox();
        for (var player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.getX() < global.minX() - 1
                    || player.getX() > global.maxX() + 1 || player.getZ() < global.minZ() - 1
                    || player.getZ() > global.maxZ() + 1) continue;
            if (player.getVehicle() instanceof SkatSeatEntity seat && seat.ship() == body) return true;
            if (Sable.HELPER.getTrackingSubLevel(player) == body) return true;
            Vec3 feet = body.logicalPose().transformPositionInverse(player.position().add(0, .3, 0));
            if (feet.x >= local.minX() - .25 && feet.x <= local.maxX() + 1.25
                    && feet.y >= local.minY() - .25 && feet.y <= local.maxY() + 1.5
                    && feet.z >= local.minZ() - .25 && feet.z <= local.maxZ() + 1.25) return true;
        }
        return false;
    }

    private static boolean afloat(ServerLevel level, ServerSubLevel body) {
        var bounds = body.boundingBox();
        double centerX = (bounds.minX() + bounds.maxX()) * .5;
        double centerZ = (bounds.minZ() + bounds.maxZ()) * .5;
        for (double x : new double[]{centerX, centerX - 2, centerX + 2}) {
            for (double z : new double[]{centerZ, centerZ - 2, centerZ + 2}) {
                var chunk = level.getChunkSource().getChunkNow(((int)Math.floor(x)) >> 4, ((int)Math.floor(z)) >> 4);
                if (chunk == null) continue;
                for (int y = Math.max(level.getMinBuildHeight(), (int)Math.floor(bounds.minY()) - 1);
                        y <= Math.min(level.getMaxBuildHeight() - 1, (int)Math.floor(bounds.minY()) + 5); y++) {
                    var fluid = chunk.getFluidState(BlockPos.containing(x, y, z));
                    if (fluid.is(FluidTags.WATER) || fluid.getFluidType() == Interstice.HEAVY_TYPE.get()) return true;
                }
            }
        }
        return false;
    }

    /** Ray ends at the actual first contact with the hull in the rotating Sable frame. */
    private static Vec3 cableEnd(ServerPlayer player, ServerSubLevel body, Vec3 source) {
        var level = player.serverLevel();
        var local = body.getPlot().getBoundingBox();
        double x = (local.minX() + local.maxX() + 1) * .5;
        double z = (local.minZ() + local.maxZ() + 1) * .5;
        Vec3 target = body.logicalPose().transformPosition(new Vec3(x, local.minY() + 2, z));
        Vec3 end = traceCable(level, player, body, source, target);
        if (end != null) return end;
        target = body.logicalPose().transformPosition(new Vec3(x, (local.minY() + local.maxY() + 1) * .5, z));
        return traceCable(level, player, body, source, target);
    }

    private static Vec3 traceCable(ServerLevel level, ServerPlayer player, ServerSubLevel body, Vec3 source, Vec3 target) {
        double distance = source.distanceTo(target);
        if (!Double.isFinite(distance) || distance < .25) return null;
        // Trace no farther than the routed cable, even when the bridge is outside reach.
        if (distance > RANGE) target = source.lerp(target, RANGE / distance);
        boolean loaded = BlockGetter.traverseBlocks(source, target, level, (world, pos) ->
            world.getWorldBorder().isWithinBounds(pos) && world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                ? null : false, world -> true);
        if (!loaded) return null;
        var hit = level.clip(new ClipContext(source, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && Sable.HELPER.getContaining(level, hit.getBlockPos()) == body
            ? body.logicalPose().transformPosition(hit.getLocation()) : null;
    }

    static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var active = RECOVERIES.get(level);
        if (active == null) return;
        var entries = active.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (!run(level, entry.getKey(), entry.getValue())) entries.remove();
        }
        if (active.isEmpty()) RECOVERIES.remove(level);
    }

    private static boolean run(ServerLevel level, UUID id, Recovery recovery) {
        var player = level.getServer().getPlayerList().getPlayer(recovery.operator());
        if (player == null || player.level() != level) return false;
        var winch = WinchLinks.loaded(level, recovery.winch());
        if (winch == null || !winch.anchorId().equals(recovery.anchor())) return finish(player, recovery.winch(), "anchor_lost");
        if (!shoreControl(player, winch) || !player.getMainHandItem().is(Items.LEAD)) {
            return finish(player, recovery.winch(), "operator_left");
        }
        var container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(id) instanceof ServerSubLevel body) || body.isRemoved()) {
            return finish(player, recovery.winch(), "ship_lost");
        }
        var helmChunk = container.getChunk(new ChunkPos(recovery.helm()));
        if (helmChunk == null || !(helmChunk.getBlockEntity(recovery.helm()) instanceof SkatHelmEntity helm) || helm.isRemoved()
                || Sable.HELPER.getContaining(helm) != body || !helm.security.allowed(player)) {
            return finish(player, recovery.winch(), "ship_lost");
        }
        if (occupied(level, body)) return finish(player, recovery.winch(), "occupied");
        var handle = RigidBodyHandle.of(body);
        Vec3 source = cableStart(winch);
        Vec3 end = cableEnd(player, body, source);
        if (end == null) return finish(player, recovery.winch(), "cable_obstructed");
        if (!handle.isValid()) return finish(player, recovery.winch(), "ship_lost");
        var velocity = handle.getLinearVelocity();
        var angular = handle.getAngularVelocity(new Vector3d());
        var position = body.logicalPose().position();
        double holdX = recovery.holdX() - position.x();
        double holdZ = recovery.holdZ() - position.z();
        // Rolling out of the water raises the hull as well as rotating it.
        // Count the rise and horizontal drift separately when judging cable load.
        if (!velocity.isFinite() || Math.abs(velocity.y()) > MAX_VERTICAL_SPEED
            || Math.hypot(velocity.x(), velocity.z()) > MAX_SIDEWAYS_SPEED
            || Math.hypot(holdX, holdZ) > 3.5 || !(angular.lengthSquared() <= MAX_HEEL_RATE * MAX_HEEL_RATE)) {
            return finish(player, recovery.winch(), "motion");
        }
        long tick = level.getGameTime();
        if (tick >= recovery.expires()) return finish(player, recovery.winch(), "timeout");
        if (tick % 10 == 0 && !afloat(level, body)) return finish(player, recovery.winch(), "aground");
        double heelRate = Math.hypot(angular.x, angular.z);
        if (uprightDot(body) >= RIGHTED_AT && heelRate < .16) return finish(player, recovery.winch(), "righted");
        if (tick % 8 == 0) showCable(level, source, end);
        if (tick % 20 == 0) level.playSound(null, recovery.winch(), SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, .6F, .72F);
        var up = body.logicalPose().transformNormal(new Vector3d(0, 1, 0)).normalize();
        var fore = body.logicalPose().transformNormal(new Vector3d(0, 0, 1));
        Vec3 shore = source.subtract(end);
        var change = angularCorrection(up, fore, angular, new Vector3d(shore.x, 0, shore.z));
        // Hold the horizontal position where the cable took load. The pivot can still
        // rise and fall with buoyancy, and the cable's visible contact follows the hull.
        handle.addLinearAndAngularVelocity(horizontalCorrection(holdX, holdZ, velocity), change);
        return true;
    }

    private static boolean recoverableMotion(Vector3dc velocity, Vector3dc angular, double linearLimit) {
        return velocity.lengthSquared() <= linearLimit * linearLimit && angular.lengthSquared() <= MAX_HEEL_RATE * MAX_HEEL_RATE;
    }

    static Vector3d horizontalCorrection(double offsetX, double offsetZ, Vector3dc velocity) {
        var correction = new Vector3d(offsetX * .70 - velocity.x() * .85, 0, offsetZ * .70 - velocity.z() * .85);
        if (!correction.isFinite()) return correction.zero();
        if (correction.lengthSquared() > MAX_HORIZONTAL_CORRECTION * MAX_HORIZONTAL_CORRECTION) {
            correction.normalize(MAX_HORIZONTAL_CORRECTION);
        }
        return correction;
    }

    static Vector3d angularCorrection(Vector3dc up, Vector3dc fore, Vector3dc velocity, Vector3dc shore) {
        var axis = new Vector3d(-up.z(), 0, up.x());
        double angle = Math.atan2(axis.length(), up.y());
        if (axis.lengthSquared() > 1e-8) axis.normalize();
        else if (up.y() < 0) {
            axis.set(fore.x(), 0, fore.z()).normalize();
            if (new Vector3d(axis).cross(up).dot(shore) < 0) axis.negate();
        }
        // A floating, inverted hull resists rolling far more than the almost upright hull.
        // Taper both the available correction and the speed as the keel comes back underneath.
        double load = Math.clamp((angle - Math.toRadians(30)) / Math.toRadians(75), 0, 1);
        load = load * load * (3 - 2 * load);
        double target = Math.min(.50 + .40 * load, 1.6 * Math.max(0, angle - Math.toRadians(2)));
        double stepLimit = .18 + .22 * load;
        var correction = axis.mul(target).sub(velocity.x(), 0, velocity.z()).mul(.68);
        if (correction.lengthSquared() > stepLimit * stepLimit) correction.normalize(stepLimit);
        return correction;
    }

    private static void showCable(ServerLevel level, Vec3 source, Vec3 end) {
        int points = Math.clamp((int)Math.ceil(source.distanceTo(end) * 1.3), 3, 24);
        for (int i = 1; i < points; i++) {
            Vec3 at = source.lerp(end, i / (double)points);
            level.sendParticles(CABLE, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    private static boolean finish(ServerPlayer player, BlockPos pos, String status) {
        player.serverLevel().playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, .65F, 1.15F);
        feedback(player, status);
        return false;
    }

    private static void feedback(ServerPlayer player, String status, Object... args) {
        player.displayClientMessage(Component.translatable("interstice.skat.emergency." + status, args), true);
    }

    private SkatEmergency() {}
}
