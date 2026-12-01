package pro.erez.metro;

import com.google.gson.GsonBuilder;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Stand.ID, value = Dist.CLIENT)
public final class NativeFleet {
    private static final String MARKER = ".run-m2-fleet";
    private static boolean opened;
    private static boolean finished;
    private static int phase;
    private static int ticks;
    private static CompletableFuture<?> work;
    private static volatile Bench bench;

    @SubscribeEvent
    public static void nativeTick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        Path profile = mc.gameDirectory.toPath();
        if (finished || !Files.isRegularFile(profile.resolve(MARKER))) return;
        try {
            if (!opened && mc.screen instanceof TitleScreen) {
                opened = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.fov().set(80);
                mc.options.bobView().set(false);
                var settings = new LevelSettings("М2 · Стенд", GameType.CREATIVE, false,
                        Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel("m2-fleet", settings, new WorldOptions(447241L, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.screen != null) return;
            if (work != null) {
                if (!work.isDone()) return;
                work.join();
                work = null;
            }
            if (bench != null && bench.failure != null) throw new IllegalStateException("Rail test failed", bench.failure);
            FleetStand.check(++ticks < 4000, "Timed out at phase " + phase + " · " + (bench == null ? "" : bench.status));
            var playerId = mc.player.getUUID();
            var level = server.overworld();
            switch (phase) {
                case 0 -> {
                    mc.mouseHandler.releaseMouse();
                    work = server.submit(() -> {
                        FleetStand.build(level);
                        camera(level, playerId, -8.5, 67.2, -2.7, -19, 3);
                    });
                    next();
                }
                case 1 -> {
                    if (ticks < 50) return;
                    work = server.submit(() -> {
                        var owner = server.getPlayerList().getPlayer(playerId);
                        bench = new Bench(level, FleetStand.assemble(level, owner));
                    });
                    next();
                }
                case 2 -> {
                    if (ticks < 55) return;
                    shot(mc, "01-fleet-platform.png");
                    work = server.submit(() -> camera(level, playerId, 4, 84, -35, -103, 39));
                    next();
                }
                case 3 -> {
                    if (ticks < 40) return;
                    work = server.submit(bench::start);
                    next();
                }
                case 4 -> {
                    if (bench.meetingTick == 0) return;
                    shot(mc, "02-fleet-meeting.png");
                    next();
                }
                case 5 -> {
                    if (!bench.done) return;
                    Files.writeString(profile.resolve("fleet-proof.json"), bench.proof);
                    work = server.submit(() -> camera(level, playerId, -7, 68, 15, 12, 4));
                    next();
                }
                case 6 -> {
                    if (ticks < 25) return;
                    finished = true;
                    mc.stop();
                }
                default -> throw new IllegalStateException("Unknown fleet test phase");
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            finished = true;
            try {
                Files.writeString(profile.resolve("fleet-failure.txt"), failure + "\n" + (bench == null ? "" : bench.status));
            } catch (Exception writeFailure) {
                failure.addSuppressed(writeFailure);
            }
            mc.stop();
        }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        Bench run = bench;
        if (run == null || run.level.getServer() != event.getServer() || !run.started || run.failure != null || run.done) return;
        try {
            run.sample();
        } catch (RuntimeException error) {
            run.failure = error;
        }
    }

    private static void camera(ServerLevel level, java.util.UUID id, double x, double y, double z, float yaw, float pitch) {
        var player = level.getServer().getPlayerList().getPlayer(id);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, x, y, z, yaw, pitch);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), msg -> System.out.println("M2 " + name));
    }

    private static void next() {
        ticks = 0;
        System.out.println("M2 fleet phase " + (++phase));
    }

    static final class Bench {
        final ServerLevel level;
        final List<FleetStand.Run> runs;
        boolean started;
        volatile boolean done;
        volatile RuntimeException failure;
        volatile long meetingTick;
        volatile String status = "";
        volatile String proof;
        int sharedCurveSamples;
        double clearance = Double.POSITIVE_INFINITY;
        double minSpeedMeeting = Double.POSITIVE_INFINITY;
        final double[] lastZ = new double[2];
        boolean seenPositions;

        Bench(ServerLevel level, List<FleetStand.Run> runs) {
            this.level = level;
            this.runs = runs;
        }

        void start() {
            for (var run : runs) FleetStand.start(level, run);
            started = true;
        }

        void sample() {
            var left = runs.getFirst();
            var right = runs.getLast();
            var leftCars = left.entities(level);
            var rightCars = right.entities(level);
            left.sample(level, leftCars);
            right.sample(level, rightCars);
            if (level.getGameTime() % 20 == 0) {
                status = String.join(" · ", runs.stream().map(run -> run.train.name.getString() + " " + run.train.runtime.state
                        + " entry " + run.train.runtime.currentEntry + ", departures " + run.stops.size()
                        + ", current " + run.train.currentStation + ", speed " + run.train.speed).toList());
                if (level.getGameTime() % 100 == 0) System.out.println("M2 fleet " + status);
            }
            if (leftCars.size() == 3 && rightCars.size() == 3) inspectMeeting(leftCars, rightCars);
            if (runs.stream().allMatch(run -> run.stops.size() >= 5)) finish();
        }

