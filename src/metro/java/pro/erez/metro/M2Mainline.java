package pro.erez.metro;

import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackPlacement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.nio.file.Files;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Metro.ID)
final class M2Mainline {
    private enum Stage { IDLE, SURVEY, READY, CONSTRUCT, COMMISSION, SUPPORT, CREW, RUNNING, FAILED }

    private static final UUID OWNER = UUID.fromString("836c22ec-6f31-4dad-abaf-37fd0795f518");
    private static final GameProfile TRACK_BUILDER = new GameProfile(
            UUID.fromString("9222b20f-42d5-4032-b9f9-614df14db6f0"), "ErezM2Mainline");
    private static final Set<String> NATURAL = Set.of("minecraft:stone", "minecraft:deepslate", "minecraft:tuff",
            "minecraft:andesite", "minecraft:diorite", "minecraft:granite", "minecraft:gravel", "minecraft:clay",
            "minecraft:moss_block", "minecraft:moss_carpet", "minecraft:sand", "minecraft:sandstone",
            "minecraft:calcite", "minecraft:smooth_basalt", "minecraft:amethyst_block", "minecraft:budding_amethyst",
            "minecraft:obsidian", "minecraft:pointed_dripstone", "minecraft:dripstone_block", "minecraft:glow_lichen",
            "minecraft:water", "minecraft:lava", "minecraft:bubble_column", "minecraft:grass_block", "minecraft:fern",
            "minecraft:short_grass", "minecraft:tall_grass", "minecraft:hanging_roots", "minecraft:seagrass",
            "minecraft:large_fern", "minecraft:tall_seagrass", "minecraft:big_dripleaf", "minecraft:big_dripleaf_stem",
            "minecraft:small_dripleaf", "minecraft:spore_blossom", "minecraft:cave_vines", "minecraft:cave_vines_plant",
            "minecraft:amethyst_cluster", "minecraft:small_amethyst_bud", "minecraft:medium_amethyst_bud",
            "minecraft:large_amethyst_bud", "minecraft:vine", "minecraft:azalea", "minecraft:flowering_azalea",
            "create:limestone", "create:crimsite", "create:scoria", "create:scorchia", "create:asurine",
            "create:ochrum", "create:veridium", "tfmg:galena", "tfmg:bauxite", "tfmg:lignite", "hbm:gas_radon");
    private static M2Mainline instance;
    private static final Map<String, M2Mainline> EXTENSIONS = new LinkedHashMap<>();

    private record Cell(BlockPos at, BlockState state) {}
    private record Slice(ChunkPos chunk, List<Cell> cells) {}

    final ServerLevel level;
    final M2MainlineLayout layout;
    final List<M2MainlineLift> lifts;
    final Data data;
    private final TicketType<ChunkPos> ticket;
    private final Set<ChunkPos> tickets = new HashSet<>();
    private final List<String> conflicts = new ArrayList<>();
    private Stage stage;
    private List<Slice> slices = List.of();
    private int sliceIndex, cellIndex, expectedCells, conflictCount, unchanged, changed;
    private int waitTicks;
    private String fault = "";
    static final int MAX_TRAINS = 4;
    private final String[] lastStations = new String[MAX_TRAINS];

    M2Mainline(ServerLevel level, M2MainlineLayout layout) {
        this(level, layout, "erez_m2_mainline");
    }

