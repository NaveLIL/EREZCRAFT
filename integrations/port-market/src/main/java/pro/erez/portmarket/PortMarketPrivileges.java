package pro.erez.portmarket;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static pro.erez.portmarket.PortMarketCatalog.action;
import static pro.erez.portmarket.PortMarketCatalog.bundleNames;
import static pro.erez.portmarket.PortMarketCatalog.row;
import static pro.erez.portmarket.PortMarketCatalog.text;
import static pro.erez.portmarket.PortMarketCatalogData.STEPS;
import static pro.erez.portmarket.PortMarketCatalogData.kits;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.level.ServerPlayer;
import pro.erez.portmarket.PortMarketCatalogData.Tier;
import pro.erez.portmarket.PortMarketCatalogLedger.Kind;
import pro.erez.portmarket.PortMarketCatalogLedger.Pending;
import pro.erez.portmarket.PortMarketView.Action;
import pro.erez.portmarket.PortMarketView.Row;

final class PortMarketPrivileges {
    static final String PAGE = "privileges";
    static final String COMMAND = "erezmarket " + PAGE;
    private static final String TIER = "Tier";
    private static final String EXPIRES = "ExpiresAt";
    private static final String RAFFLE = "Raffle";
    private static final String ENTRANTS = "Entrants";
    private static final int RAFFLE_DAYS = 7;
    private static final int MAX_ENTRANTS = 256;
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneOffset.UTC);

    private PortMarketPrivileges() {}

    static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return literal(PAGE).executes(ctx -> PortMarketCatalog.show(ctx.getSource().getPlayerOrException(), PAGE))
            .then(literal("buy").then(argument("tier", StringArgumentType.word())
                .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                    kits().tiers().stream().map(Tier::id), builder))
                .executes(ctx -> buy(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "tier")))))
            .then(literal("daily").executes(ctx -> claim(ctx.getSource().getPlayerOrException(), false)))
            .then(literal("weekly").executes(ctx -> claim(ctx.getSource().getPlayerOrException(), true)))
            .then(literal("join").executes(ctx -> join(ctx.getSource().getPlayerOrException())));
    }

    static LiteralArgumentBuilder<CommandSourceStack> raffleCommands() {
        return literal("raffle")
            .then(literal("open").then(argument("tier", StringArgumentType.word())
                .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                    kits().tiers().stream().map(Tier::id), builder))
                .then(argument("minutes", IntegerArgumentType.integer(1, 60)).executes(ctx -> open(
                    ctx.getSource(), StringArgumentType.getString(ctx, "tier"), IntegerArgumentType.getInteger(ctx, "minutes"))))))
            .then(literal("draw").executes(ctx -> draw(ctx.getSource())))
            .then(literal("cancel").executes(ctx -> cancel(ctx.getSource())));
    }

    private static int buy(ServerPlayer player, String id) {
        if (!PortMarketCatalog.available(player)) return feedback(player, "Покупка доступна в выживании. Закрой контейнеры.", false);
        var tier = kits().tier(id);
        if (tier == null) return feedback(player, "Такого статуса нет.", false);
        var ledger = PortMarketCatalog.readyForAction(player, PAGE);
        if (ledger == null) return 0;
        var personal = PortMarketCatalogLedger.player(ledger, player.getUUID());
        if (PortMarketCatalogLedger.step(personal) < tier.minLevel() * STEPS) {
            return feedback(player, "Сначала закончи " + tier.minLevel() + "-й уровень поставок.", false);
        }
        long now = System.currentTimeMillis();
        var current = active(personal, now);
        if (current != null && kits().rank(current) > kits().rank(tier)) {
            return feedback(player, "У тебя уже действует более высокий статус.", false);
        }
        if (PortOrders.balance(player) < tier.price()) return feedback(player, "На счёте не хватает шекелей.", false);
        long treasury = PortMarketCatalogLedger.treasury(ledger);
        if (treasury > PortMarketCatalogLedger.MAX_TREASURY - tier.price()) return feedback(player, "Казна заполнена.", false);
        grant(ledger, player.getUUID(), personal, tier, now, tier.days());
        boolean success = PortMarketCatalogLedger.fund(player, ledger, tier.price());
        return feedback(player, success ? "Статус «" + tier.name() + "» оформлен на " + tier.days() + " дней."
            : "Покупку не удалось записать. Повтори позже.", success);
    }

    private static int claim(ServerPlayer player, boolean weekly) {
        if (!PortMarketCatalog.available(player)) return feedback(player, "Наборы выдаются в выживании. Закрой контейнеры.", false);
        var ledger = PortMarketCatalog.readyForAction(player, PAGE);
        if (ledger == null) return 0;
        var personal = PortMarketCatalogLedger.player(ledger, player.getUUID());
        var tier = active(personal, System.currentTimeMillis());
        if (tier == null && weekly) return feedback(player, "Недельный набор доступен с активным статусом.", false);
        if (tier == null && PortMarketCatalogLedger.step(personal) < STEPS) {
            return feedback(player, "Бесплатный набор откроется после первого уровня поставок.", false);
        }
        long period = PortMarketCatalogLedger.period(PortMarketCatalogLedger.day(ledger, personal), weekly);
        if (PortMarketCatalogLedger.kitClaimed(personal, period, weekly)) {
            return feedback(player, weekly ? "Набор уже получен. Следующий в понедельник в 00:00 UTC."
                : "Набор уже получен. Следующий в 00:00 UTC.", false);
        }
        var lots = tier == null ? kits().freeDaily() : weekly ? tier.weekly() : tier.daily();
        if (!PortMarketCatalog.available(lots)) return feedback(player, "Проверь наличие нужных модов в сборке.", false);
        var inventory = PortOrdersInventory.prepareReward(player, lots);
        if (inventory == null) return feedback(player, "Освободи место для всего набора.", false);
        var pending = new Pending(weekly ? Kind.WEEKLY_KIT : Kind.DAILY_KIT, UUID.randomUUID(), 0, "", 0, period);
        return PortMarketCatalog.finish(player, PAGE, PortMarketCatalogLedger.run(player, ledger, pending, inventory),
            weekly ? "Недельный набор получен." : "Дневной набор получен.");
    }

    private static Tier active(CompoundTag personal, long now) {
        return personal.getLong(EXPIRES) > now ? kits().tier(personal.getString(TIER)) : null;
    }

    private static void grant(PortOrdersLedger ledger, UUID id, CompoundTag personal, Tier tier, long now, int days) {
        var current = active(personal, now);
        var granted = current != null && kits().rank(current) > kits().rank(tier) ? current : tier;
        long basis = current == granted ? personal.getLong(EXPIRES) : now;
        personal.putString(TIER, granted.id());
        personal.putLong(EXPIRES, Math.addExact(basis, Duration.ofDays(days).toMillis()));
        PortMarketCatalogLedger.store(ledger, id, personal);
    }

    private static int open(CommandSourceStack source, String id, int minutes) {
        var tier = kits().tier(id);
        if (tier == null) return error(source, "Такого статуса нет.");
        var ledger = PortOrders.ledger(source.getServer());
        if (ledger.catalog.contains(RAFFLE, Tag.TAG_COMPOUND)) return error(source, "Сначала заверши предыдущий розыгрыш.");
        var raffle = new CompoundTag();
        raffle.putString(TIER, id);
        raffle.putLong(EXPIRES, System.currentTimeMillis() + Duration.ofMinutes(minutes).toMillis());
        raffle.put(ENTRANTS, new ListTag());
        ledger.catalog.put(RAFFLE, raffle);
        if (!PortOrders.commit(source.getServer(), ledger, null, 0)) return error(source, "Розыгрыш не сохранён.");
        var join = text("Записаться").withStyle(style -> style.withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + COMMAND + " join")));
        source.getServer().getPlayerList().broadcastSystemMessage(text("На площади разыгрываем «" + tier.name()
            + "» на " + RAFFLE_DAYS + " дней. Запись открыта " + minutes + " мин. Участие бесплатное. ").append(join), false);
        return 1;
    }

    private static int join(ServerPlayer player) {
        if (!PortSites.nearPlaza(player)) return feedback(player, "Запись на розыгрыш открыта на площади порта.", false);
        if (player.isSpectator()) return feedback(player, "Выйди из режима наблюдения для участия.", false);
        var ledger = PortMarketCatalog.readyForAction(player, PAGE);
        if (ledger == null) return 0;
        var raffle = ledger.catalog.getCompound(RAFFLE);
        if (raffle.getLong(EXPIRES) <= System.currentTimeMillis()) return feedback(player, "Запись на розыгрыш закрыта.", false);
        var entrants = raffle.getList(ENTRANTS, Tag.TAG_INT_ARRAY);
        var actor = NbtUtils.createUUID(player.getUUID());
        if (entrants.contains(actor)) return feedback(player, "Ты уже участвуешь.", false);
        if (entrants.size() >= MAX_ENTRANTS) return feedback(player, "Все места заняты.", false);
        entrants.add(actor);
        raffle.put(ENTRANTS, entrants);
        boolean success = PortOrders.commit(player.server, ledger, null, 0);
        return feedback(player, success ? "Ты в списке участников." : "Запись не сохранилась. Повтори позже.", success);
    }

    private static int draw(CommandSourceStack source) {
        var ledger = PortOrders.ledger(source.getServer());
        var raffle = ledger.catalog.getCompound(RAFFLE);
        var tier = kits().tier(raffle.getString(TIER));
        var entrants = raffle.getList(ENTRANTS, Tag.TAG_INT_ARRAY);
        if (tier == null || entrants.isEmpty()) return error(source, "У розыгрыша пока нет участников.");
        UUID winner = NbtUtils.loadUUID(entrants.get(ThreadLocalRandom.current().nextInt(entrants.size())));
        var personal = PortMarketCatalogLedger.player(ledger, winner);
        grant(ledger, winner, personal, tier, System.currentTimeMillis(), RAFFLE_DAYS);
        ledger.catalog.remove(RAFFLE);
        if (!PortOrders.commit(source.getServer(), ledger, null, 0)) return error(source, "Результаты не сохранены.");
        String name = source.getServer().getProfileCache().get(winner).map(profile -> profile.getName()).orElse("участник");
        var effective = kits().tier(personal.getString(TIER));
        source.getServer().getPlayerList().broadcastSystemMessage(text("Розыгрыш порта выиграл " + name
            + ". Начислено " + RAFFLE_DAYS + " дней статуса «" + effective.name() + "»."), false);
        return 1;
    }

    private static int cancel(CommandSourceStack source) {
        var ledger = PortOrders.ledger(source.getServer());
        if (!ledger.catalog.contains(RAFFLE, Tag.TAG_COMPOUND)) return error(source, "Активного розыгрыша нет.");
        ledger.catalog.remove(RAFFLE);
        if (!PortOrders.commit(source.getServer(), ledger, null, 0)) return error(source, "Отмена не сохранилась.");
        source.getServer().getPlayerList().broadcastSystemMessage(text("Розыгрыш порта отменён."), false);
        return 1;
    }

    private static int error(CommandSourceStack source, String message) {
        source.sendFailure(text(message));
        return 0;
    }

    private static int feedback(ServerPlayer player, String message, boolean success) {
        return PortMarketCatalog.feedback(player, PAGE, message, success);
    }

    static void render(ServerPlayer player, PortOrdersLedger ledger, CompoundTag personal, List<Row> rows) {
        long now = System.currentTimeMillis();
        var tier = active(personal, now);
        int completed = PortMarketCatalogLedger.step(personal) / STEPS;
        long day = PortMarketCatalogLedger.day(ledger, personal);
        rows.add(row(text("Статусы порта"), text(tier == null ? "Можно купить за шекели со счёта или выиграть на площади."
            : tier.name() + " действует до " + UTC.format(Instant.ofEpochMilli(personal.getLong(EXPIRES))) + " UTC."),
            List.of(action("Поставки", "erezmarket supplies"), action("Сервер", "hub")), null));
        addKitRow(rows, personal, day, tier, completed, false);
        addKitRow(rows, personal, day, tier, completed, true);
        for (var offer : kits().tiers()) {
            var description = text(offer.price() + " ₪ за " + offer.days() + " дней · после уровня поставок " + offer.minLevel());
            description.append("\nКаждый день · ").append(bundleNames(offer.daily()));
            description.append("\nРаз в неделю · ").append(bundleNames(offer.weekly()));
            boolean canBuy = completed >= offer.minLevel() && (tier == null || kits().rank(offer) >= kits().rank(tier));
            rows.add(row(text(offer.name()), description, canBuy
                ? List.of(action(offer == tier ? "Продлить" : "Купить", COMMAND + " buy " + offer.id())) : List.of(), null));
        }
        var raffle = ledger.catalog.getCompound(RAFFLE);
        var prize = kits().tier(raffle.getString(TIER));
        if (prize != null) {
            var entrants = raffle.getList(ENTRANTS, Tag.TAG_INT_ARRAY);
            boolean joined = entrants.contains(NbtUtils.createUUID(player.getUUID()));
            boolean open = raffle.getLong(EXPIRES) > now && entrants.size() < MAX_ENTRANTS;
            String status = joined ? "Ты участвуешь" : open ? "Бесплатная запись на площади до "
                + UTC.format(Instant.ofEpochMilli(raffle.getLong(EXPIRES))) + " UTC" : "Запись закрыта";
            rows.add(row(text("Розыгрыш · " + prize.name() + " на " + RAFFLE_DAYS + " дней"),
                text(status + " · участников " + entrants.size()), open && !joined && PortSites.nearPlaza(player)
                    ? List.of(action("Участвовать", COMMAND + " join")) : List.of(), null));
        }
    }

    private static void addKitRow(List<Row> rows, CompoundTag personal, long day, Tier tier, int completed, boolean weekly) {
        boolean claimed = PortMarketCatalogLedger.kitClaimed(personal, PortMarketCatalogLedger.period(day, weekly), weekly);
        boolean eligible = tier != null || (!weekly && completed >= 1);
        String detail = claimed ? (weekly ? "Следующий в понедельник в 00:00 UTC" : "Следующий в 00:00 UTC")
            : eligible ? "Готов к получению" : weekly ? "Требуется активный статус" : "Откроется после первого уровня поставок";
        var label = text(detail);
        if (tier != null || !weekly) {
            var lots = tier == null ? kits().freeDaily() : weekly ? tier.weekly() : tier.daily();
            label.append("\n").append(bundleNames(lots));
        }
        List<Action> actions = eligible && !claimed ? List.of(action("Забрать", COMMAND + (weekly ? " weekly" : " daily"))) : List.of();
        rows.add(row(text(weekly ? "Недельный набор" : "Дневной набор"), label, actions, null));
    }
}
