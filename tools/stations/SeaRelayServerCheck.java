package pro.erez.stations.check;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Test-only mod for a dedicated server running in an explicitly marked, disposable directory. */
@Mod("erez_sea_relay_check")
@EventBusSubscriber(modid = "erez_sea_relay_check")
public final class SeaRelayServerCheck {
    private static final Path OPT_IN = Path.of(".owned-erez-sea-relay-check");
    private static final Path WARM_RESULT = Path.of("sea-relay-warm.json");
    private static final Path COLD_RESULT = Path.of("sea-relay-cold.json");
    private static final BlockPos ORIGIN = new BlockPos(0, 35, 0);
    private static final BlockPos CONTROL = ORIGIN.offset(7, 2, 12);
    private static final BlockPos PISTON = ORIGIN.offset(7, 2, 14);
    private static final BlockPos POWER = ORIGIN.offset(6, 2, 14);
    private static final BlockPos LAMP = ORIGIN.offset(5, 5, 10);
    private static final BlockPos GATE = ORIGIN.offset(7, 2, 4);
    private static final BlockPos OUTSIDE = ORIGIN.offset(15, 0, 0);
    private static final BlockPos UNLOADED = new BlockPos(100_000, 35, 100_000);
    private static final JsonObject REPORT = new JsonObject();
    private static final boolean ENABLED = Files.isRegularFile(OPT_IN);

