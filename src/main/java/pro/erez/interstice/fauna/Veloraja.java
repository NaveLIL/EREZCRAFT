package pro.erez.interstice.fauna;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.gear.ExpeditionTrials;
import pro.erez.interstice.ocean.LowerToxinSurface;
import pro.erez.interstice.ocean.ToxinHullOcclusion;
import pro.erez.interstice.ship.SkatEscape;
import pro.erez.interstice.sound.ModSounds;
import pro.erez.interstice.tide.TidePhase;
import pro.erez.interstice.tide.TideState;
import pro.erez.interstice.worldgen.IslandWorld;

/** A bounded passage past a particular occupied boat. Only the visible portion leaves a surface shadow. */
public final class Veloraja extends Entity {
    public static final String JOURNAL_ENTRY = "observations/veloraja_crossing";
    static final AABB CHANNEL = new AABB(243, 22, 1268, 274, 49, 1305);
    static final int DURATION = 188;
    private static final double HALF_ROUTE = 14;
    private static final double BODY_RADIUS = 4.15;
    private static final double DEEP_Y = 25.5;

    private Route route;
    private UUID vessel;
    private int routeTick;
    private int blockedTicks;
    private int interpolationTicks;
    private Vec3 animationTarget = Vec3.ZERO;
    private float animationYaw;

    record Route(Vec3 center, Vec3 direction) {
        Vec3 point(double elapsed) {
            double t = Mth.clamp(elapsed / DURATION, 0, 1);
            double lift = Math.sin(Math.PI * t);
            return center.add(direction.scale((2 * t - 1) * HALF_ROUTE))
                    .with(net.minecraft.core.Direction.Axis.Y, Mth.lerp(lift, DEEP_Y, center.y));
        }

        boolean clear(ServerLevel level) {
            for (int step = 0; step <= 16; step++) {
                if (!immersed(level, point(DURATION * step / 16.0))) return false;
            }
            return true;
        }
    }

