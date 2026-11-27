package pro.erez.familyplanning;

import java.util.Objects;

final class FamilyTimeline {
    static final long DAY_TICKS = 24_000L;
    static final long MINUTE_TICKS = 1_200L;
    static final long CYCLE_TICKS = 40 * MINUTE_TICKS;
    private static final long LEGACY_CYCLE_TICKS = 12 * DAY_TICKS;

    private FamilyTimeline() {}

    enum Phase {
        MENSTRUATION(25, 0, 8, 0, 3),
        FOLLICULAR(45, 8, 20, 3, 7),
        OVULATION(65, 20, 32, 7, 9),
        LUTEAL(35, 32, 40, 9, 12);

        private final int chancePercent;
        private final long startTick;
        private final long endTick;
        private final long legacyStartTick;
        private final long legacyEndTick;

        Phase(int chancePercent, int startMinute, int endMinute, int legacyStartDay, int legacyEndDay) {
            this.chancePercent = chancePercent;
            startTick = startMinute * MINUTE_TICKS;
            endTick = endMinute * MINUTE_TICKS;
            legacyStartTick = legacyStartDay * DAY_TICKS;
            legacyEndTick = legacyEndDay * DAY_TICKS;
        }

        int chancePercent() {
            return chancePercent;
        }
    }

    static Phase phaseAt(long elapsedTicks) {
        long tick = tickInCycle(elapsedTicks);
        if (tick < Phase.MENSTRUATION.endTick) return Phase.MENSTRUATION;
        if (tick < Phase.FOLLICULAR.endTick) return Phase.FOLLICULAR;
        if (tick < Phase.OVULATION.endTick) return Phase.OVULATION;
        return Phase.LUTEAL;
    }

    static long ticksUntilNextPhase(long elapsedTicks) {
        return phaseAt(elapsedTicks).endTick - tickInCycle(elapsedTicks);
    }

    static long migrateLegacyCycleTicks(long elapsedTicks) {
        if (elapsedTicks < 0) throw new IllegalArgumentException("Elapsed cycle ticks cannot be negative");
        long tick = elapsedTicks % LEGACY_CYCLE_TICKS;
        for (Phase phase : Phase.values()) {
            if (tick < phase.legacyEndTick) {
                return phase.startTick + (tick - phase.legacyStartTick) * (phase.endTick - phase.startTick)
                    / (phase.legacyEndTick - phase.legacyStartTick);
            }
        }
        throw new IllegalStateException("Unknown legacy cycle phase");
    }

    private static long tickInCycle(long elapsedTicks) {
        if (elapsedTicks < 0) throw new IllegalArgumentException("Elapsed cycle ticks cannot be negative");
        return elapsedTicks % CYCLE_TICKS;
    }

    static boolean succeeds(Phase phase, int roll) {
        Objects.requireNonNull(phase, "phase");
        if (roll < 0 || roll > 99) {
            throw new IllegalArgumentException("Roll must be between 0 and 99");
        }
        return roll < phase.chancePercent();
    }
}