    private static ServerLevel level;
    private static ServerPlayer player;
    private static boolean cold;
    private static boolean waitingForRedstone;
    private static boolean finished;
    private static int ticks;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) throws IOException {
        MinecraftServer server = event.getServer();
        if (!ENABLED || !server.isDedicatedServer() || finished || ++ticks < 40) return;

        try {
            if (level == null) initialize(server);
            if (cold) {
                verifyRestored(server);
                finish(server, true);
                return;
            }
            if (!waitingForRedstone) {
                verifyInstallationAndRepair(server);
                waitingForRedstone = true;
                return;
            }
            if (!isRestored() && ticks < 240) return;
            verifyRestored(server);
            finish(server, true);
        } catch (Exception failure) {
            failure.printStackTrace();
            REPORT.addProperty("error", failure.toString());
            finish(server, false);
        }
    }

    private static void initialize(MinecraftServer server) throws Exception {
        cold = Files.isRegularFile(WARM_RESULT);
        if (cold) {
            JsonObject warm = JsonParser.parseString(Files.readString(WARM_RESULT)).getAsJsonObject();
            require(warm.get("passed").getAsBoolean(), "Successful warm run required before cold run");
        }
        level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("interstice:islands_v6")));
        require(level != null, "Interstice V6 dimension missing");
        level.setChunkForced(0, 0, true);
        level.setChunkForced(0, 1, true);
        level.getChunk(0, 0);
        level.getChunk(0, 1);

        var profile = new GameProfile(UUID.fromString("ebac5ee8-1b4f-4d3d-8aa8-5c8a32e90c33"), "RelayProbe");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, CONTROL.getX() + 0.5, CONTROL.getY(), CONTROL.getZ() - 0.5, 0, 0);
        require(!player.hasPermissions(2), "Expected ordinary, non-operator player");
        REPORT.addProperty("cold", cold);
        REPORT.addProperty("normal_player", true);
    }

    private static void verifyInstallationAndRepair(MinecraftServer server) throws Exception {
        CommandSourceStack console = server.createCommandSourceStack().withLevel(level);
        require(!level.hasChunkAt(UNLOADED), "Missing-chunk control was already loaded");
        require(rejected(server, console, installCommand(UNLOADED)), "Install accepted missing chunk");
        require(!level.hasChunkAt(UNLOADED), "Install loaded the remote chunk");
        REPORT.addProperty("unloaded_site_refused_without_loading", true);

        for (BlockPos at : footprint()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(LAMP, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(OUTSIDE, Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        Map<BlockPos, BlockState> blockedSite = snapshot();
        require(rejected(server, console, installCommand(ORIGIN)), "Install accepted a chest in the footprint");
        require(blockedSite.equals(snapshot()) && level.getBlockEntity(LAMP) != null, "Refused install modified the blocked site");
        REPORT.addProperty("obstructed_site_refused_without_writes", true);

        level.setBlock(LAMP, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        require(rejected(server, player.createCommandSourceStack(), installCommand(ORIGIN)), "Normal player could install a relay");
        require(execute(server, console, installCommand(ORIGIN)) == 1, "Relay install command failed");
        require(level.getBlockState(OUTSIDE).is(Blocks.DIAMOND_BLOCK), "Install changed a block outside its footprint");
        require(level.getBlockState(CONTROL).is(Blocks.LEVER), "Control lever missing");
        require(level.getBlockState(PISTON).isAir(), "Original piston socket should be empty");
        require(level.getBlockState(POWER).isAir(), "Original power socket should be empty");
        require(level.getBlockState(GATE).is(Blocks.IRON_BARS), "Original gate should be closed");
        require(level.getBlockState(LAMP).is(Blocks.REDSTONE_LAMP) && !level.getBlockState(LAMP).getValue(RedstoneLampBlock.LIT), "Original lamp should be off");
        require(execute(server, player.createCommandSourceStack(), "erezstation signal") == 1, "Player signal command failed");
        verifyStatus(server, "НС-01 не работает");
        REPORT.addProperty("install_admin_only_and_initially_off", true);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE_BLOCK, 2));
        useControl();
        require(player.getMainHandItem().getCount() == 2 && level.getBlockState(POWER).isAir(), "Power installed before its piston");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PISTON, 2));
        useControl();
        require(player.getMainHandItem().getCount() == 1, "Piston did not consume exactly one item");
        require(level.getBlockState(PISTON).is(Blocks.PISTON), "Piston was not installed");
        require(!level.getBlockState(PISTON).getValue(PistonBaseBlock.EXTENDED), "Piston extended without power");
        useControl();
        require(player.getMainHandItem().getCount() == 1, "Repeated piston consumed a part");
        REPORT.addProperty("piston_installed_by_real_use_and_consumed_once", true);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE_BLOCK, 2));
        useControl();
        require(player.getMainHandItem().getCount() == 1, "Power did not consume exactly one item");
        require(level.getBlockState(POWER).is(Blocks.REDSTONE_BLOCK), "Power block was not installed");
        REPORT.addProperty("power_installed_by_real_use_and_consumed_once", true);
    }

    private static void verifyRestored(MinecraftServer server) throws Exception {
        REPORT.addProperty("piston", level.getBlockState(PISTON).toString());
        REPORT.addProperty("piston_head", level.getBlockState(PISTON.south()).toString());
        REPORT.addProperty("power", level.getBlockState(POWER).toString());
        REPORT.addProperty("lamp", level.getBlockState(LAMP).toString());
        REPORT.addProperty("gate", level.getBlockState(GATE).toString());
        REPORT.addProperty("chunk_entity_ticking", level.isPositionEntityTicking(PISTON));
        REPORT.addProperty("chunk_entities_loaded", level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(PISTON)));
        require(isRestored(), "Relay did not open and light with a physically extended piston");
        require(level.getBlockState(OUTSIDE).is(Blocks.DIAMOND_BLOCK), "Adjacent fixture block changed");
        verifyStatus(server, "НС-01 на связи");
        REPORT.addProperty("status_reports_restored_stage", true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE_BLOCK, 2));
        useControl();
        require(player.getMainHandItem().getCount() == 2 && isRestored(), "Restored relay consumed more power or closed again");
        REPORT.addProperty("extended_piston_open_gate_lit_lamp", true);
        REPORT.addProperty("restored_relay_does_not_consume_parts", true);
    }

    private static boolean isRestored() {
        BlockState piston = level.getBlockState(PISTON);
        BlockState lamp = level.getBlockState(LAMP);
        return piston.is(Blocks.PISTON) && piston.getValue(PistonBaseBlock.EXTENDED)
            && level.getBlockState(PISTON.relative(piston.getValue(PistonBaseBlock.FACING))).is(Blocks.PISTON_HEAD)
            && level.getBlockState(POWER).is(Blocks.REDSTONE_BLOCK) && level.getBlockState(GATE).isAir()
            && lamp.is(Blocks.REDSTONE_LAMP) && lamp.getValue(RedstoneLampBlock.LIT);
    }

    private static void useControl() {
        Direction face = level.getBlockState(CONTROL).getValue(LeverBlock.FACING);
        var hit = new BlockHitResult(Vec3.atCenterOf(CONTROL), face, CONTROL, false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static void verifyStatus(MinecraftServer server, String expected) throws CommandSyntaxException {
        var messages = new StatusMessages();
        CommandSourceStack source = player.createCommandSourceStack().withSource(messages);
        require(execute(server, source, "erezstation status") == 1, "Player status command failed");
        require(messages.lines.stream().anyMatch(line -> line.startsWith(expected)), "Unexpected relay status: " + messages.lines);
    }

    private static final class StatusMessages implements CommandSource {
        final List<String> lines = new ArrayList<>();

        @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }

    private static Iterable<BlockPos> footprint() {
        return BlockPos.betweenClosed(ORIGIN, ORIGIN.offset(14, 9, 18));
    }

    private static Map<BlockPos, BlockState> snapshot() {
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (BlockPos at : footprint()) states.put(at.immutable(), level.getBlockState(at));
        return states;
    }

    private static String installCommand(BlockPos at) {
        return "erezstation install " + at.getX() + " " + at.getY() + " " + at.getZ();
    }

    private static int execute(MinecraftServer server, CommandSourceStack source, String command) throws CommandSyntaxException {
        return server.getCommands().getDispatcher().execute(command, source);
    }

    private static boolean rejected(MinecraftServer server, CommandSourceStack source, String command) {
        try {
            return execute(server, source, command) == 0;
        } catch (CommandSyntaxException refusal) {
            return true;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void finish(MinecraftServer server, boolean passed) throws IOException {
        finished = true;
        REPORT.addProperty("passed", passed);
        if (passed) server.saveEverything(false, true, true);
        Files.writeString(cold ? COLD_RESULT : WARM_RESULT, REPORT.toString());
        server.halt(false);
    }
}
