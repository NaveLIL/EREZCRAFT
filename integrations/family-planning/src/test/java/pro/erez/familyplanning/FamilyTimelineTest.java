package pro.erez.familyplanning;

import pro.erez.familyplanning.FamilyTimeline.Phase;

public final class FamilyTimelineTest {
    public static void main(String[] args) {
        long day = FamilyTimeline.DAY_TICKS;
        long minute = FamilyTimeline.MINUTE_TICKS;
        long cycle = 40 * minute;
        check(day == 24_000L, "In-game day is 24000 ticks");
        check(FamilyTimeline.CYCLE_TICKS == cycle, "Cycle takes 40 minutes at 20 TPS");
        check(FamilyTimeline.phaseAt(0) == Phase.MENSTRUATION, "Cycle starts at menstruation");
        check(FamilyTimeline.phaseAt(8 * minute - 1) == Phase.MENSTRUATION, "Last menstruation tick");
        check(FamilyTimeline.phaseAt(8 * minute) == Phase.FOLLICULAR, "Start of follicular phase");
        check(FamilyTimeline.phaseAt(20 * minute - 1) == Phase.FOLLICULAR, "Last follicular tick");
        check(FamilyTimeline.phaseAt(20 * minute) == Phase.OVULATION, "Start of ovulation");
        check(FamilyTimeline.phaseAt(32 * minute - 1) == Phase.OVULATION, "Last ovulation tick");
        check(FamilyTimeline.phaseAt(32 * minute) == Phase.LUTEAL, "Start of luteal phase");
        check(FamilyTimeline.phaseAt(cycle - 1) == Phase.LUTEAL, "Last cycle tick");
        check(FamilyTimeline.phaseAt(cycle) == Phase.MENSTRUATION, "Next cycle restarts");
        check(FamilyTimeline.phaseAt(2 * cycle + 20 * minute) == Phase.OVULATION, "Later cycles keep the same boundaries");
        check(FamilyTimeline.phaseAt(Long.MAX_VALUE) == FamilyTimeline.phaseAt(Long.MAX_VALUE % cycle),
                "Large elapsed tick values wrap without overflow");

        check(FamilyTimeline.ticksUntilNextPhase(0) == 8 * minute, "Initial phase time");
        check(FamilyTimeline.ticksUntilNextPhase(8 * minute) == 12 * minute, "Next phase duration");
        check(FamilyTimeline.ticksUntilNextPhase(8 * minute - 1) == 1, "Time until boundary");
        check(FamilyTimeline.ticksUntilNextPhase(cycle + 32 * minute) == 8 * minute, "Time wraps with cycle");

        check(FamilyTimeline.migrateLegacyCycleTicks(0) == 0, "Legacy start is unchanged");
        check(FamilyTimeline.migrateLegacyCycleTicks(3 * day) == 8 * minute, "Legacy follicular start");
        check(FamilyTimeline.migrateLegacyCycleTicks(5 * day) == 14 * minute, "Halfway through legacy follicular");
        check(FamilyTimeline.migrateLegacyCycleTicks(7 * day) == 20 * minute, "Legacy ovulation start");
        check(FamilyTimeline.migrateLegacyCycleTicks(9 * day) == 32 * minute, "Legacy luteal start");
        check(FamilyTimeline.migrateLegacyCycleTicks(21 * day) == 32 * minute, "Legacy cycles wrap before conversion");
        check(FamilyTimeline.migrateLegacyCycleTicks(12 * day - 1) == cycle - 1, "Legacy cycle tail");

        checkChance(Phase.MENSTRUATION, 25);
        checkChance(Phase.FOLLICULAR, 45);
        checkChance(Phase.OVULATION, 65);
        checkChance(Phase.LUTEAL, 35);
        expectIllegalArgument(() -> FamilyTimeline.phaseAt(-1));
        expectIllegalArgument(() -> FamilyTimeline.ticksUntilNextPhase(-1));
        expectIllegalArgument(() -> FamilyTimeline.migrateLegacyCycleTicks(-1));
        expectIllegalArgument(() -> FamilyTimeline.succeeds(Phase.OVULATION, -1));
        expectIllegalArgument(() -> FamilyTimeline.succeeds(Phase.OVULATION, 100));
        expectFailure(NullPointerException.class, () -> FamilyTimeline.succeeds(null, 0));
        System.out.println("FamilyTimelineTest passed");
    }

    private static void checkChance(Phase phase, int expected) {
        check(phase.chancePercent() == expected, "Chance for " + phase);
        for (int roll = 0; roll < 100; roll++) {
            check(FamilyTimeline.succeeds(phase, roll) == (roll < expected),
                    "Roll " + roll + " for " + phase + " uses the exclusive percentage boundary");
        }
    }

    private static void expectIllegalArgument(Runnable operation) {
        expectFailure(IllegalArgumentException.class, operation);
    }

    private static void expectFailure(Class<? extends RuntimeException> type, Runnable operation) {
        try {
            operation.run();
        } catch (RuntimeException failure) {
            check(type.isInstance(failure), "Expected " + type + ", received " + failure.getClass());
            return;
        }
        throw new AssertionError("Expected exception " + type);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
