package pro.erez.familyplanning;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
        var nearby = new HashMap<UUID, Present>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || player.isFakePlayer()) continue;
            for (Child child : ledger.childrenFor(player.getUUID())) {
                if (!child.canCare(player.getUUID()) || child.recoverUntil() > now || nearby.containsKey(child.id())) continue;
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
                    && entity.isAlive() && entity.level() instanceof ServerLevel level) {
                if (entity.follows() != null) {
                    ServerPlayer guardian = entity.activeFollowGuardian(level);
                    if (guardian != null && matchesLoadedCradle(level, live.home())) {
                        if (local == null) synchronize(live, guardian, record);
                        return false;
                    }
                    entity.requestReturn();
                }
                if (local != null && level == local.level() && !entity.outsideHomeRange()) return false;
                ledger.progressGear(record.id(), entity.saveGear());
            }
            // An away projection retires to the ledger. Home can materialize the same UUID when a guardian arrives.
            entity.discard();
            return true;
        });
        nearby.forEach((id, present) -> {
            Child child = ledger.child(id);
            if (!child.canWalk()) return;
            var live = children.get(id);
            if (live == null) {
                if (unavailableGear.contains(id)) return;
                FamilyChild entity = spawn(present, child);
                if (entity == null) return;
                live = new Live(present.home(), entity);
                children.put(id, live);
            }
            live.entity().resolveHomeStand(present.caregiver(), BlockPos.of(present.home().position()));
            synchronize(live, present.caregiver(), child);
        });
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
        ServerLevel level = actor.serverLevel();
        if (!actor.isAlive() || actor.isSpectator() || actor.isFakePlayer() || !profile.canCare(actor.getUUID())
                || !profile.canWalk() || profile.recoverUntil() > level.getServer().overworld().getGameTime()) {
            return FollowResult.UNAVAILABLE;
        }
        Home home = profile.home();
        if (home == null) return FollowResult.HOME_MISSING;
        if (!home.dimension().equals(level.dimension().location().toString())) return FollowResult.WRONG_DIMENSION;
        if (!matchesLoadedCradle(level, home)) return FollowResult.HOME_MISSING;
        if (!CradleAccess.allowed(actor, actor.blockPosition())) return FollowResult.CLAIM_BLOCKED;
        if (actor.isPassenger() || actor.isInWaterOrBubble() || actor.isInLava()) return FollowResult.UNSAFE;

        Live indexed = children.get(profile.id());
        FamilyChild child = live(profile.id());
        if (child != null && child.level() != level) return FollowResult.WRONG_DIMENSION;
        if (child != null && (FamilyChildVoyage.aboard(child) || child.isPassenger())) return FollowResult.ABOARD;
        if (child != null && !indexed.home().equals(home)) return FollowResult.HOME_MISSING;
        if (child != null && !CradleAccess.allowed(actor, child.blockPosition())) return FollowResult.CLAIM_BLOCKED;
        if (level.getEntity(profile.id()) != child) return FollowResult.UNAVAILABLE;
        boolean addProjection = child == null;
        BlockPos cradle = BlockPos.of(home.position());
        if (addProjection) {
            if (unavailableGear.contains(profile.id())) return FollowResult.UNAVAILABLE;
            child = CHILD.get().create(level);
            if (child == null || !initializeProjection(child, profile, cradle)) return FollowResult.UNAVAILABLE;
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
        synchronize(projection, actor, profile);
        if (addProjection && !level.addFreshEntity(child)) return FollowResult.UNAVAILABLE;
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
