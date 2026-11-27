package pro.erez.mine;

import java.util.function.IntFunction;

/** Finds ore in a completed deposit without loading its chunks or delaying a refill. */
final class MineOreScan {
    static final int CELLS_PER_TICK = 96;
    static final int SWEEP_INTERVAL = 20;

    enum Sample {
        ORE, OTHER, UNLOADED
    }

    private long session = Long.MIN_VALUE;
    private long nextTick = Long.MIN_VALUE;
    private int cursor;
    private int lastOre = -1;
    private boolean exhausted;

    boolean observe(long currentSession, long tick, int cells, IntFunction<Sample> sample) {
        if (session != currentSession) {
            session = currentSession;
            nextTick = tick;
            cursor = 0;
            lastOre = -1;
            exhausted = false;
        }
        if (tick < nextTick) return exhausted;

        int remaining = CELLS_PER_TICK;
        if (lastOre >= 0) {
            if (sample.apply(lastOre) == Sample.ORE) {
                nextTick = tick + SWEEP_INTERVAL;
                return false;
            }
            remaining--;
            lastOre = -1;
        }

        for (int until = Math.min(cursor + remaining, cells); cursor < until; cursor++) {
            switch (sample.apply(cursor)) {
                case ORE -> {
                    lastOre = cursor;
                    return finish(tick, false);
                }
                case UNLOADED -> {
                    return finish(tick, exhausted);
                }
                case OTHER -> { }
            }
        }
        if (cursor == cells) return finish(tick, true);

        nextTick = tick + 1;
        return exhausted;
    }

    private boolean finish(long tick, boolean depleted) {
        cursor = 0;
        nextTick = tick + SWEEP_INTERVAL;
        exhausted = depleted;
        return exhausted;
    }
}
