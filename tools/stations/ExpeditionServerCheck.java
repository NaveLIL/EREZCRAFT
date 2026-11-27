package pro.erez.expedition;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.SkatAssembly;
import pro.erez.interstice.ship.SkatData;

/** Warm/cold integration probe added only to a marked copy of the shipping JAR. */
@EventBusSubscriber(modid = ExpeditionPort.ID)
public final class ExpeditionServerCheck {
    private static final Path MARKER = Path.of(".owned-erez-expedition-port");
    private static final Path WARM = Path.of("expedition-warm.json");
    private static final Path COLD = Path.of("expedition-cold.json");
    private static final UUID OWNER = UUID.fromString("1266dd48-d1b9-3b7f-a4b1-77e74f6616a8");
    private static final UUID STRANGER = UUID.fromString("d4c2b28e-6306-388f-921d-e7ecc49eb3f8");
    private static final BlockPos PLATFORM = PortConstruction.PLATFORM_ORIGIN;
    private static final BlockPos HALL = TerminalArchitecture.ORIGIN;
    private static final BlockPos BOAT = PLATFORM.offset(OffshoreArchitecture.SKAT_ORIGIN);
    private static final BlockPos RESTORE = PLATFORM.offset(OffshoreArchitecture.RESTORE_CONTROL);
    private static final BlockPos COLLECT = PLATFORM.offset(OffshoreArchitecture.COLLECT_CONTROL);
    private static final BlockPos TERMINAL = HALL.offset(TerminalArchitecture.ME_TERMINAL);
    private static final BlockPos GRID = TerminalArchitecture.ME_SOURCE;
    private static final JsonObject REPORT = new JsonObject();
    private enum Phase { LOAD_FIXTURE, QUEUE, WAIT_BUILDS, WAIT_BERTH, WARM_PUMP, COLD_PUMP, DONE }
    private static Phase phase;
    private static ServerLevel level;
    private static ExpeditionData data;
    private static ServerPlayer actor;
    private static JsonObject prior;
    private static Iterator<ChunkPos> requested;
    private static Map<BlockPos, BlockState> platform;
    private static Map<BlockPos, BlockState> hall;
    private static CompletableFuture<ServerSubLevel> shipTask;
    private static UUID boatId;
    private static int ticks;

