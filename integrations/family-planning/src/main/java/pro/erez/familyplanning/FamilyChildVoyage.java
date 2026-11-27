package pro.erez.familyplanning;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.mixinhelpers.CanFallAtleastHelper;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.joml.Vector3d;
import pro.erez.interstice.ocean.LowerToxinSurface;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatDock;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatSeatEntity;
import pro.erez.interstice.ship.SkatShips;
import pro.erez.interstice.vehicle.VehicleAccess;

/** A trip attaches the one live child to a real Skat passenger seat. The ledger remains the owner of the child. */
final class FamilyChildVoyage {
    enum Result { BOARDED, LANDED, UNAVAILABLE, DENIED, NO_DOCK, TOO_FAR, SEAT_OCCUPIED, NOT_ABOARD }

    private static final double CAREGIVER_REACH_SQUARED = 6 * 6;

    private FamilyChildVoyage() {}

    static boolean available() {
        return Support.LOADED;
    }

    static Result board(ServerPlayer guardian, FamilyChild child) {
        if (!available()) return Result.UNAVAILABLE;
        if (!isGuardian(guardian, child)) return Result.DENIED;
        if (!standingOnShore(guardian) || child.isPassenger() || child.isSleeping()) return Result.NO_DOCK;
        if (guardian.distanceToSqr(child) > CAREGIVER_REACH_SQUARED) return Result.TOO_FAR;
        return Skat.board(guardian, child);
    }

    static Result land(ServerPlayer guardian, FamilyChild child) {
        if (!available()) return Result.UNAVAILABLE;
        if (!isGuardian(guardian, child)) return Result.DENIED;
        if (!standingOnShore(guardian)) return Result.NO_DOCK;
        return Skat.land(guardian, child);
    }

    static boolean manages(FamilyChild child) {
        return available() && Skat.trips.containsKey(child);
    }

    static boolean aboard(FamilyChild child) {
        return manages(child) && Skat.isAboard(child);
    }

    static boolean keepAway(FamilyChild child) {
        return manages(child) && Skat.keepAway(child);
    }

    static void clear(FamilyChild child) {
        if (available()) Skat.trips.remove(child);
    }

    private static boolean isGuardian(ServerPlayer guardian, FamilyChild child) {
        return guardian.isAlive() && !guardian.isSpectator() && !guardian.isFakePlayer()
            && child.isAlive() && guardian.level() == child.level()
            && FamilyPlanning.canCare(guardian, child.getUUID());
    }

    private static boolean standingOnShore(ServerPlayer guardian) {
        return guardian.onGround() && !guardian.isPassenger() && !guardian.isInWaterOrBubble()
            && !guardian.isInLava() && CradleAccess.allowed(guardian, guardian.blockPosition())
            && FamilyChild.safeGround(guardian.serverLevel(), guardian.blockPosition());
    }

    private static final class Support {
        private static final boolean LOADED = loaded();

        private static boolean loaded() {
            var mods = ModList.get();
            var firstDockingBuild = new DefaultArtifactVersion("0.7.0-preview.159-skat-docking-r10");
            return mods.isLoaded("sable") && mods.isLoaded("create") && mods.isLoaded("offroad")
                && mods.getModContainerById("interstice")
                    .map(mod -> mod.getModInfo().getVersion().compareTo(firstDockingBuild) >= 0)
                    .orElse(false);
        }
    }

    /** Load transport-specific classes only in a pack with the required Skat version. */
    private static final class Skat {
        // The starboard bridge seat is a passenger seat. The port seat remains available to the pilot.
        private static final BlockPos PASSENGER_SEAT = new BlockPos(2, 4, -5);
        private static final double DOCK_REACH_SQUARED = 2.5 * 2.5;
        private static final double CHILD_DOCK_REACH_SQUARED = 7 * 7;
        private static final double GUARDIAN_TRIP_RANGE_SQUARED = 24 * 24;
        private static final Map<FamilyChild, Trip> trips = new IdentityHashMap<>();

