package pro.erez.familyplanning;

import com.mojang.serialization.Dynamic;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.tslat.smartbrainlib.api.SmartBrainOwner;
import net.tslat.smartbrainlib.api.core.BrainActivityGroup;
import net.tslat.smartbrainlib.api.core.SmartBrainProvider;
import net.tslat.smartbrainlib.api.core.sensor.ExtendedSensor;
import pro.erez.familyplanning.FamilyLedger.Gear;
import pro.erez.familyplanning.FamilyHome.Place;

/** The live representation of a child whose identity and growth are stored in the family ledger. */
public final class FamilyChild extends PathfinderMob implements SmartBrainOwner<FamilyChild> {
    enum FollowResult { ACCEPTED, UNAVAILABLE, HOME_MISSING, BEDTIME, ABOARD, WRONG_DIMENSION, TOO_FAR, CLAIM_BLOCKED, UNSAFE }

    static final int WALK_RADIUS = 10;
    private static final int FOLLOW_RADIUS = 24;
    private static final int FOLLOW_CLIMB_HEIGHT = 32;
    private static final int FOLLOW_START_REACH_SQUARED = 6 * 6;
    private static final int PLAY_RADIUS = 5;
    private static final float RETREAT_HEALTH = 6F;
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(FamilyChild.class, EntityDataSerializers.INT);
    private BlockPos home;
    private BlockPos cradle;
    private FamilyHome places = FamilyHome.EMPTY;
    private ServerPlayer accessGuardian;
    private ServerPlayer walkingGuardian;
    private int followBlockedSince = -1;
    private LadderRoute followLadder;
    private BlockPos jumpLanding;
    private int jumpUntil;
    private ChildPanel.Skin customSkin;
    private UUID errandOwner;
    private BlockPos errandGoal;
    private boolean returnRequested;
    private boolean stayHome;
    private int liftCell = -1;
    private BlockPos transitApproach;
    private int approachUntil;
    private BlockPos travelShelter;
    private boolean guard;
    private ItemStack provisions = ItemStack.EMPTY;
    private int nextHit;
    private int nextMeal;
    private int nextPlayInvite = 160;
    private int playingUntil;
    private int threatenedUntil;
    private int nextDangerNotice;

    private record LadderRoute(BlockPos foot, BlockPos exit) {}

