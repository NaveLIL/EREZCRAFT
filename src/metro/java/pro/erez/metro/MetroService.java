package pro.erez.metro;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;

final class MetroService {
    static final UUID OWNER = UUID.fromString("752ce5e0-36ae-454c-ac5c-730406dc4488");
    static final int BOARDING_TICKS = 100;
    private static final int DOOR_TICKS = 25;
    private static final int ARRIVAL_DWELL_TICKS = 160;
    private static final int TICKET_RADIUS = 2;
    private static final int NEARBY_TRACK_CHUNKS = 2;
    private static final TicketType<ChunkPos> TRAIN_TICKET =
            TicketType.create("erez_metro_train", Comparator.comparingLong(ChunkPos::toLong), 100);

    private final ServerLevel level;
    private final MetroData data;
    private final Map<MetroData.Stop, MetroTrain.Stop> stops;
    private final UUID owner;
    private final List<ChunkPos> routeChunks;
    private final Function<MetroData.Stop, String> label;
    private final Set<ChunkPos> tickets = new HashSet<>();
    private long nextAttempt;
    private long dwellThrough;

    MetroService(ServerLevel level, MetroData data, Map<MetroData.Stop, MetroTrain.Stop> stops) {
        this(level, data, stops, OWNER, List.of(), stop -> stop.label);
    }

    MetroService(ServerLevel level, MetroData data, Map<MetroData.Stop, MetroTrain.Stop> stops,
                 UUID owner, List<ChunkPos> routeChunks, Function<MetroData.Stop, String> label) {
        this.level = level;
        this.data = data;
        this.stops = stops;
        this.owner = owner;
        this.routeChunks = List.copyOf(routeChunks);
        this.label = label;
    }

    void request(ServerPlayer player, MetroData.Stop here) {
        if (!data.built() || MetroTrain.bound(data.train(), owner) == null) {
            player.displayClientMessage(Component.literal("Линия временно закрыта."), true);
            return;
        }
        if (data.destination() != null) {
            player.displayClientMessage(Component.literal(status()), true);
            return;
        }
        boolean local = data.lastStation() == here;
        MetroData.Stop destination = local ? here.opposite() : here;
        dispatch(destination, level.getGameTime() + (local ? BOARDING_TICKS : DOOR_TICKS));
        announce(here, local ? "Посадка. Отправление через 5 секунд." : "Поезд вызван на станцию.");
        if (!local) announce(here.opposite(), "Рейс до станции «" + label.apply(here) + "».");
    }

    void boardForScheduledTrip(long deadline) {
        if (data.destination() != null) return;
        MetroData.Stop origin = data.lastStation();
        dispatch(origin.opposite(), Math.max(deadline, level.getGameTime() + BOARDING_TICKS));
        announce(origin, "Посадка заканчивается. Отправление через 5 секунд.");
    }

    private void dispatch(MetroData.Stop destination, long time) {
        data.dispatch(destination, time);
        nextAttempt = 0;
    }

    void tick() {
        MetroData.Stop next = data.destination();
        if (next == null) {
            long now = level.getGameTime();
            if (now >= dwellThrough) {
                releaseTickets();
            } else if (now % 10 == 0) {
                var parked = stops.get(data.lastStation());
                keepRouteLoaded(parked.rail(), parked);
            }
            return;
        }
        var train = MetroTrain.bound(data.train(), owner);
        if (train == null) {
            releaseTickets();
            return;
        }
        MetroTrain.Stop destination = stops.get(next);
        MetroTrain.Stop origin = stops.get(data.lastStation());
        var at = train.getPositionInDimension(level.dimension()).orElse(origin.rail());
        if (level.getGameTime() % 10 == 0 || tickets.isEmpty()) keepRouteLoaded(at, destination);
        var target = MetroTrain.station(level, destination);
        if (!routeChunks.isEmpty() && target != null) MetroTrain.refreshDestination(train, target);
        if (MetroTrain.arrived(train, target)) {
            MetroTrain.setDoors(level, destination, true);
            data.arrive();
            if (level.dimension().equals(Metro.REGION)) FirstVoyage.arrived(level, train.id, next);
            dwellThrough = level.getGameTime() + ARRIVAL_DWELL_TICKS;
            announce(next, "Станция «" + label.apply(next) + "».");
            return;
        }

        long now = level.getGameTime();
        if (now >= data.departure() - DOOR_TICKS) MetroTrain.setDoors(level, origin, false);
        if (now >= data.departure() && now >= nextAttempt && target != null) {
            MetroTrain.send(train, target);
            nextAttempt = now + 20;
        }
    }

