package pro.erez.portmarket;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static pro.erez.portmarket.PortMarketCatalogData.EXPERT;
import static pro.erez.portmarket.PortMarketCatalogData.GRAND;
import static pro.erez.portmarket.PortMarketCatalogData.LEVELS;
import static pro.erez.portmarket.PortMarketCatalogData.MAIN_ORDERS;
import static pro.erez.portmarket.PortMarketCatalogData.STEPS;
import static pro.erez.portmarket.PortMarketCatalogData.TOTAL_ORDERS;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import pro.erez.portmarket.PortMarketCatalogData.Lot;
import pro.erez.portmarket.PortMarketCatalogLedger.Kind;
import pro.erez.portmarket.PortMarketCatalogLedger.Pending;
import pro.erez.portmarket.PortMarketView.Action;
import pro.erez.portmarket.PortMarketView.Row;
import pro.erez.portmarket.PortMarketView.Section;
import pro.erez.portmarket.PortMarketView.Waypoint;

final class PortMarketCatalog {
    private static final String DIRECTORY = "index";
    private static final String SUPPLIES = "supplies";
    private static final String CATALOG_COMMAND = "erezmarket catalog";
    private static final String SUPPLIES_COMMAND = "erezmarket supplies";
    private static final Map<ServerPlayer, String> PAGES = new WeakHashMap<>();

    private PortMarketCatalog() {}

