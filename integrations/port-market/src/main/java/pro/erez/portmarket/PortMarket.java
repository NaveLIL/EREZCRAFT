package pro.erez.portmarket;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import pro.erez.portmarket.PortMarketView.Action;
import pro.erez.portmarket.PortMarketView.Row;
import pro.erez.portmarket.PortMarketView.Section;
import pro.erez.portmarket.PortMarketView.Waypoint;

@Mod(PortMarket.ID)
public final class PortMarket {
    public static final String ID = "erez_port_market";
    private static final String MARKET = "erezmarket";
    private static final int MAX_UNIT_COUNT = 64;
    private static final long MAX_ORDER_PRICE = 100_000L;
    private static final WeakHashMap<ServerPlayer, Integer> LAST_REFRESH = new WeakHashMap<>();

    public PortMarket(IEventBus bus) {
        bus.addListener(PortMarketNetwork::register);
        NeoForge.EVENT_BUS.addListener(PortMarket::registerCommands);
        NeoForge.EVENT_BUS.addListener(PortMarket::onLogin);
        NeoForge.EVENT_BUS.addListener(PortMarket::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(PortProject::tick);
        NeoForge.EVENT_BUS.addListener(PortProject::use);
        NeoForge.EVENT_BUS.addListener(PortProject::protectBreak);
        NeoForge.EVENT_BUS.addListener(PortProject::protectPlace);
        NeoForge.EVENT_BUS.addListener(PortProject::protectExplosion);
        NeoForge.EVENT_BUS.addListener(PortProject::protectPiston);
        NeoForge.EVENT_BUS.register(PortSites.class);
        NeoForge.EVENT_BUS.addListener(PortMarketMerchants::keepAtCounter);
        NeoForge.EVENT_BUS.addListener(PortMarketMerchants::trade);
        NeoForge.EVENT_BUS.addListener(PortOrdersStalls::onTrade);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        var dispatcher = event.getDispatcher();
        PortSites.register(dispatcher);
        PortProject.register(dispatcher);
        dispatcher.register(Commands.literal("hub").requires(s -> s.getEntity() instanceof ServerPlayer)
            .executes(c -> show(c.getSource().getPlayerOrException(), true)));
        dispatcher.register(Commands.literal(MARKET).requires(s -> s.getEntity() instanceof ServerPlayer)
            .executes(c -> show(c.getSource().getPlayerOrException(), true))
            .then(Commands.literal("refresh").executes(c -> refresh(c.getSource().getPlayerOrException())))
            .then(Commands.literal("stall")
                .then(Commands.argument("number", IntegerArgumentType.integer(1, 2))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_UNIT_COUNT))
                        .then(Commands.argument("price", LongArgumentType.longArg(1, MAX_ORDER_PRICE)).executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            ItemStack sample = player.getMainHandItem();
                            if (sample.isEmpty()) return message(player, "hold_sample");
                            return result(player, PortOrdersStalls.install(player, IntegerArgumentType.getInteger(c, "number"),
                                sample.getItem(), IntegerArgumentType.getInteger(c, "count"), LongArgumentType.getLong(c, "price")));
                        })))))
            .then(PortMarketCatalog.commands())
            .then(PortMarketCatalog.supplyCommands())
            .then(PortMarketPrivileges.commands())
            .then(Commands.literal("order")
                .then(place(false))
                .then(place(true))
                .then(orderAction("deliver", true, PortOrders::deliver))
                .then(orderAction("collect", true, PortOrders::collect))
                .then(orderAction("cancel", false, PortOrders::cancel))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> place(boolean port) {
        return Commands.literal(port ? "fund" : "place")
            .requires(source -> !port || source.hasPermission(4))
            .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_UNIT_COUNT))
                .then(Commands.argument("price", LongArgumentType.longArg(1, MAX_ORDER_PRICE)).executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    ItemStack sample = player.getMainHandItem();
                    if (sample.isEmpty()) return message(player, "hold_sample");
                    int count = IntegerArgumentType.getInteger(context, "count");
                    long price = LongArgumentType.getLong(context, "price");
                    return result(player, port ? PortOrders.placePort(player, sample.getItem(), count, price)
                        : PortOrders.place(player, sample.getItem(), count, price));
                })));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> orderAction(String name, boolean atMarket,
            BiFunction<ServerPlayer, UUID, PortOrders.Action> action) {
        return Commands.literal(name).then(Commands.argument("id", UuidArgument.uuid()).executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            if (atMarket && !PortSites.nearPlaza(player)) return result(player, new PortOrders.Action(false, "come_to_plaza"));
            var outcome = action.apply(player, UuidArgument.getUuid(context, "id"));
            if (outcome.success() && name.equals("deliver") && PortOrders.hasPortDelivery(player)) {
                PortProgress.completed(player, "market_delivery");
            }
            return result(player, outcome);
        }));
    }

    private static int result(ServerPlayer player, PortOrders.Action outcome) {
        Component feedback = label("reply." + outcome.reason().toLowerCase(Locale.ROOT));
        player.sendSystemMessage(feedback);
        show(player, false, feedback);
        return outcome.success() ? 1 : 0;
    }

    private static int message(ServerPlayer player, String key) {
        player.sendSystemMessage(label("reply." + key));
        return 0;
    }

    private static int refresh(ServerPlayer player) {
        int tick = player.tickCount;
        Integer last = LAST_REFRESH.get(player);
        if (last != null && tick >= last && tick - last < 18) return 0;
        LAST_REFRESH.put(player, tick);
        if (PortMarketCatalog.refresh(player)) return 1;
        return show(player, false);
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PortOrders.onLogin(player);
        PortMarketNetwork.send(player, new PortMarketView(false, 0, List.of(), null));
        if (PortSites.plaza(player.server).isPresent() && !PortProgress.done(player, "market_visit")) {
            player.sendSystemMessage(label("welcome").copy().append(" ").append(label("title").copy().withStyle(style ->
                style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/hub")))));
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            if (PortSites.nearPlaza(player)) PortProgress.completed(player, "market_visit");
            if (!PortProgress.done(player, "market_delivery") && PortOrders.hasPortDelivery(player)) {
                PortProgress.completed(player, "market_delivery");
            }
        }
    }

    static int show(ServerPlayer player, boolean open) {
        if (open) PortMarketCatalog.clear(player);
        return show(player, open, null);
    }

    private static int show(ServerPlayer player, boolean open, Component feedback) {
        if (!open && !PortMarketNetwork.connected(player)) return 0;
        List<Row> rows = new ArrayList<>();
        PortMarketCatalog.appendDirectory(player, rows);
        var plaza = PortSites.plaza(player.server).map(pos -> new Waypoint(Level.OVERWORLD.location(), pos)).orElse(null);
        for (var destination : PortSites.destinations(player)) {
            String owner = destination.ownerName();
            Component detail = owner.isBlank() ? label("plaza.info") : label("shop.owner", owner);
            if (!destination.description().isBlank()) detail = detail.copy().append(" · ").append(destination.description());
            rows.add(new Row(Section.PLACES, Component.literal(destination.name()),
                detail,
                List.of(new Action(label("travel"), "warp " + destination.id())),
                new Waypoint(Level.OVERWORLD.location(), destination.pos())));
            if (!owner.isBlank()) {
                for (var stock : PortOrdersStalls.summariesNear(destination.pos(), owner)) {
                    rows.add(new Row(Section.PLACES, Component.literal(destination.name()), stock, List.of(),
                        new Waypoint(Level.OVERWORLD.location(), destination.pos())));
                }
            }
        }
        for (int number = 1; plaza != null && number <= 2; number++) {
            var booth = PortSites.booth(player.server, number).orElse(null);
            if (booth == null) continue;
            var target = new Waypoint(Level.OVERWORLD.location(), booth);
            for (var stock : PortOrdersStalls.summaries(player, booth)) {
                rows.add(new Row(Section.PLACES, label("shop.booth." + number), stock, List.of(), target));
            }
        }
        for (var offer : PortOrders.offers(player)) {
            boolean own = offer.buyer().equals(player.getUUID());
            String state = offer.state().toLowerCase(Locale.ROOT);
            List<Action> actions = switch (state) {
                case "open" -> List.of(new Action(label(own ? "cancel" : "deliver"),
                    MARKET + " order " + (own ? "cancel " : "deliver ") + offer.id()));
                case "delivered" -> own ? List.of(new Action(label("collect"), MARKET + " order collect " + offer.id())) : List.of();
                default -> List.of();
            };
            var item = BuiltInRegistries.ITEM.get(offer.item()).getDescription();
            int have = own ? 0 : player.getInventory().countItem(BuiltInRegistries.ITEM.get(offer.item()));
            var title = state.equals("open") && !own ? label("order.progress", item, Math.min(have, offer.count()), offer.count())
                : label("order.item", item, offer.count());
            rows.add(new Row(Section.ORDERS, title,
                label("order.detail", offer.price(), label("order." + (own ? "own_" : "") + state),
                    label(offer.port() ? "order.port" : "order.player")), actions, plaza));
        }
        appendProject(player, rows);
        long balance = PortOrders.balance(player);
        if (PortMarketNetwork.connected(player)) {
            PortMarketNetwork.send(player, new PortMarketView(open, balance, rows.stream().limit(512).toList(), feedback));
        } else if (open) {
            player.sendSystemMessage(label("balance", balance));
            for (Row row : rows) {
                var line = row.title().copy().append(" — ").append(row.detail());
                for (Action action : row.actions()) {
                    line.append("  ").append(action.label().copy().withStyle(style ->
                        style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + action.command()))));
                }
                player.sendSystemMessage(line);
            }
        }
        return 1;
    }

    private static void appendProject(ServerPlayer player, List<Row> rows) {
        var project = PortProject.snapshot(player);
        if (project.stage() < 0) return;
        var dimension = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("interstice", "islands_v6");
        var site = new Waypoint(dimension, project.site());
        rows.add(new Row(Section.PROJECT, label("project.title"),
            label("project.stage." + project.stage(), project.delivered(), project.required(), project.fuel()),
            List.of(new Action(label("project.status"), MARKET + " project status")), site));
        if (project.stage() == 2 && project.source() != null) {
            rows.add(new Row(Section.PROJECT, label("project.freight"),
                label(project.freightInTransit() ? "project.in_transit" : "project.load_at_anchor"),
                List.of(), project.freightInTransit() ? site : new Waypoint(dimension, project.source())));
        }
    }

    public static Component label(String key, Object... args) {
        return Component.translatable(ID + "." + key, args);
    }
}
