package pro.erez.metro;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.station.GlobalStation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

final class M2PassengerInfo {
    private record Arrival(Train train, int ticks) {}

    private final Map<String, Arrival> arrivals = new HashMap<>();

    void update(List<Train> trains, String turnaround) {
        arrivals.clear();
        for (var train : trains) {
            var schedule = train.runtime;
            if (schedule.getSchedule() == null || schedule.paused || schedule.completed) continue;
            var current = train.getCurrentStation();
            int held = 0;
            if (current != null && current.name.equals(turnaround) && schedule.state == ScheduleRuntime.State.POST_TRANSIT
                    && schedule.conditionContext.size() == 1) {
                held = Math.max(0, -schedule.conditionContext.getFirst().getInt("Time"));
            }
            for (var prediction : schedule.submitPredictions()) {
                if (prediction.ticks <= 0) continue;
                var arrival = new Arrival(train, prediction.ticks + held);
                arrivals.merge(prediction.destination, arrival, (a, b) -> a.ticks <= b.ticks ? a : b);
            }
        }
    }

    String trainName(GlobalStation station) {
        var present = station.getPresentTrain();
        if (present != null) return present.name.getString();
        var arrival = arrivals.get(station.name);
        return arrival == null ? "Линия М2" : arrival.train.name.getString();
    }

    Component status(GlobalStation station) {
        if (station.getPresentTrain() != null) return Component.literal("Посадка");
        var arrival = arrivals.get(station.name);
        if (arrival == null) return Component.literal("Уточняем время прибытия");
        int seconds = (arrival.ticks + 19) / 20;
        if (seconds < 60) return Component.literal("Прибытие менее чем через минуту");
        return Component.literal("Прибытие ≈ " + (seconds + 30) / 60 + " мин");
    }
}