    static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return literal("catalog").executes(ctx -> show(ctx.getSource().getPlayerOrException(), DIRECTORY))
            .then(literal("vendor").then(argument("id", StringArgumentType.word())
                .executes(ctx -> show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "id")))))
            .then(tradeCommand("buy", false)).then(tradeCommand("sell", true));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tradeCommand(String command, boolean sell) {
        return literal(command).then(argument("vendor", StringArgumentType.word())
            .then(argument("item", ResourceLocationArgument.id()).executes(ctx -> trade(ctx.getSource().getPlayerOrException(),
                StringArgumentType.getString(ctx, "vendor"), ResourceLocationArgument.getId(ctx, "item").toString(), sell))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> supplyCommands() {
        return literal(SUPPLIES).executes(ctx -> show(ctx.getSource().getPlayerOrException(), SUPPLIES))
            .then(literal("deliver").executes(ctx -> supply(ctx.getSource().getPlayerOrException(), 0)))
            .then(literal("claim").then(argument("level", IntegerArgumentType.integer(1, EXPERT))
                .executes(ctx -> supply(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "level")))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> adminCommands() {
        return literal("catalog")
            .then(PortMarketPrivileges.raffleCommands())
            .then(literal("merchants").executes(ctx -> PortMarketCatalogMerchants.install(ctx.getSource())))
            .then(literal("fund").then(argument("amount", LongArgumentType.longArg(1, PortOrdersLedger.MAX_PRICE))
                .executes(ctx -> fund(ctx.getSource().getPlayerOrException(), LongArgumentType.getLong(ctx, "amount")))))
            .then(literal("status").executes(ctx -> {
                long amount = PortMarketCatalogLedger.treasury(PortOrders.ledger(ctx.getSource().getServer()));
                ctx.getSource().sendSuccess(() -> text("Казна выкупа · " + amount + " ₪"), false);
                return 1;
            }));
    }

    private static int fund(ServerPlayer player, long amount) {
        var ledger = PortOrders.ready(player);
        if (ledger == null) return message(player, "Сохраняется предыдущая операция.", false);
        if (PortOrders.balance(player) < amount) return message(player, "На счёте не хватает средств.", false);
        if (PortMarketCatalogLedger.treasury(ledger) > PortMarketCatalogLedger.MAX_TREASURY - amount) {
            return message(player, "Казна заполнена.", false);
        }
        if (!PortMarketCatalogLedger.fund(player, ledger, amount)) return message(player, "Пополнение не сохранено.", false);
        return message(player, "Казна пополнена на " + amount + " ₪ со счёта администратора.", true);
    }

    static void clear(ServerPlayer player) { PAGES.remove(player); }

    static boolean refresh(ServerPlayer player) {
        String page = PAGES.get(player);
        if (page == null) return false;
        if (PortMarketNetwork.connected(player)) render(player, page, false, null);
        return true;
    }

    static void appendDirectory(ServerPlayer player, List<Row> rows) {
        PortSites.plaza(player.server).ifPresent(pos -> {
            var target = new Waypoint(Level.OVERWORLD.location(), pos);
            rows.add(row(text("Торговцы порта"), text("Каталог, цены и выкуп за шекели"),
                List.of(action("Открыть", CATALOG_COMMAND)), target));
            rows.add(row(text("Поставки порту"), text("Семь уровней по пять поставок и главный приз"),
                List.of(action("Открыть", SUPPLIES_COMMAND)), target));
            rows.add(row(text("Статусы порта"), text("Ежедневные и недельные наборы, розыгрыш на площади"),
                List.of(action("Открыть", PortMarketPrivileges.COMMAND)), target));
        });
    }

    static int show(ServerPlayer player, String vendorId) {
        if (!PortSites.canUseMarket(player)) return message(player, PortSites.MARKET_CLOSED, false);
        if (!DIRECTORY.equals(vendorId) && !SUPPLIES.equals(vendorId) && !PortMarketPrivileges.PAGE.equals(vendorId)
            && PortMarketCatalogData.vendor(vendorId) == null) {
            return message(player, "Такого торговца нет.", false);
        }
        PAGES.put(player, vendorId);
        render(player, vendorId, true, null);
        return 1;
    }

    private static int trade(ServerPlayer player, String vendorId, String item, boolean sell) {
        var vendor = PortMarketCatalogData.vendor(vendorId);
        var offer = vendor == null ? null : vendor.offer(item);
        if (offer == null || !PortMarketCatalogData.available(offer.lot()) || sell && offer.buyback() == 0) {
            return message(player, "Эта сделка недоступна.", false);
        }
        if (!PortMarketCatalogMerchants.nearby(player, vendorId)) return feedback(player, vendorId, "Подойди к торговцу.", false);
        if (!available(player)) return feedback(player, vendorId, "Сделки доступны в выживании, закрой контейнеры.", false);
        var ledger = readyForAction(player, vendorId);
        if (ledger == null) return 0;
        var personal = PortMarketCatalogLedger.player(ledger, player.getUUID());
        long day = PortMarketCatalogLedger.day(ledger, personal);
        long price = sell ? offer.buyback() : offer.price();
        if (sell && PortMarketCatalogLedger.buyback(ledger, personal, offer, day) == 0) {
            return feedback(player, vendorId, "Суточная квота выкупа исчерпана. Лимиты обновятся в 00:00 UTC.", false);
        }
        if (!sell && PortMarketCatalogLedger.stock(ledger, offer, day) == 0) {
            return feedback(player, vendorId, "Запас закончился. Новые партии поступят в 00:00 UTC.", false);
        }
        if (sell && PortMarketCatalogLedger.treasury(ledger) < price) {
            return feedback(player, vendorId, "В казне порта пока не хватает денег на партию.", false);
        }
        if (!sell && PortMarketCatalogLedger.step(personal) / STEPS < offer.tier()) {
            return feedback(player, vendorId, "Сначала закончи уровень поставок " + offer.tier() + ".", false);
        }
        if (!sell && PortOrders.balance(player) < price) return feedback(player, vendorId, "На счёте не хватает средств.", false);
        var change = PortOrdersInventory.prepare(player, offer.lot().resolved(), offer.count(), !sell);
        if (change == null) return feedback(player, vendorId, sell ? "Собери всю партию обычных предметов." : "Освободи место в инвентаре.", false);
        var pending = new Pending(sell ? Kind.SELL : Kind.BUY, UUID.randomUUID(), price, item, 0, day);
        var result = PortMarketCatalogLedger.run(player, ledger, pending, change);
        return finish(player, vendorId, result, sell ? "Порт выкупил партию за " + price + " ₪." : "Партия куплена за " + price + " ₪.");
    }

    private static int supply(ServerPlayer player, int gift) {
        if (!PortSites.nearPlaza(player)) return feedback(player, SUPPLIES, "Подойди к рынку.", false);
        if (!available(player)) return feedback(player, SUPPLIES, "Поставки доступны в выживании, закрой контейнеры.", false);
        var ledger = readyForAction(player, SUPPLIES);
        if (ledger == null) return 0;
        var data = PortMarketCatalogLedger.player(ledger, player.getUUID());
        int step = PortMarketCatalogLedger.step(data);
        var campaign = PortMarketCatalogData.campaign();
        if (gift == 0 && step >= TOTAL_ORDERS) return feedback(player, SUPPLIES, "Все поставки приняты.", false);
        if (gift > 0 && (step < requiredOrders(gift) || PortMarketCatalogLedger.claimed(data, gift))) {
            return feedback(player, SUPPLIES, "Эта награда пока недоступна или уже получена.", false);
        }
        List<Lot> lots = gift == 0 ? List.of(campaign.requirement(step).lot()) : campaign.reward(gift);
        if (!available(lots)) return feedback(player, SUPPLIES, "Проверь наличие нужных модов в сборке.", false);
        var change = gift > 0 ? PortOrdersInventory.prepareReward(player, lots)
            : PortOrdersInventory.prepare(player, lots.getFirst().resolved(), lots.getFirst().count(), false);
        if (change == null) return feedback(player, SUPPLIES, gift > 0 ? "Освободи место для награды." : "Собери всю партию обычных предметов.", false);
        var pending = new Pending(gift == 0 ? Kind.DELIVERY : Kind.GIFT, UUID.randomUUID(), 0, "", gift == 0 ? step : gift, 0);
        var result = PortMarketCatalogLedger.run(player, ledger, pending, change);
        String success = gift > 0 ? "Награда получена." : (step + 1) % STEPS == 0 ? "Уровень пройден. Награда доступна." : "Поставка принята.";
        return finish(player, SUPPLIES, result, success);
    }

    static boolean available(ServerPlayer player) {
        return !player.isCreative() && PortOrdersInventory.available(player);
    }

    static boolean available(List<Lot> lots) {
        return lots.stream().allMatch(PortMarketCatalogData::available);
    }

    static PortOrdersLedger readyForAction(ServerPlayer player, String page) {
        if (!PortSites.canUseMarket(player)) {
            message(player, PortSites.MARKET_CLOSED, false);
            return null;
        }
        var ledger = PortOrders.ledger(player.server);
        boolean recovering = PortMarketCatalogLedger.pending(PortMarketCatalogLedger.player(ledger, player.getUUID()));
        if (PortOrders.ready(player, ledger) == null) {
            feedback(player, page, "Сохраняется предыдущая операция.", false);
            return null;
        }
        if (recovering) {
            feedback(player, page, "Предыдущая операция сверена. Проверь счёт и инвентарь перед новой сделкой.", false);
            return null;
        }
        return ledger;
    }

    static int finish(ServerPlayer player, String page, PortOrders.Action result, String success) {
        String notice = result.success() ? success : result.reason().equals("processing")
            ? "Операция сохраняется. Повторная попытка сверит её результат." : "Операцию не удалось сохранить.";
        return feedback(player, page, notice, result.success());
    }

    private static int message(ServerPlayer player, String message, boolean success) {
        player.sendSystemMessage(text(message));
        return success ? 1 : 0;
    }

    static int feedback(ServerPlayer player, String page, String info, boolean success) {
        if (!PortSites.canUseMarket(player)) return message(player, PortSites.MARKET_CLOSED, false);
        PAGES.put(player, page);
        render(player, page, true, text(info));
        return success ? 1 : 0;
    }

    private static void render(ServerPlayer player, String page, boolean open, Component feedback) {
        if (!PortSites.canUseMarket(player)) return;
        var ledger = PortOrders.ledger(player.server);
        var personal = PortMarketCatalogLedger.player(ledger, player.getUUID());
        var rows = new ArrayList<Row>();
        if (DIRECTORY.equals(page)) directory(player, rows);
        else if (SUPPLIES.equals(page)) campaign(player, personal, rows);
        else if (PortMarketPrivileges.PAGE.equals(page)) PortMarketPrivileges.render(player, ledger, personal, rows);
        else vendor(player, page, ledger, personal, rows);
        if (PortMarketNetwork.connected(player)) {
            PortMarketNetwork.send(player, new PortMarketView(open, PortOrders.balance(player), rows, feedback));
        } else if (open) {
            if (feedback != null) player.sendSystemMessage(feedback);
            player.sendSystemMessage(text("Счёт · " + PortOrders.balance(player) + " ₪"));
            for (var row : rows) {
                var line = row.title().copy().append(" · ").append(row.detail());
                for (var action : row.actions()) line.append("  ").append(action.label().copy().withStyle(style -> style.withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + action.command()))));
                player.sendSystemMessage(line);
            }
        }
    }

    private static void directory(ServerPlayer player, List<Row> rows) {
        rows.add(row(text("Поставки порту"), text("35 основных поставок и пять экспертных"),
            List.of(action("Поставки", SUPPLIES_COMMAND), action("Статусы", PortMarketPrivileges.COMMAND), action("Сервер", "hub")), null));
        for (var shop : PortMarketCatalogData.vendors()) {
            var pos = PortMarketCatalogMerchants.position(player.server, shop.id());
            var target = pos == null ? null : new Waypoint(Level.OVERWORLD.location(), pos);
            rows.add(row(text(PortMarketCatalogMerchants.displayName(shop.id())), text(shop.offers().size() + " вариантов в каталоге"),
                List.of(action("Ассортимент", CATALOG_COMMAND + " vendor " + shop.id())), target));
        }
    }

    private static void vendor(ServerPlayer player, String id, PortOrdersLedger ledger, CompoundTag personal, List<Row> rows) {
        var vendor = PortMarketCatalogData.vendor(id);
        if (vendor == null) return;
        boolean near = PortMarketCatalogMerchants.nearby(player, id);
        int completed = PortMarketCatalogLedger.step(personal) / STEPS;
        rows.add(row(text(PortMarketCatalogMerchants.displayName(id)), text(near
                ? "Расчёт со счёта Lightman. Общий запас и квоты обновляются в 00:00 UTC."
                : "Сделки у прилавка. Общий запас и квоты обновляются в 00:00 UTC."),
            List.of(action("Торговцы", CATALOG_COMMAND), action("Поставки", SUPPLIES_COMMAND)), null));
        long day = PortMarketCatalogLedger.day(ledger, personal);
        long treasury = PortMarketCatalogLedger.treasury(ledger);
        for (var offer : vendor.offers()) {
            if (!PortMarketCatalogData.available(offer.lot())) continue;
            int stock = PortMarketCatalogLedger.stock(ledger, offer, day);
            var detail = text(offer.count() + " шт. · покупка " + offer.price() + " ₪ · партий в наличии " + stock);
            List<Action> actions = new ArrayList<>(2);
            if (completed < offer.tier()) detail.append(" · после уровня " + offer.tier());
            else if (near && stock > 0) actions.add(action("Купить", CATALOG_COMMAND + " buy " + id + " " + offer.item()));
            if (offer.buyback() > 0) {
                int remaining = PortMarketCatalogLedger.buyback(ledger, personal, offer, day);
                long payable = Math.min(remaining, treasury / offer.buyback());
                detail.append(" · выкуп " + offer.buyback() + " ₪ за лот · лотов к приёму " + payable);
                if (payable < remaining) detail.append(" · ограничено остатком казны");
                if (near && payable > 0) actions.add(action("Продать", CATALOG_COMMAND + " sell " + id + " " + offer.item()));
            }
            rows.add(row(lotName(offer.lot()), detail, actions, null));
        }
    }

    private static void campaign(ServerPlayer player, CompoundTag personal, List<Row> rows) {
        int step = PortMarketCatalogLedger.step(personal);
        boolean near = PortSites.nearPlaza(player);
        var campaign = PortMarketCatalogData.campaign();
        rows.add(row(text("Поставки порту"), text(Math.min(step, MAIN_ORDERS) + "/" + MAIN_ORDERS + " основных поставок · сдача на рынке"),
            List.of(action("Торговцы", CATALOG_COMMAND), action("Сервер", "hub")), null));
        int active = step / STEPS;
        for (int index = 0; index < LEVELS; index++) {
            var stage = campaign.levels().get(index);
            rewardRow(rows, (index + 1) + " · " + stage.name(), stage.reward(), index + 1, step, personal, near);
            if (index == active) requirements(rows, stage, step, index * STEPS, near);
        }
        rewardRow(rows, "Главный приз", campaign.grandPrize(), GRAND, step, personal, near);
        var expert = campaign.expert();
        rewardRow(rows, expert.name() + " · " + Math.max(0, step - MAIN_ORDERS) + "/" + STEPS, expert.reward(),
            EXPERT, step, personal, near);
        if (active == LEVELS) requirements(rows, expert, step, MAIN_ORDERS, near);
    }

    private static void requirements(List<Row> rows, PortMarketCatalogData.Stage stage, int step, int start, boolean near) {
        for (int offset = 0; offset < STEPS; offset++) {
            int slot = start + offset;
            var task = stage.requirements().get(offset);
            String state = slot < step ? "Сдано" : slot == step ? "Текущая поставка" : "Затем";
            var actions = slot == step && near && PortMarketCatalogData.available(task.lot())
                ? List.of(action("Сдать", SUPPLIES_COMMAND + " deliver")) : List.<Action>of();
            rows.add(row(text((offset + 1) + "/" + STEPS + " · ").append(lotName(task.lot())),
                text(state + " · " + task.hint()), actions, null));
        }
    }

    private static int requiredOrders(int level) {
        return level == EXPERT ? TOTAL_ORDERS : Math.min(level, LEVELS) * STEPS;
    }

    private static void rewardRow(List<Row> rows, String name, List<Lot> gifts, int level, int step, CompoundTag personal, boolean near) {
        boolean claimed = PortMarketCatalogLedger.claimed(personal, level);
        boolean ready = step >= requiredOrders(level);
        String status = claimed ? "Получено" : ready ? "Доступно" : "После завершения";
        var actions = ready && !claimed && near && available(gifts)
            ? List.of(action("Забрать", SUPPLIES_COMMAND + " claim " + level)) : List.<Action>of();
        rows.add(row(text(name), text(status + " · ").append(bundleNames(gifts)), actions, null));
    }

    private static Component lotName(Lot lot) {
        return PortMarketCatalogData.available(lot)
            ? text(lot.count() + " × ").append(lot.resolved().getDescription()) : text(lot.item() + " (предмет отсутствует)");
    }

    static Component bundleNames(List<Lot> lots) {
        var detail = Component.empty();
        for (int index = 0; index < lots.size(); index++) {
            if (index > 0) detail.append(", ");
            detail.append(lotName(lots.get(index)));
        }
        return detail;
    }

    static net.minecraft.network.chat.MutableComponent text(String value) { return Component.literal(value); }
    static Action action(String label, String command) { return new Action(text(label), command); }
    static Row row(Component name, Component detail, List<Action> actions, Waypoint target) {
        return new Row(Section.PLACES, name, detail, actions, target);
    }
}
