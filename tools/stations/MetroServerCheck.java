package pro.erez.metro;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.content.decoration.slidingDoor.SlidingDoorBlock;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.TrackBlock;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import pro.erez.interstice.Interstice;

/** Runs only from a probe copy of the mod in the explicitly named isolated dedicated fixture. */
@EventBusSubscriber(modid = Metro.ID)
public final class MetroServerCheck {
    private static final Path MARKER = Path.of(".owned-erez-metro");
    private static final Path WARM = Path.of("metro-warm.json");
    private static final Path COLD = Path.of("metro-cold.json");
    private static final UUID RIDER = UUID.fromString("ba62d8ee-58ca-3d88-9f85-3d1429f844f1");
    private static final BlockPos WATER_SAMPLE = new BlockPos(300, 80, 300);
    private static final JsonObject REPORT = new JsonObject();
    private enum Phase {
        LOAD, GUARD, BUILD, WAIT_GRAPH, ASSEMBLE, BOARD_NORTH, CHECKPOINT, RESUME_SOUTH,
        BOARD_SOUTH, RIDE_NORTH, FINISHED
    }

    private static Phase phase;
    private static ServerLevel level;
    private static MetroData data;
    private static MetroTrain.Stop start;
    private static MetroTrain.Stop end;
    private static BlockPos northButton;
    private static BlockPos southButton;
    private static BlockPos obstacle;
    private static BlockPos westToxinProbe;
    private static BlockPos toxinProbe;
    private static Map<BlockPos, BlockState> plan;
    private static Map<BlockPos, BlockState> waterSample;
    private static final LinkedHashSet<ChunkPos> SAMPLE_CHUNKS = new LinkedHashSet<>();
    private static LinkedHashSet<ChunkPos> held;
    private static Iterator<ChunkPos> chunks;
    private static ServerPlayer rider;
    private static EmbeddedChannel riderChannel;
    private static int acknowledgedTeleports;
    private static boolean resuming;
    private static int ticks;
    private static int phaseSince;
    private static double maximumSpeed;
    private static float boardingHealth;
    private static int returnArrivedAt = -1;
    private static boolean departureChecked;
    private static boolean wasSeated;