    public Veloraja(EntityType<? extends Veloraja> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    public static float shadowStrength(double depth) {
        return (float) Mth.clamp((6.6 - depth) / 4.1, 0, 1);
    }

    static void approach(ServerLevel level, TideState tide) {
        if (tide.phase() != TidePhase.EBB || tide.progress() < .12F || tide.progress() > .80F
                || !ModList.get().isLoaded("aeronautics")) return;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || !CHANNEL.inflate(12, 2, 12).contains(player.position())) continue;
            if (!(SkatEscape.occupiedShip(player) instanceof ServerSubLevel ship)) continue;
            Route candidate = fromVessel(level, ship);
            if (candidate == null) continue;
            if (Encounter.get(level).lastCycle >= tide.totalCycles()) return;
            if (candidate.clear(level)) begin(level, ship.getUniqueId(), candidate, tide.totalCycles());
            return;
        }
    }

    static Route fromVessel(ServerLevel level, ServerSubLevel ship) {
        var handle = RigidBodyHandle.of(ship);
        if (!handle.isValid()) return null;
        var velocity = handle.getLinearVelocity();
        if (!velocity.isFinite() || Math.hypot(velocity.x(), velocity.z()) > 1.35) return null;
        double midpointSeconds = DURATION / 40.0;
        var box = ship.boundingBox();
        Vec3 center = new Vec3((box.minX() + box.maxX()) * .5 + velocity.x() * midpointSeconds,
                Math.min(LowerToxinSurface.base(level) - 2.2, box.minY() - 1.45),
                (box.minZ() + box.maxZ()) * .5 + velocity.z() * midpointSeconds);
        if (!CHANNEL.contains(center) || center.y < DEEP_Y + 2
                || ship.logicalPose().transformNormal(new Vec3(0, 1, 0)).y < .86) return null;
        Vec3 axis = ship.logicalPose().transformNormal(new Vec3(1, 0, 0)).multiply(1, 0, 1).normalize();
        return axis.lengthSqr() < .9 ? null : new Route(center, axis);
    }

    private static void begin(ServerLevel level, UUID vessel, Route route, long cycle) {
        var ray = LowerSeaFauna.VELORAJA.get().create(level);
        if (ray == null) return;
        ray.vessel = vessel;
        ray.route = route;
        Vec3 start = route.point(0);
        ray.moveTo(start.x, start.y, start.z, ray.heading(), 0);
        if (!level.addFreshEntity(ray)) return;
        var history = Encounter.get(level);
        history.lastCycle = cycle;
        history.setDirty();
        level.playSound(null, start.x, start.y, start.z, ModSounds.VELORAJA_CALL.get(), SoundSource.NEUTRAL, .95F, 1);
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel world) {
            swim(world);
        } else if (interpolationTicks > 0) {
            double step = 1.0 / interpolationTicks--;
            setPos(position().lerp(animationTarget, step));
            setYRot(Mth.rotLerp((float) step, getYRot(), animationYaw));
        }
    }

    private void swim(ServerLevel level) {
        if (route == null || vessel == null || !level.dimension().equals(IslandWorld.TENSION_WORLD)
                || blockedTicks >= 20 || routeTick >= DURATION) {
            discard();
            return;
        }
        var container = SubLevelContainer.getContainer(level);
        SubLevel ship = container == null ? null : container.getSubLevel(vessel);
        Vec3 next = route.point(routeTick + 1);
        if (ship != null && !ship.isRemoved()) {
            var hull = ship.boundingBox();
            if (next.x >= hull.minX() - BODY_RADIUS && next.x <= hull.maxX() + BODY_RADIUS
                    && next.z >= hull.minZ() - BODY_RADIUS && next.z <= hull.maxZ() + BODY_RADIUS) {
                next = next.with(net.minecraft.core.Direction.Axis.Y, Math.min(next.y, hull.minY() - 1.45));
            }
        }
        if (!immersed(level, next)) {
            blockedTicks++;
            return;
        }
        blockedTicks = 0;
        routeTick++;
        setYRot(heading());
        setPos(next);
        if (ship != null && !ship.isRemoved() && routeTick % 5 == 0
                && shadowStrength(LowerToxinSurface.base(level) - next.y) > .26F) recordWitnesses(level, ship);
    }

    private float heading() {
        return (float) Math.toDegrees(Math.atan2(-route.direction.x, route.direction.z));
    }

    static boolean immersed(ServerLevel level, Vec3 at) {
        var boundary = new AABB(at.x - BODY_RADIUS, at.y - .85, at.z - BODY_RADIUS,
                at.x + BODY_RADIUS, at.y + 1.18, at.z + BODY_RADIUS);
        if (!level.getWorldBorder().isWithinBounds(boundary) || !StrongRealmFauna.loadedBox(level, boundary)
                || ToxinHullOcclusion.dry(level, at.x, at.y + .35, at.z)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(boundary.minX, boundary.minY, boundary.minZ),
                BlockPos.containing(boundary.maxX, boundary.maxY, boundary.maxZ))) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (!chunk.getBlockState(pos).is(Interstice.HEAVY_BLOCK.get()) || !chunk.getFluidState(pos).isSource()) return false;
        }
        return true;
    }

    private void recordWitnesses(ServerLevel level, SubLevel ship) {
        Vec3 wing = new Vec3(-route.direction.z, 0, route.direction.x);
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.distanceToSqr(this) > 24 * 24
                    || ExpeditionTrials.completed(player, JOURNAL_ENTRY) || SkatEscape.occupiedShip(player) != ship) continue;
            Vec3 eye = player.getEyePosition();
            for (double offset : new double[]{0, 2.35, -2.35}) {
                Vec3 outline = position().add(wing.scale(offset));
                int x = Mth.floor(outline.x), z = Mth.floor(outline.z);
                if (!LowerToxinSurface.cell(level, x, z)) continue;
                Vec3 surface = outline.with(net.minecraft.core.Direction.Axis.Y,
                        LowerToxinSurface.sample(level, outline.x, outline.z, 0).height() + .07);
                if (player.getViewVector(1).dot(surface.subtract(eye).normalize()) < .84
                        || !LowerSeaFauna.visible(level, eye, surface) || !clearFromDeck(level, ship, eye, surface)) continue;
                ExpeditionTrials.award(player, JOURNAL_ENTRY, "observed");
                player.displayClientMessage(Component.translatable("message.interstice.veloraja_observed"), true);
                break;
            }
        }
    }

    private static boolean clearFromDeck(ServerLevel world, SubLevel ship, Vec3 eye, Vec3 surface) {
        Vec3 from = ship.logicalPose().transformPositionInverse(eye);
        Vec3 to = ship.logicalPose().transformPositionInverse(surface);
        var plot = ship.getPlot().getBoundingBox();
        return BlockGetter.traverseBlocks(from, to, world, (level, pos) -> {
            if (pos.getX() < plot.minX() || pos.getX() > plot.maxX() || pos.getY() < plot.minY() || pos.getY() > plot.maxY()
                    || pos.getZ() < plot.minZ() || pos.getZ() > plot.maxZ()) return null;
            return LowerSeaFauna.blocksSight(level, pos, level.getBlockState(pos), from, to) ? false : null;
        }, ignored -> true);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        animationTarget = new Vec3(x, y, z);
        animationYaw = yaw;
        interpolationTicks = Math.max(1, steps);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (!tag.hasUUID("Vessel") || !tag.contains("RouteX", Tag.TAG_DOUBLE)) return;
        vessel = tag.getUUID("Vessel");
        Vec3 center = new Vec3(tag.getDouble("RouteX"), tag.getDouble("RouteY"), tag.getDouble("RouteZ"));
        Vec3 axis = new Vec3(tag.getDouble("DirectionX"), 0, tag.getDouble("DirectionZ")).normalize();
        if (CHANNEL.contains(center) && axis.lengthSqr() >= .9) route = new Route(center, axis);
        routeTick = Mth.clamp(tag.getInt("RouteTick"), 0, DURATION);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (route == null || vessel == null) return;
        tag.putUUID("Vessel", vessel);
        tag.putDouble("RouteX", route.center.x);
        tag.putDouble("RouteY", route.center.y);
        tag.putDouble("RouteZ", route.center.z);
        tag.putDouble("DirectionX", route.direction.x);
        tag.putDouble("DirectionZ", route.direction.z);
        tag.putInt("RouteTick", routeTick);
    }

    private static final class Encounter extends SavedData {
        private static final Factory<Encounter> FACTORY = new Factory<>(Encounter::new, Encounter::load, null);
        private long lastCycle = -1;

        static Encounter get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "interstice_veloraja_crossing");
        }

        private static Encounter load(CompoundTag tag, HolderLookup.Provider registries) {
            var result = new Encounter();
            if (tag.contains("Cycle")) result.lastCycle = tag.getLong("Cycle");
            return result;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putLong("Cycle", lastCycle);
            return tag;
        }
    }
}
