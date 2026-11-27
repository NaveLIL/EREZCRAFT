package pro.erez.interstice.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.SkatEngineEntity;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatPropulsion;
import pro.erez.interstice.ship.SkatSpeedometer;

/** Spatial propulsion and wash from a tracked Sable hull, independent of the local player's seat. */
public final class SkatAudio {
    private static final int MAX_HULLS = 4;
    private static final int LISTENER_RANGE = 72;
    private static final int REFRESH_TICKS = 4;
    private static final int TRACKING_GRACE = 20;
    private static final SoundEvent ENGINE = sound("skat.engine");
    private static final SoundEvent WASH = sound("skat.wash");
    private static final Map<SkatHelmEntity, Long> TRACKED = new IdentityHashMap<>();
    private static final Map<SkatHelmEntity, HullAudio> AUDIBLE = new IdentityHashMap<>();
    private static ClientLevel world;
    private static long clientTicks;

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, name));
    }

    public static void observe(SkatHelmEntity helm) {
        if (helm.getLevel() instanceof ClientLevel level) {
            updateWorld(level);
            TRACKED.put(helm, clientTicks);
        }
    }

    public static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        updateWorld(minecraft.level);
        if (world == null || minecraft.player == null || minecraft.isPaused()) return;

        long tick = ++clientTicks;
        var camera = minecraft.gameRenderer.getMainCamera();
        Vec3 listener = camera.isInitialized() ? camera.getPosition() : minecraft.player.getEyePosition();
        var manager = minecraft.getSoundManager();
        if (tick % REFRESH_TICKS == 0) refreshHulls(manager, listener, tick);
        AUDIBLE.values().removeIf(audio -> {
            if (!audio.update(manager, tick, listener)) {
                audio.end(manager);
                return true;
            }
            return false;
        });
    }

    private static void updateWorld(ClientLevel level) {
        if (world == level) return;
        var manager = Minecraft.getInstance().getSoundManager();
        for (var audio : AUDIBLE.values()) audio.end(manager);
        AUDIBLE.clear();
        TRACKED.clear();
        world = level;
        clientTicks = 0;
    }

    private static void refreshHulls(SoundManager manager, Vec3 listener, long tick) {
        TRACKED.entrySet().removeIf(entry -> entry.getKey().isRemoved() || tick - entry.getValue() > TRACKING_GRACE);
        var nearby = TRACKED.keySet().stream().map(helm -> candidate(helm, listener))
            .filter(candidate -> candidate != null)
            .sorted(Comparator.comparingDouble(Candidate::distanceSquared))
            .limit(MAX_HULLS).map(Candidate::helm).toList();
        AUDIBLE.entrySet().removeIf(entry -> {
            if (nearby.contains(entry.getKey())) return false;
            entry.getValue().end(manager);
            return true;
        });
        for (var helm : nearby) AUDIBLE.computeIfAbsent(helm, HullAudio::new);
    }

    private static Candidate candidate(SkatHelmEntity helm, Vec3 listener) {
        SubLevel ship = Sable.HELPER.getContaining(helm);
        if (ship == null || ship.isRemoved()) return null;
        var origin = helm.origin();
        var center = ship.logicalPose().transformPosition(new Vector3d(origin.getX() + .5, origin.getY() + 3, origin.getZ() + .5));
        double distance = center.distanceSquared(listener.x, listener.y, listener.z);
        return distance <= LISTENER_RANGE * LISTENER_RANGE ? new Candidate(helm, distance) : null;
    }

    private record Candidate(SkatHelmEntity helm, double distanceSquared) {}

    private static final class HullAudio {
        private final SkatHelmEntity helm;
        private final BlockPos origin;
        private final BlockPos portEngine;
        private final BlockPos starboardEngine;
        private final Vector3d keel = new Vector3d();
        private final SkatSpeedometer speed = new SkatSpeedometer();
        private final Layer port = new Layer(ENGINE);
        private final Layer starboard = new Layer(ENGINE);
        private final Layer wash = new Layer(WASH);
        private boolean wet;

        HullAudio(SkatHelmEntity helm) {
            this.helm = helm;
            origin = helm.origin();
            portEngine = origin.offset(-3, 6, 9);
            starboardEngine = origin.offset(3, 6, 9);
        }

        boolean update(SoundManager manager, long tick, Vec3 listener) {
            if (helm.isRemoved()) return false;
            SubLevel ship = Sable.HELPER.getContaining(helm);
            if (ship == null || ship.isRemoved()) return false;
            var pose = ship.logicalPose();
            pose.transformPosition(keel.set(origin.getX() + .5, origin.getY() + .05, origin.getZ() + .5));
            if (!keel.isFinite() || keel.distanceSquared(listener.x, listener.y, listener.z) > LISTENER_RANGE * LISTENER_RANGE) return false;

            float groundSpeed = speed.sample(tick, ship.getUniqueId(), keel.x, keel.z);
            if (tick % REFRESH_TICKS == 0) wet = hullTouchesLiquid(keel);

            pose.transformPosition(port.position.set(portEngine.getX() + .5, portEngine.getY() + .5, portEngine.getZ() + 1));
            pose.transformPosition(starboard.position.set(starboardEngine.getX() + .5, starboardEngine.getY() + .5, starboardEngine.getZ() + 1));
            pose.transformPosition(wash.position.set(origin.getX() + .5, origin.getY() + .7, origin.getZ() + 5.5));
            updateEngine(manager, tick, port, engineLoad(portEngine), 0F);
            updateEngine(manager, tick, starboard, engineLoad(starboardEngine), .025F);
            float washLoad = wet ? Math.clamp((groundSpeed - .4F) / (float) SkatPropulsion.FORWARD_LIMIT_MPS, 0F, 1F) : 0F;
            wash.update(manager, tick, washLoad * .62F, .85F + washLoad * .23F);
            return true;
        }

        private static void updateEngine(SoundManager manager, long tick, Layer layer, float load, float tuning) {
            layer.update(manager, tick, load == 0 ? 0F : .23F + .49F * load, .69F + .58F * load + tuning);
        }

        private static float engineLoad(BlockPos pos) {
            if (!(world.getBlockEntity(pos) instanceof SkatEngineEntity engine)) return 0;
            float rpm = Math.abs(engine.getGeneratedSpeed());
            return Float.isFinite(rpm) ? Math.clamp(rpm / 128F, 0F, 1F) : 0F;
        }

        void end(SoundManager manager) {
            port.end(manager);
            starboard.end(manager);
            wash.end(manager);
        }
    }

    private static boolean hullTouchesLiquid(Vector3d keel) {
        var sample = BlockPos.containing(keel.x, keel.y, keel.z);
        if (!world.hasChunkAt(sample)) return false;
        for (int depth = 0; depth <= 2; depth++) {
            var position = sample.below(depth);
            var fluid = world.getFluidState(position);
            if (fluid.is(FluidTags.WATER) || fluid.is(Interstice.HEAVY.get()) || fluid.is(Interstice.HEAVY_FLOW.get())) return true;
            if (!world.getBlockState(position).getCollisionShape(world, position).isEmpty()) return false;
        }
        return false;
    }

    private static final class Layer {
        private final SoundEvent event;
        private final Vector3d position = new Vector3d();
        private Loop loop;
        private long started;
        private float loudness;
        private float tuning = 1F;

        Layer(SoundEvent event) {
            this.event = event;
        }

        void update(SoundManager manager, long tick, float desiredVolume, float desiredPitch) {
            if (!position.isFinite()) {
                end(manager);
                return;
            }
            loudness += (desiredVolume - loudness) * .21F;
            tuning += (desiredPitch - tuning) * .16F;
            if (desiredVolume == 0 && loudness < .005F) {
                end(manager);
            } else if (loop == null || tick - started > 20 && !manager.isActive(loop)) {
                loop = new Loop(this);
                manager.play(loop);
                started = tick;
            }
        }

        void end(SoundManager manager) {
            if (loop != null) {
                loop.end();
                manager.stop(loop);
                loop = null;
            }
            loudness = 0;
        }
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private final Layer layer;

        Loop(Layer layer) {
            super(layer.event, SoundSource.BLOCKS, RandomSource.create());
            this.layer = layer;
            looping = true;
            tick();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            x = layer.position.x;
            y = layer.position.y;
            z = layer.position.z;
            volume = layer.loudness;
            pitch = layer.tuning;
        }

        void end() {
            stop();
        }
    }

    private SkatAudio() {}
}
