package pro.erez.familyplanning;

import java.util.Objects;
import java.util.UUID;

/** An accepted attempt keeps its outcome and timing cohort through restarts. */
public record Pregnancy(UUID birthId, UUID partnerId, Phase phase, long remainingTicks, boolean successful,
                        boolean condensed, long resultAtMillis) {
    public static final long TICKS_PER_DAY = FamilyTimeline.DAY_TICKS;
    public static final long PENDING_TICKS = TICKS_PER_DAY;
    public static final long GESTATION_TICKS = 17 * TICKS_PER_DAY;
    public static final long RECOVERY_TICKS = 4 * TICKS_PER_DAY;
    public static final Pregnancy EMPTY = new Pregnancy(null, null, Phase.EMPTY, 0, false);

    private static final long LEGACY_TOTAL_TICKS = PENDING_TICKS + GESTATION_TICKS;
    private static final long STAGE_TICKS = 25 * FamilyTimeline.MINUTE_TICKS;
    private static final long CONDENSED_GESTATION_TICKS = 3 * STAGE_TICKS;
    private static final long RESULT_DELAY_MILLIS = 120_000L;
    private static final long RESULT_DELAY_TICKS = 2 * FamilyTimeline.MINUTE_TICKS;

    public enum Phase {
        EMPTY,
        PENDING,
        PREGNANT,
        READY,
        RECOVERY
    }

    public Pregnancy {
        Objects.requireNonNull(phase, "phase");
        if (phase == Phase.EMPTY) {
            if (birthId != null || partnerId != null || remainingTicks != 0 || successful || condensed) {
                throw new IllegalArgumentException("An empty pregnancy cannot carry an attempt");
            }
        } else {
            Objects.requireNonNull(birthId, "birthId");
            Objects.requireNonNull(partnerId, "partnerId");
            if (phase != Phase.PENDING && !successful) {
                throw new IllegalArgumentException("Only a pending attempt can have an unsuccessful outcome");
            }
            boolean validTicks = switch (phase) {
                case EMPTY, READY -> remainingTicks == 0;
                case PENDING -> condensed ? remainingTicks == RESULT_DELAY_TICKS
                    : remainingTicks > 0 && remainingTicks <= PENDING_TICKS;
                case PREGNANT -> remainingTicks > 0
                    && remainingTicks <= (condensed ? CONDENSED_GESTATION_TICKS : GESTATION_TICKS);
                case RECOVERY -> remainingTicks > 0 && remainingTicks <= RECOVERY_TICKS;
            };
            if (!validTicks) {
                throw new IllegalArgumentException("Countdown is outside the " + phase + " phase");
            }
        }
        boolean waitsForDeadline = condensed && phase == Phase.PENDING;
        if (waitsForDeadline ? resultAtMillis <= 0 : resultAtMillis != 0) {
            throw new IllegalArgumentException("Invalid result deadline");
        }
    }

    public Pregnancy(UUID birthId, UUID partnerId, Phase phase, long remainingTicks, boolean successful) {
        this(birthId, partnerId, phase, remainingTicks, successful, false, 0);
    }

    /** Older persisted attempts used active ticks even during the pending interval. */
    public static Pregnancy accept(UUID birthId, UUID partnerId, boolean successful) {
        return new Pregnancy(birthId, partnerId, Phase.PENDING, PENDING_TICKS, successful);
    }

    public static Pregnancy accept(UUID birthId, UUID partnerId, boolean successful, long nowEpochMillis) {
        if (nowEpochMillis < 0) throw new IllegalArgumentException("Invalid acceptance time");
        return new Pregnancy(birthId, partnerId, Phase.PENDING, RESULT_DELAY_TICKS, successful,
            true, Math.addExact(nowEpochMillis, RESULT_DELAY_MILLIS));
    }

    public static Pregnancy plan(UUID birthId, UUID partnerId) {
        return new Pregnancy(birthId, partnerId, Phase.PREGNANT, CONDENSED_GESTATION_TICKS, true, true, 0);
    }

    public boolean active() {
        return phase == Phase.PENDING || phase == Phase.PREGNANT || phase == Phase.READY;
    }

    public long remainingTicks(long nowEpochMillis) {
        if (!condensed || phase != Phase.PENDING) return remainingTicks;
        long remainingMillis = Math.clamp(resultAtMillis - Math.max(0, nowEpochMillis), 0, RESULT_DELAY_MILLIS);
        return Math.ceilDiv(remainingMillis, 50);
    }

    /** Advances the attempt and stops at the explicit birth action. */
    public Pregnancy advance(long activeTicks) {
        return advance(activeTicks, System.currentTimeMillis());
    }

    public Pregnancy advance(long activeTicks, long nowEpochMillis) {
        if (activeTicks < 0) {
            throw new IllegalArgumentException("Active ticks cannot be negative");
        }
        if (condensed && phase == Phase.PENDING) {
            if (nowEpochMillis < resultAtMillis) return this;
            // Time spent offline or waiting for the result is never counted as gestation.
            return successful ? plan(birthId, partnerId) : EMPTY;
        }
        if (activeTicks == 0) {
            return this;
        }
        return switch (phase) {
            case EMPTY, READY -> this;
            case PENDING -> {
                if (activeTicks < remainingTicks) {
                    yield withPhase(phase, remainingTicks - activeTicks);
                }
                if (!successful) {
                    yield EMPTY;
                }
                yield withPhase(Phase.PREGNANT, GESTATION_TICKS).advance(activeTicks - remainingTicks, nowEpochMillis);
            }
            case PREGNANT -> activeTicks < remainingTicks
                    ? withPhase(phase, remainingTicks - activeTicks)
                    : withPhase(Phase.READY, 0);
            case RECOVERY -> activeTicks < remainingTicks
                    ? withPhase(phase, remainingTicks - activeTicks)
                    : EMPTY;
        };
    }

    /** A retry cannot advance recovery or create a second birth. */
    public Pregnancy giveBirth() {
        return phase == Phase.READY ? withPhase(Phase.RECOVERY, RECOVERY_TICKS) : this;
    }

    /** Old pregnancies keep their original appearance thresholds. */
    public int stage() {
        return switch (phase) {
            case PREGNANT -> condensed ? 1 + (int) ((CONDENSED_GESTATION_TICKS - remainingTicks) / STAGE_TICKS)
                : 1 + (int) ((LEGACY_TOTAL_TICKS - remainingTicks) / (LEGACY_TOTAL_TICKS / 3));
            case READY -> 3;
            default -> 0;
        };
    }

    private Pregnancy withPhase(Phase next, long ticks) {
        return new Pregnancy(birthId, partnerId, next, ticks, successful, condensed, 0);
    }
}
