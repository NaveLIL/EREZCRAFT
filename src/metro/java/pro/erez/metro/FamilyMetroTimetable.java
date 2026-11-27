package pro.erez.metro;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.TrainEditPacket.TrainEditReturnPacket;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.PacketDistributor;

/** A three-minute departure interval for the single reversible M2 train. */
final class FamilyMetroTimetable {
    private static final int TICKS_PER_SECOND = 20;
    private static final int DEPARTURE_INTERVAL = 180 * TICKS_PER_SECOND;
    private static final int MIN_PLATFORM_TIME = 30 * TICKS_PER_SECOND;
    private static final int FIRST_DEPARTURE = 60 * TICKS_PER_SECOND;
    private static final int ESTIMATED_TRAVEL_TIME = 105 * TICKS_PER_SECOND;
    private static final int ACCENT = 0xA2E6D6;
    private static final int MUTED = 0xB4C4D1;

    private final ServerLevel level;
    private final FamilyMetroPlan plan;
    private final MetroData data;
    private final MetroService service;

    FamilyMetroTimetable(ServerLevel level, FamilyMetroPlan plan, MetroData data, MetroService service) {
        this.level = level;
        this.plan = plan;
        this.data = data;
        this.service = service;
    }

    void tick() {
        long now = level.getGameTime();
        var previousDestination = data.destination();
        long previousDeparture = data.departure();
        service.tick();

        if (previousDestination != null && data.destination() == null) {
            data.scheduleDeparture(Math.max(now + MIN_PLATFORM_TIME, previousDeparture + DEPARTURE_INTERVAL));
        }
        if (data.destination() == null && data.scheduledDeparture() == 0) {
            data.scheduleDeparture(now + FIRST_DEPARTURE);
        }

        boolean refreshBoards = now % TICKS_PER_SECOND == 0;
        boolean departureDue = data.destination() == null
                && now >= data.scheduledDeparture() - MetroService.BOARDING_TICKS;
        if (!refreshBoards && !departureDue) return;
        Train train = MetroTrain.bound(data.train(), plan.owner);
        if (departureDue && train != null) {
            service.boardForScheduledTrip(data.scheduledDeparture());
        }
        if (refreshBoards) {
            updateTrainName(train);
            for (var stop : MetroData.Stop.values()) updateBoard(stop, train, now);
        }
    }

    String name() {
        var train = MetroTrain.bound(data.train(), plan.owner);
        return train == null ? FamilyMetroPlan.NAME : train.name.getString();
    }

    private static void updateTrainName(Train train) {
        if (train == null || !FamilyMetroPlan.PREVIOUS_NAME.equals(train.name.getString())) return;
        train.name = Component.literal(FamilyMetroPlan.NAME);
        Create.RAILWAYS.markTracksDirty();
        PacketDistributor.sendToAllPlayers(new TrainEditReturnPacket(
                train.id, FamilyMetroPlan.NAME, train.icon.getId(), train.mapColorIndex));
    }

    private void updateBoard(MetroData.Stop here, Train train, long now) {
        String state;
        String detail;
        var origin = data.lastStation();
        var target = data.destination();
        long waitUntilDeparture = (target == null ? data.scheduledDeparture() : data.departure()) - now;
        if (train == null) {
            state = "Движение приостановлено";
            detail = "Ожидайте поезд";
        } else if (target != null && waitUntilDeparture <= 0 && train.navigation.isActive()) {
            state = here == target ? "Поезд едет сюда" : "Поезд ушёл → " + label(target);
            long untilNextDeparture = target == here ? 0 : Math.max(MIN_PLATFORM_TIME,
                    DEPARTURE_INTERVAL - ESTIMATED_TRAVEL_TIME);
            detail = estimate(waitUntilDeparture + ESTIMATED_TRAVEL_TIME
                    + (target == here ? 0 : untilNextDeparture + ESTIMATED_TRAVEL_TIME));
        } else if (here == origin) {
            state = "Посадка → " + label(here.opposite());
            detail = waitUntilDeparture > 0 ? "Отправление через " + countdown(waitUntilDeparture)
                    : "Ожидаем отправления";
        } else {
            state = "Поезд на станции «" + label(origin) + "»";
            detail = waitUntilDeparture > 0 || target == null ? estimate(waitUntilDeparture + ESTIMATED_TRAVEL_TIME)
                    : "Ожидаем отправления поезда";
        }
        FamilyMetroBoard.update(level, plan.stops.get(here),
                train == null ? FamilyMetroPlan.NAME : train.name.getString(),
                Component.literal(state).withStyle(style -> style.withColor(ACCENT)),
                Component.literal(detail).withStyle(style -> style.withColor(MUTED)));
    }

    private String label(MetroData.Stop stop) {
        return plan.stops.get(stop).name();
    }

    private static String estimate(long ticks) {
        return ticks > 0 ? "Прибытие ≈ " + countdown(ticks) : "Уточняем время прибытия";
    }

    private static String countdown(long ticks) {
        long seconds = (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