        private void inspectMeeting(List<CarriageContraptionEntity> left, List<CarriageContraptionEntity> right) {
            double z1 = centerZ(left), z2 = centerZ(right);
            boolean opposed = seenPositions && (z1 - lastZ[0]) * (z2 - lastZ[1]) < -.001;
            seenPositions = true;
            lastZ[0] = z1;
            lastZ[1] = z2;
            if (!opposed || Math.abs(z1 - z2) > 38) return;
            if (runs.stream().anyMatch(run -> Math.abs(run.train.speed) < .09 || !onBezier(run))) return;

            var leftShells = left.stream().map(Bench::footprint).toList();
            var rightShells = right.stream().map(Bench::footprint).toList();
            for (var a : leftShells) {
                for (var b : rightShells) {
                    double margin = separatingGap(a, b);
                    FleetStand.check(margin > 0, "The swept rectangles of the cars touched on the curve, margin " + margin);
                    clearance = Math.min(clearance, margin);
                }
            }
            sharedCurveSamples++;
            minSpeedMeeting = Math.min(minSpeedMeeting,
                    Math.min(Math.abs(runs.getFirst().train.speed), Math.abs(runs.getLast().train.speed)));
            if (meetingTick == 0 && Math.abs(z1 - z2) < 11) {
                meetingTick = level.getGameTime();
                System.out.println("M2 fleet meeting at tick " + meetingTick + ", centers Z " + z1 + ", " + z2);
            }
        }

        private static boolean onBezier(FleetStand.Run run) {
            var curved = new boolean[1];
            run.train.forEachTravellingPoint(point -> curved[0] |= point.edge != null && point.edge.isTurn());
            return curved[0];
        }

        private static double centerZ(List<CarriageContraptionEntity> cars) {
            return cars.stream().mapToDouble(CarriageContraptionEntity::getZ).average().orElseThrow();
        }

        static List<Vec3> footprint(CarriageContraptionEntity car) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos pos : car.getContraption().getBlocks().keySet()) {
                minX = Math.min(minX, pos.getX());
                maxX = Math.max(maxX, pos.getX() + 1);
                minZ = Math.min(minZ, pos.getZ());
                maxZ = Math.max(maxZ, pos.getZ() + 1);
            }
            return List.of(car.toGlobalVector(new Vec3(minX, 2, minZ), 1),
                    car.toGlobalVector(new Vec3(maxX, 2, minZ), 1),
                    car.toGlobalVector(new Vec3(maxX, 2, maxZ), 1),
                    car.toGlobalVector(new Vec3(minX, 2, maxZ), 1));
        }

        static double separatingGap(List<Vec3> left, List<Vec3> right) {
            double maxGap = -Double.MAX_VALUE;
            for (var corners : List.of(left, right)) {
                for (int i = 1; i <= 2; i++) {
                    Vec3 edge = corners.get(i).subtract(corners.get(i - 1));
                    Vec3 axis = new Vec3(edge.z, 0, -edge.x).normalize();
                    double[] a = projections(left, axis), b = projections(right, axis);
                    maxGap = Math.max(maxGap, Math.max(a[0] - b[1], b[0] - a[1]));
                }
            }
            return maxGap;
        }

        private static double[] projections(List<Vec3> corners, Vec3 axis) {
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (Vec3 point : corners) {
                double coordinate = point.dot(axis);
                min = Math.min(min, coordinate);
                max = Math.max(max, coordinate);
            }
            return new double[]{min, max};
        }

        private void finish() {
            FleetStand.check(meetingTick > 0 && sharedCurveSamples >= 5 && clearance > 0,
                    "No meeting recorded with both trains negotiating a native curve");
            var evidence = new LinkedHashMap<String, Object>();
            evidence.put("passed", true);
            evidence.put("sharedCurveTicks", sharedCurveSamples);
            evidence.put("meetingTick", meetingTick);
            evidence.put("minimumHullSeparationBlocks", clearance);
            evidence.put("minimumSpeedOfEitherTrainOnSharedCurveBlocksPerTick", minSpeedMeeting);
            evidence.put("dwellSeconds", FleetStand.DWELL_SECONDS);
            var trains = new ArrayList<LinkedHashMap<String, Object>>();
            for (var run : runs) {
                var observed = new LinkedHashMap<String, Object>();
                observed.put("id", run.train.id.toString());
                observed.put("name", run.train.name.getString());
                observed.put("cars", run.train.carriages.size());
                observed.put("passengerSeats", run.passengerSeats);
                observed.put("crew", run.conductors);
                observed.put("movingSamples", run.movingSamples);
                observed.put("observedStops", run.stops);
                observed.put("openPlatformLeavesPerCar", run.doorCycles);
                var sequence = List.of(run.origin.name(), run.other.name(), run.origin.name(), run.other.name(), run.origin.name());
                FleetStand.check(run.stops.subList(0, 5).stream().map(stop -> stop.get("station").toString()).toList().equals(sequence),
                        "Wrong station sequence for " + run.train.name.getString());
                trains.add(observed);
            }
            evidence.put("trains", trains);
            proof = new GsonBuilder().setPrettyPrinting().create().toJson(evidence);
            done = true;
        }
    }
}
