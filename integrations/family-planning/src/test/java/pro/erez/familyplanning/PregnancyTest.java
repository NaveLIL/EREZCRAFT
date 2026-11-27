package pro.erez.familyplanning;

import java.util.UUID;

import pro.erez.familyplanning.Pregnancy.Phase;

public final class PregnancyTest {
    private static final UUID BIRTH = new UUID(0, 1);
    private static final UUID PARTNER = new UUID(0, 2);
    private static final long DAY = Pregnancy.TICKS_PER_DAY;

    private PregnancyTest() {}

    public static void main(String[] args) {
        check(DAY == 24_000L, "Minecraft day length");
        successfulAttempt();
        failedAttempt();
        completedRecovery();
        wallTimeResultAndShortStages();
        validatedState();
        System.out.println("PregnancyTest passed");
    }

    private static void successfulAttempt() {
        Pregnancy attempt = Pregnancy.accept(BIRTH, PARTNER, true);
        assertState(attempt, Phase.PENDING, DAY, 0);
        check(attempt.advance(0) == attempt, "Zero ticks leave state unchanged");
        check(attempt.giveBirth() == attempt, "A pending result cannot start recovery");
        assertState(attempt.advance(DAY - 1), Phase.PENDING, 1, 0);
        assertState(attempt.advance(DAY), Phase.PREGNANT, 17 * DAY, 1);
        assertState(attempt.advance(DAY + 1), Phase.PREGNANT, 17 * DAY - 1, 1);
        check(attempt.advance(DAY - 1).advance(2).equals(attempt.advance(DAY + 1)),
                "A partial increment carries ticks past the result");

        assertState(attempt.advance(6 * DAY - 1), Phase.PREGNANT, 12 * DAY + 1, 1);
        assertState(attempt.advance(6 * DAY), Phase.PREGNANT, 12 * DAY, 2);
        assertState(attempt.advance(12 * DAY - 1), Phase.PREGNANT, 6 * DAY + 1, 2);
        assertState(attempt.advance(12 * DAY), Phase.PREGNANT, 6 * DAY, 3);
        Pregnancy beforeReady = attempt.advance(18 * DAY - 1);
        assertState(beforeReady, Phase.PREGNANT, 1, 3);
        check(beforeReady.giveBirth() == beforeReady, "Birth waits for the full timeline");
        Pregnancy ready = beforeReady.advance(1);
        assertState(ready, Phase.READY, 0, 3);
        check(attempt.advance(18 * DAY).equals(ready), "One increment reaches the same readiness");
        check(attempt.advance(Long.MAX_VALUE).equals(ready), "Extreme advancement stops at readiness");
        check(ready.advance(Long.MAX_VALUE) == ready, "Readiness pauses until explicit birth");
        assertState(attempt, Phase.PENDING, DAY, 0);
    }

    private static void failedAttempt() {
        Pregnancy attempt = Pregnancy.accept(BIRTH, PARTNER, false);
        assertState(attempt.advance(DAY - 1), Phase.PENDING, 1, 0);
        check(!attempt.successful(), "Failure outcome stays fixed");
        check(attempt.advance(DAY) == Pregnancy.EMPTY, "Failure is resolved after one active day");
        check(attempt.advance(Long.MAX_VALUE) == Pregnancy.EMPTY, "Failure discards excess ticks safely");
        check(Pregnancy.EMPTY.advance(Long.MAX_VALUE) == Pregnancy.EMPTY, "Empty state never starts a pregnancy");
    }

    private static void completedRecovery() {
        Pregnancy ready = Pregnancy.accept(BIRTH, PARTNER, true).advance(18 * DAY);
        Pregnancy recovery = ready.giveBirth();
        assertState(recovery, Phase.RECOVERY, 4 * DAY, 0);
        check(recovery.giveBirth() == recovery, "Repeated birth cannot restart recovery");
        Pregnancy beforeComplete = recovery.advance(4 * DAY - 1);
        assertState(beforeComplete, Phase.RECOVERY, 1, 0);
        check(beforeComplete.giveBirth() == beforeComplete, "Late birth retry preserves the remaining tick");
        check(beforeComplete.advance(1) == Pregnancy.EMPTY, "Recovery ends at exactly four days");
        check(recovery.advance(Long.MAX_VALUE) == Pregnancy.EMPTY, "Extreme recovery advancement saturates");
        check(Pregnancy.EMPTY.giveBirth() == Pregnancy.EMPTY, "Finished state cannot give birth again");
    }

    private static void wallTimeResultAndShortStages() {
        long start = 1_800_000_000_000L;
        long reveal = start + 120_000;
        long stageTicks = 25 * FamilyTimeline.MINUTE_TICKS;
        Pregnancy waiting = Pregnancy.accept(BIRTH, PARTNER, true, start);
        check(waiting.remainingTicks(start) == 2 * FamilyTimeline.MINUTE_TICKS, "New pending period is two minutes");
        check(waiting.remainingTicks(reveal - 1) == 1, "Fractional tick rounds up before reveal");
        check(waiting.advance(Long.MAX_VALUE, reveal - 1) == waiting, "Active ticks cannot roll the result early");
        Pregnancy began = waiting.advance(0, reveal + 8_000_000);
        check(began.equals(Pregnancy.plan(BIRTH, PARTNER)), "Offline reveal starts the full first stage");
        assertState(began, Phase.PREGNANT, 3 * stageTicks, 1);
        assertState(began.advance(stageTicks - 1, reveal), Phase.PREGNANT, 2 * stageTicks + 1, 1);
        assertState(began.advance(stageTicks, reveal), Phase.PREGNANT, 2 * stageTicks, 2);
        assertState(began.advance(2 * stageTicks, reveal), Phase.PREGNANT, stageTicks, 3);
        assertState(began.advance(3 * stageTicks, reveal), Phase.READY, 0, 3);
        Pregnancy badRoll = Pregnancy.accept(BIRTH, PARTNER, false, start);
        check(badRoll.advance(0, reveal - 1) == badRoll, "A failed roll also waits two minutes");
        check(badRoll.advance(0, reveal) == Pregnancy.EMPTY, "A failed roll is revealed after two minutes offline");
    }

    private static void validatedState() {
        expectIllegalArgument(() -> Pregnancy.EMPTY.advance(-1));
        expectIllegalArgument(() -> new Pregnancy(BIRTH, PARTNER, Phase.PENDING, 0, true));
        expectIllegalArgument(() -> new Pregnancy(BIRTH, PARTNER, Phase.PREGNANT, DAY, false));
        expectIllegalArgument(() -> new Pregnancy(BIRTH, PARTNER, Phase.READY, 1, true));
        expectIllegalArgument(() -> new Pregnancy(BIRTH, PARTNER, Phase.RECOVERY, 4 * DAY + 1, true));
    }

    private static void assertState(Pregnancy value, Phase phase, long remainingTicks, int stage) {
        check(value.phase() == phase, "Expected phase " + phase + ", got " + value.phase());
        check(value.remainingTicks() == remainingTicks, "Unexpected remaining ticks for " + phase);
        check(value.stage() == stage, "Unexpected appearance stage for " + phase);
        check(BIRTH.equals(value.birthId()) && PARTNER.equals(value.partnerId()), "Attempt identity stays fixed");
    }

    private static void expectIllegalArgument(Runnable run) {
        try {
            run.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