    String status() {
        if (!data.built() || MetroTrain.bound(data.train(), owner) == null) return "Линия временно закрыта.";
        if (data.destination() == null) return "Поезд на станции «" + label.apply(data.lastStation()) + "».";
        long seconds = (data.departure() - level.getGameTime() + 19) / 20;
        if (seconds > 0) return "Рейс до «" + label.apply(data.destination()) + "» через " + seconds + " с.";
        return "Поезд следует до станции «" + label.apply(data.destination()) + "».";
    }

    private void announce(MetroData.Stop station, String message) {
        BlockPos around = stops.get(station).rail();
        level.playSound(null, around, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .65F, .9F);
        var announcement = Component.literal(message);
        for (ServerPlayer player : level.players()) {
            if (around.distToCenterSqr(player.getX(), player.getY(), player.getZ()) <= 32 * 32) {
                player.displayClientMessage(announcement, true);
            }
        }
    }

    private void keepRouteLoaded(BlockPos train, MetroTrain.Stop target) {
        Set<ChunkPos> required = new HashSet<>();
        required.add(new ChunkPos(target.rail()));
        var current = new ChunkPos(train);
        if (routeChunks.isEmpty()) {
            includeM1Track(required, current);
        } else {
            int center = closestTrackChunk(current);
            for (int i = Math.max(0, center - NEARBY_TRACK_CHUNKS);
                    i <= Math.min(routeChunks.size() - 1, center + NEARBY_TRACK_CHUNKS); i++) {
                required.add(routeChunks.get(i));
            }
        }
        for (ChunkPos chunk : tickets) {
            if (!required.contains(chunk)) level.getChunkSource().removeRegionTicket(TRAIN_TICKET, chunk, TICKET_RADIUS, chunk);
        }
        for (ChunkPos chunk : required) level.getChunkSource().addRegionTicket(TRAIN_TICKET, chunk, TICKET_RADIUS, chunk);
        tickets.clear();
        tickets.addAll(required);
    }

    private static void includeM1Track(Set<ChunkPos> required, ChunkPos current) {
        int min = SectionPos.blockToSectionCoord(MetroLinePlan.ARCHITECTURE.firstTrack());
        int max = SectionPos.blockToSectionCoord(MetroLinePlan.ARCHITECTURE.lastTrack());
        int center = Math.clamp(current.z, min, max);
        // Create checks the carriage's approach ahead of the marker too, including behind each stop.
        for (int z = Math.max(min, center - NEARBY_TRACK_CHUNKS); z <= Math.min(max, center + NEARBY_TRACK_CHUNKS); z++) {
            required.add(new ChunkPos(current.x, z));
        }
    }

    private int closestTrackChunk(ChunkPos current) {
        int closest = 0;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < routeChunks.size(); i++) {
            ChunkPos candidate = routeChunks.get(i);
            long dx = (long) candidate.x - current.x;
            long dz = (long) candidate.z - current.z;
            long distance = dx * dx + dz * dz;
            if (distance < best) {
                best = distance;
                closest = i;
            }
        }
        return closest;
    }

    void releaseTickets() {
        for (ChunkPos chunk : tickets) level.getChunkSource().removeRegionTicket(TRAIN_TICKET, chunk, TICKET_RADIUS, chunk);
        tickets.clear();
    }
}