        private record Trip(ServerSubLevel ship, SkatHelmEntity helm, BlockPos ashore) {}
        private record Berth(ServerSubLevel ship, SkatHelmEntity helm, BlockPos support, double distance) {}

        static Result board(ServerPlayer guardian, FamilyChild child) {
            ServerLevel level = guardian.serverLevel();
            var search = new BoundingBox3d(AABB.ofSize(guardian.position(), 18, 12, 18));
            Berth nearest = null;
            for (SubLevel body : Sable.HELPER.getAllIntersecting(level, search)) {
                if (!(body instanceof ServerSubLevel ship)) continue;
                SkatHelmEntity helm = helm(ship);
                Berth candidate = berth(guardian, ship, helm);
                if (candidate == null || candidate.distance() > DOCK_REACH_SQUARED
                        || child.distanceToSqr(SkatDock.shore(candidate.support())) > CHILD_DOCK_REACH_SQUARED) continue;
                if (nearest == null || candidate.distance() < nearest.distance()) nearest = candidate;
            }
            if (nearest == null) return Result.NO_DOCK;
            BlockPos pos = nearest.helm().origin().offset(PASSENGER_SEAT);
            if (!level.hasChunkAt(pos)) return Result.NO_DOCK;
            var state = level.getBlockState(pos);
            if (!state.is(SkatShips.SEAT.get()) || !state.hasProperty(SkatData.CELL)
                    || !SkatData.cell(state.getValue(SkatData.CELL)).pos().equals(PASSENGER_SEAT)) return Result.NO_DOCK;
            if (!SkatSeatEntity.mount(level, pos, child)) return Result.SEAT_OCCUPIED;
            child.prepareVoyage();
            child.resetFallDistance();
            trips.put(child, new Trip(nearest.ship(), nearest.helm(), null));
            return Result.BOARDED;
        }

        static Result land(ServerPlayer guardian, FamilyChild child) {
            Trip trip = trips.get(child);
            if (trip == null || !isAboard(child)) return Result.NOT_ABOARD;
            Berth berth = berth(guardian, trip.ship(), trip.helm());
            if (berth == null) return Result.NO_DOCK;
            if (berth.distance() > DOCK_REACH_SQUARED) return Result.TOO_FAR;
            BlockPos destination = freeShore(guardian, child, berth.support());
            if (destination == null) return Result.NO_DOCK;

            child.stopRiding();
            if (child.isPassenger()) return Result.NOT_ABOARD;
            child.setPose(Pose.STANDING);
            child.setDeltaMovement(Vec3.ZERO);
            child.resetFallDistance();
            var tracking = (EntityMovementExtension) (Object) child;
            tracking.sable$setTrackingSubLevel(null);
            tracking.sable$setLastTrackingSubLevelID(null);
            Vec3 feet = SkatDock.shore(destination);
            child.moveTo(feet.x, feet.y, feet.z, guardian.getYRot(), 0);
            trips.put(child, new Trip(null, null, destination));
            return Result.LANDED;
        }

        static boolean isAboard(FamilyChild child) {
            Trip trip = trips.get(child);
            return trip != null && trip.ship() != null && !trip.ship().isRemoved()
                && child.getVehicle() instanceof SkatSeatEntity seat && seat.ship() == trip.ship();
        }

        static boolean keepAway(FamilyChild child) {
            Trip trip = trips.get(child);
            if (trip == null || !child.isAlive() || !(child.level() instanceof ServerLevel level)) return false;
            if (trip.ashore() == null) {
                if (!isAboard(child) || trip.helm().isRemoved() || !(upright(trip.ship()) >= .5)
                        || !RigidBodyHandle.of(trip.ship()).isValid()) return false;
            } else if (!safeLanding(level, child, trip.ashore())
                    || child.distanceToSqr(SkatDock.shore(trip.ashore())) > 3 * 3) {
                return false;
            }
            for (ServerPlayer player : level.players()) {
                if (isGuardian(player, child) && child.distanceToSqr(player) <= GUARDIAN_TRIP_RANGE_SQUARED
                        && (trip.helm() == null ? CradleAccess.allowed(player, trip.ashore())
                            : VehicleAccess.allowed(player, trip.helm()))) return true;
            }
            // The caller discards this projection. The saved home can spawn the same child once a guardian returns.
            return false;
        }