    FamilyChild(EntityType<? extends FamilyChild> type, Level level) {
        super(type, level);
        lookControl = new LookControl(this) {
            @Override
            protected boolean resetXRotOnTick() {
                return !tracksGuardian(walkingGuardian);
            }
        };
        setPathfindingMalus(PathType.WATER, -1F);
        setPathfindingMalus(PathType.DAMAGE_FIRE, -1F);
        setPathfindingMalus(PathType.DANGER_FIRE, -1F);
        setPathfindingMalus(PathType.DAMAGE_OTHER, -1F);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, Gear.MAX_HEALTH).add(Attributes.MOVEMENT_SPEED, 0.24)
            .add(Attributes.FOLLOW_RANGE, FOLLOW_RADIUS).add(Attributes.ATTACK_DAMAGE, 1);
    }

    public static EntityType<FamilyChild> entityType() {
        return FamilyChildren.CHILD.get();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, ChildPanel.Skin.STEVE.ordinal());
    }

    public ChildPanel.Skin skin() {
        return customSkin != null ? customSkin : ChildPanel.Skin.values()[entityData.get(SKIN)];
    }

    void setSkin(ChildPanel.Skin skin) {
        customSkin = skin.custom() ? skin : null;
        entityData.set(SKIN, skin.legacy().ordinal());
    }

    public void acceptCustomSkin(ChildPanel.Skin skin) {
        if (level().isClientSide) customSkin = skin.custom() ? skin : null;
    }

    void loadGear(Gear gear) {
        for (EquipmentSlot slot : ChildEquipment.WORN) {
            setItemSlot(slot, ChildEquipment.decode(registryAccess(), gear.slots().get(slot.getName())));
        }
        provisions = ChildEquipment.decode(registryAccess(), gear.slots().get(ChildEquipment.FOOD));
        guard = gear.guard();
        setHealth(gear.health());
        if (!guard || !ChildEquipment.weapon(getMainHandItem())) setTarget(null);
    }

    Gear saveGear() {
        var slots = new HashMap<String, String>();
        for (EquipmentSlot slot : ChildEquipment.WORN) {
            ItemStack stack = getItemBySlot(slot);
            if (!stack.isEmpty()) slots.put(slot.getName(), stack.save(registryAccess()).getAsString());
        }
        if (!provisions.isEmpty()) slots.put(ChildEquipment.FOOD, provisions.save(registryAccess()).getAsString());
        return new Gear(Math.max(1F, getHealth()), guard, slots);
    }

    ChildPanel.View panelView(FamilyLedger.Child profile, boolean open) {
        var items = new ArrayList<ItemStack>(ChildPanel.Slot.values().length);
        for (ChildPanel.Slot slot : ChildPanel.Slot.values()) {
            items.add((slot == ChildPanel.Slot.FOOD ? provisions : getItemBySlot(EquipmentSlot.byName(slot.key()))).copy());
        }
        var moments = profile.moments();
        var recent = new ArrayList<String>(3);
        for (int index = moments.size() - 1; index >= Math.max(0, moments.size() - 3); index--) {
            recent.add(moments.get(index).caregiver());
        }
        ChildPanel.Activity activity = tickCount < threatenedUntil ? ChildPanel.Activity.DANGER
            : getHealth() <= RETREAT_HEALTH ? ChildPanel.Activity.RECOVERING
            : getTarget() != null ? ChildPanel.Activity.DEFENDING
            : isSleeping() ? ChildPanel.Activity.SLEEPING
            : tickCount < playingUntil ? ChildPanel.Activity.PLAYING
            : walkingGuardian != null ? ChildPanel.Activity.FOLLOWING : ChildPanel.Activity.HOME;
        ChildPanel.Mode mode = walkingGuardian != null ? ChildPanel.Mode.FOLLOW
            : stayHome ? ChildPanel.Mode.HOME : ChildPanel.Mode.ROAM;
        return new ChildPanel.View(getUUID(), open, true, profile.name(), getHealth(), getMaxHealth(), activity, mode,
            profile.skin(), List.copyOf(items), List.copyOf(recent));
    }

    void playWith(ServerPlayer player) {
        playingUntil = tickCount + 80;
        nextPlayInvite = tickCount + 2400;
        getNavigation().stop();
        getLookControl().setLookAt(player, 35, 30);
        swing(InteractionHand.MAIN_HAND);
    }

    boolean canPlayBall() {
        return isAlive() && !isPassenger() && !isSleeping() && walkingGuardian == null && !onErrand()
            && tickCount >= threatenedUntil && getHealth() > RETREAT_HEALTH;
    }

    boolean seekBall(ServerPlayer player, BlockPos pos) {
        if (!CradleAccess.allowed(player, pos)) return false;
        playingUntil = tickCount + 80;
        return moveSafely(player.serverLevel(), pos, .85);
    }

    void setHome(BlockPos position) {
        home = position.immutable();
        if (walkingGuardian == null) restrictTo(home, WALK_RADIUS);
    }

    void resolveHomeStand(ServerPlayer guardian, BlockPos position) {
        if (!position.equals(home)) return;
        for (BlockPos candidate : BlockPos.withinManhattan(position, 3, 1, 3)) {
            if (!candidate.equals(position) && safeFamilyGround(guardian.serverLevel(), candidate) && CradleAccess.allowed(guardian, candidate)) {
                setHome(candidate);
                return;
            }
        }
    }

    void setHouse(ServerPlayer guardian, BlockPos position, FamilyHome house, long age) {
        accessGuardian = guardian;
        cradle = position.immutable();
        if (!house.equals(places) && isSleeping()) stopSleeping();
        places = house;
        // Vanilla synchronizes the scale attribute and applies it to the model, equipment, and hit box.
        float progress = Math.clamp((float) (age - FamilyTimeline.DAY_TICKS)
            / (FamilyHome.GROWN_TICKS - FamilyTimeline.DAY_TICKS), 0F, 1F);
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) {
            double desired = (41 + Math.round(progress * 9)) / 50.0;
            if (scale.getBaseValue() != desired) scale.setBaseValue(desired);
        }
    }

    UUID follows() { return walkingGuardian == null ? null : walkingGuardian.getUUID(); }
    boolean onErrand() { return errandGoal != null; }

    boolean canRunErrand() {
        return home != null && walkingGuardian == null && !isSleeping() && !isBedtime()
            && !FamilyChildVoyage.manages(this) && tickCount >= threatenedUntil
            && getHealth() > RETREAT_HEALTH && getTarget() == null;
    }

    boolean requestErrand(ServerPlayer player, BlockPos destination) {
        if (!canRunErrand() || !(level() instanceof ServerLevel server) || player.serverLevel() != server
                || !safeFamilyGround(server, blockPosition()) || !FamilyPlanning.canCare(player, getUUID())
                || errandOwner != null && !errandOwner.equals(player.getUUID())
                || !CradleAccess.allowed(player, destination)) return false;
        if (!destination.equals(errandGoal) && !moveSafely(server, destination, 0.88)) return false;
        errandOwner = player.getUUID();
        errandGoal = destination.immutable();
        return true;
    }

    void finishErrand() {
        if (errandGoal != null) getNavigation().stop();
        errandGoal = null;
        errandOwner = null;
    }

    void prepareVoyage() {
        if (isSleeping()) stopSleeping();
        finishErrand();
        stopFollowing();
        returnRequested = false;
        getNavigation().stop();
        setTarget(null);
    }

    boolean isRoaming() { return !stayHome && walkingGuardian == null; }

    void roamHere() {
        stopFollowing();
        returnRequested = false;
        stayHome = false;
        getNavigation().stop();
    }

    int liftCell() { return liftCell; }

    void setLiftCell(int cell) { liftCell = cell; }

    void setTravelShelter(BlockPos pos) { travelShelter = pos; }

    boolean moveToTransit(BlockPos pos) {
        transitApproach = pos;
        approachUntil = tickCount + FamilyChildren.UPDATE_INTERVAL + 1;
        return distanceToSqr(pos.getBottomCenter()) <= 2.25 || moveSafely((ServerLevel) level(), pos, 1.25);
    }

    @Override
    public void rideTick() {
        super.rideTick();
        if (!level().isClientSide() && liftCell >= 0) FamilyTransit.alignLiftPassenger(this);
    }

    FollowResult requestWalk(ServerPlayer player) {
        if (!isAlive() || !player.isAlive() || player.isSpectator() || player.isFakePlayer()
                || !FamilyPlanning.canCare(player, getUUID())) return FollowResult.UNAVAILABLE;
        if (home == null || cradle == null) return FollowResult.HOME_MISSING;
        if (isPassenger() || FamilyChildVoyage.aboard(this)) return FollowResult.ABOARD;
        if (player.level() != level()) return FollowResult.WRONG_DIMENSION;
        if (distanceToSqr(player) > FOLLOW_START_REACH_SQUARED) return FollowResult.TOO_FAR;
        if (!CradleAccess.allowed(player, blockPosition()) || !CradleAccess.allowed(player, player.blockPosition())) {
            return FollowResult.CLAIM_BLOCKED;
        }
        if (walkingGuardian == player) return FollowResult.ACCEPTED;
        if (isBedtime()) return FollowResult.BEDTIME;
        if (!walkableGround(player.serverLevel(), player.blockPosition()) || !walkableGround(player.serverLevel(), blockPosition())
                || getHealth() <= RETREAT_HEALTH || tickCount < threatenedUntil) return FollowResult.UNSAFE;
        follow(player);
        return FollowResult.ACCEPTED;
    }

    void follow(ServerPlayer player) {
        FamilyChildVoyage.clear(this);
        if (isSleeping()) stopSleeping();
        finishErrand();
        walkingGuardian = player;
        followBlockedSince = -1;
        followLadder = null;
        jumpLanding = null;
        clearRestriction();
        returnRequested = false;
        stayHome = false;
        playingUntil = 0;
        getNavigation().stop();
    }

    ServerPlayer activeFollowGuardian(ServerLevel level) {
        var player = walkingGuardian;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isFakePlayer()
                || player.serverLevel() != level || level.getServer().getPlayerList().getPlayer(player.getUUID()) != player
                || !FamilyPlanning.canCare(player, getUUID()) || !CradleAccess.allowed(player, player.blockPosition())) return null;
        BlockPos origin = blockPosition();
        boolean canLeave = level.hasChunkAt(origin) || getRemovalReason() != RemovalReason.UNLOADED_TO_CHUNK
            ? CradleAccess.allowed(player, origin) : CradleAccess.allowedUnloadedOrigin(player, origin);
        return canLeave ? player : null;
    }

    boolean needsFollowCatchUp(ServerPlayer player) {
        double gap = distanceToSqr(player);
        return followLadder == null && (gap > FOLLOW_RADIUS * FOLLOW_RADIUS
            || gap > 64 && followBlockedSince >= 0 && tickCount - followBlockedSince >= 60);
    }

    boolean canResumeEscort() {
        return !isPassenger() && tickCount >= threatenedUntil && getHealth() > RETREAT_HEALTH && getTarget() == null;
    }

    private void stopFollowing() {
        walkingGuardian = null;
        followBlockedSince = -1;
        followLadder = null;
        jumpLanding = null;
        if (home != null) restrictTo(home, WALK_RADIUS);
    }

    void requestReturn() {
        finishErrand();
        stopFollowing();
        returnRequested = true;
        stayHome = true;
        getNavigation().stop();
    }

    boolean outsideHomeRange() {
        return home == null || !atHomeRange(blockPosition(), WALK_RADIUS + 3);
    }

    private boolean atHomeRange(BlockPos pos, int radius) {
        return FamilyHome.within(cradle == null ? home : cradle, pos, radius);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new GroundPathNavigation(this, level) {
            @Override
            protected PathFinder createPathFinder(int maximumNodes) {
                nodeEvaluator = new WalkNodeEvaluator() {
                    @Override
                    public PathType getPathTypeOfMob(PathfindingContext context, int x, int y, int z, Mob mob) {
                        var pos = new BlockPos(x, y, z);
                        if (home != null && level instanceof ServerLevel server
                                && !reachableGround(server, pos)) return PathType.BLOCKED;
                        return super.getPathTypeOfMob(context, x, y, z, mob);
                    }
                };
                return new PathFinder(nodeEvaluator, maximumNodes);
            }
        };
    }

    private boolean isBedtime() {
        long time = Math.floorMod(level().getDayTime(), FamilyTimeline.DAY_TICKS);
        return time >= 13000 && time < 23000;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (home != null && !FamilyChildVoyage.manages(this) && level() instanceof ServerLevel server) {
            if (tickCount % 20 == 0) watchForZombies(server);
            if (walkingGuardian != null) {
                ServerPlayer guardian = activeFollowGuardian(server);
                if (guardian == null) requestReturn();
                else if (tracksGuardian(guardian)) {
                    getLookControl().setLookAt(guardian, 12F, 10F);
                }
                if (guardian != null && getTarget() == null
                        && (moveOnFollowLadder(server, guardian) || moveOnFollowJump(server, guardian))) return;
            }
            tickBrain(this);
        }
    }

    private boolean tracksGuardian(ServerPlayer player) {
        return player != null && getTarget() == null && player.position().subtract(position()).horizontalDistanceSqr() > 0.25;
    }

    private boolean moveOnFollowLadder(ServerLevel level, ServerPlayer player) {
        if (followLadder == null) return false;
        var route = followLadder;
        BlockPos here = blockPosition();
        if (here.equals(route.exit()) || !CradleAccess.allowed(player, route.exit())
                || player.blockPosition().distSqr(route.exit()) > 25) {
            followLadder = null;
            return false;
        }
        boolean exiting = getY() >= route.exit().getY();
        BlockPos rung = exiting ? new BlockPos(route.foot().getX(), route.exit().getY() - 1, route.foot().getZ()) : here;
        boolean climbing = here.getX() == route.foot().getX() && here.getZ() == route.foot().getZ();
        if (climbing && (!usableRung(level, player, rung)
                || !exiting && !CradleAccess.allowed(player, rung.above()))) {
            followLadder = null;
            return false;
        }
        Vec3 target = Vec3.atBottomCenterOf(exiting ? route.exit() : route.foot());
        Vec3 offset = target.subtract(position());
        if (!climbing && (here.getY() != route.foot().getY() || offset.horizontalDistanceSqr() > 1.7
                || !walkableGround(level, here) || !usableRung(level, player, route.foot()))) return false;
        getNavigation().stop();
        followBlockedSince = -1;
        double rise = climbing ? exiting ? 0.08 : 0.18 : getDeltaMovement().y;
        setDeltaMovement(Math.clamp(offset.x * 0.36, -0.16, 0.16), rise, Math.clamp(offset.z * 0.36, -0.16, 0.16));
        return true;
    }

    private LadderRoute findFollowLadder(ServerLevel level, ServerPlayer player) {
        if (player.getY() - getY() < 1.5 || player.getY() - getY() > FOLLOW_CLIMB_HEIGHT + 1) return null;
        for (BlockPos base : BlockPos.withinManhattan(blockPosition(), 4, 0, 4)) {
            if (!usableRung(level, player, base) || !walkableGround(level, base)) continue;
            BlockPos top = base.above();
            while (top.getY() - base.getY() <= FOLLOW_CLIMB_HEIGHT && usableRung(level, player, top)) top = top.above();
            if (!level.getBlockState(top).getCollisionShape(level, top).isEmpty()
                    || !dryAndSafe(level.getBlockState(top)) || !CradleAccess.allowed(player, top)) continue;
            BlockPos exit = null;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos candidate = top.relative(direction);
                if (candidate.distSqr(player.blockPosition()) <= 25
                        && (exit == null || candidate.distSqr(player.blockPosition()) < exit.distSqr(player.blockPosition()))
                        && safeFamilyGround(level, candidate) && CradleAccess.allowed(player, candidate)) exit = candidate;
            }
            if (exit != null) return new LadderRoute(base.immutable(), exit);
        }
        return null;
    }

    private static boolean usableRung(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!CradleAccess.allowed(player, pos)) return false;
        var state = level.getBlockState(pos);
        return state.is(Blocks.LADDER) && dryAndSafe(state);
    }

    private boolean tryFollowJump(ServerLevel level, ServerPlayer player) {
        if (!onGround() || player.getY() - getY() < 0.75) return false;
        BlockPos goal = player.blockPosition();
        for (BlockPos approach : BlockPos.withinManhattan(blockPosition(), 3, 0, 3)) {
            if (!walkableGround(level, approach) || !CradleAccess.allowed(player, approach)
                    || !level.getBlockState(approach.above(2)).getCollisionShape(level, approach.above(2)).isEmpty()) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos landing = approach.relative(direction).above();
                if (landing.distSqr(goal) >= approach.distSqr(goal) || !safeFamilyGround(level, landing)
                        || !CradleAccess.allowed(player, landing)) continue;
                if (!approach.equals(blockPosition())) {
                    if (moveSafely(level, approach, 1.20)) return true;
                    continue;
                }
                getNavigation().stop();
                jumpLanding = landing;
                jumpUntil = tickCount + 20;
                jumpFromGround();
                return moveOnFollowJump(level, player);
            }
        }
        return false;
    }

    private boolean moveOnFollowJump(ServerLevel level, ServerPlayer player) {
        if (jumpLanding == null) return false;
        if (tickCount >= jumpUntil || onGround() && getY() >= jumpLanding.getY()
                || !safeFamilyGround(level, jumpLanding) || !CradleAccess.allowed(player, jumpLanding)) {
            jumpLanding = null;
            return false;
        }
        Vec3 offset = Vec3.atBottomCenterOf(jumpLanding).subtract(position());
        setDeltaMovement(Math.clamp(offset.x * 0.32, -0.22, 0.22), getDeltaMovement().y,
            Math.clamp(offset.z * 0.32, -0.22, 0.22));
        return true;
    }

    private void watchForZombies(ServerLevel server) {
        var threat = server.getEntitiesOfClass(Zombie.class, getBoundingBox().inflate(6), zombie ->
                (zombie.getType() == EntityType.ZOMBIE || zombie.getType() == EntityType.HUSK)
                    && zombie.isAlive() && distanceToSqr(zombie) <= 36 && !zombie.isAlliedTo(this)
                    && (zombie.getTarget() == this || zombie.getTarget() == null && zombie.getSensing().hasLineOfSight(this)))
            .stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (threat == null) return;
        if (threat.getTarget() == null) threat.setTarget(this);
        if (threat.getTarget() == this) markThreat();
    }

    private void markThreat() {
        threatenedUntil = tickCount + 100;
        if (!stayHome && !readyToDefend()) requestReturn();
        if (tickCount >= nextDangerNotice) {
            nextDangerNotice = tickCount + 400;
            FamilyPlanning.warnGuardians(this);
        }
    }

    @Override protected Brain.Provider<FamilyChild> brainProvider() { return new SmartBrainProvider<>(this); }
    @Override protected Brain<?> makeBrain(Dynamic<?> data) { return brainProvider().makeBrain(data); }
    @Override @SuppressWarnings("unchecked") public Brain<FamilyChild> getBrain() { return (Brain<FamilyChild>) super.getBrain(); }
    @Override public List<? extends ExtendedSensor<? extends FamilyChild>> getSensors() { return FamilyChildBrain.sensors(); }
    @Override public BrainActivityGroup<FamilyChild> getCoreTasks() { return FamilyChildBrain.core(); }
    @Override public BrainActivityGroup<FamilyChild> getIdleTasks() { return FamilyChildBrain.idle(); }
    @Override public BrainActivityGroup<FamilyChild> getFightTasks() { return FamilyChildBrain.fight(); }

    @Override
    public LivingEntity getTarget() {
        return getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
    }

    @Override
    public void setTarget(LivingEntity target) {
        if (canDefendAgainst(target)) getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        else getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
    }

    boolean readyToDefend() {
        return home != null && !isSleeping() && !isPassenger() && !FamilyChildVoyage.manages(this)
            && guard && getHealth() > RETREAT_HEALTH && ChildEquipment.weapon(getMainHandItem());
    }

    boolean canDefendAgainst(LivingEntity candidate) {
        if (!readyToDefend() || !(candidate instanceof Monster enemy) || enemy instanceof Creeper
                || enemy.getType() == EntityType.WITHER || !enemy.isAlive() || enemy.level() != level()
                || !atHomeRange(enemy.blockPosition(), WALK_RADIUS) || distanceToSqr(enemy) > 8 * 8
                || !getSensing().hasLineOfSight(enemy)) return false;
        LivingEntity threatened = enemy.getTarget();
        return threatened == this || enemy == getLastHurtByMob()
            || threatened instanceof ServerPlayer caregiver && FamilyPlanning.canCare(caregiver, getUUID());
    }

    void defend() {
        var target = getTarget();
        if (!canDefendAgainst(target) || !(level() instanceof ServerLevel server)) {
            setTarget(null);
            getNavigation().stop();
            return;
        }
        getLookControl().setLookAt(target, 35, 30);
        if (distanceToSqr(target) > 4) {
            moveSafely(server, target.blockPosition(), 1.08);
        } else {
            getNavigation().stop();
            if (tickCount >= nextHit) {
                nextHit = tickCount + 18;
                swing(InteractionHand.MAIN_HAND);
                if (doHurtTarget(target)) {
                    getMainHandItem().hurtAndBreak(1, this, EquipmentSlot.MAINHAND);
                    FamilyPlanning.saveChildGear(this);
                }
            }
        }
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        return target instanceof LivingEntity enemy && canDefendAgainst(enemy) && super.doHurtTarget(enemy);
    }

    void recover() {
        if (getHealth() < getMaxHealth() && tickCount >= nextMeal && !provisions.isEmpty()) {
            var food = provisions.get(DataComponents.FOOD);
            if (food != null && getHealth() <= getMaxHealth() - 2F && ChildEquipment.food(provisions)) {
                nextMeal = tickCount + 80;
                provisions.shrink(1);
                heal(Math.min(6F, 2F + food.nutrition() * 0.5F));
                FamilyPlanning.saveChildGear(this);
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(source.getEntity() instanceof Monster)) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && isAlive()) {
            nextMeal = tickCount + 35;
            markThreat();
            if (getHealth() <= RETREAT_HEALTH) {
                setTarget(null);
                getNavigation().stop();
            }
            FamilyPlanning.saveChildGear(this);
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        boolean before = dead;
        super.die(source);
        if (!before && dead && level() instanceof ServerLevel server) FamilyPlanning.childDefeated(this, server);
    }

    @Override
    protected void dropEquipment() {
        // The family ledger retains equipment during recovery.
    }

    @Override
    protected void hurtArmor(DamageSource source, float amount) {
        if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            int wear = Math.max(1, (int) (amount / 4F));
            for (EquipmentSlot slot : ChildEquipment.ARMOR) getItemBySlot(slot).hurtAndBreak(wear, this, slot);
        }
    }

    void homeRoutine() {
        if (!(level() instanceof ServerLevel server) || home == null) return;
        if (isPassenger()) {
            getNavigation().stop();
            return;
        }
        if (tickCount < threatenedUntil) {
            playingUntil = 0;
            finishErrand();
            if (travelShelter != null && distanceToSqr(travelShelter.getCenter()) <= 24 * 24
                    && moveSafely(server, travelShelter, 1.35)) return;
            if (walkingGuardian != null && walkingGuardian.level() == server
                    && walkableGround(server, walkingGuardian.blockPosition())) {
                moveSafely(server, walkingGuardian.blockPosition(), 1.35);
            } else if (safeFamilyGround(server, home)) moveSafely(server, home, 1.2);
            return;
        }
        if (transitApproach != null && tickCount < approachUntil) {
            if (distanceToSqr(transitApproach.getBottomCenter()) > 1.2) moveSafely(server, transitApproach, 1.25);
            return;
        }
        if (walkingGuardian != null) {
            ServerPlayer player = activeFollowGuardian(server);
            if (player == null) requestReturn();
            else {
                double gap = distanceToSqr(player);
                if (followLadder == null) followLadder = findFollowLadder(server, player);
                if (followLadder != null) {
                    if (moveOnFollowLadder(server, player) || followLadder != null && moveSafely(server, followLadder.foot(), 1.15)) return;
                    followLadder = null;
                }
                if (gap > 5 && (moveSafely(server, player.blockPosition(), gap > 64 ? 1.65 : 1.30) || tryFollowJump(server, player))) {
                    followBlockedSince = -1;
                } else {
                    getNavigation().stop();
                    if (gap <= 64) followBlockedSince = -1;
                    else if (followBlockedSince < 0) followBlockedSince = tickCount;
                }
                return;
            }
        }
        if (isBedtime() && tickCount >= threatenedUntil) {
            sleepRoutine(server);
            return;
        }
        if (isSleeping()) stopSleeping();
        if (errandGoal != null) {
            ServerPlayer author = server.getServer().getPlayerList().getPlayer(errandOwner);
            if (!canRunErrand() || author == null || author.serverLevel() != server
                    || !FamilyPlanning.canCare(author, getUUID()) || !CradleAccess.allowed(author, errandGoal)) {
                finishErrand();
            } else {
                if (getNavigation().isDone() && blockPosition().distSqr(errandGoal) > 1) moveSafely(server, errandGoal, 0.88);
                return;
            }
        }
        if (isBedtime() || stayHome || returnRequested) {
            returnRequested = home.distSqr(blockPosition()) > 1;
            if (returnRequested) moveSafely(server, home, 1.0);
            else {
                getNavigation().stop();
                if (!isBedtime() && tickCount >= threatenedUntil) inviteToPlay(server);
            }
            return;
        }
        inviteToPlay(server);
        if (tickCount < playingUntil) return;
        if (getNavigation().isDone() && getRandom().nextInt(8) == 0) {
            boolean indoors = server.isRaining() || Math.floorMod(server.getDayTime(), FamilyTimeline.DAY_TICKS) >= 8000;
            BlockPos spot = station(indoors ? Place.PLAY : Place.YARD);
            if (spot == null) spot = station(indoors ? Place.YARD : Place.PLAY);
            if (spot != null && moveSafely(server, spot, 0.75)) return;
            BlockPos destination = home.offset(getRandom().nextInt(11) - 5, 0, getRandom().nextInt(11) - 5);
            if (atHomeRange(destination, PLAY_RADIUS)) moveSafely(server, destination, 0.75);
        }
    }

    private BlockPos station(Place place) {
        return accessGuardian == null || accessGuardian.level() != level() || cradle == null ? null
            : FamilyHome.usable(accessGuardian, cradle, place, places.get(place));
    }

    private void sleepRoutine(ServerLevel server) {
        finishErrand();
        BlockPos bed = station(Place.BED);
        if (isSleeping()) {
            if (getSleepingPos().filter(pos -> pos.equals(bed)).isPresent()) return;
            stopSleeping();
        }
        if (bed != null && !server.getBlockState(bed).getValue(BedBlock.OCCUPIED)) {
            if (bed.getY() == getBlockY() && bed.distManhattan(blockPosition()) == 1) {
                getNavigation().stop();
                startSleeping(bed);
                return;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (moveSafely(server, bed.relative(direction), 0.9)) return;
            }
        }
        if (home.distSqr(blockPosition()) > 1) moveSafely(server, home, 0.9);
        else getNavigation().stop();
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!level().isClientSide && isSleeping()) stopSleeping();
        super.remove(reason);
    }

    private void inviteToPlay(ServerLevel server) {
        if (tickCount < nextPlayInvite || getHealth() <= RETREAT_HEALTH) return;
        nextPlayInvite = tickCount + 100;
        var guest = server.players().stream().filter(player -> !player.isSpectator() && distanceToSqr(player) <= 25
                && FamilyPlanning.canCare(player, getUUID()) && getSensing().hasLineOfSight(player))
            .min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (guest == null || !FamilyPlanning.inviteToPlay(guest, this)) return;
        nextPlayInvite = tickCount + 2400;
        getLookControl().setLookAt(guest, 35, 30);
    }

    private boolean moveSafely(ServerLevel level, BlockPos destination, double speed) {
        if (!reachableGround(level, destination)) return false;
        var navigation = getNavigation();
        var activePath = destination.equals(navigation.getTargetPos()) && !navigation.isDone() ? navigation.getPath() : null;
        var path = activePath == null ? navigation.createPath(destination, 0) : activePath;
        if (path == null || !path.canReach()) return false;
        BlockPos previous = blockPosition();
        for (int index = path.getNextNodeIndex(); index < path.getNodeCount(); index++) {
            var step = path.getNode(index).asBlockPos();
            if (!reachableGround(level, step) || previous.getY() - step.getY() > 1) {
                if (activePath != null) navigation.stop();
                return false;
            }
            previous = step;
        }
        if (activePath == null) return navigation.moveTo(path, speed);
        navigation.setSpeedModifier(speed);
        return true;
    }

    private boolean reachableGround(ServerLevel level, BlockPos pos) {
        if (walkingGuardian != null) {
            return walkingGuardian.serverLevel() == level && walkableGround(level, pos) && CradleAccess.allowed(walkingGuardian, pos);
        }
        return atHomeRange(pos, WALK_RADIUS) && safeFamilyGround(level, pos) && (accessGuardian == null || accessGuardian.level() == level
            && CradleAccess.allowed(accessGuardian, pos));
    }

    private static boolean walkableGround(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var feet = level.getBlockState(pos);
        var head = level.getBlockState(pos.above());
        var floor = level.getBlockState(pos.below());
        if (!dryAndSafe(feet) || !dryAndSafe(head) || !dryAndSafe(floor)
                || !head.is(Blocks.LADDER) && !head.getCollisionShape(level, pos.above()).isEmpty()) return false;
        // The vanilla walker verifies collision and rise on dry partial blocks.
        if (feet.is(BlockTags.STAIRS) || feet.is(BlockTags.SLABS)) return true;
        if (feet.is(Blocks.LADDER)) return floor.isFaceSturdy(level, pos.below(), Direction.UP);
        return walkableCover(feet, feet.getCollisionShape(level, pos)) && (floor.is(BlockTags.STAIRS) || floor.is(BlockTags.SLABS)
                || floor.isFaceSturdy(level, pos.below(), Direction.UP));
    }

    static boolean safeGround(ServerLevel level, BlockPos pos) {
        return flatGround(level, pos, false);
    }

    static boolean safeFamilyGround(ServerLevel level, BlockPos pos) {
        return flatGround(level, pos, true);
    }

    private static boolean flatGround(ServerLevel level, BlockPos pos, boolean allowCarpet) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var feet = level.getBlockState(pos);
        var head = level.getBlockState(pos.above());
        var floor = level.getBlockState(pos.below());
        var cover = feet.getCollisionShape(level, pos);
        return (allowCarpet ? walkableCover(feet, cover) : cover.isEmpty()) && head.getCollisionShape(level, pos.above()).isEmpty()
            && floor.isFaceSturdy(level, pos.below(), Direction.UP) && dryAndSafe(feet) && dryAndSafe(head) && dryAndSafe(floor);
    }

    private static boolean walkableCover(BlockState state, VoxelShape shape) {
        return shape.isEmpty() || (state.is(BlockTags.WOOL_CARPETS) || state.is(Blocks.SNOW)) && shape.max(Direction.Axis.Y) <= 0.125;
    }

    static Vec3 standingPoint(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return Vec3.atBottomCenterOf(pos).add(0, shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y), 0);
    }

    private static boolean dryAndSafe(BlockState state) {
        return state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE)
            && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CACTUS) && !state.is(Blocks.CAMPFIRE)
            && !state.is(Blocks.SOUL_CAMPFIRE) && !state.is(Blocks.POWDER_SNOW) && !state.is(Blocks.SWEET_BERRY_BUSH)
            && !state.is(Blocks.WITHER_ROSE);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer caregiver) FamilyPlanning.atChild(caregiver, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level source, Level destination) {
        return false;
    }
}
