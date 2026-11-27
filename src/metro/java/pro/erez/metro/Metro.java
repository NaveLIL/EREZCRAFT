package pro.erez.metro;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(Metro.ID)
@EventBusSubscriber(modid = Metro.ID)
public final class Metro {
    static final String ID = "erez_metro";
    static final ResourceKey<Level> REGION =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("interstice:islands_v6"));
    private static final Map<ServerLevel, Line> LINES = new HashMap<>();

    private record Line(MetroData data, MetroService service, MetroConstruction construction) {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezmetro")
                .executes(context -> route(context.getSource()))
                .then(Commands.literal("route").executes(context -> route(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("commission").requires(source -> source.hasPermission(4))
                        .then(Commands.literal("status").executes(context -> commission(context.getSource(), "status")))
                        .then(Commands.literal("build").executes(context -> commission(context.getSource(), "build")))
                        .then(Commands.literal("align").executes(context -> commission(context.getSource(), "align")))
                        .then(Commands.literal("prepare").executes(context -> commission(context.getSource(), "prepare")))
                        .then(Commands.literal("assemble").executes(context -> commission(context.getSource(), "assemble")))));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().getLevel(REGION);
        if (level == null) return;
        Line line = LINES.get(level);
        if (line == null && MetroData.get(level).started()) line = line(level);
        if (line == null) return;
        line.construction.tick();
        if (line.data.built()) line.service.tick();
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        Line line = LINES.remove(event.getServer().getLevel(REGION));
        if (line != null) line.service.releaseTickets();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND || !REGION.equals(player.level().dimension())) return;
        ServerLevel level = player.serverLevel();
        var at = event.getPos();
        if (!level.getBlockState(at).is(BlockTags.BUTTONS) || !level.mayInteract(player, at)
                || !player.canInteractWithBlock(at, 0)) return;
        MetroData.Stop stop = MetroLinePlan.CONTROLS.get(at);
        if (stop == null || !MetroData.get(level).built()) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        line(level).service.request(player, stop);
    }

    private static Line line(ServerLevel level) {
        return LINES.computeIfAbsent(level, world -> {
            var data = MetroData.get(world);
            return new Line(data, new MetroService(world, data, MetroLinePlan.STOPS), MetroLinePlan.construction(world, data));
        });
    }

    private static int route(CommandSourceStack source) {
        if (!REGION.equals(source.getLevel().dimension())) return fail(source, "Метро находится в Междуморье V6.");
        if (MetroData.get(source.getLevel()).train() == null) return fail(source, "Линия ещё не открыта.");
        send(source, "Линия М1 · НС-01 ↔ Маячная");
        send(source, "НС-01 · спуск из вестибюля " + MetroLinePlan.VESTIBULE.toShortString());
        send(source, "Маячная · вход у причала " + MetroLinePlan.PIER_ENTRANCE.toShortString());
        return send(source, "Кнопка на платформе вызывает поезд или отправляет его через 5 секунд. Места в вагоне доступны по нажатию.");
    }

    private static int status(CommandSourceStack source) {
        if (!REGION.equals(source.getLevel().dimension())) return fail(source, "Метро находится в Междуморье V6.");
        if (!MetroData.get(source.getLevel()).built()) return send(source, "Линия временно закрыта.");
        return send(source, line(source.getLevel()).service.status());
    }

    private static int commission(CommandSourceStack source, String stage) {
        ServerLevel level = source.getLevel();
        if (!REGION.equals(level.dimension())) return fail(source, "The metro belongs to Interstice V6");
        Line line = line(level);
        if (stage.equals("status")) {
            return send(source, "build=" + line.construction.state() + " train=" + line.data.train()
                    + " station=" + line.data.lastStation() + " destination=" + line.data.destination()
                    + " trips=" + line.data.completedTrips());
        }
        try {
            if (stage.equals("build")) {
                line.construction.queue();
                return send(source, "Metro survey queued");
            }
            if (!line.data.built() || line.data.train() != null) {
                throw new IllegalStateException("Expected a complete line without a commissioned train");
            }
            var first = MetroLinePlan.STOPS.get(MetroData.Stop.NS01);
            var last = MetroLinePlan.STOPS.get(MetroData.Stop.COAST);
            switch (stage) {
                case "align" -> {
                    MetroTrain.align(level, first);
                    MetroTrain.align(level, last);
                }
                case "prepare" -> MetroTrain.prepare(level, first);
                case "assemble" -> {
                    var train = MetroTrain.assemble(level, first, last, MetroService.OWNER);
                    line.data.bindTrain(train.id);
                    MetroTrain.setDoors(level, first, true);
                    MetroTrain.setDoors(level, last, true);
                }
                default -> throw new IllegalArgumentException(stage);
            }
            return send(source, "Metro " + stage + " complete");
        } catch (IllegalStateException rejected) {
            return fail(source, rejected.getMessage());
        }
    }

    private static int send(CommandSourceStack source, String value) {
        source.sendSuccess(() -> Component.literal(value), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String value) {
        source.sendFailure(Component.literal(value));
        return 0;
    }
}
