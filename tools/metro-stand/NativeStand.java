package pro.erez.metro;

import com.simibubi.create.content.contraptions.sync.ContraptionInteractionPacket;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

@EventBusSubscriber(modid = Stand.ID, value = Dist.CLIENT)
public final class NativeStand {
    private static boolean launched;
    private static boolean finished;
    private static boolean walking;
    private static int phase;
    private static int ticks;
    private static Train train;
    private static int cabinEntity;
    private static BlockPos cabinButton;
    private static int carriageEntity;
    private static BlockPos seat;
    private static double boardingStartY;
    private static double boardingMinY;
    private static double boardingMaxY;
    private static boolean onCurve;
    private static boolean routeAccepted;
    private static boolean travelled;
    private static boolean returning;
    private static CompletableFuture<?> work;
    private static final StringBuilder PROOF = new StringBuilder();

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
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Path profile = mc.gameDirectory.toPath();
        if (finished || !Files.isRegularFile(profile.resolve(".run-m2-stand"))) return;
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.fov().set(73);
                mc.options.bobView().set(false);
                var settings = new LevelSettings("М2 · Стенд", GameType.CREATIVE, false,
                        Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(Stand.WORLD, settings, new WorldOptions(440338L, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.player == null || mc.getSingleplayerServer() == null || mc.level == null || mc.screen != null) return;
            if (work != null) {
                if (!work.isDone()) return;
                work.join();
                work = null;
            }
            if (++ticks > 850) throw new IllegalStateException("Timed out in phase " + phase + " at " + mc.player.position());
            switch (phase) {
                case 0 -> {
                    mc.mouseHandler.releaseMouse();
                    onServer(mc, player -> {
                        Stand.initialize(player.serverLevel());
                        move(player, GameType.SPECTATOR, -6.9, 67.3, -5.4, -34, 3);
                    });
                    next();
                }
                case 1 -> {
                    if (ticks < 55) return;
                    onServer(mc, player -> {
                        train = Stand.assemble(player.serverLevel(), player);
                        Stand.lift.pulley().clicked();
                        require(train.doubleEnded, "native carriage has two controls");
                        require(train.carriages.getFirst().isOnTwoBogeys(), "native carriage has two bogeys");
                    });
                    next();
                }
                case 2 -> {
                    if (ticks < 55) return;
                    require(MetroTrain.readyForPassengers(mc.getSingleplayerServer().overworld(), train), "native carriage has six seats");
                    shot(mc, "01-wagon-exterior.png");
                    onServer(mc, player -> move(player, GameType.SPECTATOR, -5.5, 72.5, -13.5, -139, 17));
                    next();
                }
                case 3 -> {
                    if (ticks < 50) return;
                    shot(mc, "03-double-track.png");
                    onServer(mc, player -> {
                        var carriage = MetroTrain.carriage(player.serverLevel(), train);
                        var openings = carriage.getContraption().getBlocks().entrySet().stream()
                                .filter(entry -> entry.getValue().state().hasProperty(DoorBlock.OPEN)
                                        && entry.getValue().state().getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER)
                                .map(entry -> java.util.Map.entry(
                                        carriage.toGlobalVector(Vec3.atCenterOf(entry.getKey()), 1),
                                        entry.getValue().state().getValue(DoorBlock.OPEN)))
                                .sorted(java.util.Comparator.comparingDouble(entry -> entry.getKey().z)).toList();
                        note("door positions and states " + openings);
                        var westOpen = openings.stream().filter(entry -> entry.getValue() && entry.getKey().x < 0)
                                .map(java.util.Map.Entry::getKey).toList();
                        require(westOpen.size() == 4, "only the platform-side doors opened");
                        double midDoor = (westOpen.get(0).z + westOpen.get(1).z) / 2;
                        move(player, GameType.ADVENTURE, -6.5, 67, midDoor, -90, 0);
                    });
                    next();
                }
                case 4 -> {
                    if (ticks < 12) return;
                    boardingStartY = mc.player.getY();
                    boardingMinY = boardingStartY;
                    boardingMaxY = boardingStartY;
                    walking = true;
                    next();
                }
                case 5 -> {
                    boardingMinY = Math.min(boardingMinY, mc.player.getY());
                    boardingMaxY = Math.max(boardingMaxY, mc.player.getY());
                    if (mc.player.getX() < -.45) {
                        if (ticks > 125) throw new IllegalStateException("Boarding blocked at " + mc.player.position());
                        return;
                    }
                    walking = false;
                    require(boardingMaxY - boardingMinY <= .5 && boardingMinY >= boardingStartY - .5,
                            "player walked across platform edge, through open west doors and into moving structure without jumping"
                                    + "; feet Y " + boardingMinY + " to " + boardingMaxY);
                    onServer(mc, player -> move(player, GameType.ADVENTURE, .5, 67, 10.6, 179, 3));
                    next();
                }
                case 6 -> {
                    if (ticks < 40) return;
                    shot(mc, "02-wagon-interior.png");
                    onServer(mc, player -> {
                        move(player, GameType.ADVENTURE, .5, 67, 6.5, 90, 10);
                        var carriage = MetroTrain.carriage(player.serverLevel(), train);
                        carriageEntity = carriage.getId();
                        seat = carriage.getContraption().getSeats().stream().min(java.util.Comparator.comparingDouble(pos ->
                                carriage.toGlobalVector(Vec3.atCenterOf(pos), 1).distanceToSqr(player.position()))).orElseThrow();
                    });
                    next();
                }
                case 7 -> {
                    if (ticks < 10) return;
                    var carriage = (CarriageContraptionEntity) mc.level.getEntity(carriageEntity);
                    require(carriage != null, "local client received native carriage");
                    clickMoving(carriage, seat, Direction.UP);
                    next();
                }
                case 8 -> {
                    if (mc.player.getVehicle() == null) return;
                    onServer(mc, player -> {
                        var destination = MetroTrain.station(player.serverLevel(), Stand.END);
                        routeAccepted = MetroTrain.send(train, destination);
                        note("Create route accepted=" + routeAccepted + ", destination=" + destination + ", graph="
                                + train.graph.getPoints(com.simibubi.create.content.trains.graph.EdgePointType.STATION).size());
                    });
                    next();
                }
                case 9 -> {
                    var player = mc.player;
                    if (routeAccepted) {
                        if (player.getZ() < -25 && player.getZ() > -67) onCurve = true;
                        ServerLevel level = mc.getSingleplayerServer().overworld();
                        var dock = train.getCurrentStation();
                        var destination = MetroTrain.station(level, Stand.END);
                        boolean arrived = dock != null && destination != null && dock.getId().equals(destination.getId())
                                && Math.abs(train.speed) < .01;
                        if (!arrived && (player.getZ() > -80 || Math.abs(train.speed) > .01) && ticks < 420) return;
                        travelled = onCurve && player.isPassenger() && !train.derailed && player.getZ() < -79;
                        note("curve passage with seated player=" + travelled + ", position=" + player.position());
                    }
                    onServer(mc, ServerPlayer::stopRiding);
                    next();
                }
                case 10 -> {
                    if (ticks < 15 || mc.player.isPassenger()) return;
                    onServer(mc, passenger -> {
                        move(passenger, GameType.ADVENTURE, -15.5, 67, 7.8, 0, 0);
                        if (routeAccepted) {
                            returning = MetroTrain.send(train, MetroTrain.station(passenger.serverLevel(), Stand.START));
                            note("Create accepted return route=" + returning);
                        }
                    });
                    phase = 25;
                    ticks = 0;
                }
                case 25 -> {
                    if (ticks < 15 || mc.player.distanceToSqr(-15.5, 67, 7.8) > .4) return;
                    clickCall(mc, 2);
                    phase = 11;
                    ticks = 0;
                }
                case 11 -> {
                    if (!atFloor(2)) return;
                    onServer(mc, player -> move(player, GameType.ADVENTURE, -13.5, 67, 8.9, 0, 0));
                    next();
                }
                case 12 -> {
                    if (ticks < 10) return;
                    walking = true;
                    next();
                }
                case 13 -> {
                    if (mc.player.getZ() < 11.65) {
                        if (ticks > 75) throw new IllegalStateException("Lift gate blocked at " + mc.player.position());
                        return;
                    }
                    walking = false;
                    require(Math.abs(mc.player.getY() - 67) < .1, "player walked through the open landing gate onto the cabin floor");
                    prepareCabinClick(mc, 0);
                    next();
                }
                case 14, 16, 18 -> {
                    if (ticks < 6) return;
                    var entity = (com.simibubi.create.content.contraptions.AbstractContraptionEntity)
                            mc.level.getEntity(cabinEntity);
                    require(entity != null, "cabin present on the client");
                    clickMoving(entity, cabinButton, Direction.NORTH);
                    next();
                }
                case 15, 17, 19 -> {
                    int floor = (phase - 15) / 2;
                    if (!atFloor(floor) || Math.abs(mc.player.getY() - (Stand.FLOORS[floor] + 1)) > .15) return;
                    note("cabin button delivered passenger to " + Stand.LABELS[floor]);
                    if (floor < 2) {
                        prepareCabinClick(mc, floor + 1);
                    } else {
                        onServer(mc, player -> move(player, GameType.ADVENTURE, -15.5, 73, 7.8, 0, 0));
                    }
                    next();
                }
                case 20, 22 -> {
                    if (ticks < 12) return;
                    clickCall(mc, phase == 20 ? 1 : 0);
                    next();
                }
                case 21 -> {
                    if (!atFloor(1)) return;
                    onServer(mc, player -> move(player, GameType.ADVENTURE, -15.5, 79, 7.8, 0, 0));
                    next();
                }
                case 23 -> {
                    if (!atFloor(0)) return;
                    if (returning && !MetroTrain.arrived(train, MetroTrain.station(mc.getSingleplayerServer().overworld(), Stand.START))
                            && ticks < 300) return;
                    require(Stand.lift.requests.size() == 6, "six physical controls accepted: " + Stand.lift.requests);
                    require(Stand.lift.arrivals.equals(java.util.List.of(0, 2, 0, 1, 2, 1, 0)),
                            "native arrival sequence: " + Stand.lift.arrivals);
                    shot(mc, "04-lift-landing.png");
                    onServer(mc, player -> move(player, GameType.CREATIVE, -7, 67, -4, -36, 2));
                    next();
                }
                case 24 -> {
                    if (ticks < 35) return;
                    Files.writeString(profile.resolve("stand-proof.txt"), PROOF + (travelled ? "PASS\n" : "PARTIAL: Create route\n"));
                    finished = true;
                    mc.stop();
                }
                default -> throw new IllegalStateException("Unknown phase " + phase);
            }
        } catch (Throwable failure) {
            walking = false;
            finished = true;
            failure.printStackTrace();
            try {
                Files.writeString(profile.resolve("stand-proof.txt"), PROOF + "FAIL " + failure + "\n");
            } catch (Exception ignored) {
                failure.addSuppressed(ignored);
            }
            mc.stop();
        }
    }

