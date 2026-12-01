package pro.erez.familyplanning;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/** Pregnancy and child creation share one atomic world file. Cradles hold no family records. */
final class FamilyLedger {
    private static final int VERSION = 4;
    private static final long RETRY_TICKS = 5 * FamilyTimeline.MINUTE_TICKS;

    enum LastResult {
        NONE, SUCCESS, FAILURE, STOPPED
    }

    record Plan(boolean cycle, boolean invitations, boolean appearance, boolean symptoms, long cycleTicks,
                long retryTicks, Pregnancy pregnancy, UUID appearanceAudience, long nextCareBonus,
                boolean paused, LastResult lastResult) {
        static final Plan EMPTY = new Plan(false, false, false, false, 0, 0, Pregnancy.EMPTY, null, 0);

        Plan {
            Objects.requireNonNull(pregnancy);
            if (cycleTicks < 0 || retryTicks < 0 || nextCareBonus < 0) throw new IllegalArgumentException("Negative planning time");
            if (paused && pregnancy.phase() != Pregnancy.Phase.PREGNANT) {
                throw new IllegalArgumentException("Only a pregnancy in progress can be paused");
            }
            if (lastResult == null) lastResult = LastResult.NONE;
        }

        Plan(boolean cycle, boolean invitations, boolean appearance, boolean symptoms, long cycleTicks,
             long retryTicks, Pregnancy pregnancy, UUID appearanceAudience, long nextCareBonus) {
            this(cycle, invitations, appearance, symptoms, cycleTicks, retryTicks, pregnancy, appearanceAudience,
                nextCareBonus, false, LastResult.NONE);
        }

        Plan withCycle(boolean enabled) {
            return new Plan(enabled, invitations, appearance, symptoms, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextCareBonus, paused, lastResult);
        }

        Plan withPaused(boolean enabled) {
            if (paused == enabled || pregnancy.phase() != Pregnancy.Phase.PREGNANT) return this;
            return new Plan(cycle, invitations, appearance, symptoms, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextCareBonus, enabled, lastResult);
        }

        Plan stopPregnancy() {
            if (!pregnancy.active()) return this;
            return new Plan(cycle, invitations, appearance, symptoms, cycleTicks, retryTicks, Pregnancy.EMPTY,
                null, nextCareBonus, false, LastResult.STOPPED);
        }

        Plan withInvitations(boolean enabled) {
            return new Plan(cycle, enabled, appearance, symptoms, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextCareBonus, paused, lastResult);
        }

        Plan withAppearance(boolean enabled) {
            return new Plan(cycle, invitations, enabled, symptoms, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextCareBonus, paused, lastResult);
        }

        Plan withAppearanceAudience(UUID audience) {
            return new Plan(cycle, invitations, appearance, symptoms, cycleTicks, retryTicks, pregnancy,
                audience, nextCareBonus, paused, lastResult);
        }

        Plan withCareBonus(long nextBonus) {
            return new Plan(cycle, invitations, appearance, symptoms, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextBonus, paused, lastResult);
        }

        Plan withSymptoms(boolean enabled) {
            return new Plan(cycle, invitations, appearance, enabled, cycleTicks, retryTicks, pregnancy,
                appearanceAudience, nextCareBonus, paused, lastResult);
        }

        Plan afterAttempt(Pregnancy attempt) {
            long retry = attempt.condensed() ? 0 : FamilyTimeline.DAY_TICKS;
            LastResult result = attempt.phase() == Pregnancy.Phase.PREGNANT ? LastResult.SUCCESS : lastResult;
            return new Plan(cycle, invitations, appearance, symptoms, cycleTicks, retry, attempt,
                null, nextCareBonus, false, result);
        }

        Plan afterBirth() {
            return new Plan(pregnancy.condensed() && cycle, invitations, appearance, symptoms,
                pregnancy.condensed() ? cycleTicks : 0, 0, pregnancy.giveBirth(), appearanceAudience, nextCareBonus,
                false, lastResult);
        }

        Plan advance(long elapsed) {
            return advance(elapsed, System.currentTimeMillis());
        }

        Plan advance(long elapsed, long nowEpochMillis) {
            if (elapsed < 0) throw new IllegalArgumentException("Negative active time");
            Pregnancy next = paused ? pregnancy : pregnancy.advance(elapsed, nowEpochMillis);
            if (elapsed == 0 && next == pregnancy) return this;

            long nextCycle = cycleTicks;
            if (cycle && (pregnancy.phase() == Pregnancy.Phase.EMPTY || pregnancy.phase() == Pregnancy.Phase.PENDING)) {
                long cyclingTime = pregnancy.phase() == Pregnancy.Phase.PENDING && !pregnancy.condensed() && pregnancy.successful()
                    ? Math.min(elapsed, pregnancy.remainingTicks()) : elapsed;
                long length = FamilyTimeline.CYCLE_TICKS;
                nextCycle = (cycleTicks % length + cyclingTime % length) % length;
            }
            long retry = Math.max(0, retryTicks - elapsed);
            LastResult result = lastResult;
            if (pregnancy.phase() == Pregnancy.Phase.PENDING && next.phase() != Pregnancy.Phase.PENDING) {
                result = next.phase() == Pregnancy.Phase.EMPTY ? LastResult.FAILURE : LastResult.SUCCESS;
                if (pregnancy.condensed() && result == LastResult.FAILURE) retry = RETRY_TICKS;
            }
            return new Plan(cycle, invitations, appearance, symptoms, nextCycle, retry, next,
                next.phase() == Pregnancy.Phase.EMPTY ? null : appearanceAudience, nextCareBonus, paused, result);
        }

        private Plan migrateLegacyCycle() {
            LastResult result = switch (pregnancy.phase()) {
                case PREGNANT, READY, RECOVERY -> LastResult.SUCCESS;
                case PENDING, EMPTY -> lastResult;
            };
            return new Plan(cycle, invitations, appearance, symptoms, FamilyTimeline.migrateLegacyCycleTicks(cycleTicks),
                retryTicks, pregnancy, appearanceAudience, nextCareBonus, paused, result);
        }
    }

