package pro.erez.mine;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

/** Deterministic schedules, journal transitions and finite ore stock for a spawn mine. */
public final class MineCyclePolicy {
    public static final int BLOCKS_PER_TICK = 96;
    public static final Duration CLOSING_NOTICE = Duration.ofMinutes(1);

    private static final long NO_SESSION = Long.MIN_VALUE;

    private MineCyclePolicy() {}

    public enum Horizon {
        STARTER(16, 6, 16, "minecraft:stone", new Ore[] {
            new Ore("minecraft:andesite", 130, false), new Ore("minecraft:tuff", 72, false),
            new Ore("minecraft:coal_ore", 68), new Ore("minecraft:iron_ore", 54),
            new Ore("minecraft:copper_ore", 57), new Ore("create:zinc_ore", 32),
            new Ore("modern_industrialization:tin_ore", 25)
        }, hourly(0, 15, 30, 45)),
        INDUSTRIAL(20, 8, 20, "minecraft:tuff", new Ore[] {
            new Ore("minecraft:stone", 580, false), new Ore("minecraft:andesite", 240, false),
            new Ore("mekanism:osmium_ore", 55), new Ore("modern_industrialization:nickel_ore", 46),
            new Ore("modern_industrialization:bauxite_ore", 49), new Ore("hbm:ore_aluminium", 38)
        }, hourly(7, 37)),
        DEEP(16, 10, 16, "minecraft:deepslate", new Ore[] {
            new Ore("minecraft:tuff", 310, false), new Ore("hbm:ore_titanium_deepslate", 31),
            new Ore("hbm:ore_tungsten_deepslate", 16), new Ore("hbm:ore_coltan_deepslate", 9),
            new Ore("hbm:ore_cobalt_deepslate", 10)
        }, new LocalTime[] {LocalTime.of(19, 10), LocalTime.of(21, 10)});

        private final int width;
        private final int height;
        private final int length;
        private final String host;
        private final Ore[] palette;
        private final LocalTime[] resets;

        Horizon(int width, int height, int length, String host, Ore[] palette, LocalTime[] resets) {
            this.width = width;
            this.height = height;
            this.length = length;
            this.host = host;
            this.palette = palette;
            this.resets = resets;
        }

        public int width() {
            return width;
        }

        public int height() {
            return height;
        }

        public int length() {
            return length;
        }

        public int cellCount() {
            return width * height * length;
        }

        public LocalTime[] timesOfDay() {
            return resets.clone();
        }

        boolean isOre(String block) {
            for (Ore entry : palette) {
                if (entry.resource() && entry.block().equals(block)) return true;
            }
            return false;
        }

        public Deposit deposit(long siteSeed, long session) {
            String[] blocks = new String[cellCount()];
            int offset = 0;
            for (Ore ore : palette) {
                Arrays.fill(blocks, offset, offset + ore.count(), ore.block());
                offset += ore.count();
            }
            Arrays.fill(blocks, offset, blocks.length, host);
            long mix = siteSeed ^ Long.rotateLeft(session, 17) ^ Long.rotateLeft(ordinal() + 1L, 49);
            var random = new SplittableRandom(mix);
            for (int index = blocks.length - 1; index > 0; index--) {
                int swap = random.nextInt(index + 1);
                String saved = blocks[swap];
                blocks[swap] = blocks[index];
                blocks[index] = saved;
            }
            return new Deposit(width, length, blocks);
        }
    }

    private record Ore(String block, int count, boolean resource) {
        private Ore(String block, int count) {
            this(block, count, true);
        }
    }

    public static final class Deposit {
        private final int width;
        private final int length;
        private final String[] blocks;

        private Deposit(int width, int length, String[] blocks) {
            this.width = width;
            this.length = length;
            this.blocks = blocks;
        }

        public int size() {
            return blocks.length;
        }

        public String block(int ordinal) {
            return blocks[ordinal];
        }

        public int x(int ordinal) {
            return checked(ordinal) % width;
        }

        public int y(int ordinal) {
            return checked(ordinal) / (width * length);
        }

        public int z(int ordinal) {
            return checked(ordinal) / width % length;
        }

        private int checked(int ordinal) {
            return Objects.checkIndex(ordinal, blocks.length);
        }
    }

    public enum Phase {
        CLOSED, OPEN, NO_ORE, CLOSING, CLEARING, WAITING_FOR_CHUNKS, REFILLING, FAULT;

