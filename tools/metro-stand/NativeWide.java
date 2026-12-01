package pro.erez.metro;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.sync.ContraptionInteractionPacket;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Stand.ID, value = Dist.CLIENT)
public final class NativeWide {
    private static final ArrayDeque<Vec3> WAYPOINTS = new ArrayDeque<>();
    private static final List<String> ROUTE = new ArrayList<>();
    private static Path profile;
    private static boolean cold, opened, finished, walking, onCurve, northApproach, checkpointRequested;
    private static int phase, ticks, entityId;
    private static double doorway;
    private static BlockPos buttonOrSeat;
    private static CompletableFuture<?> work;
    private static Set<ChunkPos> forced;
    private static List<WideStand.WallRow> wall;
    private static List<FleetStand.Run> fleet;
    private static List<Trip> trips;
    private static JsonArray checkpoint;
    private static volatile RuntimeException failure;
    private static volatile boolean warmReady, coldReady;
    private static int meetingTicks;
    private static double clearance = Double.POSITIVE_INFINITY;
    private static final Set<String> sweptCars = new LinkedHashSet<>();

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        if (!walking) return;
        var input = event.getInput();
        input.forwardImpulse = 1;
        input.leftImpulse = 0;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        profile = mc.gameDirectory.toPath();
        if (finished || !Files.isRegularFile(profile.resolve(".run-m2-wide"))
                && !Files.isRegularFile(profile.resolve(".run-m2-resume"))) return;
        try {
            if (!opened && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                opened = true;
                cold = Files.isRegularFile(profile.resolve(".run-m2-resume"));
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.fov().set(75);
                mc.options.bobView().set(false);
                if (cold) {
                    checkpoint = JsonParser.parseString(Files.readString(profile.resolve("wide-checkpoint.json"))).getAsJsonArray();
                    mc.createWorldOpenFlows().openWorld(WideStand.WORLD, () -> {
                        failure = new IllegalStateException("Could not reopen the saved M2 world");
                    });
                } else {
                    var settings = new LevelSettings(WideStand.TITLE, GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(WideStand.WORLD, settings,
                            new WorldOptions(805171L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                }
                return;
            }
            if (failure != null) throw failure;
            if (mc.player == null || mc.getSingleplayerServer() == null || mc.level == null || mc.screen != null) return;
            if (work != null) {
                if (!work.isDone()) return;
                work.join();
                work = null;
            }
            need(++ticks < (cold ? 4800 : 1800), "Timeout in phase " + phase + " at " + mc.player.position()
                    + ", next waypoint " + WAYPOINTS.peekFirst());
            updateWalk(mc);
            if (cold) resume(mc);
            else passenger(mc);
        } catch (Throwable error) {
            finished = true;
            walking = false;
            error.printStackTrace();
            try {
                Files.writeString(profile.resolve(cold ? "wide-cold-failure.txt" : "wide-warm-failure.txt"),
                        "Phase " + phase + "\n" + error + "\n" + ROUTE);
            } catch (Exception writeError) {
                error.addSuppressed(writeError);
            }
            mc.stop();
        }
    }

    private static void passenger(Minecraft mc) throws Exception {
        var player = mc.player;
        switch (phase) {
            case 0 -> {
                mc.mouseHandler.releaseMouse();
                server(mc, observer -> {
                    var level = observer.serverLevel();
                    wall = WideStand.build(level);
                    holdChunks(level);
                    move(observer, GameType.ADVENTURE, -15.5, 79, 7.8, 0, 0);
                });
                next();
            }
            case 1 -> {
                if (ticks < 70) return;
                server(mc, observer -> fleet = WideStand.assemble(observer.serverLevel(), observer));
                next();
            }
            case 2 -> {
                if (ticks < 20 || Stand.lift.here != 0) return;
                var at = Stand.Lift.button(0);
                var hit = new BlockHitResult(new Vec3(at.getX() + .5, at.getY() + .5, at.getZ() + .9),
                        Direction.NORTH, at, false);
                mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
                walk(-13.5, 8.6, -13.5, 11.65);
                next();
            }
            case 3 -> {
                if (walking || ticks < 20) return;
                need(Math.abs(player.getY() - 79) < .2 && player.getZ() > 11.25, "Street landing to cabin on foot");
                server(mc, observer -> {
                    need(Stand.lift.requests.size() == 1, "Outer call was accepted");
                    var cabin = Stand.lift.entity();
                    entityId = cabin.getId();
                    buttonOrSeat = cabin.getContraption().getBlocks().entrySet().stream()
                            .filter(block -> block.getValue().state().is(Stand.BUTTONS.get(2)))
                            .map(Map.Entry::getKey).findFirst().orElseThrow();
                });
                next();
            }
            case 4 -> {
                if (ticks < 8) return;
                look(mc, 0, 9);
                click(mc, Direction.NORTH);
                next();
            }
            case 5 -> {
                if (Stand.lift.here != 2 || Stand.lift.target >= 0 || Math.abs(player.getY() - 67) > .18) return;
                need(Stand.lift.arrivals.equals(List.of(0, 2)) && Stand.lift.requests.size() == 2,
                        "Both inputs and physical elevator arrival were recorded");
                ROUTE.add("Street call and cabin button: passenger Y79 → Y67");
                System.out.println("M2 wide lift delivered " + player.position());
                shot(mc, "01-wide-lift.png");
                walk(-13.5, 8.0, -8.5, 8.0, -8.5, 31, 22.5, 31, 22.5, 17.5, 21, 11.5, 20, 2.5);
                next();
            }
            case 6 -> {
                if (walking) return;
                need(Math.abs(player.getY() - 67) < .2, "Pedestrian overpass led to departure platform");
                need(hasBoard(mc, WideStand.SOUTH_OUT, "Посадка") && hasBoard(mc, WideStand.SOUTH_OUT, "01"),
                        "Departure board delivered to the client with correct train");
                var car = (CarriageContraptionEntity) mc.level.getEntity(fleet.getFirst().entities(
                        mc.getSingleplayerServer().overworld()).getFirst().getId());
                need(car != null, "Departure cab exists in the client");
                var doors = car.getContraption().getBlocks().entrySet().stream().filter(entry -> {
                    var state = entry.getValue().state();
                    return state.hasProperty(DoorBlock.OPEN) && state.getValue(DoorBlock.OPEN)
                            && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
                }).map(entry -> car.toGlobalVector(Vec3.atCenterOf(entry.getKey()), 1))
                        .filter(pos -> pos.x > 17).sorted(Comparator.comparingDouble(pos -> pos.z)).toList();
                need(doors.size() == 4, "Four open platform-side door leaves");
                doorway = (doors.get(0).z + doors.get(1).z) / 2;
                look(mc, -90, -4);
                ROUTE.add("Pedestrian bridge and native departure board with boarding status");
                next();
            }
            case 7 -> {
                if (ticks < 16) return;
                shot(mc, "02-wide-board.png");
                walk(20.2, doorway, 16.5, doorway);
                next();
            }
            case 8 -> {
                if (walking) return;
                need(player.getX() < 17 && Math.abs(player.getY() - 67) < .2, "Walked onto the train through the door");
                server(mc, observer -> {
                    var car = fleet.getFirst().entities(observer.serverLevel()).getFirst();
                    var body = (CarriageContraption) car.getContraption();
                    entityId = car.getId();
                    buttonOrSeat = body.getSeats().stream().filter(pos -> !body.conductorSeats.containsKey(pos))
                            .min(Comparator.comparingDouble(pos ->
                                    car.toGlobalVector(Vec3.atCenterOf(pos), 1).distanceToSqr(observer.position()))).orElseThrow();
                });
                next();
            }
            case 9 -> {
                if (ticks < 7) return;
                click(mc, Direction.UP);
                next();
            }
            case 10 -> {
                if (!(player.getVehicle() instanceof CarriageContraptionEntity)) return;
                ROUTE.add("Walked through the open doors and used a Create passenger seat");
                server(mc, observer -> {
                    WideStand.start(observer.serverLevel(), fleet);
                    trips = List.of(new Trip(fleet.getFirst().train, 2, observer.serverLevel().getGameTime()),
                            new Trip(fleet.getLast().train, 5, observer.serverLevel().getGameTime()));
                });
                next();
            }
            case 11 -> {
                need(player.getVehicle() instanceof CarriageContraptionEntity, "Passenger stayed seated during the ride");
                onCurve |= player.getZ() < -25 && player.getZ() > -68;
                if (player.getZ() < -98) northApproach |= hasBoard(mc, WideStand.NORTH_IN, "В пути");
                if (!onCurve || !hasBoard(mc, WideStand.NORTH_IN, "Посадка")
                        || !hasBoard(mc, WideStand.NORTH_IN, "01") || player.getZ() > -112
                        || Math.abs(fleet.getFirst().train.speed) > .01) return;
                look(mc, -90, 0);
                ROUTE.add("Seated ride through the curve and train 01 shown at the North terminal");
                next();
            }
            case 12 -> {
                if (ticks < 8) return;
                shot(mc, "03-wide-arrival.png");
                server(mc, ServerPlayer::stopRiding);
                next();
            }
            case 13 -> {
                if (ticks < 14 || player.isPassenger()) return;
                ROUTE.add("Disembarked at the North terminal");
                server(mc, observer -> move(observer, GameType.SPECTATOR, 56, 92, -61, 77, 40));
                next();
            }
            case 14 -> {
                if (ticks < 22) return;
                shot(mc, "04-wide-wall.png");
                next();
            }
            case 15 -> {
                if (!warmReady) return;
                checkpointRequested = true;
                next();
            }
            case 16 -> {
                if (!warmReady) return;
                write("wide-warm.json", Map.of("passed", true, "trackCentersOffsetBlocks", WideStand.SPACING,
                        "wallRows", wall.size(), "measuredClearanceBlocks", clearance, "surveyedCars", sweptCars.size(),
                        "simultaneousCurveTicks", meetingTicks, "passengerJourney", ROUTE, "approachBoardSeen", northApproach));
                finished = true;
                mc.stop();
            }
            default -> throw new IllegalStateException("Unknown passenger phase " + phase);
        }
    }

    private static void resume(Minecraft mc) throws Exception {
        if (phase == 0) {
            mc.mouseHandler.releaseMouse();
            server(mc, observer -> {
                var level = observer.serverLevel();
                holdChunks(level);
                var restored = new ArrayList<Trip>();
                for (var entry : checkpoint) {
                    var saved = entry.getAsJsonObject();
                    UUID id = UUID.fromString(saved.get("uuid").getAsString());
                    var train = Create.RAILWAYS.trains.get(id);
                    need(train != null, "Could not restore train " + id);
                    int index = saved.get("nextIndex").getAsInt();
                    var savedStop = WideStand.STOPS.get(index);
                    var current = train.getCurrentStation();
                    var destination = train.navigation.destination;
                    need(train.runtime.currentEntry == saved.get("scheduleIndex").getAsInt()
                                    && (destination != null && destination.name.equals(savedStop.name())
                                    || current != null && current.name.equals(savedStop.name())),
                            "Current entry or saved destination changed on startup for " + id
                                    + ": entry " + train.runtime.currentEntry + ", destination " + destination + ", current " + current);
                    restored.add(new Trip(train, index, level.getGameTime()));
                }
                trips = List.copyOf(restored);
            });
            next();
        } else if (coldReady) {
            write("wide-cold.json", Map.of("passed", true, "newJvm", true, "schedulesReassigned", false,
                    "trains", trips.stream().map(Trip::evidence).toList()));
            finished = true;
            mc.stop();
        }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        var level = event.getServer().overworld();
        if (trips == null || !WideStand.TITLE.equals(event.getServer().getWorldData().getLevelName()) || failure != null
                || coldReady || checkpointRequested && warmReady) return;
        try {
            for (var trip : trips) trip.sample(level);
            if (level.getGameTime() % 100 == 0) System.out.println("M2 wide train progress "
                    + trips.stream().map(Trip::evidence).toList());
            if (cold) {
                coldReady = trips.stream().allMatch(trip -> trip.stops.size() >= 7 && trip.trackChanges >= 2);
                return;
            }
            var first = fleet.getFirst().entities(level);
            var second = fleet.getLast().entities(level);
            inspectWall(first);
            inspectWall(second);
            if (trips.stream().allMatch(Trip::onCurve) && first.size() == 3 && second.size() == 3) meetingTicks++;
            warmReady = meetingTicks > 0 && sweptCars.size() == 6
                    && trips.stream().allMatch(trip -> trip.transit() && trip.minimumDestinationDistance() > 22);
        } catch (RuntimeException error) {
            failure = error;
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        var level = event.getServer().overworld();
        if (!WideStand.TITLE.equals(event.getServer().getWorldData().getLevelName())) return;
        try {
            if (!cold && checkpointRequested) {
                write("wide-checkpoint.json", trips.stream().map(Trip::snapshot).toList());
            }
        } catch (Exception error) {
            throw new IllegalStateException("M2 checkpoint", error);
        } finally {
            if (forced != null) forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        }
    }

    private static void inspectWall(List<CarriageContraptionEntity> cars) {
        for (var car : cars) {
            if (car.getZ() < WideStand.WALL_FIRST_Z - 9 || car.getZ() > WideStand.WALL_LAST_Z + 9) continue;
            var hull = NativeFleet.Bench.footprint(car);
            for (var row : wall) {
                if (Math.abs(row.z() - car.getZ()) > 18) continue;
                var slab = List.of(horizontal(row.west(), row.z()), horizontal(row.east() + 1, row.z()),
                        horizontal(row.east() + 1, row.z() + 1), horizontal(row.west(), row.z() + 1));
                double gap = NativeFleet.Bench.separatingGap(hull, slab);
                need(gap > 0, "Car " + car.getUUID() + " touches the wall at Z=" + row.z() + " with margin " + gap);
                clearance = Math.min(clearance, gap);
            }
            if (car.getZ() < -38 && car.getZ() > -52) sweptCars.add(car.getUUID().toString());
        }
    }

    private static final class Trip {
        final Train train;
        final List<Map<String, Object>> stops = new ArrayList<>();
        int expected, trackChanges;
        long lastArrival;
        String dwelling;
        boolean crossing;

        Trip(Train train, int expected, long now) {
            this.train = train;
            this.expected = expected;
            lastArrival = now;
        }

        void sample(ServerLevel level) {
            var runtime = train.runtime;
            need(!train.derailed && !train.invalid && train.carriages.size() == 3 && runtime.getSchedule() != null
                    && runtime.getSchedule().cyclic && runtime.getSchedule().entries.size() == WideStand.STOPS.size()
                    && !runtime.paused, "Lost train or cyclic timetable " + train.name.getString());
            for (var stop : WideStand.STOPS) {
                var station = MetroTrain.station(level, stop);
                if (station != null) MetroTrain.refreshDestination(train, station);
            }
            long now = level.getGameTime();
            need(now - lastArrival < 1100, "No scheduled arrival for 55s: " + train.name.getString()
                    + ", next " + expected + ", speed " + train.speed + ", state " + runtime.state);
            var station = train.getCurrentStation();
            if (station == null) {
                dwelling = null;
                if (expected == 2 || expected == 5) {
                    train.forEachTravellingPoint(point -> {
                        var at = point.getPosition(train.graph);
                        crossing |= expected == 2 ? at.x > 1 && at.x < 15 && at.z > 61 && at.z < 107
                                : at.x > 33 && at.x < 47 && at.z > -193 && at.z < -147;
                    });
                }
                return;
            }
            if (station.name.equals(dwelling)) return;
            var stop = WideStand.STOPS.get(expected);
            need(station.name.equals(stop.name()), "Unexpected stop " + station.name + ", expected " + stop.name());
            if (!stops.isEmpty() && (expected == 2 || expected == 5)) {
                need(crossing, "Missing measured track change before " + station.name);
                trackChanges++;
            }
            stops.add(Map.of("name", station.name, "tick", now, "trackX", stop.rail().getX()));
            System.out.println("M2 wide arrival " + train.name.getString() + " " + station.name + " at " + now);
            dwelling = station.name;
            lastArrival = now;
            expected = (expected + 1) % WideStand.STOPS.size();
            crossing = false;
        }

        boolean transit() {
            return train.getCurrentStation() == null && train.navigation.destination != null && Math.abs(train.speed) > .08;
        }

        boolean onCurve() {
            boolean[] curved = {false};
            if (!transit()) return false;
            train.forEachTravellingPoint(point -> {
                var at = point.getPosition(train.graph);
                curved[0] |= at.z > WideStand.WALL_FIRST_Z && at.z < WideStand.WALL_LAST_Z
                        && point.edge != null && point.edge.isTurn();
            });
            return curved[0];
        }

        double minimumDestinationDistance() {
            return train.navigation.distanceToDestination;
        }

        Map<String, Object> snapshot() {
            need(transit() && train.navigation.destination.name.equals(WideStand.STOPS.get(expected).name()),
                    "Shutdown occurred outside the requested en-route checkpoint");
            var positions = new ArrayList<List<Double>>();
            train.forEachTravellingPoint(point -> {
                var at = point.getPosition(train.graph);
                positions.add(List.of(at.x, at.y, at.z));
            });
            return Map.of("uuid", train.id.toString(), "scheduleIndex", train.runtime.currentEntry, "nextIndex", expected,
                    "destination", train.navigation.destination.name, "speed", train.speed, "bogeys", positions);
        }

        Map<String, Object> evidence() {
            return Map.of("uuid", train.id.toString(), "name", train.name.getString(), "arrivals", stops,
                    "crossovers", trackChanges, "cars", train.carriages.size());
        }
    }

    private static Vec3 horizontal(double x, double z) {
        return new Vec3(x, 0, z);
    }

    private static void holdChunks(ServerLevel level) {
        forced = new LinkedHashSet<>();
        for (int z = -264; z <= 176; z += 8) {
            int x = Stand.roadbedX(z);
            for (int offset : new int[]{-12, -3, 0, 5, 10, 16, 24}) forced.add(new ChunkPos(Stand.p(x + offset, 64, z)));
        }
        forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, true));
    }

    private static void walk(double... points) {
        for (int i = 0; i < points.length; i += 2) WAYPOINTS.add(horizontal(points[i], points[i + 1]));
        walking = true;
    }

    private static void updateWalk(Minecraft mc) {
        while (!WAYPOINTS.isEmpty()) {
            var target = WAYPOINTS.peek();
            double dx = target.x - mc.player.getX(), dz = target.z - mc.player.getZ();
            if (dx * dx + dz * dz > .18 * .18) {
                look(mc, (float) Math.toDegrees(Math.atan2(-dx, dz)), 0);
                if (ticks % 100 == 0) System.out.println("M2 wide walking " + mc.player.position() + " toward " + target);
                return;
            }
            System.out.println("M2 wide walked to " + mc.player.position());
            WAYPOINTS.remove();
        }
        walking = false;
    }

    private static void look(Minecraft mc, float yaw, float pitch) {
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
    }

    private static boolean hasBoard(Minecraft mc, MetroTrain.Stop stop, String text) {
        var id = FamilyMetroBoard.id(stop);
        return mc.level.getEntitiesOfClass(TextDisplay.class, new AABB(mc.player.blockPosition()).inflate(37)).stream()
                .filter(display -> display.getUUID().equals(id))
                .map(display -> display.saveWithoutId(new CompoundTag()).getString("text"))
                .map(value -> Component.Serializer.fromJson(value, mc.level.registryAccess()))
                .anyMatch(component -> component != null && component.getString().contains(text));
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> task) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        work = server.submit(() -> task.accept(server.getPlayerList().getPlayer(id)));
    }

    private static void move(ServerPlayer player, GameType mode, double x, double y, double z, float yaw, float pitch) {
        player.setGameMode(mode);
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void click(Minecraft mc, Direction face) {
        var moving = (AbstractContraptionEntity) mc.level.getEntity(entityId);
        need(moving != null, "Moving structure was not delivered to the client");
        CatnipServices.NETWORK.sendToServer(new ContraptionInteractionPacket(moving,
                InteractionHand.MAIN_HAND, buttonOrSeat, face));
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message ->
                System.out.println("M2 wide screenshot " + name));
    }

    private static void next() {
        ticks = 0;
        System.out.println("M2 wide phase " + (++phase));
    }

    private static void need(boolean condition, String error) {
        FleetStand.check(condition, error);
    }

    private static void write(String file, Object value) throws Exception {
        Files.writeString(profile.resolve(file), new GsonBuilder().setPrettyPrinting().create().toJson(value));
    }
}
