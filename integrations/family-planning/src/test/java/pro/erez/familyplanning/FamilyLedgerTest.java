package pro.erez.familyplanning;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import pro.erez.familyplanning.FamilyLedger.Child;
import pro.erez.familyplanning.FamilyLedger.Home;
import pro.erez.familyplanning.FamilyLedger.LastResult;
import pro.erez.familyplanning.FamilyLedger.Plan;
import pro.erez.familyplanning.Pregnancy.Phase;

public final class FamilyLedgerTest {
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID PROPOSED_GUARDIAN = new UUID(0, 2);
    private static final UUID OTHER_PLAYER = new UUID(0, 3);
    private static final UUID BIRTH = new UUID(0, 4);
    private static final Home FIRST_HOME = new Home("minecraft:overworld", 14, new UUID(0, 5));
    private static final Home NEXT_HOME = new Home("minecraft:overworld", 29, new UUID(0, 6));
    private static final long DAY = Pregnancy.TICKS_PER_DAY;

    private FamilyLedgerTest() {}

    public static void main(String[] args) throws IOException {
        Path directory = Files.createTempDirectory("erez-family-ledger-");
        directory.toFile().deleteOnExit();
        Path normalFile = directory.resolve("family.json");
        normalFile.toFile().deleteOnExit();
        duplicateBirthAndGuardianship(normalFile);

        Path legacyFile = directory.resolve("legacy-family.json");
        legacyFile.toFile().deleteOnExit();
        migrateLegacySnapshot(legacyFile);

        Path condensedFile = directory.resolve("condensed-family.json");
        condensedFile.toFile().deleteOnExit();
        pauseAndRetryAfterRestart(condensedFile);

        Path blockedFile = directory.resolve("blocked-family.json");
        blockedFile.toFile().deleteOnExit();
        failedAtomicReplacement(blockedFile);
        System.out.println("FamilyLedgerTest passed");
    }