    record Home(String dimension, long position, UUID nonce) {
        Home {
            Objects.requireNonNull(dimension);
            Objects.requireNonNull(nonce);
        }
    }

    /** A null leader means to wait at the saved dry standing place. */
    record Ride(UUID vehicle, int carriage, int seat, String stop) {}

    record Travel(String dimension, long position, UUID leader, boolean roaming, Long garden, Long shelter,
                  Ride ride, String stop) {
        Travel(String dimension, long position, UUID leader) {
            this(dimension, position, leader, false, null, null, null, null);
        }

        Travel {
            Objects.requireNonNull(dimension);
        }

        Travel waiting() {
            return leader(null);
        }

        Travel leader(UUID next) {
            return new Travel(dimension, position, next, false, garden, shelter, ride, stop);
        }

        Travel at(String level, BlockPos pos) {
            boolean sameLevel = dimension.equals(level);
            return new Travel(level, pos.asLong(), leader, roaming, sameLevel ? garden : null,
                sameLevel ? shelter : null, null, null);
        }

        Travel transit(Ride next, String station) {
            return new Travel(dimension, position, leader, false, garden, shelter, next, station);
        }

        Travel roam() {
            return new Travel(dimension, position, null, true, garden, shelter, null, null);
        }

        Travel place(FamilyHome.Place place, BlockPos pos) {
            return new Travel(dimension, position, leader, roaming,
                place == FamilyHome.Place.GARDEN ? pos.asLong() : garden,
                place == FamilyHome.Place.PLAY ? pos.asLong() : shelter, ride, stop);
        }
    }