    private static void clickCall(Minecraft mc, int floor) {
        BlockPos at = Stand.Lift.button(floor);
        var hit = new BlockHitResult(new Vec3(at.getX() + .5, at.getY() + .5, at.getZ() + .9),
                Direction.NORTH, at, false);
        var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        note("floor call sent for " + Stand.LABELS[floor] + " from " + mc.player.position()
                + " to " + mc.level.getBlockState(at) + " with " + result);
    }

    private static void prepareCabinClick(Minecraft mc, int floor) {
        onServer(mc, player -> {
            var entity = Stand.lift.entity();
            if (entity == null) throw new IllegalStateException("Missing controlled lift");
            cabinEntity = entity.getId();
            cabinButton = entity.getContraption().getBlocks().entrySet().stream()
                    .filter(entry -> entry.getValue().state().is(Stand.BUTTONS.get(floor)))
                    .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
        });
    }

    private static void clickMoving(com.simibubi.create.content.contraptions.AbstractContraptionEntity entity,
                                    BlockPos pos, Direction face) {
        CatnipServices.NETWORK.sendToServer(new ContraptionInteractionPacket(entity,
                InteractionHand.MAIN_HAND, pos, face));
    }

    private static boolean atFloor(int floor) {
        return Stand.lift.here == floor && Stand.lift.target < 0;
    }

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> task) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        work = server.submit(() -> task.accept(server.getPlayerList().getPlayer(id)));
    }

    private static void move(ServerPlayer player, GameType mode, double x, double y, double z, float yaw, float pitch) {
        player.setGameMode(mode);
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void next() {
        System.out.println("M2 stand phase " + (++phase));
        ticks = 0;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), msg -> System.out.println("M2 " + msg.getString()));
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new IllegalStateException(description);
        note(description);
    }

    private static void note(String description) {
        System.out.println("M2 proof " + description);
        PROOF.append(description).append('\n');
    }
}