    private static void duplicateBirthAndGuardianship(Path file) throws IOException {
        FamilyLedger ledger = FamilyLedger.open(file);
        check(!ledger.hasPlan(OWNER) && ledger.get(OWNER).equals(Plan.EMPTY), "New ledger has no saved plan");
        Plan pending = Plan.EMPTY.withCycle(true).withInvitations(true).withAppearance(true).withSymptoms(true)
                .afterAttempt(Pregnancy.accept(BIRTH, PROPOSED_GUARDIAN, true));
        ledger.commitPlan(OWNER, pending);
        check(FamilyLedger.open(file).get(OWNER).equals(pending), "Pending attempt and opt-ins survive reopen");
        check(ledger.birth(OWNER, FIRST_HOME) == null, "Pending attempt cannot create a child");

        Plan staged = pending.advance(6 * DAY + 1).withInvitations(false);
        ledger.progress(OWNER, staged);
        ledger.flush();
        ledger = FamilyLedger.open(file);
        Plan restored = ledger.get(OWNER);
        check(restored.equals(staged), "Progress, preferences and original pregnancy identity survive reopen");
        check(restored.pregnancy().phase() == Phase.PREGNANT && restored.pregnancy().stage() == 2,
                "Appearance stage is reconstructed from remaining ticks");
        check(restored.cycle() && restored.appearance() && restored.symptoms() && !restored.invitations(),
                "Changing invitation preference keeps the other flags");

        Plan ready = restored.advance(12 * DAY - 1);
        ledger.commitPlan(OWNER, ready);
        Child born = ledger.birth(OWNER, FIRST_HOME);
        check(born != null && born.id().equals(BIRTH) && born.owner().equals(OWNER), "Birth uses the accepted ID and owner");
        check(born.proposedGuardian().equals(PROPOSED_GUARDIAN), "Birth preserves the original proposed guardian");
        check(!born.shared() && born.canCare(OWNER) && !born.canCare(PROPOSED_GUARDIAN) && !born.canCare(OTHER_PLAYER),
                "The proposed guardian needs explicit opt-in");

        ledger = FamilyLedger.open(file);
        check(ledger.child(BIRTH).equals(born), "Child survives reopen");
        Plan recovery = ledger.get(OWNER);
        check(recovery.pregnancy().phase() == Phase.RECOVERY && !recovery.cycle()
                && !recovery.invitations() && recovery.appearance() && recovery.symptoms(),
                "Birth persists recovery and only switches the cycle off");
        check(ledger.birth(OWNER, NEXT_HOME) == null, "Retry after reopen cannot create a second child");
        check(ledger.childrenFor(OWNER).equals(List.of(born)), "Exactly one child exists after retry");

        Child shared = born.withGuardian(true);
        ledger.commitChild(shared);
        ledger = FamilyLedger.open(file);
        check(ledger.child(BIRTH).canCare(PROPOSED_GUARDIAN) && !ledger.child(BIRTH).canCare(OTHER_PLAYER),
                "Sharing persists and only authorizes the proposed guardian");
        check(ledger.occupant(FIRST_HOME).equals(shared), "Original home resolves by its complete identity");
        check(ledger.occupant(new Home(FIRST_HOME.dimension(), FIRST_HOME.position(), NEXT_HOME.nonce())) == null,
                "Correct coordinates with the wrong nonce cannot resolve the child");

        Child rebound = shared.withHome(NEXT_HOME).withGuardian(false).withName("Лума").caredFor(42);
        ledger.commitChild(rebound);
        ledger = FamilyLedger.open(file);
        check(ledger.occupant(FIRST_HOME) == null && ledger.occupant(NEXT_HOME).equals(rebound),
                "Rebind invalidates the old home and preserves the new binding");
        check(ledger.occupant(new Home(NEXT_HOME.dimension(), NEXT_HOME.position(), FIRST_HOME.nonce())) == null,
                "The old nonce cannot resolve at the new home");
        check(!ledger.child(BIRTH).canCare(PROPOSED_GUARDIAN), "Revoking guardian access survives reopen");
        check(ledger.child(BIRTH).careActions() == 1 && ledger.child(BIRTH).lastCareAt() == 42,
                "Care history survives the same ledger snapshot");

        ledger.commitPlan(OWNER, ready);
        ledger = FamilyLedger.open(file);
        check(ledger.birth(OWNER, NEXT_HOME) == null && ledger.childrenFor(OWNER).equals(List.of(rebound)),
                "Even replaying a ready plan cannot duplicate the existing birth ID");

        ledger.growChild(rebound, DAY);
        Child aged = ledger.child(BIRTH);
        check(aged.activeAge() == DAY && !aged.canWalk(), "Age alone does not unlock walks");
        Child walking = aged.caredFor(142).caredFor(242);
        check(walking.canWalk() && walking.reached(FamilyLedger.Milestone.FIRST_STEPS) && !walking.canHelp(),
                "Three care actions and one day unlock walks and the first-steps album entry");
        Child helper = walking.grow(DAY);
        check(helper.canHelp() && helper.grow(2 * DAY).activeAge() == FamilyHome.GROWN_TICKS,
                "A second active day unlocks errands and growth stops at the final stage");
        ledger.commitChild(walking);
        ledger.commitCareBonus(OWNER, ledger.get(OWNER).withCareBonus(242 + DAY), walking.caredFor(342));
        ledger = FamilyLedger.open(file);
        check(ledger.child(BIRTH).canWalk() && ledger.child(BIRTH).id().equals(BIRTH),
                "The walking stage keeps the persistent child identity");
        check(ledger.child(BIRTH).careActions() == 4 && ledger.get(OWNER).nextCareBonus() == 242 + DAY
                && ledger.get(PROPOSED_GUARDIAN).nextCareBonus() == 0,
                "Shared care history and the personal bonus cooldown persist together");
    }

