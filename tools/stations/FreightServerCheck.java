package pro.erez.freight;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.ship.SkatAssembly;
import pro.erez.interstice.ship.SkatData;

/** Executes only on a marked disposable dedicated server. */
@EventBusSubscriber(modid = FreightLine.ID)
public final class FreightServerCheck {
    private static final Path MARKER = Path.of(".owned-erez-freight-check");
    private static final Path WARM = Path.of("freight-warm.json");
    private static final Path COLD = Path.of("freight-cold.json");
    private static final UUID OWNER = UUID.fromString("f377bed0-e2f5-49ba-80f6-c190324da2b1");
    private static final BlockPos VESSEL = new BlockPos(22, 35, 5);
    private static final FreightData.Route ROUTE = FreightWorks.layout(OWNER, 146);
    private static final JsonObject REPORT = new JsonObject();
    private static final ItemStack IN = new ItemStack(Items.RAW_COPPER, 37);
    private static final ItemStack OUT = new ItemStack(Items.COAL, 29);
    private static final boolean ENABLED = Files.isRegularFile(MARKER);
    private static final boolean RESUME = Files.isRegularFile(WARM);
    private static ServerLevel level;
    private static FreightData data;
    private static CompletableFuture<ServerSubLevel> vessel;
    private static int ticks;
    private static boolean done;
    private static boolean returning;
    private static boolean sawInboundRailMove;
    private static boolean sawOutboundRailMove;
    private static boolean retryingWarm;

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) throws Exception {
        var server = event.getServer();
        if (!ENABLED || !server.isDedicatedServer() || done || ++ticks < 30) return;
        try {
            if (level == null) initialize(server);
            if (ticks > 2600) throw new AssertionError("Freight timed out during " + data.shipment());
            if (RESUME) resume(server);
            else start(server);
        } catch (Exception | AssertionError failure) {
            failure.printStackTrace();
            REPORT.addProperty("error", failure.toString());
            finish(server, false);
        }
    }

    private static void initialize(MinecraftServer server) throws Exception {
        level = server.getLevel(FreightLine.REGION);
        require(level != null, "V6 missing");
        for (int x = -1; x <= 3; x++) for (int z = -1; z <= 1; z++) {
            level.setChunkForced(x, z, true);
            level.getChunk(x, z);
        }
        data = FreightData.get(level);
        IN.set(DataComponents.CUSTOM_NAME, Component.literal("Cold checkpoint"));
        OUT.set(DataComponents.CUSTOM_NAME, Component.literal("Return fuel"));
        if (RESUME) return;
        clearFixtureAir();
        if (data.route() != null && data.shipment() != null) {
            retryingWarm = true;
            REPORT.addProperty("train", data.trainId().toString());
            REPORT.addProperty("skat", data.shipId().toString());
            REPORT.addProperty("shipment", data.shipment().id().toString());
            return;
        }
        var source = server.createCommandSourceStack().withLevel(level);
        for (BlockPos p : BlockPos.betweenClosed(0, 35, 0, 14, 48, 18)) level.removeBlock(p, false);
        require(server.getCommands().getDispatcher().execute("erezstation install 0 35 0", source) == 1, "Missing relay");
        FreightWorks.restoreRelay(level, ROUTE);
        for (BlockPos p : FreightWorks.structure(ROUTE).keySet()) level.removeBlock(p, false);
        for (BlockPos p : BlockPos.betweenClosed(35, 37, 13, 37, 146, 15)) level.removeBlock(p, false);
        level.removeBlock(ROUTE.factoryGrid(), false);
        FreightWorks.build(level, ROUTE);
        for (var cell : SkatData.CELLS) level.removeBlock(VESSEL.offset(cell.pos()), false);
        vessel = SkatAssembly.create(level, VESSEL, OWNER);
        System.out.println("FreightCheck works built and Skat assembly queued");
    }

    private static void clearFixtureAir() {
        // Match the surveyed air corridor on production. The disposable seed has a low island here.
        for (BlockPos pos : BlockPos.betweenClosed(16, 35, -9, 37, 44, 18)) {
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
            if (id.getNamespace().equals("interstice") && level.getBlockEntity(pos) == null) {
                level.removeBlock(pos, false);
            }
        }
    }

    private static void start(MinecraftServer server) throws Exception {
        if (!retryingWarm && ticks == 110) FreightWorks.alignStations(level, ROUTE);
        if (!retryingWarm && ticks == 180) FreightWorks.prepareTrain(level, ROUTE);
        if (!retryingWarm && ticks == 240) {
            var train = FreightWorks.assembleTrain(level, ROUTE);
            var destination = FreightRail.station(level, ROUTE.factoryStation());
            require(train.navigation.findPathTo(destination, Double.MAX_VALUE) != null, "Factory station rejects the real Create approach direction");
            REPORT.addProperty("train", train.id.toString());
            require(data.register(ROUTE) && data.bindTrain(train.id), "Route could not bind train");
            var ship = vessel.join();
            require(data.bindShip(ship.getUniqueId()), "Route could not bind Skat");
            REPORT.addProperty("skat", ship.getUniqueId().toString());
        }
        if (!retryingWarm && ticks < 241) return;
        if (data.shipment() == null && !REPORT.has("shipment")) {
            var ship = FreightShip.find(level, data.shipId());
            var terminal = PartHelper.getPartHost(level, ROUTE.factoryGrid()).getPart(Direction.SOUTH).getGridNode();
            if (ticks % 80 == 0) System.out.println("FreightCheck readiness boat=" + (ship == null ? null : ship.cargoPosition())
                    + " dock=" + FreightRun.dockReady(level, ROUTE) + " network=" + terminal.isActive());
            if (ship == null || !ship.atBerth(ROUTE) || !FreightRun.dockReady(level, ROUTE) || !terminal.isActive()) return;
            require(FreightRail.send(FreightRail.boundTrain(data), FreightRail.station(level, ROUTE.loadStation())), "Load station unreachable");
            data.shipBay().setItem(0, IN.copy());
            require(data.dispatch(FreightData.Direction.TO_FACTORY), "Inbound dispatch failed");
            REPORT.addProperty("shipment", data.shipment().id().toString());
        }
        var job = data.shipment();
        if (job != null && ticks % 100 == 0) {
            var ship = FreightShip.find(level, data.shipId());
            System.out.println("FreightCheck warm " + job + " at " + (ship != null ? ship.cargoPosition() : null));
            server.getCommands().getDispatcher().execute("erezfreight status", server.createCommandSourceStack().withLevel(level));
            if (ship != null && job.stage() == FreightData.Stage.CRANE) {
                var pos = ship.cargoPosition().add(0, .125, 0);
                var bounds = new net.minecraft.world.phys.AABB(pos.x - .45, pos.y + .01, pos.z - .45, pos.x + .45, pos.y + .95, pos.z + .45);
                for (var collision : level.getBlockCollisions(null, bounds)) System.out.println("FreightCheck collider " + collision.bounds());
                System.out.println("FreightCheck bounding fluid=" + level.containsAnyLiquid(bounds));
            }
        }
        if (job != null && job.stage() == FreightData.Stage.LIFT && job.progress() >= 113) {
            REPORT.addProperty("checkpoint", job.progress());
            REPORT.addProperty("stage", job.stage().name());
            REPORT.addProperty("source_debited", data.shipBay().isEmpty());
            REPORT.addProperty("coordinates", FreightShip.find(level, data.shipId()).cargoPosition().toString());
            require(data.shipBay().isEmpty() && data.factoryBay().isEmpty(), "Premature delivery");
            finish(server, true);
        }
    }

    private static void resume(MinecraftServer server) throws Exception {
        var train = FreightRail.boundTrain(data);
        if (!REPORT.has("shipment")) {
            var warm = JsonParser.parseString(Files.readString(WARM)).getAsJsonObject();
            require(warm.get("passed").getAsBoolean(), "Warm check failed");
            var job = data.shipment();
            require(job != null && job.id().toString().equals(warm.get("shipment").getAsString())
                    && job.stage() == FreightData.Stage.LIFT && job.progress() >= warm.get("checkpoint").getAsInt(),
                    "Shipment identity or progress lost across restart");
            REPORT.addProperty("shipment", job.id().toString());
            REPORT.addProperty("restart_progress", job.progress());
        }
        var job = data.shipment();
        if (job != null) {
            if (job.stage() == FreightData.Stage.RAIL && train != null && Math.abs(train.speed) > .04) {
                if (returning) sawOutboundRailMove = true;
                else sawInboundRailMove = true;
            }
            if (ticks % 160 == 0) System.out.println("FreightCheck " + job + " train=" + (train == null ? null
                    : train.getCurrentStation() + " " + train.speed + " -> " + train.navigation.destination));
            return;
        }
        var node = PartHelper.getPartHost(level, ROUTE.factoryGrid()).getPart(Direction.SOUTH).getGridNode();
        if (!node.isActive()) return;
        var inventory = node.getGrid().getStorageService().getInventory();
        if (!returning) {
            require(sawInboundRailMove, "Native Create train never moved inbound");
            require(inventory.extract(AEItemKey.of(IN), 100, Actionable.SIMULATE, IActionSource.empty()) == IN.getCount(), "ME terminal did not see the exact shipment");
            require(inventory.extract(AEItemKey.of(IN), 100, Actionable.MODULATE, IActionSource.empty()) == IN.getCount(), "ME extraction failed");
            require(inventory.extract(AEItemKey.of(IN), 100, Actionable.SIMULATE, IActionSource.empty()) == 0, "Duplicate inbound freight");
            require(inventory.insert(AEItemKey.of(OUT), OUT.getCount(), Actionable.MODULATE, IActionSource.empty()) == OUT.getCount(), "ME insertion failed");
            require(data.dispatch(FreightData.Direction.TO_SHIP), "Return dispatch failed");
            REPORT.addProperty("native_me_extracted_named_copper", IN.getCount());
            REPORT.addProperty("native_me_inserted_named_coal", OUT.getCount());
            returning = true;
            return;
        }
        require(sawOutboundRailMove, "Native Create train never moved outbound");
        require(data.factoryBay().isEmpty() && countCoal(data) == OUT.getCount(), "Exactly one shipment did not arrive at Skat");
        REPORT.addProperty("native_train_both_directions", true);
        REPORT.addProperty("ship_received_named_coal", countCoal(data));
        require(level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class,
                new net.minecraft.world.phys.AABB(15, 34, 4, 51, 151, 24), entity -> entity.getTags().contains(FreightDisplay.TAG)).isEmpty(),
                "Stale freight display after arrival");
        finish(server, true);
    }

    private static int countCoal(FreightData data) {
        return data.shipBay().take(OUT, 100, false);
    }

    private static void finish(MinecraftServer server, boolean passed) throws Exception {
        done = true;
        REPORT.addProperty("passed", passed);
        REPORT.addProperty("ticks", ticks);
        Files.writeString(RESUME ? COLD : WARM, REPORT.toString());
        server.saveEverything(false, true, true);
        server.halt(false);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
