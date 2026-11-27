package pro.erez.metro;

import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class MetroData extends SavedData {
    private static final Factory<MetroData> FACTORY = new Factory<>(MetroData::new, MetroData::load);
    private static final int VERSION = 1;

    enum Stop {
        NS01("НС-01"), COAST("Маячная");

        final String label;

        Stop(String label) {
            this.label = label;
        }

        Stop opposite() {
            return this == NS01 ? COAST : NS01;
        }
    }

    private String planVersion = "";
    private int cursor;
    private boolean built;
    private UUID train;
    private Stop lastStation = Stop.NS01;
    private Stop destination;
    private long departure;
    private long scheduledDeparture;
    private int completedTrips;

    static MetroData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "erez_metro");
    }

    static MetroData family(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "erez_family_metro");
    }

    boolean started() { return !planVersion.isEmpty(); }
    String planVersion() { return planVersion; }
    int cursor() { return cursor; }
    boolean built() { return built; }
    UUID train() { return train; }
    Stop lastStation() { return lastStation; }
    Stop destination() { return destination; }
    long departure() { return departure; }
    long scheduledDeparture() { return scheduledDeparture; }
    int completedTrips() { return completedTrips; }

    void reserve(String version) {
        planVersion = version;
        setDirty();
    }

    void advance(int through) {
        if (cursor == through) return;
        cursor = through;
        setDirty();
    }

    void finish() {
        built = true;
        setDirty();
    }

    void bindTrain(UUID id) {
        train = id;
        setDirty();
    }

    void dispatch(Stop next, long time) {
        destination = next;
        departure = time;
        setDirty();
    }

    void scheduleDeparture(long time) {
        scheduledDeparture = time;
        setDirty();
    }

    void arrive() {
        lastStation = destination;
        destination = null;
        departure = 0;
        completedTrips++;
        setDirty();
    }

    private static MetroData load(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.getInt("Version") != VERSION) throw new IllegalStateException("Unknown metro save format");
        var result = new MetroData();
        result.planVersion = tag.getString("Plan");
        result.cursor = Math.max(0, tag.getInt("Cursor"));
        result.built = tag.getBoolean("Built");
        if (tag.hasUUID("Train")) result.train = tag.getUUID("Train");
        result.lastStation = Stop.valueOf(tag.getString("LastStation"));
        if (tag.contains("Destination")) result.destination = Stop.valueOf(tag.getString("Destination"));
        result.departure = tag.getLong("Departure");
        result.scheduledDeparture = Math.max(0, tag.getLong("ScheduledDeparture"));
        result.completedTrips = Math.max(0, tag.getInt("Trips"));
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Version", VERSION);
        tag.putString("Plan", planVersion);
        tag.putInt("Cursor", cursor);
        tag.putBoolean("Built", built);
        if (train != null) tag.putUUID("Train", train);
        tag.putString("LastStation", lastStation.name());
        if (destination != null) tag.putString("Destination", destination.name());
        tag.putLong("Departure", departure);
        if (scheduledDeparture > 0) tag.putLong("ScheduledDeparture", scheduledDeparture);
        tag.putInt("Trips", completedTrips);
        return tag;
    }
}