    private static void migrateLegacySnapshot(Path file) throws IOException {
        UUID existingChild = new UUID(0, 7);
        UUID pendingBirth = new UUID(0, 8);
        Files.writeString(file, """
            {
              "version": 1,
              "plans": {
                "%s": {
                  "cycle": true, "invitations": true, "appearance": true, "symptoms": true,
                  "cycleTicks": 192000, "retryTicks": 81, "appearanceAudience": "%s", "nextCareBonus": 42,
                  "pregnancy": {"birthId": "%s", "partnerId": "%s", "phase": "PREGNANT",
                                "remainingTicks": 320000, "successful": true}
                },
                "%s": {
                  "cycle": true, "cycleTicks": 72000, "retryTicks": 84,
                  "pregnancy": {"birthId": "%s", "partnerId": "%s", "phase": "PENDING",
                                "remainingTicks": 84, "successful": false}
                }
              },
              "children": {
                "%s": {"id": "%s", "owner": "%s", "proposedGuardian": "%s", "shared": true,
                        "name": "Алекс", "home": {"dimension": "minecraft:overworld", "position": 14, "nonce": "%s"},
                        "careActions": 3, "lastCareAt": 123, "activeAge": 24000,
                        "gear": {"health": 10, "guard": true, "slots": {"head": "encoded"}}, "recoverUntil": 456}
              }
            }
            """.formatted(OWNER, PROPOSED_GUARDIAN, BIRTH, PROPOSED_GUARDIAN, OTHER_PLAYER, pendingBirth, OWNER,
                existingChild, existingChild, OWNER, PROPOSED_GUARDIAN, FIRST_HOME.nonce()));

        FamilyLedger ledger = FamilyLedger.open(file);
        Plan existing = ledger.get(OWNER);
        check(existing.cycleTicks() == 31_200 && existing.retryTicks() == 81 && existing.nextCareBonus() == 42,
                "Migration preserves countdowns and the position within the legacy cycle phase");
        check(existing.lastResult() == LastResult.SUCCESS && !existing.paused() && existing.cycle()
                && existing.invitations() && existing.appearance() && existing.symptoms()
                && PROPOSED_GUARDIAN.equals(existing.appearanceAudience()), "Known result and preferences survive migration");
        check(existing.pregnancy().equals(new Pregnancy(BIRTH, PROPOSED_GUARDIAN, Phase.PREGNANT, 320_000, true))
                && existing.pregnancy().stage() == 1, "Legacy pregnancy identity, duration and stage survive migration");

        Plan oldPending = ledger.get(OTHER_PLAYER);
        check(oldPending.cycleTicks() == 9_600 && oldPending.pregnancy().birthId().equals(pendingBirth),
                "Legacy follicular boundary and the pending attempt ID survive migration");
        check(oldPending.advance(0, Long.MAX_VALUE).equals(oldPending), "Legacy pending results still use active ticks");
        Plan failed = oldPending.advance(83, Long.MAX_VALUE).advance(1, Long.MAX_VALUE);
        check(failed.lastResult() == LastResult.FAILURE && failed.retryTicks() == 0,
                "Legacy failure keeps the recorded roll and existing retry policy");

        Child child = ledger.child(existingChild);
        check(child.home().equals(FIRST_HOME) && child.canCare(PROPOSED_GUARDIAN) && child.canWalk()
                && child.gear().health() == 10 && "encoded".equals(child.gear().slots().get("head"))
                && child.recoverUntil() == 456, "Existing child identity, home, guardian and gear stay intact");
        ledger.flush();
        check(Files.readString(file).contains("\"version\": 1"), "Opening and closing without changes preserves the rollback file");
        ledger.commitPlan(OWNER, existing);
        check(Files.readString(file).contains("\"version\":4"), "A durable change writes schema 4");
        FamilyLedger reopened = FamilyLedger.open(file);
        check(reopened.get(OWNER).equals(existing) && reopened.get(OTHER_PLAYER).equals(oldPending)
                && reopened.child(existingChild).equals(child), "Reopening the migrated ledger does not migrate twice");
    }