    record Gear(float health, boolean guard, Map<String, String> slots) {
        static final float MAX_HEALTH = 16F;
        static final Gear EMPTY = new Gear(MAX_HEALTH, false, Map.of());

        Gear {
            if (!Float.isFinite(health) || health < 1F || health > MAX_HEALTH) {
                throw new IllegalArgumentException("Invalid child health");
            }
            slots = Map.copyOf(slots);
        }
    }

    record Moment(String caregiver, long tick) {
        Moment {
            Objects.requireNonNull(caregiver);
            if (caregiver.length() > 32 || tick < 0) throw new IllegalArgumentException("Invalid family moment");
        }
    }

    enum Milestone { FIRST_STEPS, FIRST_WALK, FIRST_HARVEST }
    enum Produce { CARROT, POTATO }

    record Child(UUID id, UUID owner, UUID proposedGuardian, boolean shared, String name, Home home,
                 int careActions, long lastCareAt, long activeAge, Gear gear, List<Moment> moments,
                 ChildPanel.Skin skin, long recoverUntil, FamilyHome places, int milestones, Produce parcel) {
        Child {
            Objects.requireNonNull(id);
            Objects.requireNonNull(owner);
            Objects.requireNonNull(proposedGuardian);
            Objects.requireNonNull(name);
            if (gear == null) gear = Gear.EMPTY;
            if (skin == null) skin = ChildPanel.Skin.defaultFor(id);
            if (places == null) places = FamilyHome.EMPTY;
            moments = moments == null ? List.of() : List.copyOf(moments);
            if (moments.size() > 6) throw new IllegalArgumentException("Invalid family album");
            if (careActions < 0 || lastCareAt < 0 || activeAge < 0 || recoverUntil < 0) {
                throw new IllegalArgumentException("Invalid care history");
            }
            if (milestones < 0 || milestones >= (1 << Milestone.values().length)) {
                throw new IllegalArgumentException("Invalid family milestones");
            }
        }

        Child(UUID id, UUID owner, UUID proposedGuardian, boolean shared, String name, Home home,
              int careActions, long lastCareAt, long activeAge, Gear gear, List<Moment> moments,
              ChildPanel.Skin skin, long recoverUntil) {
            this(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge, gear,
                moments, skin, recoverUntil, FamilyHome.EMPTY, 0, null);
        }

        boolean canCare(UUID player) {
            return owner.equals(player) || (shared && proposedGuardian.equals(player));
        }

        boolean canWalk() {
            return activeAge >= FamilyTimeline.DAY_TICKS && careActions >= 3;
        }

        boolean canHelp() {
            return canWalk() && activeAge >= 2 * FamilyTimeline.DAY_TICKS;
        }

        Child grow(long elapsed) {
            long age = Math.min(FamilyHome.GROWN_TICKS, activeAge + elapsed);
            if (age <= activeAge) return this;
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt,
                age, gear, moments, skin, recoverUntil, places, milestones, parcel);
        }

