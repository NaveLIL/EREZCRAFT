package pro.erez.metro;

import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackPropagator;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Metro.ID)
final class M2ThroughLine {
    private enum Stage { IDLE, SURVEY, READY, BUILD, CONNECT, POINTS, BUILT, RUNNING, FAILED }

    private record Cell(BlockPos at, BlockState wanted) {}
    private record Slice(ChunkPos chunk, List<Cell> cells) {}

    private static M2ThroughLine current;
    private static final int HEADWAY_TICKS = 795 * 20;
    private static final int HEADWAY_TOLERANCE = 8 * 20;
    private static final int MAX_HEADWAY_HOLD = 120 * 20;
    private static final int MAX_FOUR_TRAIN_HOLD = 240 * 20;
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("erez_metro_through", Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final Set<String> TERRAIN = Set.of("tfmg:crude_oil", "tfmg:fireclay", "minecraft:sculk",
            "minecraft:sculk_vein", "minecraft:raw_iron_block", "minecraft:raw_copper_block", "minecraft:fire",
            "minecraft:infested_deepslate", "minecraft:magma_block", "minecraft:ice", "minecraft:snow",
            "supplementaries:barnacles", "hbm:gas_asbestos",
            "hbm:gas_flammable", "hbm:sellafield_slaked", "hbm:fallout", "hbm:rad_lava_block");

    private final ServerLevel level;
    private final M2ThroughLayout layout;
    private final State state;
    private final Set<ChunkPos> held = new LinkedHashSet<>();
    private final List<String> examples = new ArrayList<>();
    private final LinkedHashMap<String, Integer> stopsReached = new LinkedHashMap<>();
    private final String[] last = new String[M2Mainline.MAX_TRAINS];
    private final long[] departurePlatformArrival = new long[2];
    private final M2PassengerInfo passengerInfo = new M2PassengerInfo();
    private boolean addingTrains;
    private String fleetNotice = "";
    private List<Slice> slices = List.of();
    private Stage stage;
    private int cursor, cell, count, changed, conflicts, waiting;
    private String fault = "";

    private M2ThroughLine(ServerLevel level, M2ThroughLayout layout) {
        this.level = level;
        this.layout = layout;
        state = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(State::new, State::load), "erez_metro_through");
        stage = state.running ? Stage.RUNNING : state.built ? Stage.BUILT : Stage.IDLE;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("metro").executes(context -> {
            var line = current;
            return tell(context.getSource(), line == null || line.stage != Stage.RUNNING
                    ? "Линия М2 сейчас недоступна" : line.passengerMap());
        }));
        event.getDispatcher().register(Commands.literal("erezm2through").requires(source -> source.hasPermission(4))
                .executes(context -> {
                    var line = current;
                    return tell(context.getSource(), line == null ? "Through M2 has no layout loaded" : line.status());
                })
                .then(Commands.literal("load").executes(context -> {
                    var line = current;
                    if (line != null && (line.stage == Stage.BUILD || line.stage == Stage.CONNECT
                            || line.stage == Stage.POINTS || line.state.built)) {
                        throw new IllegalStateException("The commissioned metro layout cannot be replaced while in use");
                    }
                    if (line != null) line.hold(Set.of());
                    current = load(context.getSource().getServer().overworld());
                    return tell(context.getSource(), get().status());
                }))
                .then(Commands.literal("survey").executes(context -> {
                    get().survey();
                    return tell(context.getSource(), get().status());
                }))
                .then(Commands.literal("build").executes(context -> {
                    var railway = get();
                    if (railway.stage != Stage.READY) throw new IllegalStateException("A clean through metro survey is required");
                    railway.cursor = 0;
                    railway.cell = 0;
                    railway.stage = Stage.BUILD;
                    return tell(context.getSource(), railway.status());
                }))
                .then(Commands.literal("activate").executes(context -> {
                    var railway = get();
                    try {
                        railway.activate();
                    } catch (IllegalStateException unavailable) {
                        return tell(context.getSource(), unavailable.getMessage());
                    }
                    return tell(context.getSource(), railway.status());
                }))
                .then(Commands.literal("reindex").executes(context -> {
                    var railway = get();
                    if (railway.stage != Stage.BUILT) throw new IllegalStateException("An inactive built through line is required");
                    railway.cursor = railway.waiting = 0;
                    railway.stage = Stage.CONNECT;
                    return tell(context.getSource(), railway.status());
                }))
                .then(Commands.literal("faults").executes(context -> tell(context.getSource(), String.join("\n", get().examples))))
                .then(Commands.literal("headway")
                        .executes(context -> tell(context.getSource(), get().headwayStatus()))
                        .then(Commands.literal("seed").then(Commands.argument("train", IntegerArgumentType.integer(1, M2Mainline.MAX_TRAINS))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 1100)).executes(context -> {
                                    var railway = get();
                                    int train = IntegerArgumentType.getInteger(context, "train");
                                    int seconds = IntegerArgumentType.getInteger(context, "seconds");
                                    railway.seedHeadway(train - 1, seconds);
                                    return tell(context.getSource(), railway.headwayStatus());
                                })))))
                .then(Commands.literal("fleet").executes(context -> tell(context.getSource(), get().fleetStatus()))
                        .then(Commands.literal("expand").executes(context -> {
                            var line = get();
                            if (line.stage == Stage.RUNNING && !line.addingTrains && line.level.getServer().getPlayerCount() == 0
                                    && trains(M2Mainline.active(line.level)).size() < M2Mainline.MAX_TRAINS) {
                                line.addingTrains = true;
                                line.fleetNotice = "Waiting for a gap between in-service trains";
                            }
                            return tell(context.getSource(), line.fleetStatus());
                        })))
                .then(Commands.literal("lift").then(Commands.argument("station", IntegerArgumentType.integer(0, 4))
                        .then(Commands.argument("level", IntegerArgumentType.integer(0, 1)).executes(context -> {
                            var railway = get();
                            int station = IntegerArgumentType.getInteger(context, "station");
                            int floor = IntegerArgumentType.getInteger(context, "level");
                            boolean called = railway.state.built && railway.layout.lifts.get(station).call(railway.level, floor);
                            return tell(context.getSource(), "Through M2 lift call " + called);
                        }))))
                .then(Commands.literal("arrivals").executes(context -> tell(context.getSource(), get().stopsReached.toString()))));
        event.getDispatcher().register(Commands.literal("erezm2cabins").requires(source -> source.hasPermission(4))
                .executes(context -> inspectCabins(context.getSource(), false))
                .then(Commands.literal("retrofit").executes(context -> inspectCabins(context.getSource(), true))));
    }

    private static int inspectCabins(CommandSourceStack source, boolean retrofit) {
        var line = current;
        var level = source.getServer().overworld();
        var main = M2Mainline.active(level);
        if (line == null || line.level != level || line.stage != Stage.RUNNING || main == null) {
            source.sendFailure(Component.literal("Линия М2 ещё не готова."));
            return 0;
        }
        if (retrofit && source.getServer().getPlayerCount() != 0) {
            source.sendFailure(Component.literal("Обновление кабин доступно, когда сервер пуст."));
            return 0;
        }
        var lifts = new ArrayList<>(main.lifts);
        lifts.addAll(line.layout.lifts);
        var details = new ArrayList<String>();
        boolean ready = true;
        for (var lift : lifts) {
            var entity = lift.entity(level);
            int floors = lift.levels(level);
            var obstacle = lift.panel.obstacle(entity, floors, lift.currentFloor());
            ready &= obstacle == null;
            details.add(lift.site.name() + " · " + (obstacle != null ? obstacle
                    : lift.panel.installed(entity, floors) ? "панель на " + floors + " остановки" : "готова к обновлению"));
        }
        if (!retrofit) return tell(source, String.join("\n", details));
        if (!ready) {
            source.sendFailure(Component.literal(String.join("\n", details)));
            return 0;
        }
        int changed = 0;
        for (var lift : lifts) {
            if (lift.panel.retrofit(level, lift.entity(level), lift.levels(level), lift.currentFloor())) changed++;
        }
        return tell(source, "Обновлено кабин: " + changed + " из " + lifts.size());
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        try {
            current = load(event.getServer().overworld());
        } catch (IllegalStateException invalidLayout) {
            LogUtils.getLogger().error("M2 through layout could not be loaded", invalidLayout);
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (current != null && current.level.getServer() == event.getServer()) {
            current.hold(Set.of());
            current = null;
        }
    }

    private static M2ThroughLine load(ServerLevel level) {
        var path = level.getServer().getWorldPath(LevelResource.ROOT).resolve("erez_metro_through.json");
        if (!Files.isRegularFile(path)) return null;
        try (var input = Files.newBufferedReader(path)) {
            return new M2ThroughLine(level, new M2ThroughLayout(JsonParser.parseReader(input).getAsJsonObject()));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot read " + path, failure);
        }
    }

    private static M2ThroughLine get() {
        if (current == null) throw new IllegalStateException("No through M2 layout was loaded");
        return current;
    }

    static boolean carryingPassengers(ServerLevel level) {
        return current != null && current.level == level && current.stage == Stage.RUNNING;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var line = current;
        if (line == null || line.level.getServer() != event.getServer()) return;
        try {
            line.step();
        } catch (RuntimeException failure) {
            line.fault = String.valueOf(failure.getMessage());
            line.stage = Stage.FAILED;
            line.hold(Set.of());
            LogUtils.getLogger().error("Through M2 stopped at " + line.status(), failure);
        }
    }

    @SubscribeEvent
    public static void liftCall(PlayerInteractEvent.RightClickBlock event) {
        var line = current;
        if (line == null || event.isCanceled() || !line.state.built || event.getHand() != InteractionHand.MAIN_HAND
                || event.getEntity().level() != line.level || event.getEntity().isSpectator()) return;
        var button = event.getPos();
        if (!event.getEntity().canInteractWithBlock(button, 0)
                || !(line.level.getBlockState(button).getBlock() instanceof ButtonBlock control)) return;
        for (var lift : line.layout.lifts) {
            for (int i = 0; i < 2; i++) {
                if (!lift.site.call(i).equals(button) || !lift.call(line.level, i)) continue;
                control.press(line.level.getBlockState(button), line.level, button, event.getEntity());
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
                return;
            }
        }
    }

    private void survey() {
        if (state.built || stage == Stage.BUILD || stage == Stage.CONNECT || stage == Stage.POINTS) {
            throw new IllegalStateException("This through metro is being commissioned or already built");
        }
        var chunks = new LinkedHashMap<ChunkPos, List<Cell>>();
        var plan = layout.blueprint();
        count = plan.size();
        plan.forEach((position, wanted) -> chunks.computeIfAbsent(new ChunkPos(position), key -> new ArrayList<>())
                .add(new Cell(position, wanted)));
        slices = chunks.entrySet().stream().map(row -> new Slice(row.getKey(), row.getValue())).toList();
        examples.clear();
        cursor = cell = changed = conflicts = waiting = 0;
        fault = "";
        stage = Stage.SURVEY;
    }

    private void step() {
        switch (stage) {
            case SURVEY, BUILD -> process();
            case CONNECT -> connect();
            case POINTS -> points();
            case BUILT, RUNNING -> operate();
            default -> { }
        }
    }

    private void process() {
        if (cursor == slices.size()) {
            hold(Set.of());
            if (stage == Stage.SURVEY) stage = conflicts == 0 ? Stage.READY : Stage.FAILED;
            else {
                cursor = waiting = 0;
                slices = List.of();
                stage = Stage.CONNECT;
            }
            return;
        }
        var slice = slices.get(cursor);
        var window = new LinkedHashSet<ChunkPos>();
        for (int i = cursor; i < Math.min(cursor + 6, slices.size()); i++) window.add(slices.get(i).chunk);
        hold(window);
        if (!level.hasChunk(slice.chunk.x, slice.chunk.z)) {
            if (++waiting > 380) throw new IllegalStateException("Cannot load through metro chunk " + slice.chunk);
            return;
        }
        waiting = 0;
        int work = stage == Stage.SURVEY ? 5500 : 790;
        while (work-- > 0 && cell < slice.cells.size()) {
            var item = slice.cells.get(cell++);
            var reason = check(item);
            if (reason != null) {
                if (stage == Stage.BUILD) throw new IllegalStateException(item.at + " changed after the survey: " + reason);
                conflicts++;
                if (examples.size() < 120) examples.add(item.at.toShortString() + " " + reason);
            } else if (stage == Stage.BUILD && !matches(item, level.getBlockState(item.at))) {
                if (AllBlocks.TRACK.has(item.wanted)) level.setBlock(item.at, item.wanted, Block.UPDATE_ALL);
                else M2RollingStock.place(level, item.at, item.wanted);
                changed++;
            }
        }
        if (cell == slice.cells.size()) {
            cursor++;
            cell = 0;
        }
    }

    private String check(Cell cell) {
        if (level.isOutsideBuildHeight(cell.at) || !level.getWorldBorder().isWithinBounds(cell.at)) return "world boundary";
        var actual = level.getBlockState(cell.at);
        if (matches(cell, actual)) return null;
        var id = BuiltInRegistries.BLOCK.getKey(actual.getBlock()).toString();
        if (id.equals("supplementaries:urn") && level.getBlockEntity(cell.at) == null
                && actual.getValues().entrySet().stream().anyMatch(entry -> entry.getKey().getName().equals("treasure")
                        && Boolean.TRUE.equals(entry.getValue()))) return null;
        if (M2ThroughLayout.originalJunction(cell.at)) {
            if (id.equals("create:fake_track") && AllBlocks.TRACK.has(cell.wanted)) return null;
            if (level.getBlockEntity(cell.at) == null && Set.of("minecraft:polished_tuff", "minecraft:tuff_bricks",
                    "minecraft:pearlescent_froglight", "minecraft:deepslate_bricks", "minecraft:polished_deepslate").contains(id)) {
                return null;
            }
        }
        if (actual.hasBlockEntity() || level.getBlockEntity(cell.at) != null) return id;
        if (M2Mainline.natural(actual) || TERRAIN.contains(id) || actual.is(net.minecraft.tags.BlockTags.REPLACEABLE_BY_TREES)) {
            return null;
        }
        return id;
    }

    private static boolean matches(Cell cell, BlockState actual) {
        if (actual == cell.wanted || actual.isAir() && cell.wanted.isAir()) return true;
        if (AllBlocks.TRACK.has(actual) && AllBlocks.TRACK.has(cell.wanted)) {
            return actual.setValue(TrackBlock.HAS_BE, false) == cell.wanted;
        }
        return cell.wanted.isAir() && AllBlocks.FAKE_TRACK.has(actual) && M2ThroughLayout.originalJunction(cell.at);
    }

    private void connect() {
        if (cursor == layout.curves.size()) {
            waiting = 0;
            stage = Stage.POINTS;
            return;
        }
        var curve = layout.curves.get(cursor);
        var span = new LinkedHashSet<ChunkPos>();
        var a = new ChunkPos(curve.first());
        var b = new ChunkPos(curve.second());
        for (int x = Math.min(a.x, b.x) - 1; x <= Math.max(a.x, b.x) + 1; x++) {
            for (int z = Math.min(a.z, b.z) - 1; z <= Math.max(a.z, b.z) + 1; z++) span.add(new ChunkPos(x, z));
        }
        hold(span);
        if (!loaded(span)) return;
        curve.place(level);
        // The scheduled Create update can be postponed after the next curve releases this span's tickets.
        // Propagate while both ends and the surrounding track are available to the graph traversal.
        TrackPropagator.onRailAdded(level, curve.first(), level.getBlockState(curve.first()));
        TrackPropagator.onRailAdded(level, curve.second(), level.getBlockState(curve.second()));
        cursor++;
    }

    private void points() {
        var approach = stationChunks();
        hold(approach);
        if (!loaded(approach)) return;
        if (waiting++ == 0) {
            for (var stop : layout.stops) MetroTrain.align(level, stop);
            for (var signal : layout.signals) {
                if (!(level.getBlockEntity(signal.post()) instanceof SignalBlockEntity block)) {
                    throw new IllegalStateException("No signal at " + signal.post());
                }
                var tag = new CompoundTag();
                tag.put("TargetTrack", NbtUtils.writeBlockPos(signal.rail().subtract(signal.post())));
                tag.putBoolean("TargetDirection", signal.positive());
                tag.putBoolean("Ortho", true);
                block.edgePoint.read(tag, level.registryAccess(), false);
                block.setChanged();
            }
            for (var lift : layout.lifts) lift.assemble(level);
        }
        if (waiting < 30) return;
        for (var stop : layout.stops) {
            var block = (StationBlockEntity) level.getBlockEntity(stop.station());
            if (block.getStation() == null) {
                if (waiting > 450) throw new IllegalStateException("Could not link station at " + stop.rail());
                return;
            }
            if (!stop.name().equals(block.getStation().name) && !block.updateName(stop.name())) {
                throw new IllegalStateException("Could not name station at " + stop.rail());
            }
        }
        for (var signal : layout.signals) {
            var block = (SignalBlockEntity) level.getBlockEntity(signal.post());
            var edge = block.getSignal();
            if (edge == null || edge.groups.getFirst() == null || edge.groups.getSecond() == null) {
                if (waiting > 450) throw new IllegalStateException("Could not link signal at " + signal.post());
                return;
            }
        }
        state.built = true;
        state.setDirty();
        stage = Stage.BUILT;
    }

    private LinkedHashSet<ChunkPos> stationChunks() {
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var stop : layout.stops) {
            chunks.add(new ChunkPos(stop.station()));
            for (int along = -33; along <= 33; along += 11) {
                chunks.add(new ChunkPos(stop.rail().relative(stop.assemblyDirection(), along)));
            }
        }
        for (var signal : layout.signals) {
            chunks.add(new ChunkPos(signal.post()));
            chunks.add(new ChunkPos(signal.rail()));
        }
        for (var lift : layout.lifts) chunks.add(new ChunkPos(lift.site.pulley()));
        return chunks;
    }

    private void activate() {
        if (stage != Stage.BUILT && stage != Stage.RUNNING) {
            throw new IllegalStateException("Through route has not passed construction checks");
        }
        var main = M2Mainline.active(level);
        var trains = trains(main);
        if (trains.size() < 2 || trains.getFirst().graph == null
                || trains.stream().anyMatch(train -> train.graph != trains.getFirst().graph)) {
            throw new IllegalStateException("The existing M2 trains do not share a graph");
        }
        var graph = trains.getFirst().graph;
        var route = layout.schedule(main.layout);
        var stations = new ArrayList<>(graph.getPoints(EdgePointType.STATION).stream()
                .filter(stop -> route.contains(stop.name)).toList());
        var names = stations.stream().map(stop -> stop.name).toList();
        if (!names.containsAll(route)) {
            throw new IllegalStateException("Stops outside the M2 graph: " + route.stream().filter(name -> !names.contains(name)).toList());
        }
        var entries = scheduleEntries(route);
        var origins = trains.stream().map(train -> {
            var here = train.getCurrentStation();
            if (here != null && route.contains(here.name)) return route.indexOf(here.name);
            var path = train.navigation.findPathTo(stations, Double.MAX_VALUE);
            if (path == null) throw new IllegalStateException(train.name.getString() + " cannot reach a through service platform");
            return route.indexOf(path.destination.name);
        }).toList();
        for (int i = 0; i < trains.size(); i++) {
            var train = trains.get(i);
            train.navigation.cancelNavigation();
            train.runtime.setSchedule(new Schedule(entries, true, origins.get(i)), false);
        }
        Create.RAILWAYS.markTracksDirty();
        state.running = true;
        resetHeadway(trains.size());
        state.setDirty();
        stage = Stage.RUNNING;
    }

    private static List<ScheduleEntry> scheduleEntries(List<String> route) {
        return route.stream().map(destination -> {
            var location = new DestinationInstruction();
            location.getData().putString("Text", destination);
            var delay = new ScheduledDelay();
            delay.getData().putInt("Value", destination.endsWith("Оборот") ? 5 : 20);
            return new ScheduleEntry(location, List.of(List.of(delay)));
        }).toList();
    }

    private void resetHeadway(int trainCount) {
        state.lastHeadwayTrain = null;
        state.observedGap = 0;
        state.lastHold = 0;
        java.util.Arrays.fill(state.headwayPassages, 0);
        java.util.Arrays.fill(state.headwayCircuits, 0);
        state.headwayTarget = HEADWAY_TICKS * 2 / trainCount;
        state.setDirty();
    }

    private String fleetStatus() {
        return "M2 fleet=" + trains(M2Mainline.active(level)).size() + " pending=" + addingTrains + " " + fleetNotice;
    }

    private void commissionFleet(M2Mainline main) {
        if (main == null || !addingTrains && main.data.trains[2] == null && main.data.trains[3] == null) return;
        boolean hasLooseTrain = false;
        for (int slot = 2; slot < main.data.trains.length; slot++) {
            var extra = Create.RAILWAYS.trains.get(main.data.trains[slot]);
            if (extra == null || extra.runtime.getSchedule() != null) continue;
            hasLooseTrain = true;
            if (!extra.hasForwardConductor() || !extra.hasBackwardConductor()) continue;
            var stop = extra.getCurrentStation();
            var route = layout.schedule(main.layout);
            if (stop == null || !route.contains(stop.name)) continue;
            extra.runtime.setSchedule(new Schedule(scheduleEntries(route), true, route.indexOf(stop.name)), false);
            Create.RAILWAYS.markTracksDirty();
        }
        if (hasLooseTrain || !addingTrains || level.getServer().getPlayerCount() != 0) return;
        if (main.data.trains[2] != null && main.data.trains[3] != null) {
            addingTrains = false;
            fleetNotice = "Four trains in service";
            resetHeadway(4);
            return;
        }
        for (int slot = 2; slot < main.data.trains.length; slot++) {
            if (main.data.trains[slot] != null) continue;
            long observed = departurePlatformArrival[slot - 2];
            long elapsed = level.getGameTime() - observed;
            int midpoint = state.headwayTarget / 2;
            if (observed == 0 || elapsed < midpoint || elapsed > midpoint + 400) continue;
            try {
                if (main.addThroughTrain(slot) != null) break;
            } catch (IllegalStateException unavailable) {
                addingTrains = false;
                fleetNotice = unavailable.getMessage();
                LogUtils.getLogger().warn("M2 fleet commissioning stopped: {}", fleetNotice);
                break;
            }
        }
    }

    private static List<Train> trains(M2Mainline main) {
        if (main == null) return List.of();
        var result = new ArrayList<Train>();
        for (var id : main.data.trains) {
            var train = Create.RAILWAYS.trains.get(id);
            if (train != null) result.add(train);
        }
        return result;
    }

    private void operate() {
        if (level.getGameTime() % 10 == 0 || held.isEmpty()) hold(stationChunks());
        for (var lift : layout.lifts) lift.tick(level);
        if (stage != Stage.RUNNING || level.getGameTime() % 15 != 0) return;
        var main = M2Mainline.active(level);
        var trains = trains(main);
        if (!addingTrains && (trains.size() == 2 || trains.size() == 4)
                && trains.stream().allMatch(train -> train.hasForwardConductor() && train.hasBackwardConductor())) {
            for (int i = 0; i < trains.size(); i++) observeHeadway(trains.get(i), i, trains.size());
        }
        for (int i = 0; i < trains.size(); i++) {
            var train = trains.get(i);
            var at = train.getCurrentStation();
            String name = at == null ? null : at.name;
            if (name != null && !name.equals(last[i])) {
                stopsReached.merge(name, 1, Integer::sum);
                if (name.equals(main.layout.stops.get(2).name())) departurePlatformArrival[0] = level.getGameTime();
                if (name.equals(main.layout.stops.get(5).name())) departurePlatformArrival[1] = level.getGameTime();
            }
            last[i] = name;
        }
        commissionFleet(main);
        if (level.getGameTime() % 60 == 0) passengerInfo.update(trains, layout.headwayReference());
        for (var station : layout.stations) {
            for (boolean outward : new boolean[]{true, false}) {
                var stop = station.stop(outward);
                if (!level.hasChunkAt(stop.station())) continue;
                var target = MetroTrain.station(level, stop);
                if (target == null) continue;
                trains.forEach(train -> MetroTrain.refreshDestination(train, target));
                var direction = outward == station.northern() ? "К Городскому спавну" : "К Даче Кизи";
                FamilyMetroBoard.update(level, stop, passengerInfo.trainName(target), passengerInfo.status(target),
                        Component.literal(direction), M2ThroughLayout.boardWall(station, stop), "М2");
            }
        }
    }

    static boolean renderBoard(ServerLevel level, MetroTrain.Stop stop, GlobalStation target, int height, boolean northbound) {
        if (!carryingPassengers(level)) return false;
        var info = current.passengerInfo;
        FamilyMetroBoard.update(level, stop, info.trainName(target), info.status(target),
                Component.literal(northbound ? "К Городскому спавну" : "К Даче Кизи"), height, "М2");
        return true;
    }

    private String passengerMap() {
        var main = M2Mainline.active(level);
        if (main == null) return "Линия М2 сейчас недоступна";
        var route = new ArrayList<M2MainlineLift.Site>();
        route.add(layout.lifts.get(4).site);
        route.add(layout.lifts.get(3).site);
        route.add(main.lifts.get(0).site);
        route.add(main.lifts.get(1).site);
        route.add(layout.lifts.get(0).site);
        route.add(layout.lifts.get(1).site);
        route.add(layout.lifts.get(2).site);
        return "М2 · Основной мир\n" + String.join(" → ", route.stream().map(M2MainlineLift.Site::name).toList())
                + "\nНа платформе проверь направление и время прибытия на табло. Лифты ведут к выходам.";
    }

    private void seedHeadway(int index, int elapsedSeconds) {
        var trains = trains(M2Mainline.active(level));
        if (stage != Stage.RUNNING || index >= trains.size() || state.lastHeadwayTrain != null) return;
        state.lastHeadwayTrain = trains.get(index).id;
        state.headwayReferenceTick = level.getGameTime() - elapsedSeconds * 20L;
        state.headwayPassages[index] = state.headwayReferenceTick;
        state.setDirty();
    }

    private void observeHeadway(Train train, int index, int trainCount) {
        var station = train.getCurrentStation();
        var runtime = train.runtime;
        if (station == null || !layout.headwayReference().equals(station.name) || train.id.equals(state.lastHeadwayTrain)
                || runtime.paused || runtime.state != ScheduleRuntime.State.POST_TRANSIT || runtime.getSchedule() == null
                || runtime.conditionContext.size() != 1 || !runtime.conditionProgress.equals(List.of(0))) return;
        var entries = runtime.getSchedule().entries;
        if (runtime.currentEntry < 0 || runtime.currentEntry >= entries.size()) return;
        var entry = entries.get(runtime.currentEntry);
        if (!(entry.instruction instanceof DestinationInstruction stop) || !station.name.equals(stop.getFilter())
                || entry.conditions.size() != 1 || entry.conditions.getFirst().size() != 1
                || !(entry.conditions.getFirst().getFirst() instanceof ScheduledDelay)) return;
        var timer = runtime.conditionContext.getFirst();
        int elapsed = timer.getInt("Time");
        long now = level.getGameTime() - Math.max(0, elapsed);
        long gap = state.lastHeadwayTrain == null ? 0 : now - state.headwayReferenceTick;
        long circuit = now - state.headwayPassages[index];
        if (state.headwayPassages[index] > 0 && circuit >= 24_000 && circuit <= 42_000) {
            // The saved passage already includes the previous hold, so this is the unadjusted circuit.
            state.headwayCircuits[index] = (int) circuit;
            if (trainCount == 2) adjustHeadway((int) circuit / trainCount);
            else {
                // A single short circuit in a crowded section must not reset the whole timetable.
                int[] samples = java.util.Arrays.stream(state.headwayCircuits).filter(ticks -> ticks > 0).sorted().toArray();
                if (samples.length >= 3) adjustHeadway(samples[samples.length / 2] / trainCount);
            }
        }
        int hold = 0;
        if (elapsed >= 0 && elapsed < 20 && gap > 0 && gap < state.headwayTarget - HEADWAY_TOLERANCE
                && train.countPlayerPassengers() == 0) {
            hold = (int) Math.min(trainCount == 4 ? MAX_FOUR_TRAIN_HOLD : MAX_HEADWAY_HOLD, state.headwayTarget - gap);
            // The native delay consumes this per-train timer and persists it across restarts.
            timer.putInt("Time", elapsed - hold);
            Create.RAILWAYS.markTracksDirty();
            state.headwayCorrections++;
        }
        state.lastHeadwayTrain = train.id;
        state.headwayReferenceTick = now + (elapsed < 0 ? -elapsed : hold);
        state.headwayPassages[index] = state.headwayReferenceTick;
        state.observedGap = gap;
        state.lastHold = hold;
        state.setDirty();
        LogUtils.getLogger().info("M2 headway {} gap={} ticks hold={} ticks target={} ticks",
                train.name.getString(), gap, hold, state.headwayTarget);
    }

    private void adjustHeadway(int interval) {
        if (Math.abs(interval - state.headwayTarget) > HEADWAY_TOLERANCE) state.headwayTarget = interval;
    }

    private String headwayStatus() {
        return "M2 headway target=" + state.headwayTarget / 20 + "s gap=" + state.observedGap / 20 + "s hold="
                + state.lastHold / 20 + "s corrections=" + state.headwayCorrections + " reference=" + state.lastHeadwayTrain;
    }

    private boolean loaded(Set<ChunkPos> chunks) {
        return chunks.stream().allMatch(chunk -> level.hasChunk(chunk.x, chunk.z));
    }

    private void hold(Set<ChunkPos> chunks) {
        for (var chunk : held) {
            if (!chunks.contains(chunk)) level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, chunk);
        }
        for (var chunk : chunks) level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk);
        held.clear();
        held.addAll(chunks);
    }

    private String status() {
        return "Through M2 " + stage + " cells=" + count + " written=" + changed + " conflicts=" + conflicts
                + " progress=" + cursor + "/" + (stage == Stage.CONNECT ? layout.curves.size() : slices.size())
                + " served=" + stopsReached.size() + " fault=" + fault
                + (state.built ? " lifts=" + layout.lifts.stream().map(lift -> lift.status(level)).toList() : "");
    }

    private static int tell(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static final class State extends SavedData {
        boolean built;
        boolean running;
        UUID lastHeadwayTrain;
        long headwayReferenceTick;
        long observedGap;
        int lastHold;
        int headwayCorrections;
        int headwayTarget = HEADWAY_TICKS;
        final long[] headwayPassages = new long[M2Mainline.MAX_TRAINS];
        final int[] headwayCircuits = new int[M2Mainline.MAX_TRAINS];

        static State load(CompoundTag tag, HolderLookup.Provider registries) {
            var result = new State();
            result.built = tag.getBoolean("Built");
            result.running = tag.getBoolean("Running");
            if (tag.hasUUID("LastHeadwayTrain")) result.lastHeadwayTrain = tag.getUUID("LastHeadwayTrain");
            result.headwayReferenceTick = tag.getLong("HeadwayReferenceTick");
            result.observedGap = tag.getLong("ObservedHeadway");
            result.lastHold = tag.getInt("LastHeadwayHold");
            result.headwayCorrections = tag.getInt("HeadwayCorrections");
            int savedTarget = tag.getInt("HeadwayTarget");
            if (savedTarget >= 6_000 && savedTarget <= 21_000) result.headwayTarget = savedTarget;
            var passages = tag.getLongArray("HeadwayPassages");
            System.arraycopy(passages, 0, result.headwayPassages, 0, Math.min(passages.length, result.headwayPassages.length));
            var circuits = tag.getIntArray("HeadwayCircuits");
            if (circuits.length == result.headwayCircuits.length) System.arraycopy(circuits, 0, result.headwayCircuits, 0, circuits.length);
            return result;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("Built", built);
            tag.putBoolean("Running", running);
            if (lastHeadwayTrain != null) tag.putUUID("LastHeadwayTrain", lastHeadwayTrain);
            tag.putLong("HeadwayReferenceTick", headwayReferenceTick);
            tag.putLong("ObservedHeadway", observedGap);
            tag.putInt("LastHeadwayHold", lastHold);
            tag.putInt("HeadwayCorrections", headwayCorrections);
            tag.putInt("HeadwayTarget", headwayTarget);
            tag.putLongArray("HeadwayPassages", headwayPassages);
            tag.putIntArray("HeadwayCircuits", headwayCircuits);
            return tag;
        }
    }
}
