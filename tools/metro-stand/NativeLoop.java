package pro.erez.metro;

import com.google.gson.GsonBuilder;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Stand.ID, value = Dist.CLIENT)
public final class NativeLoop {
    private static boolean opened;
    private static boolean finished;
    private static int phase;
    private static int ticks;
    private static CompletableFuture<?> work;
    private static Set<ChunkPos> chunks;
    private static volatile Bench bench;

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        Path profile = client.gameDirectory.toPath();
        if (finished || !Files.isRegularFile(profile.resolve(".run-m2-loop"))) return;
        try {
            if (!opened && client.screen instanceof TitleScreen) {
                opened = true;
                client.options.pauseOnLostFocus = false;
                client.options.hideGui = true;
                client.options.fov().set(78);
                client.options.bobView().set(false);
                var settings = new LevelSettings("М2 · Стенд", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                        true, new GameRules(), WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows().createFreshLevel("m2-loop", settings,
                        new WorldOptions(805171L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.screen);
                return;
            }
            var server = client.getSingleplayerServer();
            if (server == null || client.player == null || client.level == null || client.screen != null) return;
            if (work != null) {
                if (!work.isDone()) return;
                work.join();
                work = null;
            }
            if (bench != null && bench.failure != null) throw new IllegalStateException("Closed route test failed", bench.failure);
            FleetStand.check(++ticks < 12000, "Timed out at phase " + phase + " · " + (bench == null ? "" : bench.status));
            UUID player = client.player.getUUID();
            ServerLevel level = server.overworld();
            switch (phase) {
                case 0 -> {
                    client.mouseHandler.releaseMouse();
                    work = server.submit(() -> {
                        chunks = LoopStand.build(level);
                        camera(level, player, 13, 88, -45, -90, 35);
                    });
                    next();
                }
                case 1 -> {
                    if (ticks < 70) return;
                    work = server.submit(() -> bench = new Bench(level,
                            LoopStand.assemble(level, server.getPlayerList().getPlayer(player))));
                    next();
                }
                case 2 -> {
                    if (ticks < 65) return;
                    work = server.submit(() -> {
                        camera(level, player, 57, 89, -151, 132, 43);
                        bench.start();
                    });
                    next();
                }
                case 3 -> {
                    if (bench.northPhotoTick == 0) return;
                    shot(client, "01-loop-north.png");
                    work = server.submit(() -> camera(level, player, -12, 89, 70, -46, 46));
                    next();
                }
                case 4 -> {
                    if (bench.southPhotoTick == 0) return;
                    shot(client, "02-loop-south.png");
                    next();
                }
                case 5 -> {
                    if (bench.proof == null) return;
                    Files.writeString(profile.resolve("loop-proof.json"), bench.proof);
                    work = server.submit(() -> {
                        release(level);
                        camera(level, player, 2, 77, -25, -35, 15);
                    });
                    next();
                }
                case 6 -> {
                    if (ticks < 20) return;
                    finished = true;
                    client.stop();
                }
                default -> throw new IllegalStateException("Unknown closed route phase");
            }
        } catch (Throwable failure) {
            finished = true;
            failure.printStackTrace();
            try {
                Files.writeString(profile.resolve("loop-failure.txt"),
                        failure + "\n" + (bench == null ? "" : bench.status));
            } catch (Exception writeFailure) {
                failure.addSuppressed(writeFailure);
            }
            client.stop();
        }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        Bench active = bench;
        if (active == null || active.level.getServer() != event.getServer()
                || !active.running || active.failure != null || active.proof != null) return;
        try {
            active.sample();
        } catch (RuntimeException failure) {
            active.failure = failure;
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (chunks != null) release(event.getServer().overworld());
    }

    private static void release(ServerLevel level) {
        if (chunks == null) return;
        chunks.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        chunks = null;
    }

    private static void camera(ServerLevel level, UUID id, double x, double y, double z, float yaw, float pitch) {
        var player = level.getServer().getPlayerList().getPlayer(id);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, x, y, z, yaw, pitch);
    }

    private static void shot(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(), message ->
                System.out.println("M2 loop screenshot " + name));
    }

    private static void next() {
        ticks = 0;
        System.out.println("M2 loop phase " + (++phase));
    }

    private static final class Bench {
        final ServerLevel level;
        final List<Trip> trips;
        boolean running;
        volatile long northPhotoTick;
        volatile long southPhotoTick;
        volatile String proof;
        volatile String status = "";
        volatile RuntimeException failure;