        Child withHome(Home home) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, Objects.equals(this.home, home) ? places : FamilyHome.EMPTY, milestones, parcel);
        }

        Child withName(String name) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, places, milestones, parcel);
        }

        Child withGuardian(boolean enabled) {
            return new Child(id, owner, proposedGuardian, enabled, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, places, milestones, parcel);
        }

        Child caredFor(long now) {
            return new Child(id, owner, proposedGuardian, shared, name, home,
                careActions == Integer.MAX_VALUE ? careActions : careActions + 1, now, activeAge, gear, moments,
                skin, recoverUntil, places, milestones, parcel);
        }

        Child withGear(Gear value) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                value, moments, skin, recoverUntil, places, milestones, parcel);
        }

        Child withSkin(ChildPanel.Skin value) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, value, recoverUntil, places, milestones, parcel);
        }

        Child withPlaces(FamilyHome value) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, value, milestones, parcel);
        }

        boolean reached(Milestone milestone) {
            return (milestones & (1 << milestone.ordinal())) != 0 || (milestone == Milestone.FIRST_STEPS && canWalk());
        }

        Child withMilestone(Milestone milestone) {
            if (reached(milestone)) return this;
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, places, milestones | (1 << milestone.ordinal()), parcel);
        }

        Child withParcel(Produce value) {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, recoverUntil, places, milestones, value);
        }

        Child defeated(long until, Gear retainedGear) {
            Gear restored = new Gear(Gear.MAX_HEALTH, false, retainedGear.slots());
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                restored, moments, skin, until, places, milestones, parcel);
        }

        Child recovered() {
            return new Child(id, owner, proposedGuardian, shared, name, home, careActions, lastCareAt, activeAge,
                gear, moments, skin, 0, places, milestones, parcel);
        }

        Child playedWith(String caregiver, long now) {
            List<Moment> recent = new ArrayList<>(moments);
            if (recent.size() == 6) recent.remove(0);
            recent.add(new Moment(caregiver, now));
            return new Child(id, owner, proposedGuardian, shared, name, home,
                careActions == Integer.MAX_VALUE ? careActions : careActions + 1, now, activeAge, gear, recent,
                skin, recoverUntil, places, milestones, parcel);
        }
    }

    private record Snapshot(int version, Map<UUID, Plan> plans, Map<UUID, Child> children, Map<UUID, Travel> travels) {}
    private static final Gson JSON = new Gson();
    private final Path file;
    private final Map<UUID, Plan> plans;
    private final Map<UUID, Child> children;
    private final Map<UUID, Travel> travels;
    private boolean dirty;

    private FamilyLedger(Path file, Map<UUID, Plan> plans, Map<UUID, Child> children, Map<UUID, Travel> travels) {
        this.file = file.toAbsolutePath();
        this.plans = new HashMap<>(Map.copyOf(plans));
        this.children = new HashMap<>(Map.copyOf(children));
        this.travels = new HashMap<>(Map.copyOf(travels));
    }

    static FamilyLedger open(Path file) throws IOException {
        if (Files.notExists(file)) return new FamilyLedger(file, Map.of(), Map.of(), Map.of());
        try {
            Snapshot snapshot = JSON.fromJson(Files.readString(file), Snapshot.class);
            if (snapshot == null || snapshot.version() < 1 || snapshot.version() > VERSION) {
                throw new IOException("Unsupported family planning data");
            }
            FamilyLedger ledger = new FamilyLedger(file, snapshot.plans(), snapshot.children(),
                snapshot.travels() == null ? Map.of() : snapshot.travels());
            if (snapshot.version() == 1) {
                ledger.plans.replaceAll((id, plan) -> plan.migrateLegacyCycle());
            }
            return ledger;
        } catch (RuntimeException error) {
            throw new IOException("Invalid family planning data", error);
        }
    }

    Plan get(UUID id) {
        return plans.getOrDefault(id, Plan.EMPTY);
    }

    boolean hasPlan(UUID id) {
        return plans.containsKey(id);
    }

    boolean hasActivePlanFor(UUID id) {
        return plans.entrySet().stream().anyMatch(entry -> {
            Pregnancy pregnancy = entry.getValue().pregnancy();
            return pregnancy.active() && (id.equals(entry.getKey()) || id.equals(pregnancy.partnerId()));
        });
    }

    Child child(UUID id) {
        return children.get(id);
    }

    Travel travel(UUID id) {
        return travels.get(id);
    }

    Map<UUID, Travel> travelEntries() {
        return Map.copyOf(travels);
    }

    Child occupant(Home home) {
        return children.values().stream().filter(child -> home.equals(child.home())).findFirst().orElse(null);
    }

    List<Child> childrenFor(UUID player) {
        return children.values().stream()
            .filter(child -> child.owner().equals(player) || child.proposedGuardian().equals(player))
            .sorted(java.util.Comparator.comparing(Child::id))
            .toList();
    }

    void progress(UUID id, Plan plan) {
        if (plan.equals(get(id))) return;
        plans.put(id, plan);
        dirty = true;
    }

    void commitPlan(UUID id, Plan plan) throws IOException {
        commit(id, plan, null);
    }

    void commitChild(Child child) throws IOException {
        if (!children.containsKey(child.id())) throw new IllegalArgumentException("Unknown child");
        commit(null, null, child);
    }

    void commitCareBonus(UUID caregiver, Plan plan, Child child) throws IOException {
        commit(caregiver, plan, child);
    }

    void growChild(Child child, long ticks) {
        Child updated = child.grow(ticks);
        if (updated == child) return;
        children.put(child.id(), updated);
        dirty = true;
    }

    void progressGear(UUID childId, Gear gear) {
        Child child = children.get(childId);
        if (child == null || child.gear().equals(gear)) return;
        children.put(childId, child.withGear(gear));
        dirty = true;
    }

    void progressDefeat(Child child) {
        children.put(child.id(), child);
        travels.remove(child.id());
        dirty = true;
    }

    void progressRecoveryComplete(Child child) {
        if (child.recoverUntil() == 0) return;
        children.put(child.id(), child.recovered());
        dirty = true;
    }

    void progressTravel(UUID id, Travel travel) {
        if (Objects.equals(travel, travels.get(id))) return;
        if (travel == null) travels.remove(id);
        else travels.put(id, travel);
        dirty = true;
    }

    void commitTravel(Child child, Travel travel) throws IOException {
        UUID id = child.id();
        Child previous = children.get(id);
        if (previous == null) throw new IllegalArgumentException("Unknown child");
        Travel previousTravel = travels.get(id);
        boolean wasDirty = dirty;
        try {
            progressTravel(id, travel);
            children.put(id, child);
            dirty = true;
            flush();
        } catch (IOException error) {
            children.put(id, previous);
            progressTravel(id, previousTravel);
            dirty = wasDirty;
            throw error;
        }
    }

    Child birth(UUID owner, Home home) throws IOException {
        Plan plan = get(owner);
        Pregnancy pregnancy = plan.pregnancy();
        if (pregnancy.phase() != Pregnancy.Phase.READY || children.containsKey(pregnancy.birthId())) return null;
        if (home != null && occupant(home) != null) return null;
        Child child = new Child(pregnancy.birthId(), owner, pregnancy.partnerId(), false, "", home, 0, 0, 0, Gear.EMPTY, List.of(), null, 0L);
        commit(owner, plan.afterBirth(), child);
        return child;
    }

    private void commit(UUID playerId, Plan plan, Child child) throws IOException {
        Plan previousPlan = playerId == null ? null : plans.put(playerId, plan);
        Child previousChild = child == null ? null : children.put(child.id(), child);
        boolean wasDirty = dirty;
        dirty = true;
        try {
            flush();
        } catch (IOException error) {
            if (playerId != null) {
                if (previousPlan == null) plans.remove(playerId);
                else plans.put(playerId, previousPlan);
            }
            if (child != null) {
                if (previousChild == null) children.remove(child.id());
                else children.put(child.id(), previousChild);
            }
            dirty = wasDirty;
            throw error;
        }
    }

    void flush() throws IOException {
        if (!dirty) return;
        Path directory = file.getParent();
        Files.createDirectories(directory);
        Path pending = Files.createTempFile(directory, ".erez-family-", ".pending");
        try {
            Files.writeString(pending, JSON.toJson(new Snapshot(VERSION, plans, children, travels)), StandardOpenOption.TRUNCATE_EXISTING);
            try (FileChannel channel = FileChannel.open(pending, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } finally {
            try {
                Files.deleteIfExists(pending);
            } catch (IOException ignored) {
                // The pending file is never used as a recovery source.
            }
        }
    }
}