    private static void pauseAndRetryAfterRestart(Path file) throws IOException {
        long acceptedAt = 1_000_000L;
        long deadline = acceptedAt + 120_000;
        FamilyLedger ledger = FamilyLedger.open(file);
        Plan cycle = Plan.EMPTY.withCycle(true).advance(1234, acceptedAt);
        Plan disabled = cycle.withCycle(false).advance(1200, acceptedAt).withCycle(true);
        check(disabled.equals(cycle), "Turning the cycle off preserves its position");

        Plan pending = cycle.afterAttempt(Pregnancy.accept(BIRTH, PROPOSED_GUARDIAN, false, acceptedAt));
        ledger.commitPlan(OWNER, pending);
        ledger = FamilyLedger.open(file);
        pending = ledger.get(OWNER);
        check(ledger.hasActivePlanFor(OWNER) && ledger.hasActivePlanFor(PROPOSED_GUARDIAN)
                && !ledger.hasActivePlanFor(OTHER_PLAYER), "An active attempt involves exactly its two participants");
        check(pending.withPaused(true).equals(pending) && pending.advance(0, deadline - 1).equals(pending),
                "A pending result cannot be paused or resolve early");

        Plan failed = pending.advance(0, deadline);
        ledger.commitPlan(OWNER, failed);
        failed = FamilyLedger.open(file).get(OWNER);
        check(failed.lastResult() == LastResult.FAILURE && failed.retryTicks() == 6_000
                && failed.pregnancy().equals(Pregnancy.EMPTY), "A failure resolves offline and persists a full retry delay");
        check(failed.advance(0, deadline + 600_000).retryTicks() == 6_000
                && failed.advance(6_000, deadline).retryTicks() == 0, "Retry runs on active time only");

        Plan paused = failed.advance(6_000, deadline).afterAttempt(Pregnancy.plan(BIRTH, PROPOSED_GUARDIAN))
                .advance(10_000, deadline).withPaused(true).withCycle(false).withAppearance(true);
        ledger.commitPlan(OWNER, paused);
        ledger = FamilyLedger.open(file);
        paused = ledger.get(OWNER);
        check(paused.paused() && paused.appearance() && !paused.cycle() && paused.lastResult() == LastResult.SUCCESS,
                "Pausing and editing the cycle or appearance keep independent persisted settings");
        check(paused.advance(90_000, deadline + 600_000).equals(paused), "A paused pregnancy survives restart without advancing");
        Plan resumed = paused.withCycle(true).withPaused(false).advance(20_000, deadline);
        check(resumed.pregnancy().stage() == 2 && resumed.pregnancy().birthId().equals(BIRTH)
                && resumed.cycleTicks() == paused.cycleTicks(), "Resume keeps identity and the exact remaining duration");

        Plan stopped = resumed.stopPregnancy();
        ledger.commitPlan(OWNER, stopped);
        ledger = FamilyLedger.open(file);
        check(ledger.get(OWNER).equals(stopped) && stopped.lastResult() == LastResult.STOPPED && stopped.cycle()
                && stopped.cycleTicks() == resumed.cycleTicks() && !ledger.hasActivePlanFor(PROPOSED_GUARDIAN),
                "Stopping clears the current pregnancy, keeps the cycle, and records a distinct outcome");

        UUID nextBirth = new UUID(0, 9);
        Plan accepted = stopped.afterAttempt(Pregnancy.accept(nextBirth, PROPOSED_GUARDIAN, true, deadline));
        ledger.commitPlan(OWNER, accepted);
        ledger = FamilyLedger.open(file);
        Plan realized = ledger.get(OWNER).advance(0, deadline + 120_000);
        check(realized.lastResult() == LastResult.SUCCESS && realized.pregnancy().remainingTicks() == 90_000,
                "A successful offline result starts a full pregnancy at its first read");
        ledger.commitPlan(OWNER, realized.advance(90_000, deadline + 120_000));
        Child born = ledger.birth(OWNER, FIRST_HOME);
        ledger = FamilyLedger.open(file);
        Plan recovery = ledger.get(OWNER);
        check(born != null && born.id().equals(nextBirth) && ledger.child(nextBirth).equals(born)
                && recovery.pregnancy().phase() == Phase.RECOVERY && recovery.cycle()
                && recovery.cycleTicks() == stopped.cycleTicks(), "Birth keeps the chosen cycle setting and binds exactly one child");
        Plan recovered = recovery.advance(Pregnancy.RECOVERY_TICKS, deadline + 120_000);
        check(recovered.cycleTicks() == stopped.cycleTicks() && recovered.advance(1, deadline + 120_000).cycleTicks()
                == stopped.cycleTicks() + 1, "The saved cycle resumes after recovery");
    }

    private static void failedAtomicReplacement(Path file) throws IOException {
        FamilyLedger ledger = FamilyLedger.open(file);
        Plan ready = Plan.EMPTY.withCycle(true)
                .afterAttempt(Pregnancy.accept(BIRTH, PROPOSED_GUARDIAN, true)).advance(18 * DAY);
        ledger.progress(OWNER, ready);
        Files.createDirectory(file);
        Path blocker = file.resolve("keep.txt");
        blocker.toFile().deleteOnExit();
        Files.writeString(blocker, "Keep this file intact");

        try {
            ledger.birth(OWNER, FIRST_HOME);
            throw new AssertionError("An atomic replacement over a nonempty directory must fail");
        } catch (IOException expected) {
            check(ledger.get(OWNER).equals(ready), "Failed birth rolls the plan back to ready");
            check(ledger.child(BIRTH) == null && ledger.occupant(FIRST_HOME) == null,
                    "Failed birth leaves no child or home binding");
            check(Files.readString(blocker).equals("Keep this file intact"), "Failed replacement preserves destination");
            try (var pendingFiles = Files.newDirectoryStream(file.getParent(), ".erez-family-*.pending")) {
                check(!pendingFiles.iterator().hasNext(), "Failed replacement removes its temporary file");
            }
        }

        Files.delete(blocker);
        Files.delete(file);
        ledger.flush();
        ledger = FamilyLedger.open(file);
        check(ledger.get(OWNER).equals(ready) && ledger.child(BIRTH) == null,
                "Rollback preserves earlier dirty progress and no partial birth reaches disk");
        check(ledger.birth(OWNER, FIRST_HOME) != null, "Retried birth succeeds after removing the blocker");
        ledger = FamilyLedger.open(file);
        check(ledger.childrenFor(OWNER).size() == 1 && ledger.birth(OWNER, FIRST_HOME) == null,
                "Retry publishes exactly one child");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
