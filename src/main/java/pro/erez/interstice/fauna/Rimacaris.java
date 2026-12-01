package pro.erez.interstice.fauna;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.gear.ExpeditionTrials;
import pro.erez.interstice.sound.ModSounds;
import pro.erez.interstice.tide.TideManager;
import pro.erez.interstice.tide.TidePhase;
import pro.erez.interstice.tide.TideState;
import pro.erez.interstice.worldgen.IslandWorld;

/** A small resident of a fixed shoreline route, including its retreat and feeding spots. */
public final class Rimacaris extends Entity {
    public static final String JOURNAL_ENTRY = "observations/rimacaris_shore";
    private static final double VIEW_RANGE = 7;
    private static final byte HIDDEN = 0;
    private static final byte FORAGING = 1;
    private static final byte RETREATING = 2;
    private static final EntityDataAccessor<Byte> BEHAVIOR =
            SynchedEntityData.defineId(Rimacaris.class, EntityDataSerializers.BYTE);

    enum Shore {
        MAYACHNAYA(new Vec3(21.5, 36, 224.5), new Vec3(23.5, 36, 224.5), new BlockPos(20, 36, 224)),
        ANCHOR(new Vec3(210.5, 40, 1286.5), new Vec3(210.5, 40, 1289.5), new BlockPos(209, 40, 1286));

        final Vec3 refuge;
        final Vec3 feeding;
        final BlockPos cover;
        final AABB bounds;

        Shore(Vec3 refuge, Vec3 feeding, BlockPos cover) {
            this.refuge = refuge;
            this.feeding = feeding;
            this.cover = cover;
            this.bounds = new AABB(refuge, feeding).inflate(2, 2, 2);
        }

