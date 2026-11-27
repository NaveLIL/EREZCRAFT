package pro.erez.test.portproject;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import pro.erez.interstice.ship.SkatAssembly;
import pro.erez.interstice.ship.SkatCargoEntity;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatDock;
import pro.erez.interstice.ship.SkatEngineEntity;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatSeatEntity;
import pro.erez.interstice.ship.SkatShips;

/** A local dedicated probe with real ship/level containers and synthetic ordinary player connections. */
@Mod("erez_port_project_probe")
public final class PortProjectProbe {
    private static final Path MARKER = Path.of(".owned-port-project");
    private static final UUID CAPTAIN = new UUID(0, 5901);
    private static final BlockPos ANCHOR = new BlockPos(214, 45, 1287);
    private static final BlockPos ANCHOR_BOLLARD = new BlockPos(217, 45, 1284);
    private static final BlockPos SOURCE = new BlockPos(58, 45, 23);
    private static final BlockPos SOURCE_BOLLARD = new BlockPos(59, 45, 20);
    private static final BlockPos DEST = new BlockPos(23, 45, 23);
    private static final BlockPos DEST_BOLLARD = new BlockPos(24, 45, 20);
    private static final BlockPos SHIP_ORIGIN = new BlockPos(57, 41, 5);
    private static final BlockPos DEST_ORIGIN = new BlockPos(22, 41, 5);
    private static final BlockPos SOURCE_SHORE = new BlockPos(58, 45, 21);
    private static final BlockPos DEST_SHORE = new BlockPos(23, 45, 21);
    private static final Quaterniond ORIENTATION = new Quaterniond();
    private final List<Actor> actors = new ArrayList<>();
    private final boolean cold;
    private ServerLevel level;
    private ServerPlayer captain;
    private ServerPlayer guest;
    private CompletableFuture<ServerSubLevel> assembly;
    private ServerSubLevel ship;
    private SkatHelmEntity helm;
    private Vector3d point;
    private Vector3d arrival;
    private ItemStack sealed;
    private int phase;
    private int wait;
    private int ticks;
    private int unavailableHullTicks;
    private boolean done;

    public PortProjectProbe() throws Exception {
        require(Files.isRegularFile(MARKER), "Owned dedicated fixture marker");
        cold = Files.readString(MARKER).strip().equals("cold");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        var server = event.getServer();
        try {
            require(++ticks < 560, "Time limit at phase " + phase);
            for (var actor : actors) actor.pump();
            hold();
            if (wait > 0) {
                wait--;
                return;
            }
            if (cold) cold(server);
            else warm(server);
        } catch (Throwable error) {
            error.printStackTrace();
            try {
                Files.writeString(Path.of("port-project-failure.txt"), "phase " + phase + ": " + error);
            } catch (Exception writeError) {
                error.addSuppressed(writeError);
            }
            stop(server);
        }
    }