    private M2Mainline(ServerLevel level, M2MainlineLayout layout, String storage) {
        this.level = level;
        this.layout = layout;
        this.lifts = layout.lifts.stream().map(M2MainlineLift::new).toList();
        ticket = TicketType.create(storage, Comparator.comparingLong(ChunkPos::toLong), 100);
        data = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load), storage);
        stage = data.scheduled && assembled() ? Stage.RUNNING : assembled() ? Stage.CREW : Stage.IDLE;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var extension = Commands.argument("line", StringArgumentType.word())
                .executes(context -> reply(context.getSource(), extension(StringArgumentType.getString(context, "line")).status()))
                .then(Commands.literal("survey").executes(context -> {
                    var railway = extension(StringArgumentType.getString(context, "line"));
                    railway.survey();
                    return reply(context.getSource(), railway.layout.code + " terrain survey started");
                }))
                .then(Commands.literal("build").executes(context -> {
                    var railway = extension(StringArgumentType.getString(context, "line"));
                    require(EXTENSIONS.values().stream().noneMatch(other -> other.stage == Stage.CONSTRUCT
                            || other.stage == Stage.COMMISSION || other.stage == Stage.SUPPORT || other.stage == Stage.CREW),
                            "Another extension is under construction");
                    railway.build();
                    return reply(context.getSource(), railway.layout.code + " construction started");
                }))
                .then(Commands.literal("faults").executes(context ->
                        reply(context.getSource(), String.join("\n", extension(StringArgumentType.getString(context, "line")).conflicts))));
        event.getDispatcher().register(Commands.literal("erezmetroextension").requires(source -> source.hasPermission(4))
                .executes(context -> reply(context.getSource(), "Metro extensions " + EXTENSIONS.keySet()))
                .then(Commands.literal("load").executes(context -> {
                    loadExtensions(context.getSource().getServer());
                    return reply(context.getSource(), "Metro extensions " + EXTENSIONS.keySet());
                })).then(extension));
        event.getDispatcher().register(Commands.literal("erezm2mainline")
                .requires(source -> source.hasPermission(4))
                .executes(command -> reply(command.getSource(), system(command.getSource()).status()))
                .then(Commands.literal("survey").executes(command -> {
                    system(command.getSource()).survey();
                    return reply(command.getSource(), "M2 terrain survey started");
                }))
                .then(Commands.literal("build").executes(command -> {
                    system(command.getSource()).build();
                    return reply(command.getSource(), "M2 construction started in the surveyed footprint");
                }))
                .then(Commands.literal("faults").executes(command ->
                        reply(command.getSource(), String.join("\n", system(command.getSource()).conflicts))))
                .then(Commands.literal("lift").then(Commands.argument("terminal", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 1))
                        .then(Commands.argument("floor", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2))
                                .executes(command -> {
                                    var main = system(command.getSource());
                                    int terminal = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(command, "terminal");
                                    int floor = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(command, "floor");
                                    return reply(command.getSource(), "M2 lift call " + main.lifts.get(terminal).call(main.level, floor));
                                })))));
    }

    private static M2Mainline system(CommandSourceStack source) {
        var level = source.getServer().overworld();
        if (instance == null || instance.level != level) instance = new M2Mainline(level, M2MainlineLayout.overworld());
        return instance;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        instance = new M2Mainline(event.getServer().overworld(), M2MainlineLayout.overworld());
        EXTENSIONS.clear();
        loadExtensions(event.getServer());
    }

    private static void loadExtensions(net.minecraft.server.MinecraftServer server) {
        var path = server.getWorldPath(LevelResource.ROOT).resolve("erez_metro_extensions.json");
        if (!Files.isRegularFile(path)) return;
        var parsed = new LinkedHashMap<String, M2MainlineLayout>();
        try (var input = Files.newBufferedReader(path)) {
            for (var entry : JsonParser.parseReader(input).getAsJsonArray()) {
                var row = entry.getAsJsonObject();
                var id = row.get("id").getAsString();
                require(id.matches("[a-z][a-z0-9_]{1,23}") && !parsed.containsKey(id), "Invalid metro extension ID " + id);
                parsed.put(id, M2MainlineLayout.extension(row));
            }
        } catch (Exception failure) {
            LogUtils.getLogger().error("Could not load metro extensions", failure);
            return;
        }
        parsed.forEach((id, route) -> {
            var current = EXTENSIONS.get(id);
            if (current == null || current.stage == Stage.IDLE || current.stage == Stage.FAILED && current.changed == 0)
                EXTENSIONS.put(id, new M2Mainline(server.overworld(), route, "erez_metro_link_" + id));
        });
    }

    private static M2Mainline extension(String id) {
        var found = EXTENSIONS.get(id);
        require(found != null, "Unknown metro extension " + id);
        return found;
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (instance != null && instance.level.getServer() == event.getServer()) instance.hold(Set.of());
        EXTENSIONS.values().forEach(extension -> extension.hold(Set.of()));
        EXTENSIONS.clear();
        instance = null;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var active = instance;
        if (active == null || active.level.getServer() != event.getServer()) return;
        tickLine(active);
        EXTENSIONS.values().forEach(M2Mainline::tickLine);
    }

    private static void tickLine(M2Mainline active) {
        try {
            active.step();
        } catch (RuntimeException failure) {
            active.fault = failure.getMessage();
            active.stage = Stage.FAILED;
            active.hold(Set.of());
            LogUtils.getLogger().error("M2 mainline stopped at " + active.status(), failure);
        }
    }

    @SubscribeEvent
    public static void protectPassengerFromZombie(LivingIncomingDamageEvent event) {
        var active = instance;
        var passenger = event.getEntity();
        if (active == null || passenger.level() != active.level || passenger.getType() != EntityType.VILLAGER
                || !(event.getSource().getDirectEntity() instanceof Zombie)
                || !(passenger.getVehicle() instanceof CarriageContraptionEntity car) || car.getCarriage() == null) {
            return;
        }
        var id = car.getCarriage().train.id;
        for (var running : active.data.trains) {
            if (id.equals(running)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void button(PlayerInteractEvent.RightClickBlock event) {
        var active = instance;
        if (active == null || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player) || player.serverLevel() != active.level
                || player.isSpectator()) return;
        if (liftButton(active, event, player)) return;
        for (var extension : EXTENSIONS.values()) {
            if (liftButton(extension, event, player)) return;
        }
    }

    private static boolean liftButton(M2Mainline active, PlayerInteractEvent.RightClickBlock event, ServerPlayer player) {
        if (active.stage != Stage.RUNNING || event.isCanceled()) return false;
        var pos = event.getPos();
        for (var lift : active.lifts) {
            for (int i = 0; i < lift.levels(active.level); i++) {
                if (!lift.site.call(i).equals(pos) || !player.canInteractWithBlock(pos, 0)
                        || !(active.level.getBlockState(pos).getBlock() instanceof ButtonBlock button)) continue;
                if (!lift.call(active.level, i)) return false;
                button.press(active.level.getBlockState(pos), active.level, pos, player);
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
                return true;
            }
        }
        return false;
    }

    private void survey() {
        require(stage == Stage.IDLE || stage == Stage.READY || stage == Stage.FAILED && changed == 0,
                "M2 is working or already installed");
        var grouped = new LinkedHashMap<ChunkPos, List<Cell>>();
        var cells = layout.blueprint();
        cells.forEach((p, state) -> grouped.computeIfAbsent(new ChunkPos(p), chunk -> new ArrayList<>()).add(new Cell(p, state)));
        expectedCells = cells.size();
        slices = grouped.entrySet().stream().map(row -> new Slice(row.getKey(), row.getValue())).toList();
        for (var slice : slices) {
            slice.cells.sort(Comparator.comparingInt(cell -> cell.state.isAir() ? 1 : AllBlocks.TRACK.has(cell.state) ? 2 : 0));
        }
        conflicts.clear();
        conflictCount = 0;
        sliceIndex = 0;
        cellIndex = 0;
        waitTicks = 0;
        fault = "";
        stage = Stage.SURVEY;
    }

    private void build() {
        require(stage == Stage.READY && conflictCount == 0 && !slices.isEmpty(), "M2 needs a clean preflight");
        sliceIndex = 0;
        cellIndex = 0;
        waitTicks = 0;
        stage = Stage.CONSTRUCT;
    }

    private void step() {
        switch (stage) {
            case SURVEY, CONSTRUCT -> process();
            case COMMISSION -> prepareRailway();
            case SUPPORT -> assembleTrains();
            case CREW -> {
                hold(terminals());
                if (++waitTicks >= 22 && carsLoaded()) startSchedules();
                else require(waitTicks < 400, "Station chunks did not load all six carriages");
            }
            case RUNNING -> serviceTrains();
            default -> { }
        }
    }

    private void process() {
        boolean checking = stage == Stage.SURVEY;
        if (sliceIndex == slices.size()) {
            hold(Set.of());
            stage = checking ? conflictCount == 0 ? Stage.READY : Stage.FAILED : Stage.COMMISSION;
            waitTicks = 0;
            return;
        }
        var slice = slices.get(sliceIndex);
        var window = new LinkedHashSet<ChunkPos>();
        for (int i = sliceIndex; i < Math.min(sliceIndex + 5, slices.size()); i++) window.add(slices.get(i).chunk);
        hold(window);
        if (!available(slice.chunk)) {
            require(++waitTicks < 400, "Chunk timed out " + slice.chunk);
            return;
        }
        waitTicks = 0;
        if (!checking && cellIndex == 0) {
            for (var cell : slice.cells) require(conflict(cell) == null, "World changed after survey at " + cell.at);
        }
        int work = checking ? 5200 : 720;
        while (work-- > 0 && cellIndex < slice.cells.size()) {
            var cell = slice.cells.get(cellIndex++);
            if (checking) {
                var invalid = conflict(cell);
                if (invalid == null) continue;
                conflictCount++;
                if (conflicts.size() < 35) conflicts.add(cell.at.toShortString() + " " + invalid);
            } else {
                var current = level.getBlockState(cell.at);
                if (current == cell.state || current.isAir() && cell.state.isAir()) {
                    unchanged++;
                    continue;
                }
                require(conflict(cell) == null, "Obstacle appeared during construction at " + cell.at);
                if (AllBlocks.TRACK.has(cell.state)) level.setBlock(cell.at, cell.state, Block.UPDATE_ALL);
                else M2RollingStock.place(level, cell.at, cell.state);
                changed++;
            }
        }
        if (cellIndex == slice.cells.size()) {
            sliceIndex++;
            cellIndex = 0;
        }
    }

    private String conflict(Cell cell) {
        var at = cell.at;
        if (!level.getWorldBorder().isWithinBounds(at) || level.isOutsideBuildHeight(at)) return "world boundary";
        var state = level.getBlockState(at);
        // Supplementaries cave decoration has treasure=true and no inventory. Crafted urns remain protected.
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key.toString().equals("supplementaries:urn") && state.getValues().entrySet().stream().anyMatch(entry ->
                entry.getKey().getName().equals("treasure") && Boolean.TRUE.equals(entry.getValue()))) {
            return level.getBlockEntity(at) == null ? null : key.toString();
        }
        if (state.hasBlockEntity() || level.getBlockEntity(at) != null) return key.toString();
        return natural(state) ? null : key.toString();
    }

    static boolean natural(BlockState state) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return state.isAir() || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT)
                || state.is(Tags.Blocks.ORES) || NATURAL.contains(key.toString()) || key.getNamespace().equals("hbm")
                && (key.getPath().startsWith("cluster_") || key.getPath().startsWith("ore_"));
    }

    private void prepareRailway() {
        var required = terminals();
        for (var curve : layout.turns) {
            required.add(new ChunkPos(curve.from()));
            required.add(new ChunkPos(curve.to()));
        }
        hold(required);
        if (!loaded(required) || ++waitTicks < 45) return;
        for (var curve : layout.turns) FamilyTrackCurves.join(level, curve.from(), curve.to());
        for (var curve : layout.crossovers) crossover(curve);
        for (var stop : layout.stops) {
            M2RollingStock.place(level, stop.station(), AllBlocks.TRACK_STATION.getDefaultState());
            MetroTrain.align(level, stop);
        }
        for (var site : layout.signals) alignSignal(site);
        for (var lift : lifts) lift.assemble(level);
        waitTicks = 0;
        stage = Stage.SUPPORT;
    }

    private void crossover(M2MainlineLayout.Curve curve) {
        var fake = FakePlayerFactory.get(level, TRACK_BUILDER);
        var from = curve.from();
        var to = curve.to();
        var axis = new Vec3(0, 0, Integer.signum(to.getZ() - from.getZ()));
        var track = AllBlocks.TRACK.get();
        var base = level.getBlockState(from);
        var stack = new ItemStack(track.asItem(), 64);
        stack.set(AllDataComponents.TRACK_CONNECTING_FROM, new TrackPlacement.ConnectingFrom(from, axis,
                track.getUpNormal(level, from, base).normalize(), track.getCurveStart(level, from, base, axis)));
        fake.moveTo(Vec3.atCenterOf(to).add(0, 1, 0));
        fake.setXRot(0);
        fake.setYRot(axis.z < 0 ? 180 : 0);
        fake.setYHeadRot(fake.getYRot());
        fake.getInventory().setItem(0, stack);
        fake.getInventory().setItem(1, new ItemStack(track.asItem(), 64));
        try {
            TrackPlacement.tryConnect(level, fake, to, level.getBlockState(to), stack, false, true);
        } finally {
            fake.getInventory().clearContent();
        }
        for (int z = Math.min(to.getZ(), from.getZ()); z <= Math.max(to.getZ(), from.getZ()); z++) {
            if (level.getBlockEntity(new BlockPos(from.getX(), from.getY(), z)) instanceof TrackBlockEntity anchor
                    && anchor.getConnections().keySet().stream().anyMatch(pos -> pos.getX() == to.getX())) return;
        }
        throw new IllegalStateException("Create refused the turnout " + from + " → " + to);
    }

    private void alignSignal(M2MainlineLayout.Signal site) {
        M2RollingStock.place(level, site.post(), AllBlocks.TRACK_SIGNAL.getDefaultState());
        require(level.getBlockEntity(site.post()) instanceof SignalBlockEntity, "Missing M2 signal at " + site.post());
        var signal = (SignalBlockEntity) level.getBlockEntity(site.post());
        var tag = new CompoundTag();
        tag.put("TargetTrack", NbtUtils.writeBlockPos(site.rail().subtract(site.post())));
        tag.putBoolean("TargetDirection", site.positive());
        tag.putBoolean("Ortho", true);
        signal.edgePoint.read(tag, level.registryAccess(), false);
        signal.setChanged();
    }

    private void assembleTrains() {
        hold(terminals());
        if (++waitTicks < 55) return;
        for (var stop : layout.stops) {
            require(level.getBlockEntity(stop.station()) instanceof StationBlockEntity, "Missing M2 station " + stop.name());
            var anchor = (StationBlockEntity) level.getBlockEntity(stop.station());
            if (anchor.getStation() == null) {
                require(waitTicks < 300, "Create did not attach station " + stop.station() + " to rail " + stop.rail());
                if (waitTicks % 20 == 0) MetroTrain.align(level, stop);
                return;
            }
        }
        for (var stop : layout.stops) {
            var anchor = (StationBlockEntity) level.getBlockEntity(stop.station());
            require(anchor.updateName(stop.name()), "Cannot label M2 platform " + stop.name());
        }
        for (var signal : layout.signals) {
            var anchor = (SignalBlockEntity) level.getBlockEntity(signal.post());
            var actual = anchor.getSignal();
            require(actual != null && actual.groups.getFirst() != null && actual.groups.getSecond() != null
                    && !actual.groups.getFirst().equals(actual.groups.getSecond()), "Signal sections merged at " + signal.post());
        }
        var home = assemble(2, true, layout.code + " · 01", DyeColor.ORANGE);
        require(home.graph != null && home.graph.getPoints(EdgePointType.STATION).size() == layout.stops.size(),
                "The new stations are not on one isolated Create graph");
        data.trains[0] = home.id;
        if (layout.trainCount == 2) {
            var bunker = assemble(5, false, layout.code + " · 02", DyeColor.CYAN);
            require(home.graph == bunker.graph, "The trains are not on the same graph");
            data.trains[1] = bunker.id;
        }
        data.setDirty();
        stage = Stage.CREW;
        waitTicks = 0;
        slices = List.of();
    }

    private Train assemble(int index, boolean ascending, String name, DyeColor dye) {
        var stop = layout.stops.get(index);
        var operator = FakePlayerFactory.get(level, new GameProfile(OWNER, "ErezM2Operator"));
        operator.moveTo(Vec3.atCenterOf(stop.station()).add(0, 2, 0));
        var station = (StationBlockEntity) level.getBlockEntity(stop.station());
        require(station.getStation() != null && station.enterAssemblyMode(operator), "Cannot assemble " + name);
        int start = stop.rail().getZ() - (ascending ? 0 : 10);
        int last = layout.carriageCount - 1;
        for (int i = 0; i <= last; i++) {
            M2RollingStock.buildCar(level, stop.rail().getX(), layout.y + 2, start + (ascending ? 16 : -16) * i,
                    i == (ascending ? 0 : last), i == (ascending ? last : 0),
                    switch (dye) {
                        case LIME -> Blocks.LIME_TERRACOTTA;
                        case MAGENTA -> Blocks.MAGENTA_TERRACOTTA;
                        default -> ascending ? Blocks.ORANGE_TERRACOTTA : Blocks.CYAN_TERRACOTTA;
                    }, dye);
        }
        station.assemble(OWNER);
        var train = station.getStation().getPresentTrain();
        require(train != null && train.carriages.size() == layout.carriageCount && train.doubleEnded
                && train.carriages.stream().allMatch(car -> car.isOnTwoBogeys()), "Wrong native consist " + name);
        station.exitAssemblyMode();
        train.name = Component.literal(name);
        train.throttle = .55;
        return train;
    }

    Train addThroughTrain(int slot) {
        boolean northbound = slot == 2;
        int platform = northbound ? 2 : 5;
        var stop = layout.stops.get(platform);
        var station = MetroTrain.station(level, stop);
        if (station == null || station.getPresentTrain() != null || !loaded(terminals())) return null;
        for (var id : data.trains) {
            var train = Create.RAILWAYS.trains.get(id);
            if (train == null || train.graph == null) continue;
            if (train.navigation.destination == station) return null;
            var near = new boolean[1];
            train.forEachTravellingPoint(point -> {
                if (point.edge != null && point.getPosition(train.graph).distanceToSqr(Vec3.atCenterOf(stop.rail())) < 144 * 144)
                    near[0] = true;
            });
            if (near[0]) return null;
        }
        int start = stop.rail().getZ() - (northbound ? 0 : 10);
        int first = start - (northbound ? 2 : 34);
        int last = start + (northbound ? 44 : 12);
        int x = stop.rail().getX();
        var corner = new BlockPos(x - 2, layout.y + 1, first);
        var opposite = new BlockPos(x + 2, layout.y + 5, last);
        for (var pos : BlockPos.betweenClosed(corner, opposite)) {
            if (!level.getBlockState(pos).isAir()) throw new IllegalStateException("Train assembly space obstructed at " + pos);
        }
        var train = assemble(platform, northbound, layout.code + " · 0" + (slot + 1),
                northbound ? DyeColor.LIME : DyeColor.MAGENTA);
        data.trains[slot] = train.id;
        data.setDirty();
        return train;
    }

    private void startSchedules() {
        for (int index = 0; index < layout.trainCount; index++) {
            var train = Create.RAILWAYS.trains.get(data.trains[index]);
            seatCrew(train);
            var entries = new ArrayList<ScheduleEntry>();
            for (int i = 0; i < layout.stops.size(); i++) {
                var destination = new DestinationInstruction();
                destination.getData().putString("Text", layout.stops.get(i).name());
                var delay = new ScheduledDelay();
                delay.getData().putInt("Value", layout.isPlatform(i) ? 20 : 5);
                entries.add(new ScheduleEntry(destination, List.of(List.of(delay))));
                MetroTrain.setDoors(level, layout.stops.get(i), layout.isPlatform(i));
            }
            train.runtime.setSchedule(new Schedule(entries, true, index == 0 ? 2 : 5), false);
        }
        Create.RAILWAYS.markTracksDirty();
        data.scheduled = true;
        data.setDirty();
        stage = Stage.RUNNING;
    }

    private boolean carsLoaded() {
        for (int i = 0; i < layout.trainCount; i++) {
            var train = Create.RAILWAYS.trains.get(data.trains[i]);
            if (train == null || train.carriages.stream().anyMatch(carriage -> carriage.anyAvailableEntity() == null)) {
                return false;
            }
        }
        return true;
    }

    private boolean assembled() {
        for (int i = 0; i < layout.trainCount; i++) {
            if (data.trains[i] == null) return false;
        }
        return true;
    }

    private void seatCrew(Train train) {
        require(maintainCrew(train) == 2 && train.hasForwardConductor() && train.hasBackwardConductor(),
                "M2 needs two conductors");
    }

    private int maintainCrew(Train train) {
        int crew = 0;
        for (var carriage : train.carriages) {
            var entity = carriage.anyAvailableEntity();
            if (entity == null) continue;
            var structure = (CarriageContraption) entity.getContraption();
            for (var seat : structure.conductorSeats.keySet()) {
                int seatIndex = structure.getSeats().indexOf(seat);
                if (seatIndex < 0) continue;
                var mapping = structure.getSeatMapping();
                var occupied = entity.getPassengers().stream()
                        .filter(passenger -> Integer.valueOf(seatIndex).equals(mapping.get(passenger.getUUID())))
                        .findFirst().orElse(null);
                if (occupied != null) {
                    if (occupied.getType() == EntityType.VILLAGER) occupied.setInvulnerable(true);
                    crew++;
                    continue;
                }
                // Remove a stale index for a missing crew member, never a live passenger.
                mapping.entrySet().removeIf(entry -> entry.getValue() == seatIndex
                        && entity.getPassengers().stream().noneMatch(passenger -> entry.getKey().equals(passenger.getUUID())));
                var worker = EntityType.VILLAGER.create(level);
                if (worker == null) continue;
                var at = entity.toGlobalVector(Vec3.atCenterOf(seat), 1);
                worker.setPos(at.x, at.y, at.z);
                worker.setSilent(true);
                worker.setNoAi(true);
                worker.setPersistenceRequired();
                worker.setInvulnerable(true);
                worker.addTag("erez_metro_conductor");
                if (!level.addFreshEntity(worker)) continue;
                entity.addSittingPassenger(worker, seatIndex);
                if (worker.getVehicle() == entity) crew++;
                else worker.discard();
            }
            carriage.updateConductors();
        }
        return crew;
    }

    private void serviceTrains() {
        var required = terminals();
        for (int i = 0; i < data.trains.length; i++) {
            var train = Create.RAILWAYS.trains.get(data.trains[i]);
            if (train == null || train.graph == null) continue;
            if (level.getGameTime() % 40 == 0) maintainCrew(train);
            for (var stop : layout.stops) {
                if (level.hasChunkAt(stop.station())) {
                    var station = MetroTrain.station(level, stop);
                    if (station != null) MetroTrain.refreshDestination(train, station);
                }
            }
            double[] minMax = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
            train.forEachTravellingPoint(point -> {
                if (point.edge != null) {
                    var position = point.getPosition(train.graph);
                    double z = position.z;
                    var chunk = new ChunkPos(BlockPos.containing(position));
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) required.add(new ChunkPos(chunk.x + dx, chunk.z + dz));
                    }
                    minMax[0] = Math.min(minMax[0], z);
                    minMax[1] = Math.max(minMax[1], z);
                }
            });
            if (Double.isFinite(minMax[0])) {
                int start = Math.max(layout.minimumZ(), (int) Math.floor(minMax[0]) - 38);
                int end = Math.min(layout.maximumZ(), (int) Math.ceil(minMax[1]) + 38);
                for (int z = start; z <= end; z += 4) {
                    int x = layout.axisX(z);
                    required.add(new ChunkPos(new BlockPos(layout.worldX(x), layout.y, z)));
                    required.add(new ChunkPos(new BlockPos(layout.worldX(x + M2MainlineLayout.SPACING), layout.y, z)));
                }
            }
            var station = train.getCurrentStation();
            String at = station == null ? null : station.name;
            if (at != null && !at.equals(lastStations[i])) {
                lastStations[i] = at;
                if (!at.equals(data.lastArrival[i])) {
                    data.arrivals[i]++;
                    data.lastArrival[i] = at;
                    data.setDirty();
                    LogUtils.getLogger().info("{} reached {} on the EREZ metro (arrival {})",
                            train.name.getString(), at, data.arrivals[i]);
                }
            }
            if (at == null) lastStations[i] = null;
        }
        if (level.getGameTime() % 5 == 0 || tickets.isEmpty()) hold(required);
        lifts.forEach(lift -> lift.tick(level));
        if (level.getGameTime() % 15 == 0) refreshBoards();
    }

    static M2Mainline active(ServerLevel level) {
        return instance != null && instance.level == level && instance.stage == Stage.RUNNING ? instance : null;
    }

    private void refreshBoards() {
        for (int i = 0; i < layout.stops.size(); i++) {
            if (!layout.isPlatform(i)) continue;
            var stop = layout.stops.get(i);
            if (!level.hasChunkAt(stop.station())) continue;
            var target = MetroTrain.station(level, stop);
            if (target == null) continue;
            if (this == instance && M2ThroughLine.renderBoard(level, stop, target, M2MainlineLayout.BOARD_HEIGHT, i == 2 || i == 3)) continue;
            Train present = target.getPresentTrain();
            Train inbound = null;
            for (int index = 0; index < data.trains.length; index++) {
                var train = Create.RAILWAYS.trains.get(data.trains[index]);
                if (train != null && train.navigation.destination != null && target.getId().equals(train.navigation.destination.getId()))
                    inbound = train;
            }
            var visible = present == null ? inbound : present;
            String status = present != null ? "Посадка" : inbound == null ? "Ожидайте поезд"
                    : inbound.navigation.waitingForSignal != null ? "Ожидает сигнала" : "В пути";
            String direction = layout.lifts.get(i < 3 ? 0 : 1).name() + " ↔ " + layout.lifts.get(i < 3 ? 1 : 0).name();
            String detail = inbound != null && present == null
                    ? "До платформы " + Math.max(0, Math.round(inbound.navigation.distanceToDestination)) + " бл."
                    : direction;
            FamilyMetroBoard.update(level, stop, visible == null ? "Линия " + layout.code : visible.name.getString(),
                    Component.literal(status).withStyle(style -> style.withColor(0x9DECC7)), Component.literal(detail),
                    M2MainlineLayout.BOARD_HEIGHT, layout.code);
        }
    }

    private LinkedHashSet<ChunkPos> terminals() {
        var required = new LinkedHashSet<ChunkPos>();
        for (var stop : layout.stops) {
            required.add(new ChunkPos(stop.station()));
            var track = new ChunkPos(stop.rail());
            for (int dz = -3; dz <= 3; dz++) required.add(new ChunkPos(track.x, track.z + dz));
        }
        for (var site : layout.signals) required.add(new ChunkPos(site.post()));
        for (var site : layout.lifts) required.add(new ChunkPos(site.pulley()));
        for (var curve : layout.crossovers) {
            required.add(new ChunkPos(curve.from()));
            required.add(new ChunkPos(curve.to()));
        }
        return required;
    }

    private boolean loaded(Set<ChunkPos> chunks) {
        return chunks.stream().allMatch(this::available);
    }

    private boolean available(ChunkPos chunk) {
        return level.hasChunk(chunk.x, chunk.z);
    }

    private void hold(Set<ChunkPos> required) {
        for (var chunk : tickets) {
            if (!required.contains(chunk)) level.getChunkSource().removeRegionTicket(ticket, chunk, 2, chunk);
        }
        for (var chunk : required) level.getChunkSource().addRegionTicket(ticket, chunk, 2, chunk);
        tickets.clear();
        tickets.addAll(required);
    }

    String status() {
        var trains = new ArrayList<String>();
        for (int i = 0; i < data.trains.length; i++) {
            var id = data.trains[i];
            if (id == null) continue;
            var train = Create.RAILWAYS.trains.get(id);
            var destination = train == null || train.navigation.destination == null ? "-" : train.navigation.destination.name;
            trains.add(id + " arrivals=" + data.arrivals[i] + " last=" + data.lastArrival[i] + " next=" + destination
                    + " speed=" + (train == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", train.speed))
                    + " crew=" + (train != null && train.hasForwardConductor()) + "/" + (train != null && train.hasBackwardConductor()));
        }
        return "M2 stage=" + stage + " planCells=" + expectedCells + " chunks=" + sliceIndex + "/" + slices.size()
                + " blocked=" + conflictCount + " written=" + changed + " matched=" + unchanged + " fault=" + fault
                + " trains=" + trains + " lifts=" + lifts.stream().map(lift -> lift.status(level)).toList();
    }

    private static int reply(CommandSourceStack source, String result) {
        source.sendSuccess(() -> Component.literal(result), false);
        return 1;
    }

    private static void require(boolean expected, String error) {
        if (!expected) throw new IllegalStateException(error);
    }

    static final class Data extends SavedData {
        final UUID[] trains = new UUID[MAX_TRAINS];
        final int[] arrivals = new int[MAX_TRAINS];
        final String[] lastArrival = {"", "", "", ""};
        boolean scheduled;

        static Data load(CompoundTag data, HolderLookup.Provider lookup) {
            var state = new Data();
            state.scheduled = data.getBoolean("Scheduled");
            for (int i = 0; i < MAX_TRAINS; i++) {
                if (data.hasUUID("Train" + i)) state.trains[i] = data.getUUID("Train" + i);
                state.arrivals[i] = data.getInt("Arrivals" + i);
                state.lastArrival[i] = data.getString("Last" + i);
            }
            return state;
        }

        @Override
        public CompoundTag save(CompoundTag data, HolderLookup.Provider lookup) {
            data.putBoolean("Scheduled", scheduled);
            for (int i = 0; i < MAX_TRAINS; i++) {
                if (trains[i] != null) data.putUUID("Train" + i, trains[i]);
                data.putInt("Arrivals" + i, arrivals[i]);
                data.putString("Last" + i, lastArrival[i]);
            }
            return data;
        }
    }
}