        boolean hasVisitor(ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                if (canObserve(player) && player.distanceToSqr(feeding) <= 26 * 26) return true;
            }
            return false;
        }
    }

    private Shore shore;
    private int alertTicks;
    private int blockedTicks;
    private int absentTicks;
    private int interpolationTicks;
    private Vec3 animationTarget = Vec3.ZERO;
    private float animationYaw;
    private final Map<UUID, Integer> attention = new HashMap<>();

    public Rimacaris(EntityType<? extends Rimacaris> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BEHAVIOR, HIDDEN);
    }

    public boolean isSheltered() {
        return entityData.get(BEHAVIOR) == HIDDEN;
    }

    public boolean isFleeing() {
        return entityData.get(BEHAVIOR) == RETREATING;
    }

    static void spawnAtOccupiedShores(ServerLevel level) {
        for (Shore shore : Shore.values()) {
            if (!shore.hasVisitor(level) || !StrongRealmFauna.loadedBox(level, shore.bounds)
                    || !supportsRoute(level, shore)) continue;
            if (!level.getEntitiesOfClass(Rimacaris.class, shore.bounds, crab -> crab.shore == shore).isEmpty()) continue;
            var crab = LowerSeaFauna.RIMACARIS.get().create(level);
            if (crab == null) continue;
            crab.shore = shore;
            crab.moveTo(shore.refuge);
            level.addFreshEntity(crab);
        }
    }

    private static boolean supportsRoute(ServerLevel level, Shore shore) {
        if (!level.getBlockState(shore.cover).isFaceSturdy(level, shore.cover, Direction.UP)) return false;
        for (BlockPos ground : BlockPos.betweenClosed(BlockPos.containing(shore.refuge).below(),
                BlockPos.containing(shore.feeding).below())) {
            if (!level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) return false;
            BlockPos above = ground.above();
            if (!level.getFluidState(above).isEmpty() || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) return false;
        }
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel level) {
            forage(level);
        } else if (interpolationTicks > 0) {
            double step = 1.0 / interpolationTicks--;
            setPos(position().lerp(animationTarget, step));
            setYRot(Mth.rotLerp((float) step, getYRot(), animationYaw));
        }
    }

    private void forage(ServerLevel level) {
        if (shore == null || !level.dimension().equals(IslandWorld.TENSION_WORLD)
                || !shore.bounds.contains(position()) || blockedTicks >= 160 || absentTicks >= 1200) {
            discard();
            return;
        }
        if (tickCount % 20 == 0) {
            absentTicks = shore.hasVisitor(level) ? 0 : absentTicks + 20;
            if (!StrongRealmFauna.loadedBox(level, shore.bounds) || !supportsRoute(level, shore)) {
                discard();
                return;
            }
        }
        var tide = TideManager.getState(level.getServer());
        boolean startled = tickCount % 5 == 0 && startled(level);
        if (startled) {
            if (alertTicks == 0 && !isSheltered()) click(level, .52F);
            alertTicks = 85;
        } else if (alertTicks > 0) {
            alertTicks--;
        }
        boolean shelter = alertTicks > 0 || tide.phase() == TidePhase.WARNING || tide.phase() == TidePhase.SURGE
                || tide.phase() == TidePhase.EBB && tide.progress() < .25F;
        if (shelter) {
            attention.clear();
            walk(level, shore.refuge, .083);
            entityData.set(BEHAVIOR, position().distanceToSqr(shore.refuge) < .015 ? HIDDEN : RETREATING);
            return;
        }
        double sway = .65 + .31 * Math.sin((level.getGameTime() % 200) * (2 * Math.PI / 200));
        walk(level, shore.refuge.lerp(shore.feeding, sway), .041);
        entityData.set(BEHAVIOR, FORAGING);
        if (tickCount % 5 == 0) sampleAttention(level);
        if (tickCount % 90 == 0 && absentTicks == 0 && random.nextInt(3) == 0) click(level, .34F);
        if (tickCount % 20 == 0 && absentTicks == 0 && tide.phase() == TidePhase.EBB && tide.progress() >= .45F) {
            Molts.get(level).shed(level, shore, tide);
        }
    }

    private void walk(ServerLevel level, Vec3 target, double maxStep) {
        Vec3 offset = target.subtract(position());
        if (offset.lengthSqr() < .0001) return;
        Vec3 next = position().add(offset.normalize().scale(Math.min(maxStep, offset.length())));
        var box = getBoundingBox().move(next.subtract(position()));
        if (!StrongRealmFauna.loadedBox(level, box) || !level.getWorldBorder().isWithinBounds(box)
                || !level.noBlockCollision(this, box)) {
            blockedTicks++;
            return;
        }
        blockedTicks = 0;
        setPos(next);
        float direction = (float) Math.toDegrees(Math.atan2(-offset.x, offset.z));
        float sideways = direction + 90;
        if (Math.abs(Mth.wrapDegrees(sideways - getYRot())) > 90) sideways -= 180;
        setYRot(Mth.approachDegrees(getYRot(), sideways, 14));
    }

    private boolean startled(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (!canObserve(player)) continue;
            double distance = player.distanceToSqr(this);
            if (distance < 1.15 * 1.15 || distance < 6 * 6 && (player.isSprinting() || !player.onGround())) return true;
        }
        return false;
    }

    private static boolean canObserve(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator();
    }

    private void sampleAttention(ServerLevel level) {
        var watching = new HashMap<UUID, Integer>();
        for (ServerPlayer player : level.players()) {
            if (lookingAt(player)) watching.put(player.getUUID(), Math.min(60, attention.getOrDefault(player.getUUID(), 0) + 5));
        }
        attention.clear();
        attention.putAll(watching);
    }

    private boolean lookingAt(ServerPlayer player) {
        if (!canObserve(player) || player.isSprinting() || !player.onGround() || isSheltered() || isFleeing()) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 target = position().add(0, .16, 0);
        Vec3 offset = target.subtract(eye);
        return offset.lengthSqr() <= VIEW_RANGE * VIEW_RANGE && offset.normalize().dot(player.getViewVector(1)) >= .94
                && LowerSeaFauna.visible(player.serverLevel(), eye, target);
    }

    public static void observe(ServerPlayer player) {
        var level = player.serverLevel();
        if (!StrongRealmFauna.isV6(level) || ExpeditionTrials.completed(player, JOURNAL_ENTRY)) return;
        for (Rimacaris crab : level.getEntitiesOfClass(Rimacaris.class, player.getBoundingBox().inflate(VIEW_RANGE))) {
            if (crab.attention.getOrDefault(player.getUUID(), 0) < 60 || !crab.lookingAt(player)) continue;
            ExpeditionTrials.award(player, JOURNAL_ENTRY, "observed");
            player.displayClientMessage(Component.translatable("message.interstice.rimacaris_observed"), true);
            return;
        }
    }

    private void click(ServerLevel level, float volume) {
        level.playSound(null, getX(), getY(), getZ(), ModSounds.RIMACARIS_CLICK.get(), SoundSource.NEUTRAL,
                volume, .94F + random.nextFloat() * .15F);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        animationTarget = new Vec3(x, y, z);
        animationYaw = yaw;
        interpolationTicks = Math.max(1, steps);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        String id = tag.getString("Shore");
        for (Shore candidate : Shore.values()) if (candidate.name().equals(id)) shore = candidate;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (shore != null) tag.putString("Shore", shore.name());
    }

    /** Each shore can leave a single collectible per tide cycle, independent of entity unloads. */
    private static final class Molts extends SavedData {
        private static final Factory<Molts> FACTORY = new Factory<>(Molts::new, Molts::load, null);
        private final Map<Shore, Long> cycles = new EnumMap<>(Shore.class);

        static Molts get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "interstice_rimacaris_molts");
        }

        private static Molts load(CompoundTag tag, HolderLookup.Provider registries) {
            var data = new Molts();
            for (Shore shore : Shore.values()) {
                if (tag.contains(shore.name())) data.cycles.put(shore, tag.getLong(shore.name()));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            cycles.forEach((shore, cycle) -> tag.putLong(shore.name(), cycle));
            return tag;
        }

        void shed(ServerLevel level, Shore shore, TideState tide) {
            long cycle = tide.totalCycles();
            if (cycles.getOrDefault(shore, -1L) >= cycle) return;
            Vec3 at = shore.refuge.lerp(shore.feeding, .32);
            var shell = new ItemEntity(level, at.x, at.y + .12, at.z, new ItemStack(Interstice.RIMACARIS_SHELL.get()), 0, 0, 0);
            shell.setDefaultPickUpDelay();
            if (level.addFreshEntity(shell)) {
                cycles.put(shore, cycle);
                setDirty();
            }
        }
    }
}
