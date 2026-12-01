package pro.erez.metro;

import com.google.gson.GsonBuilder;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.signal.SignalBlockEntity.SignalState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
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
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Stand.ID, value = Dist.CLIENT)
public final class NativeTurn {
    private static boolean opened;
    private static boolean finished;
    private static int phase;
    private static int ticks;
    private static CompletableFuture<?> work;
    private static volatile Run run;

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        Path profile = client.gameDirectory.toPath();
        if (finished || !Files.isRegularFile(profile.resolve(".run-m2-turn"))) return;
        try {
            if (!opened && client.screen instanceof TitleScreen) {
                opened = true;
                client.options.pauseOnLostFocus = false;
                client.options.hideGui = true;
                client.options.fov().set(78);
                client.options.bobView().set(false);
                var settings = new LevelSettings("М2 · Стенд", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                        true, new GameRules(), WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows().createFreshLevel("m2-turn", settings,
                        new WorldOptions(928525L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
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
            if (run != null && run.failure != null) throw new IllegalStateException("Turnaround test failed", run.failure);
            FleetStand.check(++ticks < 3200, "Timed out at phase " + phase + " · " + (run == null ? "" : run.status));
            var playerId = client.player.getUUID();
            var level = server.overworld();
            switch (phase) {
                case 0 -> {
                    client.mouseHandler.releaseMouse();
                    work = server.submit(() -> {
                        TurnStand.build(level);
                        camera(level, playerId, -8, 68, 53, -35, 6);
                    });
                    next();
                }
                case 1 -> {
                    if (ticks < 60) return;
                    work = server.submit(() -> run = new Run(level,
                            TurnStand.assemble(level, server.getPlayerList().getPlayer(playerId))));
                    next();
                }
                case 2 -> {
                    if (ticks < 70) return;
                    work = server.submit(run::start);
                    next();
                }
                case 3 -> {
                    if (run.waitTick == 0) return;
                    shot(client, "01-turn-red.png");
                    work = server.submit(() -> camera(level, playerId, -12, 89, 70, -46, 46));
                    next();
                }
                case 4 -> {
                    if (run.mergeTick == 0) return;
                    shot(client, "02-turn-switch.png");
                    next();
                }
                case 5 -> {
                    if (run.proof == null) return;
                    Files.writeString(profile.resolve("turn-proof.json"), run.proof);
                    next();
                }
                case 6 -> {
                    if (ticks < 20) return;
                    finished = true;
                    client.stop();
                }
                default -> throw new IllegalStateException("Unknown turnaround phase");
            }
        } catch (Throwable failure) {
            finished = true;
            failure.printStackTrace();
            try {
                Files.writeString(profile.resolve("turn-failure.txt"),
                        failure + "\n" + (run == null ? "" : run.status));
            } catch (Exception writeFailure) {
                failure.addSuppressed(writeFailure);
            }
            client.stop();
        }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        Run active = run;
        if (active == null || active.level.getServer() != event.getServer()
                || !active.running || active.proof != null || active.failure != null) return;
        try {
            active.sample();
        } catch (RuntimeException failure) {
            active.failure = failure;
        }
    }

    private static void camera(ServerLevel level, UUID id, double x, double y, double z, float yaw, float pitch) {
        var player = level.getServer().getPlayerList().getPlayer(id);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, x, y, z, yaw, pitch);
    }

    private static void shot(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(), message ->
                System.out.println("M2 turn screenshot " + name));
    }

    private static void next() {
        ticks = 0;
        System.out.println("M2 turn phase " + (++phase));
    }

    private static final class Run {
        final ServerLevel level;
        final List<FleetStand.Run> trains;
        final Train leader;
        final Train follower;
        final UUID signalId;
        boolean running;
        volatile long waitTick;
        volatile long mergeTick;
        volatile String status = "";
        volatile RuntimeException failure;
        volatile String proof;
        UUID group;
        long releaseTick;
        long resumeTick;
        long followerPocketTick;
        long followerOutputTick;
        long leaderOutputTick;
        long waitingSamples;
        long movingWithTailInBlock;
        double leaderRearAtRelease;
        double leaderRearHullAtRelease;
        double maxWaitingPosition = Double.NEGATIVE_INFINITY;

        Run(ServerLevel level, List<FleetStand.Run> trains) {
            this.level = level;
            this.trains = trains;
            leader = trains.getFirst().train;
            follower = trains.getLast().train;
            signalId = TurnStand.readSignal(level, TurnStand.ENTRY_SIGNAL).getSignal().getId();
        }

        void start() {
            TurnStand.start(level, trains);
            running = true;
        }

        void sample() {
            long now = level.getGameTime();
            for (var train : List.of(leader, follower)) {
                FleetStand.check(!train.derailed && !train.invalid, "Train left its rails " + train.name.getString());
                for (var stop : List.of(TurnStand.APPROACH, TurnStand.POCKET, TurnStand.OUT, TurnStand.PARK)) {
                    var station = MetroTrain.station(level, stop);
                    if (station != null) MetroTrain.refreshDestination(train, station);
                }
            }
            var entrance = TurnStand.readSignal(level, TurnStand.ENTRY_SIGNAL);
            var signal = entrance.getSignal();
            var wait = follower.navigation.waitingForSignal;
            double followerFront = maxZ(follower);
            double leaderRear = maxZ(leader);
            if (now % 60 == 0) {
                status = "signal " + entrance.getState() + ", leader " + stationName(leader) + " rear Z " + leaderRear
                        + ", follower " + stationName(follower) + " front Z " + followerFront + ", blocked " + wait;
                System.out.println("M2 turn " + status);
            }
            if (group == null && wait != null && signalId.equals(wait.getFirst())) {
                var protectedGroup = signal.groups.get(wait.getSecond());
                if (protectedGroup != null && leader.occupiedSignalBlocks.containsKey(protectedGroup)) group = protectedGroup;
            }
            if (group != null && releaseTick == 0) {
                if (leader.occupiedSignalBlocks.containsKey(group)) {
                    FleetStand.check(followerFront < TurnStand.ENTRY_Z + 1.1,
                            "The follower crossed the protected entry while the leader occupied the block: " + followerFront);
                    if (wait != null && signalId.equals(wait.getFirst()) && Math.abs(follower.speed) < .01
                            && entrance.getState() == SignalState.RED) {
                        if (waitTick == 0) {
                            waitTick = now;
                            System.out.println("M2 turn follower stopped at red at tick " + now);
                        }
                        waitingSamples++;
                        maxWaitingPosition = Math.max(maxWaitingPosition, followerFront);
                        if (Math.abs(leader.speed) > .05) movingWithTailInBlock++;
                    }
                } else {
                    FleetStand.check(waitingSamples >= 60 && movingWithTailInBlock >= 5,
                            "The test did not demonstrate waiting while the first train both stood and cleared the block");
                    FleetStand.check(leaderRear <= TurnStand.EXIT_Z + 1.1,
                            "Signal cleared before the last wheel passed the exit: " + leaderRear);
                    releaseTick = now;
                    leaderRearAtRelease = leaderRear;
                    leaderRearHullAtRelease = rearHull(trains.getFirst());
                    FleetStand.check(leaderRearHullAtRelease < TurnStand.BRANCH_START_Z,
                            "Body of the last car still overhangs the turnout at release: " + leaderRearHullAtRelease);
                    System.out.println("M2 turn rear cleared the signal at tick " + now + " Z " + leaderRear);
                }
            }
            if (waitTick != 0 && mergeTick == 0 && Math.abs(leader.speed) > .12 && onDivergingRail(leader)) mergeTick = now;
            if (releaseTick != 0 && resumeTick == 0 && followerFront > TurnStand.ENTRY_Z + 1.25 && Math.abs(follower.speed) > .05) {
                resumeTick = now;
                System.out.println("M2 turn follower entered without intervention at tick " + now);
            }
            if (at(leader, TurnStand.OUT) && leaderOutputTick == 0) leaderOutputTick = now;
            if (at(follower, TurnStand.POCKET) && followerPocketTick == 0) followerPocketTick = now;
            if (at(follower, TurnStand.OUT) && followerOutputTick == 0) followerOutputTick = now;
            if (at(leader, TurnStand.POCKET)) assertClosed(trains.getFirst());
            if (at(follower, TurnStand.POCKET)) assertClosed(trains.getLast());
            if (at(leader, TurnStand.PARK) && at(follower, TurnStand.OUT) && resumeTick != 0
                    && followerOutputTick > 0 && now - followerOutputTick >= 18) finish();
        }

        private void assertClosed(FleetStand.Run run) {
            for (var car : run.entities(level)) {
                long open = car.getContraption().getBlocks().values().stream().filter(entry -> entry.state().hasProperty(DoorBlock.OPEN)
                        && entry.state().getValue(DoorBlock.OPEN)).count();
                FleetStand.check(open == 0, "Passenger doors opened in the turnaround pocket.");
            }
        }

        private void finish() {
            FleetStand.check(mergeTick != 0 && leaderOutputTick > 0 && followerPocketTick > resumeTick
                            && followerOutputTick > followerPocketTick,
                    "A train did not follow the scheduled itinerary through the switch");
            var open = trains.getLast().entities(level).stream().map(car ->
                    car.getContraption().getBlocks().values().stream().filter(entry -> entry.state().hasProperty(DoorBlock.OPEN)
                            && entry.state().getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                            && entry.state().getValue(DoorBlock.OPEN)).count()).toList();
            FleetStand.check(open.equals(List.of(4L, 4L, 4L)), "Follower did not open its platform doors after reversing: " + open);
            var evidence = new LinkedHashMap<String, Object>();
            evidence.put("passed", true);
            evidence.put("carsPerTrain", List.of(leader.carriages.size(), follower.carriages.size()));
            evidence.put("nativeSignal", signalId.toString());
            evidence.put("nativeOccupiedGroup", group.toString());
            evidence.put("leaderPocketDwellSeconds", TurnStand.HOLD_SECONDS);
            evidence.put("followerStoppedAtRedTick", waitTick);
            evidence.put("followerStationaryRedTicks", waitingSamples);
            evidence.put("followerRedTicksWhileLeaderMoving", movingWithTailInBlock);
            evidence.put("followerFrontZAtRed", maxWaitingPosition);
            evidence.put("leaderSwitchTick", mergeTick);
            evidence.put("rearClearedBlockTick", releaseTick);
            evidence.put("leaderRearZAtRelease", leaderRearAtRelease);
            evidence.put("leaderRearHullZAtRelease", leaderRearHullAtRelease);
            evidence.put("turnoutExitZ", TurnStand.BRANCH_START_Z);
            evidence.put("followerEnteredBlockTick", resumeTick);
            evidence.put("leaderOutboundPlatformTick", leaderOutputTick);
            evidence.put("followerReversalPocketTick", followerPocketTick);
            evidence.put("followerOutboundPlatformTick", followerOutputTick);
            evidence.put("openPassengerDoorLeavesPerCarOnOutboundPlatform", open);
            proof = new GsonBuilder().setPrettyPrinting().create().toJson(evidence);
        }

        private static double maxZ(Train train) {
            var largest = new double[]{Double.NEGATIVE_INFINITY};
            train.forEachTravellingPoint(point -> largest[0] = Math.max(largest[0], point.getPosition(train.graph).z));
            return largest[0];
        }

        private double rearHull(FleetStand.Run train) {
            var cars = train.entities(level);
            FleetStand.check(cars.size() == 3, "The native client did not load every car at the exit");
            double rear = Double.NEGATIVE_INFINITY;
            for (var car : cars) {
                for (var pos : car.getContraption().getBlocks().keySet()) {
                    for (int dx = 0; dx <= 1; dx++) {
                        for (int dz = 0; dz <= 1; dz++) {
                            var corner = new Vec3(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                            rear = Math.max(rear, car.toGlobalVector(corner, 1).z);
                        }
                    }
                }
            }
            return rear;
        }

        private static boolean onDivergingRail(Train train) {
            var diverging = new boolean[1];
            train.forEachTravellingPoint(point -> {
                Vec3 pos = point.getPosition(train.graph);
                diverging[0] |= pos.x > 1.75 && pos.x < 9.0 && pos.z > 63 && pos.z < 100;
            });
            return diverging[0];
        }

        private static boolean at(Train train, MetroTrain.Stop stop) {
            return stationName(train).equals(stop.name()) && Math.abs(train.speed) < .01;
        }

        private static String stationName(Train train) {
            var station = train.getCurrentStation();
            return station == null ? "-" : station.name;
        }
    }
}
