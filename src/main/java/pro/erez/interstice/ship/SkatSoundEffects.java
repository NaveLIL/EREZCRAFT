package pro.erez.interstice.ship;

import dev.ryanhcode.sable.Sable;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.sound.ModSounds;

/** Broadcasts short sounds at world positions; a moving Skat's blocks live in Sable plot space. */
final class SkatSoundEffects {
    private static final int WAVE_SAMPLE_TICKS = 5;
    private static final int HATCH_TRAVEL_TICKS = 12;
    private static final int HORN_COOLDOWN_TICKS = 40;
    private static final double MIN_WAVE_SPEED = 2.5;
    private static final double MAX_SURFACE_GAP = 1.25;

    private final SkatSpeedometer speed = new SkatSpeedometer();
    private final Vector3d sample = new Vector3d();
    private UUID lastHull;
    private double lastBowY;
    private long lastWaveSample = Long.MIN_VALUE;
    private long nextWaveTick;
    private long nextHornTick;
    private long latchTick = Long.MAX_VALUE;

    static void engineStart(ServerLevel world, BlockPos engine, boolean port) {
        var body = Sable.HELPER.getContaining(world, engine);
        if (body == null || body.isRemoved()) return;
        var source = body.logicalPose().transformPosition(new Vector3d(engine.getX() + .5, engine.getY() + .5, engine.getZ() + .75));
        play(world, ModSounds.SKAT_START.get(), source, .92F, port ? .93F : 1.05F);
    }

    void hatch(ServerLevel world, SkatHelmEntity helm, boolean open) {
        latchTick = open ? Long.MAX_VALUE : world.getGameTime() + HATCH_TRAVEL_TICKS;
        if (open) playLatch(world, helm, true);
    }

    void horn(ServerPlayer player, SkatHelmEntity helm) {
        var world = player.serverLevel();
        var body = Sable.HELPER.getContaining(helm);
        var control = SkatUsabilityData.byId("bridge_horn");
        long tick = world.getGameTime();
        if (body == null || body.isRemoved() || control == null || tick < nextHornTick) return;
        Vec3 center = control.bounds().getCenter();
        var origin = helm.origin();
        var at = body.logicalPose().transformPosition(new Vector3d(origin.getX() + center.x,
            origin.getY() + center.y, origin.getZ() + center.z));
        if (!at.isFinite() || player.getEyePosition().distanceToSqr(at.x, at.y, at.z) > 16) return;
        nextHornTick = tick + HORN_COOLDOWN_TICKS;
        var source = body.logicalPose().transformPosition(at.set(origin.getX() - .4, origin.getY() + 7.2, origin.getZ() - 4.35));
        play(world, ModSounds.SKAT_HORN.get(), source, 1.24F, 1F);
    }

    void tick(ServerLevel world, SkatHelmEntity helm) {
        long tick = world.getGameTime();
        if (tick >= latchTick) {
            if (tick - latchTick <= 8) playLatch(world, helm, false);
            latchTick = Long.MAX_VALUE;
        }
        // Spread the measurements across hulls, even when none have a seated pilot.
        if (Math.floorMod(tick + helm.getBlockPos().hashCode(), WAVE_SAMPLE_TICKS) == 0) wave(world, helm, tick);
    }

    private void playLatch(ServerLevel world, SkatHelmEntity helm, boolean open) {
        var origin = helm.origin();
        var source = new Vector3d(origin.getX() - .79, origin.getY() + 4.15, origin.getZ() + 9.67);
        var body = Sable.HELPER.getContaining(helm);
        if (body != null && !body.isRemoved()) body.logicalPose().transformPosition(source);
        play(world, ModSounds.SKAT_LATCH.get(), source, open ? .84F : 1F, open ? 1.08F : .90F);
    }

    private void wave(ServerLevel world, SkatHelmEntity helm, long tick) {
        var body = Sable.HELPER.getContaining(helm);
        if (body == null || body.isRemoved()) {
            speed.reset();
            lastHull = null;
            return;
        }

        var origin = helm.origin();
        var pose = body.logicalPose();
        pose.transformPosition(sample.set(origin.getX() + .5, origin.getY() + .7, origin.getZ() + .5));
        float metersPerSecond = speed.sample(tick, body.getUniqueId(), sample.x, sample.z);
        pose.transformPosition(sample.set(origin.getX() + .5, origin.getY() + .45, origin.getZ() - 10.75));
        double fall = Objects.equals(lastHull, body.getUniqueId()) && tick - lastWaveSample == WAVE_SAMPLE_TICKS
            ? lastBowY - sample.y : 0;
        lastHull = body.getUniqueId();
        lastBowY = sample.y;
        lastWaveSample = tick;
        if (!sample.isFinite() || tick < nextWaveTick || metersPerSecond < MIN_WAVE_SPEED && fall < .24) return;

        // Use the wetted bow shoulder, checking both sides since roll or a bank can leave one dry.
        double side = world.random.nextBoolean() ? -1 : 1;
        pose.transformPosition(sample.set(origin.getX() + .5 + side * 3.1, origin.getY() + .45, origin.getZ() - 10.75));
        double surface = fluidSurface(world, sample);
        if (!Double.isFinite(surface)) {
            pose.transformPosition(sample.set(origin.getX() + .5 - side * 3.1, origin.getY() + .45, origin.getZ() - 10.75));
            surface = fluidSurface(world, sample);
        }
        if (!Double.isFinite(surface)) return;

        float load = (float) Math.clamp(metersPerSecond / SkatPropulsion.FORWARD_LIMIT_MPS + Math.max(0, fall) * .5, 0, 1);
        nextWaveTick = tick + 26 - Math.round(10 * load) + world.random.nextInt(20);
        sample.y = surface + .08;
        play(world, ModSounds.SKAT_WAVE.get(), sample, .32F + load * .47F, .83F + world.random.nextFloat() * .26F);
    }

    private static double fluidSurface(ServerLevel world, Vector3d point) {
        if (!point.isFinite()) return Double.NaN;
        var position = BlockPos.containing(point.x, point.y, point.z);
        if (!world.hasChunkAt(position)) return Double.NaN;
        for (int depth = 0; depth <= 2; depth++) {
            var at = position.below(depth);
            var state = world.getBlockState(at);
            var fluid = state.getFluidState();
            if (!state.getCollisionShape(world, at).isEmpty()) return Double.NaN;
            if (fluid.is(FluidTags.WATER) || fluid.is(Interstice.HEAVY.get()) || fluid.is(Interstice.HEAVY_FLOW.get())) {
                double surface = at.getY() + fluid.getHeight(world, at);
                return Math.abs(surface - point.y) <= MAX_SURFACE_GAP ? surface : Double.NaN;
            }
        }
        return Double.NaN;
    }

    private static void play(ServerLevel world, SoundEvent event, Vector3d at, float volume, float pitch) {
        if (at.isFinite()) world.playSound(null, at.x, at.y, at.z, event, SoundSource.BLOCKS, volume, pitch);
    }
}