        Bench(ServerLevel level, List<FleetStand.Run> trains) {
            this.level = level;
            this.trips = List.of(new Trip(trains.getFirst(), 0), new Trip(trains.getLast(), 3));
        }

        void start() {
            LoopStand.start(level, trips.stream().map(trip -> trip.run).toList());
            long now = level.getGameTime();
            trips.forEach(trip -> trip.lastArrival = now);
            running = true;
        }

        void sample() {
            long now = level.getGameTime();
            for (var trip : trips) {
                trip.sample(level, now);
                if (trip.northTurnVisible && northPhotoTick == 0) northPhotoTick = now;
                if (trip.southTurnVisible && northPhotoTick != 0 && now >= northPhotoTick + 50 && southPhotoTick == 0) {
                    southPhotoTick = now;
                }
            }
            if (now % 100 == 0) {
                status = String.join(" · ", trips.stream().map(Trip::status).toList());
                System.out.println("M2 loop " + status);
            }
            if (!trips.stream().allMatch(Trip::done)) return;
            FleetStand.check(northPhotoTick != 0 && southPhotoTick != 0, "Missing live screenshots at the turnouts");
            var evidence = new LinkedHashMap<String, Object>();
            evidence.put("passed", true);
            evidence.put("carsPerTrain", List.of(3, 3));
            evidence.put("nativeCyclicTimetable", true);
            evidence.put("signalBoundaries", LoopStand.SIGNALS.size());
            evidence.put("passengerDwellSeconds", FleetStand.DWELL_SECONDS);
            evidence.put("turnaroundDwellSeconds", 3);
            evidence.put("northPhotoTick", northPhotoTick);
            evidence.put("southPhotoTick", southPhotoTick);
            evidence.put("trains", trips.stream().map(Trip::evidence).toList());
            proof = new GsonBuilder().setPrettyPrinting().create().toJson(evidence);
        }
    }

    private static final class Trip {
        final FleetStand.Run run;
        final List<Map<String, Object>> arrivals = new ArrayList<>();
        final List<Long> dwellTimes = new ArrayList<>();
        final int startingIndex;
        int nextIndex;
        int activeIndex = -1;
        int departures;
        int southChanges;
        int northChanges;
        long lastArrival;
        long lastDeparture;
        long stoppedForSignal;
        long maxSignalWait;
        long longestTravel;
        boolean doorStateSeen;
        boolean traveledOnBranch;
        boolean northTurnVisible;
        boolean southTurnVisible;

        Trip(FleetStand.Run run, int startingIndex) {
            this.run = run;
            this.startingIndex = startingIndex;
            nextIndex = startingIndex;
        }

        void sample(ServerLevel level, long now) {
            var train = run.train;
            FleetStand.check(!train.derailed && !train.invalid, "Train left the railway " + train.name.getString());
            for (var stop : LoopStand.STOPS) {
                var station = MetroTrain.station(level, stop);
                if (station != null) MetroTrain.refreshDestination(train, station);
            }
            FleetStand.check(now - lastArrival < 1000, "Train made no scheduled arrival for 50 seconds: " + status());
            var station = train.getCurrentStation();
            var cars = run.entities(level);
            FleetStand.check(cars.size() == 3, "Only " + cars.size() + " cars were available: " + status());
            var moving = Math.abs(train.speed) > .07;
            var stationaryAtSignal = train.navigation.waitingForSignal != null && Math.abs(train.speed) < .01;
            stoppedForSignal = stationaryAtSignal ? stoppedForSignal + 1 : 0;
            maxSignalWait = Math.max(maxSignalWait, stoppedForSignal);
            FleetStand.check(stoppedForSignal < 400, "Stopped at the same signal for 20 seconds: " + status());
            northTurnVisible = false;
            southTurnVisible = false;

            if (station != null) {
                recordStation(level, cars, station.name, now, moving);
                return;
            }
            if (activeIndex >= 0) {
                var stop = LoopStand.STOPS.get(activeIndex);
                FleetStand.check(doorStateSeen, "Missing verified doors at " + stop.name());
                long dwell = now - lastArrival;
                FleetStand.check(dwell >= LoopStand.dwellSeconds(stop) * 20L, "Short platform dwell at " + stop.name());
                dwellTimes.add(dwell);
                departures++;
                lastDeparture = now;
                activeIndex = -1;
            }
            if (!moving) return;
            FleetStand.check(cars.stream().allMatch(car -> countDoors(car, null, level) == 0),
                    "Passenger door open in motion " + train.name.getString());
            if (nextIndex != 2 && nextIndex != 5) return;
            boolean south = nextIndex == 2;
            train.forEachTravellingPoint(point -> {
                Vec3 pos = point.getPosition(train.graph);
                if (south && pos.x > 2 && pos.x < 9 && pos.z > 61 && pos.z < 90) southTurnVisible = true;
                if (!south && pos.x > 33 && pos.x < 41 && pos.z > -176 && pos.z < -146) northTurnVisible = true;
            });
            traveledOnBranch |= southTurnVisible || northTurnVisible;
        }

