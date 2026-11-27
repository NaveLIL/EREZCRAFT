package pro.erez.metro;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Metro.ID)
final class FamilyMetro {
    private static final Map<ServerLevel, Line> LINES = new HashMap<>();
    private static final String FILE_NAME = "erez_family_metro_plan.json";

    private record Line(FamilyMetroPlan plan, MetroData data, MetroService service, FamilyMetroTimetable timetable) {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezfamilymetro")
                .executes(context -> status(context.getSource()))
                .then(Commands.literal("commission").requires(source -> source.hasPermission(4))
                        .then(Commands.literal("load").executes(context -> commission(context.getSource(), "load")))
                        .then(Commands.literal("curves").executes(context -> commission(context.getSource(), "curves")))
                        .then(Commands.literal("align").executes(context -> commission(context.getSource(), "align")))
                        .then(Commands.literal("prepare").executes(context -> commission(context.getSource(), "prepare")))
                        .then(Commands.literal("assemble").executes(context -> commission(context.getSource(), "assemble")))));
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        var level = event.getServer().overworld();
        if (!Files.isRegularFile(planFile(level))) return;
        try {
            load(level);
        } catch (IOException | RuntimeException failure) {
            LogUtils.getLogger().error("Could not load the Overworld metro plan", failure);
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        Line line = LINES.get(event.getServer().overworld());
        if (line != null && line.data().built()) line.timetable().tick();
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        Line line = LINES.remove(event.getServer().overworld());
        if (line != null) line.service().releaseTickets();
    }

    static boolean protectedCell(ServerLevel level, BlockPos at) {
        Line line = LINES.get(level);
        return line != null && line.plan().protects(at);
    }

    static boolean protectedNear(ServerLevel level, BlockPos at) {
        Line line = LINES.get(level);
        return line != null && line.plan().near(at);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND) return;
        var level = player.serverLevel();
        Line line = LINES.get(level);
        if (line == null) return;
        var at = event.getPos();
        var stop = line.plan().controls.get(at);
        if (stop == null && !line.plan().owner.equals(player.getUUID())
                && line.plan().stops.values().stream().anyMatch(station -> station.station().equals(at))) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            return;
        }
        if (stop == null || !level.getBlockState(at).is(BlockTags.BUTTONS)
                || !level.mayInteract(player, at) || !player.canInteractWithBlock(at, 0)) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (line.plan().owner.equals(player.getUUID())) line.service().request(player, stop);
        else player.displayClientMessage(Component.literal("Эта линия доступна владельцу шахты."), true);
    }

    private static int status(CommandSourceStack source) {
        Line line = LINES.get(source.getLevel());
        if (line == null) return fail(source, "Линия М2 ещё готовится.");
        if (source.hasPermission(4)) return reply(source, "built=" + line.data().built() + " train=" + line.data().train()
                + " station=" + line.data().lastStation() + " destination=" + line.data().destination()
                + " trips=" + line.data().completedTrips() + " nextDeparture=" + line.data().scheduledDeparture()
                + " gameTime=" + source.getLevel().getGameTime() + " name=" + line.timetable().name());
        return reply(source, line.service().status());
    }

    private static int commission(CommandSourceStack source, String stage) {
        var level = source.getLevel();
        if (!Level.OVERWORLD.equals(level.dimension())) return fail(source, "The M2 railway is in the Overworld");
        try {
            if (stage.equals("load")) {
                if (LINES.containsKey(level)) return reply(source, "M2 plan is already loaded");
                load(level);
                return reply(source, "M2 plan loaded");
            }
            var line = LINES.get(level);
            if (line == null) return fail(source, "Load the surveyed M2 plan first");
            if (line.data().train() != null) return fail(source, "M2 already has a commissioned train");
            var first = line.plan().stops.get(MetroData.Stop.NS01);
            var last = line.plan().stops.get(MetroData.Stop.COAST);
            switch (stage) {
                case "curves" -> {
                    for (var curve : line.plan().curves) FamilyTrackCurves.join(level, curve.start(), curve.end());
                }
                case "align" -> {
                    MetroTrain.align(level, first);
                    MetroTrain.align(level, last);
                }
                case "prepare" -> MetroTrain.prepare(level, first);
                case "assemble" -> {
                    var train = MetroTrain.assemble(level, first, last, line.plan().owner, FamilyMetroPlan.NAME);
                    line.data().reserve(FamilyMetroPlan.VERSION);
                    line.data().finish();
                    line.data().bindTrain(train.id);
                    MetroTrain.setDoors(level, first, true);
                    MetroTrain.setDoors(level, last, true);
                }
                default -> throw new IllegalArgumentException(stage);
            }
            return reply(source, "M2 " + stage + " complete");
        } catch (IOException | RuntimeException rejected) {
            return fail(source, rejected.getMessage());
        }
    }

    private static java.nio.file.Path planFile(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
    }

    private static void load(ServerLevel level) throws IOException {
        var plan = FamilyMetroPlan.read(planFile(level));
        var data = MetroData.family(level);
        if (data.started() && !FamilyMetroPlan.VERSION.equals(data.planVersion()))
            throw new IllegalStateException("The saved M2 train belongs to another plan");
        var service = new MetroService(level, data, plan.stops, plan.owner, plan.routeChunks, stop -> plan.stops.get(stop).name());
        LINES.put(level, new Line(plan, data, service, new FamilyMetroTimetable(level, plan, data, service)));
    }

    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text == null ? "M2 commissioning failed" : text));
        return 0;
    }
}
