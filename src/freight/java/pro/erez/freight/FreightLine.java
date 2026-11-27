package pro.erez.freight;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.Create;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.ship.SkatAssembly;

@Mod(FreightLine.ID)
@EventBusSubscriber(modid = FreightLine.ID)
public final class FreightLine {
    public static final String ID = "erez_freight";
    static final ResourceKey<Level> REGION = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("interstice:islands_v6"));
    private static final Map<ServerLevel, FreightRun> RUNS = new HashMap<>();
    private static CompletableFuture<?> commissioningShip;

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        registerCommands(event.getDispatcher());
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> commands) {
        var register = Commands.literal("register").requires(source -> source.hasPermission(4));
        var factoryGrid = Commands.argument("factoryGrid", BlockPosArgument.blockPos()).executes(context -> register(
                context.getSource(), UuidArgument.getUuid(context, "owner"),
                BlockPosArgument.getBlockPos(context, "berth"), BlockPosArgument.getBlockPos(context, "dockLamp"),
                BlockPosArgument.getBlockPos(context, "liftBottom"), BlockPosArgument.getBlockPos(context, "liftTop"),
                BlockPosArgument.getBlockPos(context, "loadStation"), BlockPosArgument.getBlockPos(context, "factoryStation"),
                BlockPosArgument.getBlockPos(context, "factoryGrid")));
        var stations = Commands.argument("loadStation", BlockPosArgument.blockPos())
                .then(Commands.argument("factoryStation", BlockPosArgument.blockPos()).then(factoryGrid));
        var lift = Commands.argument("liftBottom", BlockPosArgument.blockPos())
                .then(Commands.argument("liftTop", BlockPosArgument.blockPos()).then(stations));
        var dock = Commands.argument("berth", BlockPosArgument.blockPos())
                .then(Commands.argument("dockLamp", BlockPosArgument.blockPos()).then(lift));
        register.then(Commands.argument("owner", UuidArgument.uuid()).then(dock));
        commands.register(Commands.literal("erezfreight")
                .then(register)
                .then(Commands.literal("commission").requires(source -> source.hasPermission(4))
                        .then(Commands.literal("build").executes(context -> commissionSite(context.getSource(), false)))
                        .then(Commands.literal("align").executes(context -> commissionSite(context.getSource(), true)))
                        .then(Commands.literal("restore_relay").executes(context -> commissionRelay(context.getSource())))
                        .then(Commands.literal("prepare_wagon").executes(context -> commissionTrain(context.getSource(), false)))
                        .then(Commands.literal("assemble_wagon").executes(context -> commissionTrain(context.getSource(), true)))
                        .then(Commands.literal("assemble_skat").executes(context -> commissionSkat(context.getSource()))))
                .then(Commands.literal("bind_train").requires(source -> source.hasPermission(4))
                        .then(Commands.argument("train", UuidArgument.uuid()).executes(context -> bindTrain(context.getSource(), UuidArgument.getUuid(context, "train")))))
                .then(Commands.literal("bind_skat").executes(context -> bindShip(context.getSource())))
                .then(Commands.literal("cargo").executes(context -> cargo(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("send")
                        .then(Commands.literal("factory").executes(context -> send(context.getSource(), FreightData.Direction.TO_FACTORY)))
                        .then(Commands.literal("ship").executes(context -> send(context.getSource(), FreightData.Direction.TO_SHIP)))));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().getLevel(REGION);
        if (level == null) return;
        FreightData data = FreightData.get(level);
        if (data.route() != null) run(level, data).tick();
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        ServerLevel level = event.getServer().getLevel(REGION);
        FreightRun run = RUNS.remove(level);
        if (run != null) run.close();
    }

    @SubscribeEvent
    public static void bridgePanel(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || !REGION.equals(player.level().dimension()) || !player.getMainHandItem().is(Items.CLOCK)
                || !(player.getVehicle() instanceof pro.erez.interstice.ship.SkatSeatEntity)) return;
        FreightData data = FreightData.get(player.serverLevel());
        if (data.route() == null) return;
        FreightShip vessel = FreightShip.aboard(player);
        if (vessel == null || !vessel.body().getUniqueId().equals(data.shipId()) || !vessel.hasAccess(player)) return;
        String berth = FreightRun.dockReady(player.serverLevel(), data.route())
                ? vessel.atBerth(data.route()) ? "судно у причала" : "причал открыт"
                : "причал закрыт или вне зоны связи";
        var machine = run(player.serverLevel(), data);
        player.displayClientMessage(Component.literal("НС-01 · " + berth + " · " + machine.message()), true);
    }

    @SubscribeEvent
    public static void removeSavedProjection(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.loadedFromDisk() && event.getEntity().getTags().contains(FreightDisplay.TAG)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useControl(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !REGION.equals(player.level().dimension())
                || event.getHand() != InteractionHand.MAIN_HAND || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        BlockPos at = event.getPos();
        if (!level.getBlockState(at).is(Blocks.LEVER)) return;
        FreightData.Route route = FreightData.get(level).route();
        if (route == null || !level.mayInteract(player, at)) return;
        FreightData.Direction direction;
        if (at.equals(dockControl(route))) direction = FreightData.Direction.TO_FACTORY;
        else if (at.equals(factoryControl(route))) direction = FreightData.Direction.TO_SHIP;
        else return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        var source = player.createCommandSourceStack();
        if (player.isShiftKeyDown()) status(source);
        else sendFrom(player, source, direction);
    }

    static BlockPos dockControl(FreightData.Route route) { return route.liftBottom().offset(3, 0, 1); }
    static BlockPos factoryControl(FreightData.Route route) { return route.factoryGrid().offset(3, 0, 1); }

    private static int commissionSite(CommandSourceStack source, boolean align) {
        ServerLevel level = source.getLevel();
        if (!REGION.equals(level.dimension()) || FreightData.get(level).route() != null) {
            return fail(source, "Требуется свободная площадка НС-01 в Междуморье V6.");
        }
        var layout = FreightWorks.layout(new UUID(0, 0), FreightWorks.PLATFORM_Y);
        try {
            if (align) FreightWorks.alignStations(level, layout);
            else FreightWorks.build(level, layout);
        } catch (IllegalStateException exception) {
            return fail(source, exception.getMessage());
        }
        return ok(source, align ? "Freight stations aligned" : "Freight structures placed");
    }

    private static int commissionTrain(CommandSourceStack source, boolean assemble) {
        FreightData data = configured(source);
        if (data == null || data.trainId() != null || !builtLayout(data.route())) return 0;
        try {
            if (assemble) {
                var train = FreightWorks.assembleTrain(source.getLevel(), data.route());
                if (!data.bindTrain(train.id)) return fail(source, "Freight train could not be bound");
                return ok(source, "Freight train bound " + train.id);
            }
            FreightWorks.prepareTrain(source.getLevel(), data.route());
            return ok(source, "Freight wagon prepared");
        } catch (IllegalStateException exception) {
            return fail(source, exception.getMessage());
        }
    }

    private static int commissionRelay(CommandSourceStack source) {
        FreightData data = configured(source);
        if (data == null || !builtLayout(data.route())) return 0;
        try {
            FreightWorks.restoreRelay(source.getLevel(), data.route());
            return ok(source, "Freight relay restored");
        } catch (IllegalStateException exception) {
            return fail(source, exception.getMessage());
        }
    }

    private static int commissionSkat(CommandSourceStack source) {
        FreightData data = configured(source);
        if (data == null || data.shipId() != null || !builtLayout(data.route())
                || (commissioningShip != null && !commissioningShip.isDone())) return 0;
        try {
            commissioningShip = SkatAssembly.create(source.getLevel(), FreightWorks.SKAT_ORIGIN, data.route().owner())
                    .whenComplete((ship, error) -> {
                        if (error == null && data.bindShip(ship.getUniqueId())) ok(source, "Freight Skat bound " + ship.getUniqueId());
                        else fail(source, "Freight Skat assembly or binding failed");
                    });
            return ok(source, "Freight Skat assembly queued");
        } catch (IllegalArgumentException exception) {
            return fail(source, exception.getMessage());
        }
    }

    private static boolean builtLayout(FreightData.Route route) {
        return route.equals(FreightWorks.layout(route.owner(), FreightWorks.PLATFORM_Y));
    }

    private static int register(CommandSourceStack source, UUID owner, BlockPos berth, BlockPos lamp,
                                BlockPos bottom, BlockPos top, BlockPos load, BlockPos factory, BlockPos grid) {
        ServerLevel level = source.getLevel();
        if (!REGION.equals(level.dimension())) return fail(source, "Установка магистрали доступна в Междуморье V6.");
        for (BlockPos pos : new BlockPos[]{berth, lamp, bottom, top, load, factory, grid}) {
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) {
                return fail(source, "Точка маршрута недоступна: " + pos.toShortString());
            }
        }
        if (!level.getBlockState(lamp).is(Blocks.REDSTONE_LAMP)
                || FreightRail.station(level, load) == null || FreightRail.station(level, factory) == null) {
            return fail(source, "Нужны сигнальная лампа НС-01 и две станции на путях Create.");
        }
        FreightData.Route route;
        try {
            route = new FreightData.Route(owner, berth, lamp, bottom, top, load, factory, grid);
        } catch (IllegalArgumentException exception) {
            return fail(source, "Точки грузового подъёмника должны стоять в одной вертикальной шахте.");
        }
        return FreightData.get(level).register(route)
                ? ok(source, "Магистраль НС-01 зарегистрирована.") : fail(source, "Магистраль уже зарегистрирована.");
    }

    private static int bindTrain(CommandSourceStack source, UUID id) {
        FreightData data = configured(source);
        if (data == null) return 0;
        var train = Create.RAILWAYS.trains.get(id);
        if (!FreightRail.suitable(train, data.route().owner()) || !train.getPresentDimensions().contains(REGION)) {
            return fail(source, "Нужен принадлежащий владельцу магистрали исправный поезд V6 с управлением в обе стороны.");
        }
        return data.bindTrain(id) ? ok(source, "Поезд назначен на магистраль.") : fail(source, "Дождитесь конца перевозки.");
    }

    private static int bindShip(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        FreightData data = configured(source);
        if (data == null) return 0;
        if (!operator(player, data.route())) return fail(source, "Судно назначает владелец магистрали.");
        FreightShip ship = FreightShip.aboard(player);
        if (ship == null || !ship.hasAccess(player)) return fail(source, "Сядьте в кресло своего «Ската».");
        return data.bindShip(ship.body().getUniqueId())
                ? ok(source, "Палубный контейнер привязан к «Скату».") : fail(source, "Сначала освободите контейнер и завершите перевозку.");
    }

    private static int cargo(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        FreightData data = configured(source);
        if (data == null) return 0;
        Hold hold = new Hold(player.serverLevel(), data);
        if (!hold.stillValid(player)) return fail(source, "Подойдите к палубному контейнеру назначенного «Ската».");
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new ChestMenu(MenuType.GENERIC_9x1, id, inventory, hold, 1),
                Component.literal("«Скат» · контейнер магистрали")));
        return 1;
    }

    private static int send(CommandSourceStack source, FreightData.Direction direction) throws CommandSyntaxException {
        return sendFrom(source.getPlayerOrException(), source, direction);
    }

    private static int sendFrom(ServerPlayer player, CommandSourceStack source, FreightData.Direction direction) {
        FreightData data = configured(source);
        if (data == null) return 0;
        var route = data.route();
        if (!operator(player, route)) return fail(source, "Отправку оформляет владелец магистрали.");
        ServerLevel level = player.serverLevel();
        BlockPos console = direction == FreightData.Direction.TO_FACTORY ? dockControl(route) : factoryControl(route);
        if (player.distanceToSqr(Vec3.atCenterOf(console)) > 64) return fail(source, "Подойдите к рычагу отправления.");
        if (!FreightRun.dockReady(level, route)) return fail(source, "Восстановите насосную НС-01.");
        if (!run(level, data).factoryOnline()) return fail(source, "Проверьте питание МЕ-сети завода.");
        if (direction == FreightData.Direction.TO_FACTORY) {
            FreightShip ship = FreightShip.find(level, data.shipId());
            if (ship == null || !ship.atBerth(route) || !ship.hasAccess(player)) {
                return fail(source, "Подведите назначенный «Скат» к метке погрузки и остановитесь.");
            }
        }
        return data.dispatch(direction) ? ok(source, "Контейнер отправлен. /erezfreight status")
                : fail(source, "Требуется груз, назначенный транспорт и свободная магистраль.");
    }

    private static int status(CommandSourceStack source) {
        FreightData data = configured(source);
        if (data == null) return 0;
        FreightRun run = run(source.getLevel(), data);
        var ship = FreightShip.find(source.getLevel(), data.shipId());
        String berth = ship == null ? "Скат вне зоны" : ship.atBerth(data.route()) ? "Скат у причала" : "Скат вне причала";
        return ok(source, "НС-01 · " + run.message() + " · МЕ " + (run.factoryOnline() ? "в сети" : "без связи")
                + " · " + berth + " · " + (FreightRail.boundTrain(data) != null ? "вагон готов" : "вагон недоступен"));
    }

    private static boolean operator(ServerPlayer player, FreightData.Route route) {
        return player.getUUID().equals(route.owner()) || player.hasPermissions(4);
    }

    private static FreightData configured(CommandSourceStack source) {
        if (REGION.equals(source.getLevel().dimension())) {
            FreightData data = FreightData.get(source.getLevel());
            if (data.route() != null) return data;
        }
        fail(source, "Магистраль НС-01 доступна после установки в Междуморье V6.");
        return null;
    }

    private static FreightRun run(ServerLevel level, FreightData data) {
        return RUNS.computeIfAbsent(level, key -> new FreightRun(key, data));
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
        return 0;
    }

    private static int ok(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private record Hold(ServerLevel level, FreightData data) implements Container {
        private FreightData.Bay bay() { return data.shipBay(); }
        @Override public int getContainerSize() { return bay().getContainerSize(); }
        @Override public boolean isEmpty() { return bay().isEmpty(); }
        @Override public ItemStack getItem(int i) { return bay().getItem(i); }
        @Override public ItemStack removeItem(int i, int count) { return bay().removeItem(i, count); }
        @Override public ItemStack removeItemNoUpdate(int i) { return bay().removeItemNoUpdate(i); }
        @Override public void setItem(int i, ItemStack stack) { bay().setItem(i, stack); }
        @Override public void clearContent() { bay().clearContent(); }
        @Override public void setChanged() { bay().setChanged(); }
        @Override public boolean stillValid(Player candidate) {
            if (!(candidate instanceof ServerPlayer player) || player.serverLevel() != level || player.isSpectator()) return false;
            FreightShip ship = FreightShip.find(level, data.shipId());
            return ship != null && ship.hasAccess(player) && player.distanceToSqr(ship.cargoPosition()) <= 36;
        }
    }
}