        private void recordStation(ServerLevel level, List<CarriageContraptionEntity> cars, String stationName,
                                   long now, boolean moving) {
            if (activeIndex < 0) {
                var stop = LoopStand.STOPS.get(nextIndex);
                FleetStand.check(stop.name().equals(stationName), "Unexpected stop " + stationName + " · " + status());
                if (nextIndex == 2 || nextIndex == 5) {
                    FleetStand.check(traveledOnBranch, "Train reached the exit without a recorded turnout crossing: " + status());
                    if (nextIndex == 2) southChanges++;
                    else northChanges++;
                }
                if (lastDeparture != 0) longestTravel = Math.max(longestTravel, now - lastDeparture);
                run.train.forEachTravellingPoint(point -> {
                    var pos = point.getPosition(run.train.graph);
                    FleetStand.check(Math.abs(pos.x - (stop.rail().getX() + .5)) < .15,
                            "A bogey missed the scheduled platform track at " + stop.name());
                });
                arrivals.add(Map.of("station", stationName, "tick", now, "trackX", stop.rail().getX()));
                activeIndex = nextIndex;
                nextIndex = (nextIndex + 1) % LoopStand.STOPS.size();
                lastArrival = now;
                doorStateSeen = false;
                traveledOnBranch = false;
                if (arrivals.size() > 1 && (arrivals.size() - 1) % LoopStand.STOPS.size() == 0) {
                    System.out.println("M2 loop completed " + run.train.name.getString() + " lap " + laps() + " at " + now);
                }
            }
            if (moving || now - lastArrival < 8) return;
            var stop = LoopStand.STOPS.get(activeIndex);
            boolean pocket = LoopStand.isPocket(stop);
            var counts = cars.stream().map(car -> countDoors(car, pocket ? null : stop, level)).toList();
            if (pocket) FleetStand.check(counts.equals(List.of(0, 0, 0)), "Doors opened at the turnaround " + stationName);
            if (counts.equals(pocket ? List.of(0, 0, 0) : List.of(4, 4, 4))) doorStateSeen = true;
        }

        private static int countDoors(CarriageContraptionEntity car, MetroTrain.Stop stop, ServerLevel level) {
            int open = 0;
            for (var block : car.getContraption().getBlocks().entrySet()) {
                var state = block.getValue().state();
                if (!state.hasProperty(DoorBlock.OPEN) || !state.getValue(DoorBlock.OPEN)
                        || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
                open++;
                if (stop == null) continue;
                int side = stop.platformSide().getStepX();
                Vec3 door = car.toGlobalVector(Vec3.atCenterOf(block.getKey()), 1);
                var edge = BlockPos.containing(door.x + side, door.y - 1, door.z);
                FleetStand.check((door.x - stop.rail().getX() - .5) * side > 0
                                && level.getBlockState(edge).isFaceSturdy(level, edge, Direction.UP),
                        "Door without platform at " + stop.name() + " position " + door);
            }
            return open;
        }

        int laps() {
            return (arrivals.size() - 1) / LoopStand.STOPS.size();
        }

        boolean done() {
            return laps() >= LoopStand.LAPS && doorStateSeen
                    && southChanges >= LoopStand.LAPS && northChanges >= LoopStand.LAPS;
        }

        String status() {
            var train = run.train;
            return train.name.getString() + " arrivals " + arrivals.size() + ", next " + nextIndex
                    + ", wait " + stoppedForSignal + ", speed " + train.speed + ", state " + train.runtime.state;
        }

        Map<String, Object> evidence() {
            var output = new LinkedHashMap<String, Object>();
            output.put("name", run.train.name.getString());
            output.put("uuid", run.train.id.toString());
            output.put("startingIndex", startingIndex);
            output.put("completedLaps", laps());
            output.put("verifiedSouthTrackChanges", southChanges);
            output.put("verifiedNorthTrackChanges", northChanges);
            output.put("departures", departures);
            output.put("maximumStationarySignalWaitTicks", maxSignalWait);
            output.put("longestTravelTicks", longestTravel);
            output.put("arrivals", arrivals);
            output.put("verifiedDwellTimesTicks", dwellTimes);
            return output;
        }
    }
}
