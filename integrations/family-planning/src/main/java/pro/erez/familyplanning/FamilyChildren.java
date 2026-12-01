package pro.erez.familyplanning;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pro.erez.familyplanning.FamilyChild.FollowResult;
import pro.erez.familyplanning.FamilyLedger.Child;
import pro.erez.familyplanning.FamilyLedger.Home;
import pro.erez.familyplanning.FamilyLedger.Travel;
import pro.erez.familyplanning.FamilyHome.Place;

final class FamilyChildren {
    static final int UPDATE_INTERVAL = 20;
    private static final int CARE_RADIUS = 16;
    private static final int CALL_RADIUS = 3;
    private static final DeferredRegister<EntityType<?>> TYPES =
        DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, FamilyPlanning.ID);
    static final DeferredHolder<EntityType<?>, EntityType<FamilyChild>> CHILD = TYPES.register("child", () ->
        EntityType.Builder.of(FamilyChild::new, MobCategory.MISC).sized(0.45F, 1.12F).clientTrackingRange(5)
            .noSave().noSummon().build("erez_family_planning:child"));

    private record Live(Home home, FamilyChild entity) {}
    private record Present(Home home, ServerLevel level, ServerPlayer caregiver) {}
    private final Map<UUID, Live> children = new HashMap<>();
    private final Set<UUID> unavailableGear = new HashSet<>();

    static void register(IEventBus bus) {
        FamilyChildBrain.register(bus);
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(CHILD.get(), FamilyChild.attributes().build()));
    }

    void tick(MinecraftServer server, FamilyLedger ledger) {
        long now = server.overworld().getGameTime();
        for (var entry : ledger.travelEntries().entrySet()) {
            tickTravel(server, ledger, entry.getKey(), entry.getValue());
        }
        var nearby = new HashMap<UUID, Present>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || player.isFakePlayer()) continue;
            for (Child child : ledger.childrenFor(player.getUUID())) {
                if (!child.canCare(player.getUUID()) || child.recoverUntil() > now || nearby.containsKey(child.id())
                        || ledger.travel(child.id()) != null) continue;
                Home home = child.home();
                ServerLevel level = player.serverLevel();
                if (home == null || !level.dimension().location().toString().equals(home.dimension())) continue;
                BlockPos pos = BlockPos.of(home.position());
                if (player.distanceToSqr(pos.getCenter()) <= CARE_RADIUS * CARE_RADIUS && CradleAccess.allowed(player, pos)
                        && home.nonce().equals(FamilyCradle.nonce(level, pos))) {
                    nearby.put(child.id(), new Present(home, level, player));
                    ledger.growChild(child, UPDATE_INTERVAL);
                }
            }
        }
        children.entrySet().removeIf(entry -> {
            if (ledger.travel(entry.getKey()) != null) return false;
            Live live = entry.getValue();
            FamilyChild entity = live.entity();
            Present local = nearby.get(entry.getKey());
            if (FamilyChildVoyage.manages(entity)) {
                if (FamilyChildVoyage.keepAway(entity)) return false;
                FamilyChildVoyage.clear(entity);
                entity.discard();
                return true;
            }
            Child record = ledger.child(entry.getKey());
            if (record != null && record.canWalk() && record.recoverUntil() <= now && live.home().equals(record.home())
                    && entity.level() instanceof ServerLevel level) {
                if (entity.follows() != null) {
                    ServerPlayer guardian = entity.activeFollowGuardian(level);
                    if (guardian != null && matchesLoadedCradle(level, live.home())) {
                        if (entity.isAlive()) {
                            if (entity.needsFollowCatchUp(guardian)) callToGuardian(record, guardian);
                            if (local == null) synchronize(live, guardian, record);
                            return false;
                        }
                        if (entity.getRemovalReason() == RemovalReason.UNLOADED_TO_CHUNK) {
                            ledger.progressGear(record.id(), entity.saveGear());
                            FollowResult result = callToGuardian(ledger.child(record.id()), guardian);
                            if (result == FollowResult.ACCEPTED || result == FollowResult.UNSAFE) return false;
                        }
                    }
                    entity.requestReturn();
                }
                if (entity.isAlive()) {
                    if (local != null && level == local.level() && !entity.outsideHomeRange()) return false;
                    ledger.progressGear(record.id(), entity.saveGear());
                }
            }
            // An away projection retires to the ledger. Home can materialize the same UUID when a guardian arrives.
            entity.discard();
            return true;
        });
        nearby.forEach((id, present) -> {
            Child child = ledger.child(id);
            if (!child.canWalk() || ledger.travel(id) != null) return;
            var live = children.get(id);
            if (live == null) {
                if (unavailableGear.contains(id)) return;
                FamilyChild entity = spawn(present, child);
                if (entity == null) return;
                live = new Live(present.home(), entity);
                children.put(id, live);
                ledger.progressRecoveryComplete(child);
            }
            if (!live.entity().isAlive()) return;
            live.entity().resolveHomeStand(present.caregiver(), BlockPos.of(present.home().position()));
            synchronize(live, present.caregiver(), child);
        });
    }

    private void tickTravel(MinecraftServer server, FamilyLedger ledger, UUID id, Travel saved) {
        Child record = ledger.child(id);
        if (record == null || !record.canWalk() || record.recoverUntil() != 0) {
            refresh(id);
            ledger.progressTravel(id, null);
            return;
        }
        if (saved.leader() != null && !record.canCare(saved.leader())) {
            saved = saved.waiting();
            ledger.progressTravel(id, saved);
        }
        var indexed = children.get(id);
        FamilyChild child = indexed == null ? null : indexed.entity();
        ServerPlayer leader = saved.leader() == null ? null : server.getPlayerList().getPlayer(saved.leader());
        if (leader != null && (!leader.isAlive() || leader.isSpectator() || leader.isFakePlayer())) leader = null;
        if (saved.ride() != null) {
            tickRide(server, ledger, record, saved, child, leader);
            return;
        }
        if (child != null && FamilyChildVoyage.manages(child)) {
            if (FamilyChildVoyage.aboard(child) && FamilyChildVoyage.keepAway(child)) return;
            if (child.isPassenger()) {
                retire(ledger, id, child);
                child = null;
            } else {
                FamilyChildVoyage.clear(child);
            }
        }
        if (child != null && child.isPassenger()) return;
        if (child != null && !child.isAlive()) {
            if (child.getRemovalReason() == RemovalReason.UNLOADED_TO_CHUNK) ledger.progressGear(id, child.saveGear());
            refresh(id);
            child = null;
        }
        var checkpoint = BlockPos.of(saved.position());
        var origin = travelLevel(server, saved);
        if (leader != null && FamilyTransit.available()) {
            var vehicle = FamilyTransit.vehicle(leader);
            if (vehicle != null) {
                if (child != null && child.isAlive()) {
                    var departure = FamilyTransit.departure(child, leader, vehicle);
                    if (departure != null && FamilyTransit.mount(child, vehicle, departure.ride())) {
                        ledger.progressTravel(id, at(child, saved, departure.stop().position())
                            .transit(departure.ride(), departure.stop().name()));
                        return;
                    }
                }
                var stop = FamilyTransit.stop(vehicle, id, leader.position());
                if (stop != null) {
                    ledger.progressTravel(id, saved.transit(null, stop.name()));
                    return;
                }
                ledger.progressTravel(id, saved.waiting());
                if (child != null) child.requestReturn();
                return;
            }
            if (saved.stop() != null) {
                if (origin != leader.level() || leader.distanceToSqr(checkpoint.getCenter()) > CARE_RADIUS * CARE_RADIUS) {
                    saved = saved.waiting();
                    ledger.progressTravel(id, saved);
                    if (child != null) child.requestReturn();
                    return;
                }
                ledger.progressTravel(id, saved = saved.transit(null, null));
            }
        }
        if (leader != null && origin != null && CradleAccess.allowedUnloadedOrigin(leader, origin, checkpoint)) {
            if (child == null || (child.canResumeEscort() && (child.level() != leader.level() || child.needsFollowCatchUp(leader)))) {
                if (child != null) ledger.progressGear(id, child.saveGear());
                if (callToGuardian(ledger.child(id), leader, true) == FollowResult.ACCEPTED) {
                    FamilyChild present = live(id);
                    ledger.progressTravel(id, at(present, saved, present.blockPosition()));
                    return;
                }
            } else if (child.level() == leader.level() && CradleAccess.allowed(leader, child.blockPosition())
                    && CradleAccess.allowed(leader, leader.blockPosition())) {
                if (child.canResumeEscort() && !leader.getUUID().equals(child.follows())) child.follow(leader);
                BlockPos pos = child.blockPosition();
                if (child.canResumeEscort() && FamilyChild.safeFamilyGround(leader.serverLevel(), pos)) {
                    saved = at(child, saved, pos);
                    ledger.progressTravel(id, saved);
                }
                synchronizeTravel(child, leader, record, BlockPos.of(saved.position()), saved);
                if (child.distanceToSqr(leader) <= CARE_RADIUS * CARE_RADIUS) ledger.growChild(ledger.child(id), UPDATE_INTERVAL);
                return;
            }
        }
        ServerPlayer observer = observerAt(record, origin, checkpoint);
        if (child != null && (observer == null || child.level() != origin
                || child.distanceToSqr(checkpoint.getCenter()) > (saved.roaming() ? FamilyChild.WALK_RADIUS * FamilyChild.WALK_RADIUS : 3 * 3))) {
            retire(ledger, id, child);
            child = null;
        }
        if (observer == null) return;
        if (child == null) {
            record = ledger.child(id);
            child = spawnAtCheckpoint(record, observer, checkpoint);
            if (child == null) return;
            checkpoint = child.blockPosition();
            if (!saved.roaming() && saved.stop() == null) ledger.progressTravel(id, at(child, saved, checkpoint));
        }
        if (child.follows() != null) child.requestReturn();
        synchronizeTravel(child, observer, record, checkpoint, saved);
        if (saved.roaming() && !child.isRoaming()) child.roamHere();
        ledger.growChild(ledger.child(id), UPDATE_INTERVAL);
    }

    private void tickRide(MinecraftServer server, FamilyLedger ledger, Child record, Travel saved,
                          FamilyChild child, ServerPlayer leader) {
        UUID id = record.id();
        var level = travelLevel(server, saved);
        if (level == null) return;
        var ride = saved.ride();
        var vehicle = FamilyTransit.locate(level, ride);
        var anchor = BlockPos.of(saved.position());
        if (vehicle == null || !vehicle.isAlive()) {
            if (FamilyTransit.trainExists(ride) || server.getTickCount() < 200 || observerAt(record, level, anchor) == null) return;
            if (child != null) retire(ledger, id, child);
            ledger.progressTravel(id, saved.waiting().transit(null, saved.stop()));
            return;
        }
        if (child == null || !child.isAlive()) {
            if (child != null) refresh(id);
            if (unavailableGear.contains(id) || level.getEntity(id) != null) return;
            child = CHILD.get().create(level);
            if (child == null || !initializeProjection(child, record, anchor)) return;
            child.moveTo(vehicle.getX(), vehicle.getY(), vehicle.getZ(), vehicle.getYRot(), 0);
            if (!level.addFreshEntity(child)) return;
            children.put(id, new Live(record.home(), child));
        }
        var stop = FamilyTransit.stop(vehicle, id, child.position());
        if (stop != null && !FamilyTransit.withLeader(vehicle, leader)) {
            if (leader != null && leader.serverLevel() == level && leader.distanceToSqr(stop.position().getCenter()) < 64
                    && CradleAccess.allowed(leader, stop.position())) {
                leaveRide(ledger, child, saved, stop, leader);
            } else if (leader == null || leader.serverLevel() != level) {
                var observer = observerAt(record, level, stop.position());
                if (observer != null) leaveRide(ledger, child, saved, stop, null);
                else {
                    retire(ledger, id, child);
                    ledger.progressTravel(id, at(child, saved.waiting(), stop.position()).transit(null, stop.name()));
                }
            } else leaveRide(ledger, child, saved, stop, null);
            return;
        }
        if (stop != null && (leader == null || CradleAccess.allowed(leader, stop.position()))) {
            saved = at(child, saved, stop.position()).transit(ride, stop.name());
            ledger.progressTravel(id, saved);
        }
        if (!FamilyTransit.validPassenger(child, vehicle) && !FamilyTransit.mount(child, vehicle, ride)) {
            retire(ledger, id, child);
            ledger.progressTravel(id, saved.waiting().transit(null, saved.stop()));
        }
    }

    private static void leaveRide(FamilyLedger ledger, FamilyChild child, Travel saved, FamilyTransit.Stop stop, ServerPlayer leader) {
        var level = (ServerLevel) child.level();
        var point = FamilyChild.standingPoint(level, stop.position());
        var shape = child.getDimensions(child.getPose()).makeBoundingBox(point);
        if (!level.noCollision(child, shape)) return;
        child.stopRiding();
        child.setLiftCell(-1);
        child.moveTo(point.x, point.y, point.z, child.getYRot(), 0);
        child.setHome(stop.position());
        if (leader == null) child.requestReturn();
        else child.follow(leader);
        ledger.progressTravel(child.getUUID(), at(child, saved.leader(leader == null ? null : leader.getUUID()), stop.position())
            .transit(null, leader == null ? stop.name() : null));
    }

    private static Travel at(FamilyChild child, Travel travel, BlockPos position) {
        return travel.at(child.level().dimension().location().toString(), position);
    }

    static Travel travelAt(FamilyChild child, UUID leader) {
        return new Travel(child.level().dimension().location().toString(), child.blockPosition().asLong(), leader);
    }

    private static ServerLevel travelLevel(MinecraftServer server, Travel travel) {
        var dimension = ResourceLocation.tryParse(travel.dimension());
        return dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    private static ServerPlayer observerAt(Child record, ServerLevel level, BlockPos pos) {
        if (level == null) return null;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isFakePlayer() || !record.canCare(player.getUUID())
                    || player.distanceToSqr(pos.getCenter()) > CARE_RADIUS * CARE_RADIUS || !CradleAccess.allowed(player, pos)) continue;
            return player;
        }
        return null;
    }

    private FamilyChild spawnAtCheckpoint(Child record, ServerPlayer observer, BlockPos pos) {
        var level = observer.serverLevel();
        if (unavailableGear.contains(record.id()) || level.getEntity(record.id()) != null) return null;
        FamilyChild child = CHILD.get().create(level);
        if (child == null || !initializeProjection(child, record, pos)) return null;
        for (BlockPos candidate : BlockPos.withinManhattan(pos, 3, 1, 3)) {
            if (!FamilyChild.safeFamilyGround(level, candidate) || !CradleAccess.allowed(observer, candidate)) continue;
            Vec3 point = FamilyChild.standingPoint(level, candidate);
            child.moveTo(point.x, point.y, point.z, observer.getYRot(), 0);
            if (!level.noCollision(child) || child.getBoundingBox().intersects(observer.getBoundingBox())) continue;
            child.requestReturn();
            synchronizeTravel(child, observer, record, candidate, null);
            if (!level.addFreshEntity(child)) return null;
            children.put(record.id(), new Live(record.home(), child));
            return child;
        }
        return null;
    }

    private static void synchronizeTravel(FamilyChild child, ServerPlayer guardian, Child record, BlockPos anchor, Travel travel) {
        child.setHome(anchor);
        Home home = record.home();
        boolean homeArea = home != null && home.dimension().equals(child.level().dimension().location().toString())
            && FamilyHome.within(BlockPos.of(home.position()), anchor, FamilyChild.WALK_RADIUS);
        child.setHouse(guardian, anchor, homeArea ? record.places() : FamilyHome.EMPTY, record.activeAge());
        child.setTravelShelter(travel == null || travel.shelter() == null ? null : BlockPos.of(travel.shelter()));
        var name = FamilyPlanning.childName(record);
        if (!name.equals(child.getCustomName())) child.setCustomName(name);
    }

    private void retire(FamilyLedger ledger, UUID id, FamilyChild child) {
        if (child.isAlive()) ledger.progressGear(id, child.saveGear());
        refresh(id);
    }

    private static void synchronize(Live live, ServerPlayer guardian, Child record) {
        FamilyChild entity = live.entity();
        entity.setHouse(guardian, BlockPos.of(live.home().position()), record.places(), record.activeAge());
        var name = FamilyPlanning.childName(record);
        if (!name.equals(entity.getCustomName())) entity.setCustomName(name);
    }

    private static boolean matchesLoadedCradle(ServerLevel level, Home home) {
        var pos = BlockPos.of(home.position());
        return !level.hasChunkAt(pos) || home.nonce().equals(FamilyCradle.nonce(level, pos));
    }

    private FamilyChild spawn(Present present, Child record) {
        ServerLevel level = present.level();
        BlockPos cradle = BlockPos.of(present.home().position());
        for (BlockPos pos : BlockPos.withinManhattan(cradle, 3, 1, 3)) {
            if (pos.equals(cradle) || !CradleAccess.allowed(present.caregiver(), pos) || !FamilyChild.safeFamilyGround(level, pos)) continue;
            FamilyChild child = CHILD.get().create(level);
            if (child == null) return null;
            Vec3 point = FamilyChild.standingPoint(level, pos);
            child.moveTo(point.x, point.y, point.z, 0F, 0F);
            if (!level.noCollision(child)) continue;
            return initializeProjection(child, record, pos) && level.addFreshEntity(child) ? child : null;
        }
        return null;
    }

    private boolean initializeProjection(FamilyChild child, Child profile, BlockPos home) {
        child.setUUID(profile.id());
        child.setSkin(profile.skin());
        child.setHome(home);
        child.setCustomNameVisible(true);
        try {
            child.loadGear(profile.gear());
            return true;
        } catch (IllegalArgumentException invalidEquipment) {
            unavailableGear.add(profile.id());
            FamilyPlanning.reportInvalidGear(profile.id());
            return false;
        }
    }

    FamilyChild nearby(UUID id, ServerPlayer player) {
        FamilyChild child = live(id);
        return child != null && child.level() == player.serverLevel() && child.distanceToSqr(player) <= 36 ? child : null;
    }

    FamilyChild live(UUID id) {
        Live live = children.get(id);
        return live != null && live.entity().isAlive() ? live.entity() : null;
    }

    FamilyChild liveVoyage(UUID id) {
        FamilyChild child = live(id);
        return child != null && FamilyChildVoyage.manages(child) ? child : null;
    }

    FollowResult callToGuardian(Child profile, ServerPlayer actor) {
        return callToGuardian(profile, actor, false);
    }

    FollowResult callToGuardian(Child profile, ServerPlayer actor, boolean portable) {
        ServerLevel level = actor.serverLevel();
        if (!actor.isAlive() || actor.isSpectator() || actor.isFakePlayer() || !profile.canCare(actor.getUUID())
                || !profile.canWalk() || profile.recoverUntil() > level.getServer().overworld().getGameTime()) {
            return FollowResult.UNAVAILABLE;
        }
        Home home = profile.home();
        if (home == null) return FollowResult.HOME_MISSING;
        boolean cradleDimension = home.dimension().equals(level.dimension().location().toString());
        if (!portable && !cradleDimension) return FollowResult.WRONG_DIMENSION;
        if (!portable && !matchesLoadedCradle(level, home)) return FollowResult.HOME_MISSING;
        if (!CradleAccess.allowed(actor, actor.blockPosition())) return FollowResult.CLAIM_BLOCKED;
        if (actor.isPassenger() || actor.isInWaterOrBubble() || actor.isInLava()) return FollowResult.UNSAFE;

        Live indexed = children.get(profile.id());
        FamilyChild child = live(profile.id());
        if (!portable && child != null && child.level() != level) return FollowResult.WRONG_DIMENSION;
        if (child != null && (FamilyChildVoyage.aboard(child) || child.isPassenger())) return FollowResult.ABOARD;
        if (!portable && child != null && !indexed.home().equals(home)) return FollowResult.HOME_MISSING;
        if (child != null && !CradleAccess.allowed(actor, (ServerLevel) child.level(), child.blockPosition())) {
            return FollowResult.CLAIM_BLOCKED;
        }
        FamilyChild previous = child;
        boolean addProjection = child == null || child.level() != level;
        if (level.getEntity(profile.id()) != (addProjection ? null : child)) return FollowResult.UNAVAILABLE;
        BlockPos cradle = cradleDimension ? BlockPos.of(home.position()) : null;
        if (addProjection) {
            if (unavailableGear.contains(profile.id())) return FollowResult.UNAVAILABLE;
            child = CHILD.get().create(level);
            Child portableProfile = previous == null ? profile : profile.withGear(previous.saveGear());
            if (child == null || !initializeProjection(child, portableProfile, actor.blockPosition())) return FollowResult.UNAVAILABLE;
        }
        BlockPos stand = callSpot(actor, child, cradle);
        if (stand == null) return FollowResult.UNSAFE;

        Vec3 point = FamilyChild.standingPoint(level, stand);
        Vec3 towards = actor.position().subtract(point);
        float yaw = (float) (Math.toDegrees(Math.atan2(towards.z, towards.x)) - 90);
        child.follow(actor);
        child.moveTo(point.x, point.y, point.z, yaw, 0);
        child.setYHeadRot(yaw);
        child.setYBodyRot(yaw);
        child.setDeltaMovement(Vec3.ZERO);
        child.resetFallDistance();
        var projection = new Live(home, child);
        if (portable) synchronizeTravel(child, actor, profile, stand, null);
        else {
            child.setHome(cradle);
            synchronize(projection, actor, profile);
        }
        if (addProjection) {
            if (previous != null) refresh(profile.id());
            if (!level.addFreshEntity(child)) return FollowResult.UNAVAILABLE;
        }
        children.put(profile.id(), projection);
        return FollowResult.ACCEPTED;
    }

    private static BlockPos callSpot(ServerPlayer actor, FamilyChild child, BlockPos cradle) {
        ServerLevel level = actor.serverLevel();
        BlockPos origin = actor.blockPosition();
        for (BlockPos proposal : BlockPos.withinManhattan(origin, CALL_RADIUS, 1, CALL_RADIUS)) {
            if (proposal.equals(origin) || proposal.equals(cradle) || proposal.distSqr(origin) > CALL_RADIUS * CALL_RADIUS
                    || !FamilyChild.safeFamilyGround(level, proposal) || !CradleAccess.allowed(actor, proposal)) continue;
            Vec3 point = FamilyChild.standingPoint(level, proposal);
            var box = child.getBoundingBox().move(point.subtract(child.position()));
            if (!box.intersects(actor.getBoundingBox()) && level.noCollision(child, box)) return proposal.immutable();
        }
        return null;
    }

    boolean recoverToHome(Child profile, ServerPlayer actor) {
        Home home = profile.home();
        FamilyChild child = live(profile.id());
        ServerLevel level = actor.serverLevel();
        if (home == null || child == null || !profile.canCare(actor.getUUID()) || child.level() != level
                || FamilyChildVoyage.manages(child) || !home.dimension().equals(level.dimension().location().toString())) return false;
        BlockPos cradle = BlockPos.of(home.position());
        if (actor.distanceToSqr(cradle.getCenter()) > CARE_RADIUS * CARE_RADIUS || !CradleAccess.allowed(actor, cradle)
                || !home.nonce().equals(FamilyCradle.nonce(level, cradle))) return false;
        BlockPos bed = FamilyHome.usable(actor, cradle, Place.BED, profile.places().get(Place.BED));
        BlockPos safe = bed == null ? null : safeReturnSpot(actor, child, cradle, bed);
        if (safe == null) safe = safeReturnSpot(actor, child, cradle, cradle);
        if (safe == null) return false;
        Vec3 point = FamilyChild.standingPoint(level, safe);
        child.prepareVoyage();
        child.setHome(safe);
        child.moveTo(point.x, point.y, point.z, child.getYRot(), 0);
        child.setDeltaMovement(Vec3.ZERO);
        child.resetFallDistance();
        child.requestReturn();
        return true;
    }

    private BlockPos safeReturnSpot(ServerPlayer actor, FamilyChild child, BlockPos cradle, BlockPos center) {
        ServerLevel level = actor.serverLevel();
        for (BlockPos pos : BlockPos.withinManhattan(center, 3, 1, 3)) {
            if (!FamilyHome.within(cradle, pos, FamilyChild.WALK_RADIUS) || !CradleAccess.allowed(actor, pos)
                    || !FamilyChild.safeFamilyGround(level, pos)) continue;
            Vec3 point = FamilyChild.standingPoint(level, pos);
            if (level.noCollision(child, child.getBoundingBox().move(point.subtract(child.position())))) return pos.immutable();
        }
        return null;
    }

    void refresh(UUID id) {
        Live live = children.remove(id);
        if (live != null) {
            FamilyChildVoyage.clear(live.entity());
            live.entity().discard();
        }
    }

    void clear() {
        for (Live live : children.values()) {
            FamilyChildVoyage.clear(live.entity());
            live.entity().discard();
        }
        children.clear();
        unavailableGear.clear();
    }
}