    @SubscribeEvent
    public static void boot(ServerStartedEvent event) throws Exception {
        MinecraftServer server = event.getServer();
        if (!Files.isRegularFile(MARKER) || !server.isDedicatedServer()) return;
        if (!"expedition-fixture".equals(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString())) {
            System.err.println("ExpeditionCheck refused: world is not the named disposable fixture");
            return;
        }
        require(Files.notExists(COLD), "Closed fixture cannot be tested again");
        level = server.getLevel(ExpeditionPort.REGION);
        require(level != null, "Interstice V6 missing");
        data = ExpeditionData.get(level);
        try {
            if (Files.isRegularFile(WARM)) {
                prior = JsonParser.parseString(Files.readString(WARM)).getAsJsonObject();
                require(prior.get("passed").getAsBoolean(), "Warm check failed");
                boatId = UUID.fromString(prior.get("skat_uuid").getAsString());
                require(data.ready() && data.build(ExpeditionData.Site.TERMINAL).complete, "Completed structures not recorded after restart");
                require(data.repairs() == 2 && data.remaining() == prior.get("checkpoint_remaining").getAsInt()
                        && data.stock.isEmpty() && data.cycles() == 0, "Mid-cycle state changed across restart");
                REPORT.addProperty("resumed_exact_remaining", data.remaining());
                REPORT.addProperty("original_skat_uuid", boatId.toString());
                phase = Phase.COLD_PUMP;
            } else {
                require(data.build(ExpeditionData.Site.PLATFORM) == null && data.build(ExpeditionData.Site.TERMINAL) == null,
                        "Warm fixture already contains expedition data");
                int cx = new ChunkPos(PLATFORM).x;
                int cz = new ChunkPos(PLATFORM).z;
                require(!level.hasChunk(cx, cz), "Missing-chunk control was already loaded");
                require(rejected(server, console(server), build("platform", PLATFORM)), "Build accepted unloaded site");
                require(!level.hasChunk(cx, cz), "Refused install loaded the remote chunk");
                REPORT.addProperty("unloaded_site_refused_without_loading", true);
                platform = OffshoreArchitecture.layout(PLATFORM);
                hall = TerminalArchitecture.layout(HALL);
                var chunks = new LinkedHashSet<ChunkPos>();
                platform.keySet().forEach(pos -> chunks.add(new ChunkPos(pos)));
                hall.keySet().forEach(pos -> chunks.add(new ChunkPos(pos)));
                TerminalArchitecture.cableRoute(HALL).forEach(pos -> chunks.add(new ChunkPos(pos)));
                BlockPos.betweenClosed(BOAT.offset(-9, -1, -16), BOAT.offset(9, 8, 16))
                        .forEach(pos -> chunks.add(new ChunkPos(pos)));
                chunks.add(new ChunkPos(GRID));
                chunks.add(new ChunkPos(GRID.east()));
                chunks.add(new ChunkPos(GRID.west()));
                requested = chunks.iterator();
                REPORT.addProperty("fixture_forced_chunks", chunks.size());
                phase = Phase.LOAD_FIXTURE;
            }
        } catch (Exception | AssertionError failure) {
            fail(server, failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) throws Exception {
        if (phase == null || phase == Phase.DONE) return;
        MinecraftServer server = event.getServer();
        try {
            require(++ticks <= 1900, "Fixture deadline in " + phase);
            switch (phase) {
                case LOAD_FIXTURE -> loadIntendedChunks();
                case QUEUE -> startConstruction(server);
                case WAIT_BUILDS -> awaitConstruction(server);
                case WAIT_BERTH -> awaitBerth();
                case WARM_PUMP -> checkpoint(server);
                case COLD_PUMP -> finishCycle(server);
                case DONE -> { }
            }
        } catch (Exception | AssertionError failure) {
            fail(server, failure);
        }
    }

    private static void loadIntendedChunks() {
        if (requested.hasNext()) {
            ChunkPos next = requested.next();
            level.setChunkForced(next.x, next.z, true);
            level.getChunk(next.x, next.z);
        } else {
            phase = Phase.QUEUE;
        }
    }

    private static void startConstruction(MinecraftServer server) throws Exception {
        clear(RESTORE.east());
        clear(RESTORE.east().above());
        actor = login(server, OWNER, "ExpedProbe");
        walkTo(actor, RESTORE);
        require(rejected(server, actor.createCommandSourceStack(), build("platform", PLATFORM)), "Ordinary player could build platform");
        require(rejected(server, console(server), build("platform", PLATFORM.east())), "Wrong surveyed anchor accepted");
        REPORT.addProperty("build_admin_and_survey_guard", true);

        platform.keySet().forEach(ExpeditionServerCheck::clear);
        hall.keySet().forEach(ExpeditionServerCheck::clear);
        clearVolume(PLATFORM.offset(10, 5, 1), PLATFORM.offset(16, 8, 12));
        clearVolume(HALL.offset(9, 0, 2), HALL.offset(26, 7, 23));
        TerminalArchitecture.cableRoute(HALL).forEach(ExpeditionServerCheck::clear);
        clearVolume(BOAT.offset(-9, 0, -16), BOAT.offset(9, 8, 16));
        for (var cell : SkatData.CELLS) clear(BOAT.offset(cell.pos()));
        // Recreate only the surveyed lower sea under the ship preview area in this empty generated fixture.
        for (BlockPos at : BlockPos.betweenClosed(BOAT.offset(-9, -5, -16), BOAT.offset(9, -1, 16))) {
            level.setBlock(at, Interstice.HEAVY_BLOCK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        clear(GRID);
        clear(GRID.west());
        clear(GRID.east());
        seedMeSource();

        level.setBlockAndUpdate(RESTORE, Blocks.CHEST.defaultBlockState());
        require(level.getBlockEntity(RESTORE) instanceof ChestBlockEntity, "Obstacle fixture chest missing");
        ((ChestBlockEntity) level.getBlockEntity(RESTORE)).setItem(0, new ItemStack(Items.DIAMOND));
        require(rejected(server, console(server), build("platform", PLATFORM)), "Occupied platform was accepted");
        require(level.getBlockEntity(RESTORE) instanceof ChestBlockEntity kept && kept.getItem(0).is(Items.DIAMOND)
                && data.build(ExpeditionData.Site.PLATFORM) == null, "Rejected build changed existing obstacle");
        clear(RESTORE);
        REPORT.addProperty("occupied_chest_preserved", true);
        require(run(server, console(server), build("platform", PLATFORM)) == 1, "Platform command failed");
        require(run(server, console(server), build("terminal", HALL)) == 1, "Terminal command failed");
        require(rejected(server, console(server), build("terminal", HALL)), "Duplicate pending terminal accepted");
        phase = Phase.WAIT_BUILDS;
        System.out.println("ExpeditionCheck queued both real structure commands");
    }

    private static void seedMeSource() {
        level.setBlockAndUpdate(GRID.east(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(GRID.west(), Blocks.CHEST.defaultBlockState());
        require(level.getBlockEntity(GRID.west()) instanceof ChestBlockEntity, "Fixture storage chest missing");
        ((ChestBlockEntity) level.getBlockEntity(GRID.west())).setItem(0, new ItemStack(Items.IRON_INGOT, 19));
        require(PartHelper.setPart(level, GRID, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT)) != null,
                "Could not place upstream ME cable");
        require(PartHelper.setPart(level, GRID, Direction.SOUTH, null, AEParts.TERMINAL.asItem()) != null,
                "Could not place upstream ME terminal");
        require(PartHelper.setPart(level, GRID, Direction.WEST, null, AEParts.STORAGE_BUS.asItem()) != null,
                "Could not place upstream storage bus");
    }

    private static void awaitConstruction(MinecraftServer server) throws Exception {
        if (!data.ready() || !data.build(ExpeditionData.Site.TERMINAL).complete || !meStorageVisible()) {
            if (ticks % 100 == 0) run(server, console(server), "erezexpedition build_status");
            return;
        }
        require(level.getBlockState(RESTORE).is(Blocks.LEVER) && level.getBlockState(COLLECT).is(Blocks.LEVER), "Platform consoles missing");
        REPORT.addProperty("actual_platform_and_terminal_built", true);
        REPORT.addProperty("same_active_me_grid_iron_visible", 19);
        require(run(server, actor.createCommandSourceStack(), "erezexpedition status") == 1
                && run(server, actor.createCommandSourceStack(), "erezexpedition signal") == 1, "Normal player commands failed");
        require(rejected(server, console(server), build("platform", PLATFORM)), "Duplicate completed platform accepted");
        REPORT.addProperty("ordinary_status_and_signal", true);

        use(actor, RESTORE, new ItemStack(Items.COAL, 2));
        require(countHeld(actor) == 2 && data.repairs() == 0, "Wrong first component consumed");
        use(actor, RESTORE, new ItemStack(Items.REDSTONE_BLOCK, 2));
        require(countHeld(actor) == 1 && data.repairs() == 1, "Ordinary redstone use did not consume exactly one");
        use(actor, RESTORE, new ItemStack(Items.REDSTONE_BLOCK, 2));
        require(countHeld(actor) == 2 && data.repairs() == 1, "Duplicate redstone was accepted");
        use(actor, RESTORE, new ItemStack(Items.COPPER_BLOCK, 2));
        require(countHeld(actor) == 1 && data.repairs() == 2, "Ordinary copper use did not consume exactly one");
        use(actor, RESTORE, new ItemStack(Items.COAL, 2));
        require(countHeld(actor) == 2 && data.remaining() == 0, "Production started without a moored boat");
        REPORT.addProperty("single_survival_repairs_and_no_boat_refusal", true);
        shipTask = SkatAssembly.create(level, BOAT, OWNER);
        phase = Phase.WAIT_BERTH;
        System.out.println("ExpeditionCheck waiting on actual Skat assembly and berth");
    }

    private static void awaitBerth() {
        if (!shipTask.isDone()) return;
        var vessel = shipTask.join();
        boatId = vessel.getUniqueId();
        var berth = ExpeditionBerth.authorized(actor, PLATFORM);
        if (berth == null) {
            if (ticks % 120 == 0) System.out.println("ExpeditionCheck waiting at berth " + vessel.logicalPose().position()
                    + " velocity=" + vessel.latestLinearVelocity);
            return;
        }
        require(berth.body() == vessel, "Authorization selected an unexpected real Skat");
        ServerPlayer outsider = login(level.getServer(), STRANGER, "ExpedStranger");
        use(outsider, RESTORE, new ItemStack(Items.COAL, 2));
        require(countHeld(outsider) == 2 && data.remaining() == 0, "Unauthorized actor started the real berth pump");
        REPORT.addProperty("unauthorized_ship_refused", true);
        use(actor, RESTORE, new ItemStack(Items.COAL, 2));
        require(countHeld(actor) == 1 && data.remaining() == ExpeditionData.BATCH_TICKS, "Exactly one coal must start one cycle");
        use(actor, RESTORE, actor.getMainHandItem());
        require(countHeld(actor) == 1 && data.remaining() == ExpeditionData.BATCH_TICKS, "Running pump consumed a second coal");
        REPORT.addProperty("moored_real_skat_fuel_debit", 1);
        REPORT.addProperty("skat_uuid", boatId.toString());
        phase = Phase.WARM_PUMP;
    }

    private static void checkpoint(MinecraftServer server) throws Exception {
        if (data.remaining() > ExpeditionData.BATCH_TICKS / 2) return;
        require(data.remaining() > 0 && data.cycles() == 0 && data.stock.isEmpty(), "Stock produced before checkpoint");
        require(level.isPositionEntityTicking(RESTORE), "Console chunk did not tick");
        REPORT.addProperty("checkpoint_remaining", data.remaining());
        REPORT.addProperty("batch_initial_ticks", ExpeditionData.BATCH_TICKS);
        finish(server, true);
    }

    private static void finishCycle(MinecraftServer server) throws Exception {
        if (actor == null) {
            actor = login(server, OWNER, "ExpedProbe");
            walkTo(actor, RESTORE);
        }
        if (data.remaining() > 0 || !meStorageVisible()) return;
        var berth = ExpeditionBerth.authorized(actor, PLATFORM);
        if (berth == null) return;
        require(boatId.equals(berth.body().getUniqueId()), "Cold berth discovered a different boat");
        require(data.cycles() == 1, "Restart incorrectly completed zero or duplicate cycles");
        require(data.stock.getItem(0).is(Items.RAW_COPPER) && data.stock.getItem(0).getCount() == 24, "Missing 24 raw copper");
        ItemStack assay = data.stock.getItem(1);
        require(assay.is(Items.RAW_GOLD) && assay.getCount() == 8 && assay.has(DataComponents.CUSTOM_NAME)
                && assay.getHoverName().getString().equals("Проба рудного пласта"), "Wrong named assay");

        use(actor, RESTORE, new ItemStack(Items.COAL, 2));
        require(countHeld(actor) == 2 && data.remaining() == 0 && data.cycles() == 1, "Unread stock allowed another cycle");
        use(actor, COLLECT, ItemStack.EMPTY);
        require(actor.containerMenu instanceof ChestMenu menu && menu.getRowCount() == 1 && menu.stillValid(actor),
                "Authorized real click failed to open the nine-slot stock menu");
        var menu = (ChestMenu) actor.containerMenu;
        menu.setCarried(new ItemStack(Items.DIRT, 5));
        menu.clicked(8, 0, ClickType.PICKUP, actor);
        require(data.stock.getItem(8).isEmpty() && menu.getCarried().is(Items.DIRT)
                && menu.getCarried().getCount() == 5, "Deposit was allowed in sealed stock");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(0, 0, ClickType.QUICK_MOVE, actor);
        menu.clicked(1, 0, ClickType.QUICK_MOVE, actor);
        require(data.stock.isEmpty() && actor.getInventory().countItem(Items.RAW_COPPER) == 24
                && actor.getInventory().countItem(Items.RAW_GOLD) == 8, "Vanilla player inventory transfer failed");
        menu.clicked(0, 0, ClickType.QUICK_MOVE, actor);
        require(actor.getInventory().countItem(Items.RAW_COPPER) == 24, "Repeat withdrawal duplicated copper");
        actor.closeContainer();
        use(actor, COLLECT, ItemStack.EMPTY);
        require(actor.containerMenu == actor.inventoryMenu && data.stock.isEmpty() && data.cycles() == 1,
                "Empty batch reopened or repeated itself");

        REPORT.addProperty("vanilla_copper_taken", 24);
        REPORT.addProperty("named_vanilla_assays_taken", 8);
        REPORT.addProperty("deposits_duplicate_and_unread_stock_refused", true);
        REPORT.addProperty("active_north_me_terminal_after_cold", true);
        resetForOwnedNative();
        finish(server, true);
    }

    private static boolean meStorageVisible() {
        var from = PartHelper.getPartHost(level, GRID);
        var to = PartHelper.getPartHost(level, TERMINAL);
        if (from == null || to == null || from.getPart(Direction.SOUTH) == null || to.getPart(Direction.NORTH) == null) return false;
        var sourceNode = from.getPart(Direction.SOUTH).getGridNode();
        var terminalNode = to.getPart(Direction.NORTH).getGridNode();
        if (sourceNode == null || terminalNode == null || !sourceNode.isActive() || !terminalNode.isActive()
                || sourceNode.getGrid() == null || sourceNode.getGrid() != terminalNode.getGrid()) return false;
        return terminalNode.getGrid().getStorageService().getInventory().extract(AEItemKey.of(new ItemStack(Items.IRON_INGOT)),
                50, Actionable.SIMULATE, IActionSource.empty()) == 19;
    }

    private static void resetForOwnedNative() throws ReflectiveOperationException {
        require(Files.isRegularFile(MARKER) && prior != null && Files.notExists(COLD) && data.stock.isEmpty(), "Refusing native fixture reset");
        for (String field : new String[]{"repairs", "remaining", "cycles"}) {
            var number = ExpeditionData.class.getDeclaredField(field);
            number.setAccessible(true);
            number.setInt(data, 0);
        }
        data.setDirty();
        for (BlockPos offset : OffshoreArchitecture.SIGNAL_LAMPS) {
            BlockPos at = PLATFORM.offset(offset);
            var block = level.getBlockState(at);
            if (block.is(Blocks.REDSTONE_LAMP) && block.getValue(RedstoneLampBlock.LIT)) {
                level.setBlock(at, block.setValue(RedstoneLampBlock.LIT, false), Block.UPDATE_CLIENTS);
            }
        }
        actor.getInventory().clearContent();
        actor.getInventory().setItem(0, new ItemStack(Items.REDSTONE_BLOCK, 2));
        actor.getInventory().setItem(1, new ItemStack(Items.COPPER_BLOCK, 2));
        actor.getInventory().setItem(2, new ItemStack(Items.COAL, 2));
        actor.getInventory().setItem(3, new ItemStack(Items.SPYGLASS));
        actor.getInventory().selected = 0;
        actor.setHealth(actor.getMaxHealth());
        actor.getFoodData().setFoodLevel(20);
        REPORT.addProperty("guarded_fixture_only_reset_for_exact_native_jar", true);
    }

    private static ServerPlayer login(MinecraftServer server, UUID owner, String username) {
        var profile = new GameProfile(owner, username);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        require(!player.hasPermissions(2), "Server check must use an ordinary survival actor");
        return player;
    }

    private static void walkTo(ServerPlayer player, BlockPos console) {
        player.teleportTo(level, console.getX() + 1.5, console.getY(), console.getZ() + .5, 90, 35);
    }

    private static void use(ServerPlayer player, BlockPos at, ItemStack item) {
        walkTo(player, at);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static int countHeld(ServerPlayer player) {
        return player.getMainHandItem().getCount();
    }

    private static CommandSourceStack console(MinecraftServer server) {
        return server.createCommandSourceStack().withLevel(level);
    }

    private static int run(MinecraftServer server, CommandSourceStack source, String command) throws CommandSyntaxException {
        return server.getCommands().getDispatcher().execute(command, source);
    }

    private static boolean rejected(MinecraftServer server, CommandSourceStack source, String command) throws CommandSyntaxException {
        try {
            return run(server, source, command) == 0;
        } catch (CommandSyntaxException rejection) {
            return true;
        }
    }

    private static String build(String site, BlockPos pos) {
        return "erezexpedition build " + site + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void clear(BlockPos pos) {
        if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void clearVolume(BlockPos min, BlockPos max) {
        BlockPos.betweenClosed(min, max).forEach(ExpeditionServerCheck::clear);
    }

    private static void fail(MinecraftServer server, Throwable failure) throws Exception {
        failure.printStackTrace();
        REPORT.addProperty("error", failure.toString());
        finish(server, false);
    }

    private static void finish(MinecraftServer server, boolean passed) throws Exception {
        phase = Phase.DONE;
        REPORT.addProperty("passed", passed);
        REPORT.addProperty("ticks", ticks);
        server.saveEverything(false, true, true);
        Files.writeString(Files.isRegularFile(WARM) ? COLD : WARM, REPORT.toString());
        server.halt(false);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