    private void warm(MinecraftServer server) throws Exception {
        switch (phase) {
            case 0 -> {
                level = region(server);
                require(ModList.get().isLoaded("distanthorizons"), "Distant Horizons in actual dedicated server");
                force(SHIP_ORIGIN, 17);
                force(DEST_ORIGIN, 17);
                force(ANCHOR, 8);
                prepareFoundation(SOURCE, 6);
                prepareFoundation(ANCHOR, 6);
                prepareFoundation(DEST, 6);
                for (var cell : SkatData.CELLS) {
                    level.setBlock(SHIP_ORIGIN.offset(cell.pos()), Blocks.AIR.defaultBlockState(), 3);
                }
                captain = login(server, CAPTAIN, "MarketCaptain", DEST_SHORE);
                guest = login(server, new UUID(0, 5902), "MarketGuest", DEST_SHORE.east());
                String setup = "setup " + position(DEST) + " " + position(DEST_BOLLARD) + " "
                        + position(ANCHOR) + " " + position(ANCHOR_BOLLARD);
                var admin = server.createCommandSourceStack().withLevel(level);
                require(run(admin, setup) == 0 && level.getBlockState(DEST).isAir(), "Missing bollards reject setup safely");
                level.setBlockAndUpdate(SOURCE_BOLLARD, SkatShips.BOLLARD.get().defaultBlockState());
                level.setBlockAndUpdate(ANCHOR_BOLLARD, SkatShips.BOLLARD.get().defaultBlockState());
                level.setBlockAndUpdate(DEST_BOLLARD, SkatShips.BOLLARD.get().defaultBlockState());
                require(run(admin, setup) == 1 && run(admin, setup) == 0, "Safe setup is idempotent");
                require(snapshot(captain, "source").equals(ANCHOR), "Full-distance Anchor setup validates the production-region bounds");
                shortenVoyageFixture();
                next(12);
            }
            case 1 -> {
                move(captain, DEST_SHORE);
                move(guest, DEST_SHORE.east());
                captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_BRICKS, 7));
                require(interact(captain, DEST).isCanceled() && snapshot(captain, "delivered").equals(7),
                        "Partial delivery updates the saved counter");
                guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_BRICKS, 20));
                require(run(guest.createCommandSourceStack(), "contribute") == 1 && guest.getMainHandItem().getCount() == 11,
                        "A second donor contributes only remaining materials");
                require(level.getBlockState(DEST.south()).is(Blocks.STONE_BRICK_STAIRS), "Physical raised stage appears");
                captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN, 4));
                require(run(captain.createCommandSourceStack(), "contribute") == 1 && snapshot(captain, "stage").equals(2),
                        "Lighting delivery advances the site to freight");
                require(level.getBlockState(DEST.south().east(2).above(2)).is(Blocks.LANTERN), "Lantern installed in world");
                assembly = SkatAssembly.create(level, SHIP_ORIGIN, CAPTAIN);
                next(0);
            }
            case 2 -> {
                if (!assembly.isDone()) return;
                ship = assembly.join();
                point = new Vector3d(ship.logicalPose().position());
                helm = ship.getPlot().getLoadedChunks().stream().flatMap(chunk ->
                        chunk.getChunk().getBlockEntities().values().stream()).filter(SkatHelmEntity.class::isInstance)
                        .map(SkatHelmEntity.class::cast).findFirst().orElseThrow();
                move(captain, SOURCE_SHORE);
                move(guest, SOURCE_SHORE.south());
                next(22);
            }
            case 3 -> {
                move(captain, SOURCE_SHORE);
                move(guest, SOURCE_SHORE.south());
                var caps = captain.createCommandSourceStack();
                captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_BLOCK, 12));
                require(run(caps, "freight_load") == 0, "Unmoored Skat cannot load cargo");
                click(captain, SOURCE_BOLLARD);
                require(SOURCE_BOLLARD.equals(helm.dock.bollard()), "Source uses actual Skat mooring");
                guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_BLOCK, 12));
                require(run(guest.createCommandSourceStack(), "freight_load") == 0 && guest.getMainHandItem().getCount() == 12,
                        "A stranger cannot load the captain's Skat");
                require(run(caps, "freight_load") == 1 && captain.getMainHandItem().isEmpty(), "Real cargo consumed from hand");
                var deck = deck();
                sealed = deck.getItem(0).copy();
                require(sealed.is(Items.COPPER_BLOCK) && sealed.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)
                        && sealed.getCount() == 12, "Sealed material is present in the real deck locker");
                require(run(caps, "freight_cancel") == 1 && !deck.getItem(0).has(net.minecraft.core.component.DataComponents.CUSTOM_DATA),
                        "Crew can cancel at the source without losing its copper");
                captain.setItemInHand(InteractionHand.MAIN_HAND, deck.removeItem(0, 12));
                require(run(caps, "freight_load") == 1, "Unsealed blocks can start a fresh manifest");
                sealed = deck.getItem(0).copy();
                click(captain, SOURCE_BOLLARD);
                require(helm.dock.bollard() == null, "The same hull leaves source berth");
                arrival = new Vector3d(point).add(DEST_ORIGIN.getX() - SHIP_ORIGIN.getX(),
                        DEST_ORIGIN.getY() - SHIP_ORIGIN.getY(),
                        DEST_ORIGIN.getZ() - SHIP_ORIGIN.getZ());
                var pilot = helm.origin().offset(-2, 4, -5);
                var seat = ship.logicalPose().transformPosition(Vec3.atBottomCenterOf(pilot));
                captain.teleportTo(level, seat.x, seat.y, seat.z, Set.of(), 0, 0);
                require(SkatSeatEntity.mount(level, pilot, captain), "The captain can stay with the actual ship in transit");
                teleport(guest, DEST_SHORE.east());
                next(0);
            }
            case 4 -> {
                if (!point.equals(arrival)) return;
                require(captain.getVehicle() instanceof SkatSeatEntity actor && actor.ship() == ship,
                        "Same ship carried the crew and tracked parcel to the destination");
                captain.stopRiding();
                teleport(captain, DEST_SHORE);
                next(24);
            }
            case 5 -> {
                move(captain, DEST_SHORE);
                move(guest, DEST_SHORE.east());
                var caps = captain.createCommandSourceStack();
                require(run(caps, "freight_unload") == 0, "Destination refuses unmoored ship");
                click(captain, DEST_BOLLARD);
                require(DEST_BOLLARD.equals(helm.dock.bollard()), "Destination uses real mooring");
                require(run(guest.createCommandSourceStack(), "freight_unload") == 0, "Stranger may not unload the registered parcel");
                deck().setItem(0, new ItemStack(Items.COPPER_BLOCK, 12));
                require(run(caps, "freight_unload") == 0, "Identical raw material is not a sealed parcel");
                deck().setItem(0, sealed);
                require(run(caps, "freight_unload") == 1 && deck().getItem(0).isEmpty()
                        && snapshot(captain, "stage").equals(3), "Same real ship and sealed parcel complete the project once");
                require(run(caps, "freight_unload") == 0 && level.getBlockState(DEST.south(2).above()).is(Blocks.WAXED_CUT_COPPER),
                        "No repeat payment and functional station built");
                captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL, 21));
                require(run(caps, "refuel") == 1 && captain.getMainHandItem().isEmpty(), "Fuel stock consumes actual coal");
                var bunker = (SkatCargoEntity) level.getBlockEntity(helm.origin().offset(SkatData.CARGO.getFirst().anchor()));
                require(bunker != null && bunker.fuelBunker(), "Actual fuel bunker detected");
                require(run(caps, "refuel") == 1 && snapshot(captain, "fuel").equals(5) && bunker.getItem(0).getCount() == 16,
                        "Station stock moves sixteen coal to the real fuel bunker");
                var engine = level.getBlockEntity(helm.origin().offset(3, 6, 9));
                require(engine instanceof SkatEngineEntity motor && motor.fuelTicks() == 0 && bunker.feed(motor)
                        && motor.fuelTicks() > 0 && bunker.getItem(0).getCount() == 15,
                        "A real engine burns fuel transferred from the pier");
                finish(server, "warm");
            }
            default -> throw new IllegalStateException("Unexpected warm phase " + phase);
        }
    }

    private void cold(MinecraftServer server) throws Exception {
        if (phase == 0) {
            level = region(server);
            level.getChunkAt(DEST);
            captain = login(server, CAPTAIN, "MarketCaptain", DEST_SHORE);
            next(40);
            return;
        }
        move(captain, DEST_SHORE);
        require(snapshot(captain, "stage").equals(3) && snapshot(captain, "fuel").equals(5)
                && snapshot(captain, "freightInTransit").equals(false), "Completed project and remaining stock survive cold restart");
        require(level.getBlockState(DEST.south(2).above()).is(Blocks.WAXED_CUT_COPPER), "Constructed pump persisted");
        require(run(captain.createCommandSourceStack(), "freight_unload") == 0, "Cold restart does not reopen accepted shipment");
        finish(server, "cold");
    }

    private void prepareFoundation(BlockPos center, int range) {
        for (var p : BlockPos.betweenClosed(center.offset(-range, -1, -range), center.offset(range, 3, range))) {
            level.setBlockAndUpdate(p, p.getY() == center.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState());
        }
    }

    private void force(BlockPos center, int range) {
        for (int x = (center.getX() - range) >> 4; x <= (center.getX() + range) >> 4; x++) {
            for (int z = (center.getZ() - range) >> 4; z <= (center.getZ() + range) >> 4; z++) {
                level.setChunkForced(x, z, true);
                level.getChunk(x, z);
            }
        }
    }

    private static ServerLevel region(MinecraftServer server) {
        var realm = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("interstice:islands_v6")));
        require(realm != null, "Real Interstice V6 dimension present");
        return realm;
    }

    private static Object snapshot(ServerPlayer player, String field) throws Exception {
        var project = Class.forName("pro.erez.portmarket.PortProject");
        var method = project.getDeclaredMethod("snapshot", ServerPlayer.class);
        method.setAccessible(true);
        Object value = method.invoke(null, player);
        var accessor = value.getClass().getDeclaredMethod(field);
        accessor.setAccessible(true);
        return accessor.invoke(value);
    }

    /** Keep the synthetic hull between neighboring chunk tickets while exercising the real cargo and mooring code. */
    private void shortenVoyageFixture() throws Exception {
        var dataClass = Class.forName("pro.erez.portmarket.PortProjectData");
        var find = dataClass.getDeclaredMethod("get", ServerLevel.class);
        find.setAccessible(true);
        var data = find.invoke(null, level);
        var site = dataClass.getDeclaredField("site");
        site.setAccessible(true);
        var siteType = site.getType();
        var siteConstructor = siteType.getDeclaredConstructor(BlockPos.class, BlockPos.class, BlockPos.class, BlockPos.class);
        siteConstructor.setAccessible(true);
        var shortSite = siteConstructor.newInstance(DEST, DEST_BOLLARD, SOURCE, SOURCE_BOLLARD);
        site.set(data, shortSite);
        var works = Class.forName("pro.erez.portmarket.PortProjectWorks");
        var project = works.getDeclaredMethod("reconcile", ServerLevel.class, siteType, int.class, boolean.class);
        project.setAccessible(true);
        require((Boolean) project.invoke(null, level, shortSite, 0, true), "Fixture's nearby loading counter physically opened");
    }

    private static int run(CommandSourceStack source, String command) throws Exception {
        return source.getServer().getCommands().getDispatcher().execute("erezmarket project " + command, source);
    }

    private static PlayerInteractEvent.RightClickBlock interact(ServerPlayer player, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        return NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit));
    }

    private static void click(ServerPlayer player, BlockPos bollard) throws Exception {
        var method = SkatDock.class.getDeclaredMethod("useBollard", ServerPlayer.class, BlockPos.class, boolean.class);
        method.setAccessible(true);
        require(((Integer) method.invoke(null, player, bollard, true)) == 1, "Bollard operation at " + bollard);
    }

    private SkatCargoEntity deck() {
        var locker = level.getBlockEntity(helm.origin().offset(SkatData.CARGO.getLast().anchor()));
        require(locker instanceof SkatCargoEntity, "Actual deck locker detected");
        return (SkatCargoEntity) locker;
    }

    private ServerPlayer login(MinecraftServer server, UUID id, String name, BlockPos where) {
        var profile = new GameProfile(id, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        actors.add(new Actor(player, channel));
        if (player.serverLevel() != level) {
            player.teleportTo(level, where.getX() + .5, where.getY(), where.getZ() + .5, Set.of(), 0, 0);
            player.hasChangedDimension();
        }
        player.setNoGravity(true);
        player.setInvulnerable(true);
        move(player, where);
        require(!player.hasPermissions(2) && !player.isFakePlayer(), "Synthetic normal non-OP player");
        return player;
    }

    private static void move(ServerPlayer player, BlockPos where) {
        var foot = Vec3.atBottomCenterOf(where);
        player.moveTo(foot.x, foot.y + .02, foot.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setOnGround(true);
    }

    private static void teleport(ServerPlayer player, BlockPos where) {
        var foot = Vec3.atBottomCenterOf(where);
        player.teleportTo(player.serverLevel(), foot.x, foot.y + .02, foot.z, Set.of(), 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setOnGround(true);
    }

    private void hold() {
        if (point == null) return;
        var physics = RigidBodyHandle.of(ship);
        if (!physics.isValid()) {
            require(++unavailableHullTicks < 30, "Fixture hull unloaded between nearby berths at " + point);
            return;
        }
        unavailableHullTicks = 0;
        if (arrival != null && !point.equals(arrival)) {
            // A single jump across the whole route makes Sable's swept bounds encompass thousands of chunks.
            // Move one axis at a time to keep this accelerated physical fixture local at each server tick.
            if (point.x != arrival.x) point.x = step(point.x, arrival.x);
            else if (point.z != arrival.z) point.z = step(point.z, arrival.z);
            point.y = arrival.y;
        }
        physics.addLinearAndAngularVelocity(new Vector3d(physics.getLinearVelocity()).negate(),
                new Vector3d(physics.getAngularVelocity()).negate());
        physics.teleport(point, ORIENTATION);
    }

    private static double step(double position, double target) {
        double remaining = target - position;
        return Math.abs(remaining) <= 8 ? target : position + Math.copySign(8, remaining);
    }

    private void next(int delay) {
        phase++;
        wait = delay;
        System.out.println("Project fixture phase " + phase);
    }

    private void finish(MinecraftServer server, String mode) throws Exception {
        Files.writeString(Path.of("port-project-" + mode + ".txt"), "PASS");
        System.out.println("PASS port project " + mode);
        stop(server);
    }

    private void stop(MinecraftServer server) {
        done = true;
        for (var actor : actors.reversed()) {
            server.getPlayerList().remove(actor.player());
            actor.channel().finishAndReleaseAll();
        }
        server.halt(false);
    }

    private static String position(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private record Actor(ServerPlayer player, EmbeddedChannel channel) {
        void pump() {
            Object outbound;
            while ((outbound = channel.readOutbound()) != null) {
                if (outbound instanceof ClientboundPlayerPositionPacket position) {
                    player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.getId()));
                }
                ReferenceCountUtil.release(outbound);
            }
        }
    }
}