        boolean admitsMining() {
            return this == OPEN || this == NO_ORE;
        }
    }

    public record Window(Instant began, Instant nextReset) {
        public Window {
            if (!began.isBefore(nextReset)) throw new IllegalArgumentException("Empty mine session.");
        }
    }

    /** Session keys use epoch seconds. Cursor zero includes the case where a refill was committed before its first edit. */
    public record Journal(long completedSession, long pendingSession, int nextCell, boolean faulted) {
        public Journal {
            if (nextCell < 0 || pendingSession == NO_SESSION && nextCell != 0
                || pendingSession != NO_SESSION && pendingSession <= completedSession) {
                throw new IllegalArgumentException("Invalid mine journal.");
            }
        }

        public static Journal empty() {
            return new Journal(NO_SESSION, NO_SESSION, 0, false);
        }

        public Journal markFault() {
            return new Journal(completedSession, pendingSession, nextCell, true);
        }
    }

    /** A non-empty batch may be committed only after all of its cells are written successfully. */
    public record Step(Phase phase, Journal journal, int from, int until) {
        public boolean hasWrites() {
            return until > from;
        }

        public Journal applied(Horizon horizon) {
            if (!hasWrites() || journal.nextCell() != from) {
                throw new IllegalStateException("Only a successful planned batch can advance the journal.");
            }
            if (until == horizon.cellCount()) {
                return new Journal(journal.pendingSession(), NO_SESSION, 0, false);
            }
            return new Journal(journal.completedSession(), journal.pendingSession(), until, false);
        }
    }

    public static Window window(Horizon horizon, ZoneId zone, Instant now) {
        Objects.requireNonNull(horizon, "horizon");
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant previous = Instant.MIN;
        Instant next = Instant.MAX;
        for (int offset = -1; offset <= 1; offset++) {
            LocalDate day = today.plusDays(offset);
            for (LocalTime reset : horizon.resets) {
                Instant at = day.atTime(reset).atZone(zone).toInstant();
                if (!at.isAfter(now) && at.isAfter(previous)) previous = at;
                if (at.isAfter(now) && at.isBefore(next)) next = at;
            }
        }
        return new Window(previous, next);
    }

    public static Step next(Horizon horizon, Window window, Journal journal, Instant now,
                            boolean enabled, boolean occupied, boolean chunksReady, boolean exhausted) {
        return next(horizon, window, journal, now, enabled, occupied, chunksReady, () -> exhausted);
    }

    static Step next(Horizon horizon, Window window, Journal journal, Instant now,
                     boolean enabled, boolean occupied, boolean chunksReady, BooleanSupplier exhausted) {
        if (!enabled) return idle(Phase.CLOSED, journal);
        if (journal.faulted()) return idle(Phase.FAULT, journal);
        if (journal.nextCell() >= horizon.cellCount()) throw new IllegalArgumentException("Journal exceeds mine bounds.");
        long current = window.began().getEpochSecond();
        long pending = journal.pendingSession();
        if (current > Math.max(pending, journal.completedSession())) {
            // A missed period is superseded by the latest one. Mining remains closed until that whole deposit is written.
            journal = new Journal(journal.completedSession(), current, 0, false);
            pending = current;
        }
        if (pending != NO_SESSION) {
            if (occupied) return idle(Phase.CLEARING, journal);
            if (!chunksReady) return idle(Phase.WAITING_FOR_CHUNKS, journal);
            int first = journal.nextCell();
            return new Step(Phase.REFILLING, journal, first, Math.min(first + BLOCKS_PER_TICK, horizon.cellCount()));
        }
        if (!now.isBefore(window.nextReset().minus(CLOSING_NOTICE))) return idle(Phase.CLOSING, journal);
        return idle(exhausted.getAsBoolean() ? Phase.NO_ORE : Phase.OPEN, journal);
    }

    private static Step idle(Phase phase, Journal journal) {
        return new Step(phase, journal, 0, 0);
    }

    private static LocalTime[] hourly(int... minuteMarks) {
        LocalTime[] times = new LocalTime[24 * minuteMarks.length];
        for (int hour = 0; hour < 24; hour++) {
            for (int mark = 0; mark < minuteMarks.length; mark++) {
                times[hour * minuteMarks.length + mark] = LocalTime.of(hour, minuteMarks[mark]);
            }
        }
        return times;
    }
}