    @SubscribeEvent
    public static void boot(ServerStartedEvent event) throws Exception {
        MinecraftServer server = event.getServer();
        if (!server.isDedicatedServer() || !Files.isRegularFile(MARKER)) return;
        if (!"metro-fixture".equals(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString())) {
            System.err.println("MetroCheck refused: not the named disposable fixture");
            return;
        }
        resuming = Files.isRegularFile(WARM);
        try {
            require(Files.notExists(COLD), "Fixture already checked");
            level = server.getLevel(Metro.REGION);
            require(level != null, "Missing V6");
            data = MetroData.get(level);
            start = MetroLinePlan.STOPS.get(MetroData.Stop.NS01);
            end = MetroLinePlan.STOPS.get(MetroData.Stop.COAST);
            northButton = control(MetroData.Stop.NS01);
            southButton = control(MetroData.Stop.COAST);
            plan = new LinkedHashMap<>(MetroLinePlan.blocks());
            plan.putAll(MetroLinePlan.tracks());
            require(start.rail().getX() == end.rail().getX() && start.rail().getY() == end.rail().getY()
                    && start.rail().getZ() < end.rail().getZ(), "Unexpected fixture axis");
            int middle = (start.rail().getZ() + end.rail().getZ()) / 2;
            obstacle = railAt(middle).above(3);
            westToxinProbe = railAt(middle).west(7).above(3);
            toxinProbe = railAt(middle).east(7).above(3);
            if (resuming) {
                resumeCheckpoint();
                return;
            }
            require(!data.started(), "Expected an uncommissioned V6 fixture");
            writePlan();
            held = new LinkedHashSet<>();
            plan.keySet().forEach(at -> held.add(new ChunkPos(at)));
            held.add(new ChunkPos(westToxinProbe.west(3)));
            held.add(new ChunkPos(toxinProbe.east(3)));
            chunks = held.iterator();
            advance(Phase.LOAD);
        } catch (Exception | AssertionError failure) {
            failed(server, failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) throws Exception {
        if (phase == null || phase == Phase.FINISHED) return;
        MinecraftServer server = event.getServer();
        try {
            if (rider != null) pumpClient(rider);
            require(++ticks <= 3000, "Deadline in " + phase + ", saved trips=" + data.completedTrips()
                    + ", destination=" + data.destination() + ", train position=" + position());
            switch (phase) {
                case LOAD -> load(server);
                case GUARD -> waitGuard(server);
                case BUILD -> monitorConstruction(server);
                case WAIT_GRAPH -> waitGraph(server);
                case ASSEMBLE -> commission(server);
                case BOARD_NORTH -> beginRide(server, MetroData.Stop.NS01);
                case CHECKPOINT -> saveBetweenStops(server);
                case RESUME_SOUTH -> arrivedAfterRestart(server);
                case BOARD_SOUTH -> beginRide(server, MetroData.Stop.COAST);
                case RIDE_NORTH -> finishRoundTrip(server);
                case FINISHED -> { }
            }
        } catch (Exception | AssertionError failure) {
            failed(server, failure);
        }
    }

    private static void load(MinecraftServer server) throws Exception {
        for (int i = 0; i < 2 && chunks.hasNext(); i++) {
            ChunkPos next = chunks.next();
            require(level.setChunkForced(next.x, next.z, true), "Fixture requires its own chunk tickets");
            level.getChunk(next.x, next.z);
        }
        if (chunks.hasNext()) return;
        for (BlockPos at : plan.keySet()) {
            BlockState seed = at.getY() <= 33 ? Interstice.HEAVY_BLOCK.get().defaultBlockState() : Blocks.AIR.defaultBlockState();
            level.setBlock(at, seed, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        require(plan.get(obstacle).isAir(), "Obstruction must be inside the dry passenger bore");
        level.setBlockAndUpdate(obstacle, Blocks.CHEST.defaultBlockState());
        require(level.getBlockEntity(obstacle) instanceof ChestBlockEntity, "Missing guard chest");
        ((ChestBlockEntity) level.getBlockEntity(obstacle)).setItem(0, new ItemStack(Items.DIAMOND, 3));
        rider = login(server);
        int accepted;
        try {
            accepted = run(server, rider.createCommandSourceStack(), "erezmetro commission build");
        } catch (CommandSyntaxException ordinaryPermission) {
            accepted = 0;
        }
        require(accepted == 0, "Non-admin commissioned metro construction");
        require(commission(server, "build") == 1, "First build preflight did not start");
        require(commission(server, "build") == 0, "Repeated pending preflight was accepted");
        advance(Phase.GUARD);
    }

    private static void waitGuard(MinecraftServer server) throws Exception {
        if (ticks - phaseSince < 5 + plan.size() / 1800) return;
        require(!data.started() && level.getBlockEntity(obstacle) instanceof ChestBlockEntity chest
                && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 3,
                "Obstruction preflight mutated fixture chest or queued construction");
        REPORT.addProperty("survival_and_unrelated_chest_guards", true);
        level.setBlock(obstacle, Interstice.HEAVY_BLOCK.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        require(commission(server, "build") == 1, "Guarded retry did not start");
        advance(Phase.BUILD);
    }

    private static void monitorConstruction(MinecraftServer server) throws Exception {
        if (!data.built()) {
            if ((ticks - phaseSince) % 120 == 0) commission(server, "status");
            return;
        }
        require(commission(server, "build") == 0, "Completed station was queued again");
        require(commission(server, "prepare") == 0, "Train accepted unaligned station");
        require(commission(server, "align") == 1, "Physical Create stations did not target the rail");
        BlockState toxin = Interstice.HEAVY_BLOCK.get().defaultBlockState();
        pressurize(level, plan, start.rail().getX(), westToxinProbe, toxin);
        pressurize(level, plan, start.rail().getX(), toxinProbe, toxin);
        var vanilla = server.overworld();
        waterSample = MetroArchitecture.panoramaSample(WATER_SAMPLE, 20);
        waterSample.keySet().forEach(at -> SAMPLE_CHUNKS.add(new ChunkPos(at)));
        SAMPLE_CHUNKS.add(new ChunkPos(waterControl(-10)));
        SAMPLE_CHUNKS.add(new ChunkPos(waterControl(10)));
        for (ChunkPos chunk : SAMPLE_CHUNKS) {
            require(vanilla.setChunkForced(chunk.x, chunk.z, true), "Water sample requires its own chunk tickets");
            vanilla.getChunk(chunk.x, chunk.z);
        }
        waterSample.forEach((pos, state) -> vanilla.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        pressurize(vanilla, waterSample, WATER_SAMPLE.getX(), waterControl(-7), Blocks.WATER.defaultBlockState());
        pressurize(vanilla, waterSample, WATER_SAMPLE.getX(), waterControl(7), Blocks.WATER.defaultBlockState());
        advance(Phase.WAIT_GRAPH);
    }

    private static void waitGraph(MinecraftServer server) throws Exception {
        if (ticks - phaseSince < 40 || MetroTrain.station(level, start) == null || MetroTrain.station(level, end) == null) return;
        require(commission(server, "prepare") == 1, "Native passenger carriage did not enter assembly");
        require(commission(server, "prepare") == 1, "Retry should preserve the already prepared carriage");
        advance(Phase.ASSEMBLE);
    }

    private static void commission(MinecraftServer server) throws Exception {
        if (ticks - phaseSince < 10) return;
        require(commission(server, "assemble") == 1, "Create did not assemble the reversible train");
        require(commission(server, "assemble") == 0, "Assembly created a duplicate train");
        Train train = train();
        require(train != null && MetroTrain.arrived(train, MetroTrain.station(level, start)), "Train was not parked at NS-01");
        require(train.carriages.size() == 1 && train.carriages.getFirst().isOnTwoBogeys(), "Unexpected carriage/bogey count");
        var target = MetroTrain.station(level, end);
        require(target != null && !target.assembling, "Native destination was not ready after commissioning");
        var discovered = train.navigation.findPathTo(target, Double.MAX_VALUE);
        if (discovered != null) REPORT.addProperty("create_path_signed_distance_blocks", discovered.distance);
        require(discovered != null && discovered.destination == target && Math.abs(discovered.distance) > 60,
                "Create outbound path unavailable or too short: " + (discovered == null ? "none" : discovered.distance));
        REPORT.addProperty("create_path_while_fixture_loaded_blocks", Math.abs(discovered.distance));
        standAt(rider, northButton);
        require(run(server, rider.createCommandSourceStack(), "erezmetro route") == 1
                && run(server, rider.createCommandSourceStack(), "erezmetro status") == 1, "Unavailable route or status to passenger");
        verifyDry(server.overworld());
        for (ChunkPos chunk : SAMPLE_CHUNKS) server.overworld().setChunkForced(chunk.x, chunk.z, false);
        SAMPLE_CHUNKS.clear();
        REPORT.addProperty("exact_native_train_id", train.id.toString());
        REPORT.addProperty("native_two_bogey_carriage", true);
        REPORT.addProperty("merged_layout_cells", plan.size());
        REPORT.addProperty("dry_after_sealing_and_external_fluid_ticks", true);
        advance(Phase.BOARD_NORTH);
    }

    private static void beginRide(MinecraftServer server, MetroData.Stop origin) throws Exception {
        MetroTrain.Stop stop = origin == MetroData.Stop.NS01 ? start : end;
        Train train = train();
        if (!MetroTrain.readyForPassengers(level, train)) return;
        var entity = MetroTrain.carriage(level, train);
        var portal = platformDoor(entity, stop);
        if (portal == null) return;
        require(openDoorCount(entity) == 2, "Doors opposite the platform opened");
        require(platformFloorUnderDoor(portal, stop), "Open doorway does not align with a dry platform floor");
        require(rider != null && !rider.hasPermissions(2), "Passenger must remain ordinary");

        int index = data.completedTrips();
        BlockPos button = origin == MetroData.Stop.NS01 ? northButton : southButton;
        interactButton(button);
        require(data.destination() == origin.opposite() && data.departure() - level.getGameTime() >= 90,
                "Physical platform button did not dispatch with a boarding delay");
        require(data.completedTrips() == index, "Trip completed without actual Create movement");
        String label = origin.name().toLowerCase(java.util.Locale.ROOT);
        REPORT.add(label + "_boarding_geometry", board(entity, portal, stop, button));
        boardingHealth = rider.getHealth();
        REPORT.addProperty(label + "_native_boarding", true);
        REPORT.addProperty(label + "_open_platform_doors", 2);
        REPORT.add(label + "_rider_after_boarding", passengerStatus(train));
        wasSeated = true;
        departureChecked = false;
        if (origin == MetroData.Stop.NS01) {
            for (ChunkPos chunk : held) level.setChunkForced(chunk.x, chunk.z, false);
            held.clear();
            REPORT.addProperty("fixture_forced_chunks_released_before_trip", true);
            advance(Phase.CHECKPOINT);
        } else {
            advance(Phase.RIDE_NORTH);
        }
    }

    private static void saveBetweenStops(MinecraftServer server) throws Exception {
        Train train = train();
        recordMotion(train);
        recordPassengerChange(train, "outbound");
        checkScheduledNavigation(train, end, "outbound");
        BlockPos at = position();
        if (at == null || at.getZ() < obstacle.getZ() - 7 || !train.navigation.isActive()) return;
        require(at.getZ() < end.rail().getZ() - 20, "Warm checkpoint overshot the approach");
        require(rider.getVehicle() instanceof CarriageContraptionEntity car && car.trainId.equals(train.id)
                && car.getContraption().getSeatOf(rider.getUUID()) != null && openDoorCount(car) == 0,
                "Warm passenger was lost or doors opened while moving");
        require(rider.getHealth() >= boardingHealth && maximumSpeed > .05, "Native ride caused damage or never accelerated");
        require(data.destination() == MetroData.Stop.COAST && data.completedTrips() == 0, "No outbound checkpoint to save");
        REPORT.addProperty("checkpoint_z", at.getZ());
        REPORT.addProperty("checkpoint_departure", data.departure());
        REPORT.addProperty("checkpoint_speed_blocks_per_tick", train.speed);
        REPORT.addProperty("warm_max_kmh", maximumSpeed * 72);
        // The resumed leg deliberately has no rider. Save the train and task without a stale player vehicle.
        rider.stopRiding();
        require(!rider.isPassenger(), "Warm fixture rider did not dismount before the autonomous restart");
        server.getPlayerList().remove(rider);
        rider = null;
        riderChannel.finishAndReleaseAll();
        REPORT.addProperty("checkpoint_rider_removed_for_empty_resume", true);
        finish(server, true);
    }

    private static void resumeCheckpoint() throws Exception {
        JsonObject before = JsonParser.parseString(Files.readString(WARM)).getAsJsonObject();
        int checkpoint = before.get("checkpoint_z").getAsInt();
        require(before.get("passed").getAsBoolean() && data.built() && data.completedTrips() == 0
                && data.destination() == MetroData.Stop.COAST && data.departure() == before.get("checkpoint_departure").getAsLong()
                && before.get("exact_native_train_id").getAsString().equals(data.train().toString()),
                "Mid-ride task or native train ID was not preserved");
        BlockPos at = position();
        require(at != null && Math.abs(at.getZ() - checkpoint) <= 2, "Saved carriage did not resume in the gallery");
        REPORT.addProperty("same_native_train_id", data.train().toString());
        REPORT.addProperty("resumed_checkpoint_z", at.getZ());
        REPORT.addProperty("retained_original_departure", true);
        advance(Phase.RESUME_SOUTH);
    }

    private static void arrivedAfterRestart(MinecraftServer server) throws Exception {
        recordMotion(train());
        if (data.destination() != null) return;
        require(data.completedTrips() == 1 && data.lastStation() == MetroData.Stop.COAST && maximumSpeed > .05,
                "Cold outbound ride did not autonomously finish");
        REPORT.addProperty("cold_outbound_auto_arrival", true);
        REPORT.addProperty("cold_outbound_max_kmh", maximumSpeed * 72);
        maximumSpeed = 0;
        rider = login(server);
        standAt(rider, southButton);
        advance(Phase.BOARD_SOUTH);
    }

    private static void finishRoundTrip(MinecraftServer server) throws Exception {
        Train train = train();
        recordMotion(train);
        recordPassengerChange(train, "return");
        checkScheduledNavigation(train, start, "return");
        if (data.destination() != null) return;
        require(data.completedTrips() == 2 && data.lastStation() == MetroData.Stop.NS01
                && train.getCurrentStation() != null && maximumSpeed > .05, "Native return ride failed to arrive");
        if (returnArrivedAt < 0) returnArrivedAt = ticks;
        var entity = MetroTrain.carriage(level, train);
        if (entity == null && ticks - returnArrivedAt < 80) return;
        require(entity != null, "Returned carriage entity missing at the active platform");
        var portal = platformDoor(entity, start);
        if (portal == null) return;
        require(openDoorCount(entity) == 2 && rider.getVehicle() == entity && rider.getHealth() >= boardingHealth
                && entity.getContraption().getSeatOf(rider.getUUID()) != null,
                "Returning rider or platform doors did not survive");
        require(platformFloorUnderDoor(portal, start), "Return door does not align with the platform");
        rider.stopRiding();
        require(!rider.isPassenger(), "Could not dismount at NS-01");
        REPORT.addProperty("native_rider_completed_return_trip", true);
        REPORT.addProperty("cold_return_max_kmh", maximumSpeed * 72);
        REPORT.addProperty("round_trip_count", data.completedTrips());
        finish(server, true);
    }

    private static void interactButton(BlockPos button) {
        require(level.getBlockState(button).is(BlockTags.BUTTONS), "Physical platform button missing");
        standAt(rider, button);
        var hit = new BlockHitResult(Vec3.atCenterOf(button), Direction.UP, button, false);
        rider.gameMode.useItemOn(rider, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
    }

    private static BlockPos platformDoor(CarriageContraptionEntity entity, MetroTrain.Stop stop) {
        return entity.getContraption().getBlocks().values().stream()
                .filter(info -> lowerOpenDoor(info.state()))
                .map(info -> BlockPos.containing(entity.toGlobalVector(Vec3.atCenterOf(info.pos()), 1)))
                .filter(at -> inPlatformDirection(at, stop)).findFirst().orElse(null);
    }

    private static boolean inPlatformDirection(BlockPos at, MetroTrain.Stop stop) {
        var delta = at.subtract(stop.rail());
        var normal = stop.platformSide().getNormal();
        return delta.getX() * normal.getX() + delta.getZ() * normal.getZ() > 0;
    }

    private static boolean platformFloorUnderDoor(BlockPos door, MetroTrain.Stop stop) {
        BlockPos edge = door.relative(stop.platformSide());
        return level.getFluidState(edge).isEmpty() && level.getBlockState(edge).getCollisionShape(level, edge).isEmpty()
                && !level.getBlockState(edge.below()).getCollisionShape(level, edge.below()).isEmpty();
    }

    private static boolean lowerOpenDoor(BlockState state) {
        return state.getBlock() instanceof SlidingDoorBlock
                && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && state.getValue(DoorBlock.OPEN);
    }

    private static long openDoorCount(CarriageContraptionEntity entity) {
        return entity.getContraption().getBlocks().values().stream().filter(info -> lowerOpenDoor(info.state())).count();
    }

    private static JsonObject board(CarriageContraptionEntity entity, BlockPos portal, MetroTrain.Stop stop, BlockPos button) {
        BlockPos edge = portal.relative(stop.platformSide());
        standAt(rider, edge);
        var seats = entity.getContraption().getSeats();
        require(seats.size() == 6, "Six native passenger seats were not captured");
        BlockPos nearest = seats.stream().min(java.util.Comparator.comparingDouble(local ->
                entity.toGlobalVector(Vec3.atCenterOf(local), 1).distanceToSqr(rider.getEyePosition()))).orElseThrow();

        var geometry = new JsonObject();
        geometry.add("button", xyz(Vec3.atCenterOf(button)));
        geometry.add("open_door", xyz(Vec3.atCenterOf(portal)));
        geometry.add("platform_standing_feet", xyz(rider.position()));
        geometry.add("parked_carriage_origin", xyz(entity.position()));
        Vec3 target = entity.toGlobalVector(Vec3.atCenterOf(nearest), 1);
        Vec3 feetInsideDoor = Vec3.atBottomCenterOf(portal).relative(stop.platformSide().getOpposite(), .8);
        geometry.add("candidate_first_seat", xyz(target));
        geometry.add("doorway_feet", xyz(feetInsideDoor));
        geometry.addProperty("seat_visible_from_platform", seatVisible(entity, rider.getEyePosition(), target, nearest));
        geometry.addProperty("seat_visible_from_doorway", seatVisible(entity,
                feetInsideDoor.add(0, rider.getEyeHeight(), 0), target, nearest));

        require(entity.canInteractWithBlock(rider, nearest, 1), "First seat cannot be reached from open platform door");
        require(entity.handlePlayerInteraction(rider, nearest, Direction.UP, InteractionHand.MAIN_HAND) && rider.getVehicle() == entity
                && entity.getContraption().getSeatOf(rider.getUUID()) != null, "Ordinary use did not mount a Create seat");
        return geometry;
    }

    private static boolean seatVisible(CarriageContraptionEntity entity, Vec3 eye, Vec3 target, BlockPos seat) {
        if (level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, rider))
                .getType() != HitResult.Type.MISS) return false;
        Vec3 originLocal = entity.toLocalVector(eye, 1);
        Vec3 targetLocal = entity.toLocalVector(target, 1);
        for (var block : entity.getContraption().getBlocks().values()) {
            if (!block.pos().equals(seat) && block.state().getCollisionShape(EmptyBlockGetter.INSTANCE, block.pos())
                    .clip(originLocal, targetLocal, block.pos()) != null) return false;
        }
        return true;
    }

    private static JsonArray xyz(Vec3 position) {
        var point = new JsonArray(3);
        point.add(position.x);
        point.add(position.y);
        point.add(position.z);
        return point;
    }

    private static void standAt(ServerPlayer player, BlockPos block) {
        int before = acknowledgedTeleports;
        player.teleportTo(level, block.getX() + .5, block.getY() + .05, block.getZ() + .5, 90, 0);
        pumpClient(player);
        require(acknowledgedTeleports > before && !player.isChangingDimension(),
                "Probe did not acknowledge the vanilla stand-position teleport");
    }

    private static ServerPlayer login(MinecraftServer server) {
        var profile = new GameProfile(RIDER, "MetroProbe");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        riderChannel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        pumpClient(player);
        require(!player.hasPermissions(2), "Probe must use an ordinary player");
        return player;
    }

    private static void pumpClient(ServerPlayer player) {
        riderChannel.runPendingTasks();
        Object outgoing;
        while ((outgoing = riderChannel.readOutbound()) != null) {
            try {
                acknowledge(player, outgoing);
            } finally {
                ReferenceCountUtil.release(outgoing);
            }
        }
        if (player.getVehicle() instanceof CarriageContraptionEntity) {
            // A riding client still updates its tracked chunk with ordinary rotation packets.
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), player.onGround()));
        }
    }

    private static void acknowledge(ServerPlayer player, Object outgoing) {
        if (outgoing instanceof ClientboundPlayerPositionPacket position) {
            player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.getId()));
            acknowledgedTeleports++;
        } else if (outgoing instanceof ClientboundKeepAlivePacket pulse) {
            player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(pulse.getId()));
        } else if (outgoing instanceof ClientboundChunkBatchFinishedPacket) {
            player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(8));
        } else if (outgoing instanceof ClientboundBundlePacket bundle) {
            bundle.subPackets().forEach(packet -> acknowledge(player, packet));
        }
    }

    private static void pressurize(ServerLevel world, Map<BlockPos, BlockState> structure,
                                  int railX, BlockPos probe, BlockState fluid) {
        int outward = Integer.signum(probe.getX() - railX);
        var reservoir = new ArrayList<BlockPos>();
        for (int z = probe.getZ() - 5; z <= probe.getZ() + 5; z++) {
            for (int depth = 0; depth <= 2; depth++) {
                int x = probe.getX() + outward * depth;
                for (int y = probe.getY() - 2; y <= probe.getY() + 2; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    require(!structure.containsKey(pos), "External pressure test touched the blueprint");
                    // The only face without a dam is the route's existing glass wall.
                    if (depth == 2 || Math.abs(y - probe.getY()) == 2 || Math.abs(z - probe.getZ()) == 5) {
                        world.setBlock(pos, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else {
                        reservoir.add(pos);
                    }
                }
            }
        }
        for (BlockPos pos : reservoir) {
            world.setBlock(pos, fluid, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            world.scheduleTick(pos, fluid.getFluidState().getType(), 1);
        }
    }

    private static BlockPos waterControl(int lateral) { return WATER_SAMPLE.offset(lateral, 3, 10); }

    private static void verifyDry(ServerLevel vanilla) {
        requireSource(level, westToxinProbe, Interstice.HEAVY_BLOCK.get());
        requireSource(level, toxinProbe, Interstice.HEAVY_BLOCK.get());
        requireSource(vanilla, waterControl(-7), Blocks.WATER);
        requireSource(vanilla, waterControl(7), Blocks.WATER);
        verifyDryCells(level, plan);
        verifyDryCells(vanilla, waterSample);
        REPORT.addProperty("v6_route_dry_with_lower_toxin_both_facades", true);
        REPORT.addProperty("exact_20_block_panorama_sample_dry_with_real_water_both_facades", true);
    }

    private static void requireSource(ServerLevel world, BlockPos at, Block block) {
        require(world.getBlockState(at).is(block) && world.getFluidState(at).isSource(),
                "Wet facade source changed at " + at.toShortString() + ": " + world.getBlockState(at));
    }

    private static void verifyDryCells(ServerLevel world, Map<BlockPos, BlockState> layout) {
        for (var cell : layout.entrySet()) {
            BlockPos at = cell.getKey();
            require(world.getFluidState(at).isEmpty(), "Flooded planned cell " + at.toShortString());
            if (cell.getValue().isAir()) {
                require(world.getBlockState(at).isAir(), "Passenger interior blocked at " + at.toShortString());
            } else if (cell.getValue().getBlock() instanceof TrackBlock) {
                require(world.getBlockState(at).getBlock() instanceof TrackBlock, "Missing native track " + at.toShortString());
            }
        }
    }

    private static void writePlan() throws Exception {
        var list = new JsonArray();
        plan.forEach((pos, state) -> {
            var row = new JsonArray(4);
            row.add(pos.getX());
            row.add(pos.getY());
            row.add(pos.getZ());
            row.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            list.add(row);
        });
        var export = new JsonObject();
        export.add("cells", list);
        Files.writeString(Path.of("metro-plan.json"), export.toString());
    }

    private static BlockPos control(MetroData.Stop stop) {
        return MetroLinePlan.CONTROLS.entrySet().stream().filter(cell -> cell.getValue() == stop)
                .map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    private static BlockPos railAt(int z) { return new BlockPos(start.rail().getX(), start.rail().getY(), z); }
    private static Train train() { return MetroTrain.bound(data.train(), MetroService.OWNER); }
    private static BlockPos position() {
        Train train = train();
        return train == null ? null : train.getPositionInDimension(level.dimension()).orElse(null);
    }

    private static void recordMotion(Train train) {
        require(train != null, "Missing bound Create train");
        maximumSpeed = Math.max(maximumSpeed, Math.abs(train.speed));
    }

    private static JsonObject passengerStatus(Train train) {
        var status = new JsonObject();
        var vehicle = rider.getVehicle();
        var entity = MetroTrain.carriage(level, train);
        status.add("position", xyz(rider.position()));
        status.addProperty("changing_dimension", rider.isChangingDimension());
        status.addProperty("acknowledged_teleports", acknowledgedTeleports);
        status.addProperty("train_entity", entity == null ? "none" : entity.getUUID().toString());
        status.addProperty("mounted_entity", vehicle == null ? "none" : vehicle.getUUID().toString());
        status.addProperty("seated_in_service_carriage", entity != null && vehicle == entity
                && entity.getContraption() != null && entity.getContraption().getSeatOf(rider.getUUID()) != null);
        return status;
    }

    private static void recordPassengerChange(Train train, String leg) {
        var status = passengerStatus(train);
        boolean seated = status.get("seated_in_service_carriage").getAsBoolean();
        if (seated == wasSeated) return;
        wasSeated = seated;
        String key = leg + (seated ? "_first_remount" : "_first_passenger_detachment");
        if (REPORT.has(key)) return;
        status.addProperty("tick", ticks);
        status.addProperty("train_position", String.valueOf(position()));
        status.addProperty("scheduled_departure", data.departure());
        REPORT.add(key, status);
        System.out.println("MetroServerCheck passenger " + key + " " + status);
    }

    private static void checkScheduledNavigation(Train train, MetroTrain.Stop stop, String leg) {
        if (departureChecked || data.destination() == null || level.getGameTime() < data.departure() + 80) return;
        var target = MetroTrain.station(level, stop);
        var path = target == null ? null : train.navigation.findPathTo(target, Double.MAX_VALUE);
        boolean running = target != null && train.navigation.isActive() && train.navigation.destination == target;
        var status = new JsonObject();
        status.addProperty("target_chunk_loaded", level.hasChunkAt(stop.station()));
        status.addProperty("target_is_ready", target != null && !target.assembling);
        status.addProperty("native_navigation_active", running);
        status.addProperty("native_speed_blocks_per_tick", train.speed);
        status.addProperty("native_chunk_wait_index", train.carriageWaitingForChunks);
        status.addProperty("position", String.valueOf(position()));
        if (path != null) status.addProperty("recomputed_distance", path.distance);
        status.add("rider", passengerStatus(train));
        REPORT.add(leg + "_scheduled_navigation", status);
        System.out.println("MetroServerCheck scheduled " + leg + " " + status);
        require(running && Math.abs(train.speed) > .01, "Scheduled train did not move: " + status);
        departureChecked = true;
    }

    private static int commission(MinecraftServer server, String action) throws CommandSyntaxException {
        return run(server, server.createCommandSourceStack().withLevel(level), "erezmetro commission " + action);
    }

    private static int run(MinecraftServer server, CommandSourceStack source, String command) throws CommandSyntaxException {
        return server.getCommands().getDispatcher().execute(command, source);
    }

    private static void advance(Phase next) {
        phase = next;
        phaseSince = ticks;
        System.out.println("MetroServerCheck " + next);
    }

    private static void failed(MinecraftServer server, Throwable failure) throws Exception {
        failure.printStackTrace();
        REPORT.addProperty("error", failure.toString());
        REPORT.addProperty("phase", String.valueOf(phase));
        finish(server, false);
    }

    private static void finish(MinecraftServer server, boolean passed) throws Exception {
        phase = Phase.FINISHED;
        REPORT.addProperty("passed", passed);
        REPORT.addProperty("ticks", ticks);
        server.saveEverything(false, true, true);
        Files.writeString(resuming ? COLD : WARM, REPORT.toString());
        server.halt(false);
    }

    private static void require(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }
}