        private static SkatHelmEntity helm(ServerSubLevel ship) {
            if (ship.isRemoved()) return null;
            for (var holder : ship.getPlot().getLoadedChunks()) {
                for (var entity : holder.getChunk().getBlockEntities().values()) {
                    if (entity instanceof SkatHelmEntity helm && !helm.isRemoved()) return helm;
                }
            }
            return null;
        }

        private static Berth berth(ServerPlayer guardian, ServerSubLevel ship, SkatHelmEntity helm) {
            if (helm == null || helm.isRemoved() || ship.isRemoved() || !(upright(ship) > .92)
                    || !VehicleAccess.allowed(guardian, helm)) return null;
            var level = guardian.serverLevel();
            BlockPos bollard = helm.dock.bollard();
            BlockPos support = helm.dock.landing();
            if (bollard == null || support == null || !CradleAccess.allowed(guardian, bollard)
                    || !level.getBlockState(bollard).is(SkatShips.BOLLARD.get())
                    || !shoreAccess(guardian, support) || !FamilyChild.safeGround(level, support.above())) return null;
            var handle = RigidBodyHandle.of(ship);
            if (!handle.isValid() || !(handle.getLinearVelocity().lengthSquared() < 1.3 * 1.3)
                    || !(handle.getAngularVelocity().lengthSquared() < .14)) return null;
            Vec3 foot = SkatDock.shore(support);
            var origin = helm.origin();
            var hinge = ship.logicalPose().transformPosition(new Vector3d(
                origin.getX() + SkatDock.HINGE.x, origin.getY() + SkatDock.HINGE.y,
                origin.getZ() + SkatDock.HINGE.z), new Vector3d());
            var local = ship.logicalPose().transformPositionInverse(new Vector3d(foot.x, foot.y, foot.z));
            if (local.z - origin.getZ() < 13.1 || Math.abs(foot.y - hinge.y) > 1.75
                    || foot.distanceToSqr(new Vec3(hinge.x, hinge.y, hinge.z)) > 37) return null;
            return new Berth(ship, helm, support, guardian.distanceToSqr(foot));
        }

        private static double upright(ServerSubLevel ship) {
            return ship.logicalPose().transformNormal(new Vector3d(0, 1, 0)).y;
        }

        private static BlockPos freeShore(ServerPlayer guardian, FamilyChild child, BlockPos support) {
            var level = guardian.serverLevel();
            if (safeLanding(level, child, support) && clearOfGuardian(guardian, child, support)) return support;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos adjacent = support.relative(direction);
                if (shoreAccess(guardian, adjacent) && safeLanding(level, child, adjacent)
                        && clearOfGuardian(guardian, child, adjacent)) return adjacent;
            }
            return null;
        }

        private static boolean shoreAccess(ServerPlayer guardian, BlockPos support) {
            return CradleAccess.allowed(guardian, support) && guardian.serverLevel().mayInteract(guardian, support);
        }

        private static boolean clearOfGuardian(ServerPlayer guardian, FamilyChild child, BlockPos support) {
            return !child.getDimensions(Pose.STANDING).makeBoundingBox(SkatDock.shore(support))
                .intersects(guardian.getBoundingBox());
        }

        private static boolean safeLanding(ServerLevel level, FamilyChild child, BlockPos support) {
            if (!FamilyChild.safeGround(level, support.above())) return false;
            var box = child.getDimensions(Pose.STANDING).makeBoundingBox(SkatDock.shore(support));
            return level.getWorldBorder().isWithinBounds(box)
                && !level.getBlockCollisions(child, box).iterator().hasNext()
                && CanFallAtleastHelper.canFallAtleastWithSubLevels(level, box.inflate(.051, 0, .051)) == null
                && (!LowerToxinSurface.active(level) || LowerToxinSurface.overlap(level, box) <= 0);
        }
    }
}
