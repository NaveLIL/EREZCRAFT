package pro.erez.interstice.fauna;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.tide.TideManager;
import pro.erez.interstice.tide.TidePhase;
import pro.erez.interstice.worldgen.IslandWorld;

/** One tracked entity carries five independently animated fish in a short natural circuit. */
public final class LumenellaSchool extends Entity {
    private static final EntityDataAccessor<Boolean> SURGE =
            SynchedEntityData.defineId(LumenellaSchool.class, EntityDataSerializers.BOOLEAN);
    private static final double MAX_SPEED = .085;
    private LowerSeaFauna.Habitat habitat;
    private int invalidTicks;
    private int unobservedTicks;
    private int interpolationTicks;
    private Vec3 interpolationTarget = Vec3.ZERO;
    private float targetYaw;
    private float targetPitch;

    public LumenellaSchool(EntityType<? extends LumenellaSchool> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SURGE, false);
    }

    public boolean isInSurge() {
        return entityData.get(SURGE);
    }

    LowerSeaFauna.Habitat habitat() {
        return habitat;
    }

    void assign(LowerSeaFauna.Habitat habitat, Vec3 start) {
        this.habitat = habitat;
        moveTo(start);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (interpolationTicks > 0) {
                double step = 1.0 / interpolationTicks--;
                setPos(position().lerp(interpolationTarget, step));
                setYRot(Mth.rotLerp((float) step, getYRot(), targetYaw));
                setXRot(Mth.lerp((float) step, getXRot(), targetPitch));
            }
        } else if (level() instanceof ServerLevel world) {
            swim(world);
        }
    }

    private void swim(ServerLevel world) {
        if (habitat == null || !world.dimension().equals(IslandWorld.TENSION_WORLD)
                || !habitat.envelope.contains(position())) {
            discard();
            return;
        }
        if (tickCount % 40 == 0) unobservedTicks = habitat.hasObserver(world) ? 0 : unobservedTicks + 40;
        if (unobservedTicks >= 1200 || invalidTicks >= 200) {
            discard();
            return;
        }
        var tide = TideManager.getState(world.getServer());
        entityData.set(SURGE, tide.phase() == TidePhase.SURGE);
        double angle = Math.floorMod(world.getGameTime(), 480) * (Math.PI * 2 / 480);
        Vec3 target = habitat.destination(tide).add(2.4 * Math.cos(angle), .18 * Math.sin(2 * angle), 2.4 * Math.sin(angle));
        Vec3 offset = target.subtract(position());
        Vec3 goal = offset.normalize().scale(Math.min(MAX_SPEED, offset.length() * .18));
        Vec3 step = getDeltaMovement().lerp(goal, .18);
        Vec3 next = position().add(step);
        if (!LowerSeaFauna.isSwimmable(world, next)) {
            setDeltaMovement(Vec3.ZERO);
            if (!LowerSeaFauna.isSwimmable(world, position())) invalidTicks++;
            return;
        }
        invalidTicks = 0;
        setDeltaMovement(step);
        setPos(next);
        if (tickCount % 20 == 0) LumenellaScales.watch(world, habitat, tide, next);
        if (step.horizontalDistanceSqr() > .00001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-step.x, step.z));
            setYRot(Mth.approachDegrees(getYRot(), yaw, 8));
            setXRot((float) Math.toDegrees(Math.atan2(-step.y, step.horizontalDistance())));
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        interpolationTarget = new Vec3(x, y, z);
        targetYaw = yaw;
        targetPitch = pitch;
        interpolationTicks = Math.max(1, steps);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        String key = tag.getString("Habitat");
        for (var candidate : LowerSeaFauna.Habitat.values()) {
            if (candidate.name().equals(key)) {
                habitat = candidate;
                break;
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (habitat != null) tag.putString("Habitat", habitat.name());
    }
}
