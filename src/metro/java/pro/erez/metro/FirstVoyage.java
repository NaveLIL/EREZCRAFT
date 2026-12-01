package pro.erez.metro;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = Metro.ID)
public final class FirstVoyage {
    private static final String KEY = "erez_first_voyage";
    private static final BlockPos DEPARTURE = new BlockPos(22, 26, 54);
    private static final BlockPos COAST = new BlockPos(22, 26, 208);
    private static final List<BlockPos> HOME = List.of(new BlockPos(-189, 69, 464), new BlockPos(-190, 69, 464));
    private static final List<BlockPos> NS01 = List.of(DEPARTURE, DEPARTURE.east(), DEPARTURE.north());
    private static final ResourceLocation FINISHED = id("erez_metro:first_voyage");
    private static final ResourceLocation COIN = id("lightmanscurrency:coin_copper");

    private enum Stage {
        IDLE, OUTBOUND, ASHORE, SAMPLE, INBOUND, DELIVER
    }

    private enum Sample {
        PIER("Проба с причала", "Пристань у воды", VoyageMarkers.PIER, id("interstice:palestone_bricks")),
        QUAY("Проба с набережной", "Верхняя набережная", VoyageMarkers.QUAY, id("interstice:vaultstone_bricks"));

        final String title;
        final String place;
        final BlockPos marker;
        final ResourceLocation stone;

        Sample(String title, String place, BlockPos marker, ResourceLocation stone) {
            this.title = title;
            this.place = place;
            this.marker = marker;
            this.stone = stone;
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("voyage")
                .requires(source -> source.getEntity() instanceof ServerPlayer)
                .executes(context -> status(context.getSource().getPlayerOrException()))
                .then(Commands.literal("depart").executes(context -> depart(context.getSource().getPlayerOrException())))
                .then(Commands.literal("sample").executes(context -> sample(context.getSource().getPlayerOrException())))
                .then(Commands.literal("return").executes(context -> returnHome(context.getSource().getPlayerOrException())))
                .then(Commands.literal("abort").executes(context -> abort(context.getSource().getPlayerOrException())))
                .then(Commands.literal("claim").executes(context -> claim(context.getSource().getPlayerOrException()))));
    }

    static int status(ServerPlayer player) {
        var data = data(player);
        var sample = target(data);
        tell(player, data.getBoolean("FirstPaid") ? "Экспедиции Междуморья" : "Первый рейс на НС-01");
        switch (stage(data)) {
            case IDLE -> {
                tell(player, "Билет бесплатный. Стойка у спавна обычного мира, " + VoyageMarkers.OFFICE.toShortString() + ".");
                tell(player, data.getBoolean("FirstPaid")
                        ? "Сегодняшний заказ · " + sample.title + ". Повторные заказы обновляются в 00:00 UTC."
                        : "На М1 до Маячной, проба с причала и обратный рейс. За первый рейс 32 ₪ и 16 блоков Междуморья.");
                action(player, "Взять билет у стойки", "depart");
            }
            case OUTBOUND -> {
                tell(player, "НС-01 · Нажми кнопку у путей. Если вагон уже здесь, после нажатия есть 5 секунд на посадку. Сядь на сиденье.");
                if (!player.level().dimension().equals(Metro.REGION)) action(player, "Вернуться на НС-01 от стойки", "depart");
            }
            case ASHORE -> {
                tell(player, "Маячная · " + sample.place + " · " + sample.marker.toShortString() + ". Поднимись по лестнице и найди табличку с пробой.");
                action(player, "Взять пробу у таблички", "sample");
            }
            case SAMPLE -> tell(player, "Проба записана в журнале. Спустись к М1, нажми кнопку и сядь в вагон до НС-01.");
            case INBOUND -> action(player, "Вернуться к стойке из зала НС-01", "return");
            case DELIVER -> action(player, "Сдать пробу и забрать награду у стойки", "claim");
        }
        if (near(player, Metro.REGION, DEPARTURE, 9) || near(player, Metro.REGION, COAST, 9)) {
            if (stage(data) != Stage.IDLE && stage(data) != Stage.INBOUND && stage(data) != Stage.DELIVER) {
                action(player, "Прервать рейс и вернуться к стойке", "abort");
            }
        }
        return 1;
    }

    static void arrived(ServerLevel level, UUID train, MetroData.Stop stop) {
        for (ServerPlayer player : level.players()) {
            if (!(player.getVehicle() instanceof CarriageContraptionEntity carriage) || !train.equals(carriage.trainId)) continue;
            CompoundTag data = data(player);
            if (stop == MetroData.Stop.COAST && stage(data) == Stage.OUTBOUND) {
                setStage(data, Stage.ASHORE);
                status(player);
            } else if (stop == MetroData.Stop.NS01 && stage(data) == Stage.SAMPLE) {
                setStage(data, Stage.INBOUND);
                tell(player, "НС-01 · Встань с сиденья и выйди на платформу.");
                action(player, "Вернуться к стойке", "return");
            }
        }
    }

    private static int depart(ServerPlayer player) {
        if (!near(player, Level.OVERWORLD, VoyageMarkers.OFFICE, 7)) return atOffice(player);
        if (!VoyageMarkers.ready(player.server)) return reject(player, "Стойка готовится к открытию. Попробуй позже.");
        var data = data(player);
        Stage previous = stage(data);
        if (previous == Stage.DELIVER || previous == Stage.INBOUND) return status(player);
        long day = today();
        boolean first = !data.getBoolean("FirstPaid");
        if (previous == Stage.IDLE && !first && data.getLong("LastOrderDay") >= day) {
            return reject(player, "Сегодняшний заказ сдан. Новый появится в 00:00 UTC.");
        }

        ServerLevel destination = player.server.getLevel(Metro.REGION);
        if (destination == null || MetroData.get(destination).train() == null) {
            return reject(player, "М1 сейчас недоступна. Билет остался у тебя.");
        }
        if (!travel(player, destination, NS01, 90)) return 0;
        if (previous == Stage.IDLE) {
            Sample target = first || day % 2 == 0 ? Sample.PIER : Sample.QUAY;
            data.putString("Sample", target.name());
            setStage(data, Stage.OUTBOUND);
        }
        if (previous == Stage.SAMPLE || previous == Stage.ASHORE) {
            tell(player, "Билет восстановлен. Сначала езжай на Маячную, затем возвращайся на М1.");
        }
        return status(player);
    }

    static int sample(ServerPlayer player) {
        var data = data(player);
        Sample chosen = target(data);
        if (stage(data) != Stage.ASHORE || !near(player, Metro.REGION, chosen.marker, 3)) {
            return reject(player, "Пробу можно взять у нужной таблички на Маячной после поездки на М1. Маршрут в /voyage.");
        }
        setStage(data, Stage.SAMPLE);
        return status(player);
    }

    static int returnHome(ServerPlayer player) {
        var data = data(player);
        if (stage(data) != Stage.INBOUND) {
            return reject(player, "Для сдачи пробы вернись на М1 до НС-01. Чтобы закончить без награды, используй /voyage abort у платформы.");
        }
        if (player.level().dimension().equals(Level.OVERWORLD)) {
            setStage(data, Stage.DELIVER);
        } else {
            if (!near(player, Metro.REGION, DEPARTURE, 9)) return reject(player, "Вернись на платформу НС-01.");
            if (!travel(player, player.server.overworld(), HOME, 270)) return 0;
            setStage(data, Stage.DELIVER);
        }
        return status(player);
    }

    private static int abort(ServerPlayer player) {
        var data = data(player);
        if (stage(data) == Stage.INBOUND || stage(data) == Stage.DELIVER || stage(data) == Stage.IDLE) return status(player);
        if (!near(player, Metro.REGION, DEPARTURE, 9) && !near(player, Metro.REGION, COAST, 9)) {
            return reject(player, "Прервать рейс можно на платформе НС-01 или Маячной.");
        }
        if (!travel(player, player.server.overworld(), HOME, 270)) return 0;
        setStage(data, Stage.IDLE);
        tell(player, "Ты у стойки. Можно взять новый билет.");
        return 1;
    }

    private static int claim(ServerPlayer player) {
        if (!near(player, Level.OVERWORLD, VoyageMarkers.OFFICE, 7)) return atOffice(player);
        CompoundTag data = data(player);
        if (stage(data) == Stage.INBOUND) setStage(data, Stage.DELIVER);
        if (stage(data) != Stage.DELIVER) return reject(player, "Нет пробы к сдаче. Подробности в /voyage.");
        boolean first = !data.getBoolean("FirstPaid");
        Item coins = BuiltInRegistries.ITEM.get(COIN);
        Item stone = BuiltInRegistries.ITEM.get(target(data).stone);
        var advancement = player.server.getAdvancements().get(FINISHED);
        if (!BuiltInRegistries.ITEM.containsKey(COIN) || !BuiltInRegistries.ITEM.containsKey(target(data).stone)
                || advancement == null) return reject(player, "Награда пока недоступна. Проба сохранилась.");

        var inventory = player.getInventory();
        int firstSlot = inventory.getFreeSlot();
        int secondSlot = firstSlot + 1;
        while (secondSlot < 36 && !inventory.getItem(secondSlot).isEmpty()) secondSlot++;
        if (firstSlot < 0 || secondSlot == 36) return reject(player, "Освободи две ячейки инвентаря. Проба ждёт сдачи.");

        int payout = first ? 32 : 16;
        inventory.setItem(firstSlot, new ItemStack(coins, payout));
        inventory.setItem(secondSlot, new ItemStack(stone, first ? 16 : 8));
        inventory.setChanged();
        data.putBoolean("FirstPaid", true);
        data.putLong("LastOrderDay", today());
        setStage(data, Stage.IDLE);
        player.getAdvancements().award(advancement, "delivered");
        tell(player, "Проба сдана. Получено " + payout + " ₪ монетами и " + (first ? 16 : 8) + " строительных блоков.");
        if (first) tell(player, "Дальше · полевой журнал Междуморья подскажет, как открыть морские маршруты на «Скате». У этой стойки появляются новые заказы.");
        return 1;
    }

    private static boolean travel(ServerPlayer player, ServerLevel level, List<BlockPos> points, float yaw) {
        if (!player.isAlive() || player.isPassenger() || player.isSleeping() || player.isSpectator() || player.isFallFlying()) {
            reject(player, "Для перехода встань на платформу пешком.");
            return false;
        }
        for (BlockPos point : points) {
            if (!level.getWorldBorder().isWithinBounds(point)
                    || !level.getBlockState(point.below()).isFaceSturdy(level, point.below(), net.minecraft.core.Direction.UP)
                    || !level.getFluidState(point).isEmpty() || !level.getFluidState(point.above()).isEmpty()) continue;
            var target = point.getBottomCenter();
            var box = new AABB(target.x - .3, target.y, target.z - .3, target.x + .3, target.y + 1.8, target.z + .3);
            if (!level.noCollision(player, box)) continue;
            if (player.teleportTo(level, target.x, target.y, target.z, Set.of(), yaw, 0) && player.serverLevel() == level) {
                player.resetFallDistance();
                return true;
            }
        }
        reject(player, "Точка прибытия занята. Попробуй через несколько секунд.");
        return false;
    }

    private static boolean near(ServerPlayer player, net.minecraft.resources.ResourceKey<Level> dimension, BlockPos pos, int radius) {
        return player.level().dimension().equals(dimension) && player.distanceToSqr(pos.getCenter()) <= radius * radius;
    }

    private static long today() {
        return LocalDate.now(ZoneOffset.UTC).toEpochDay();
    }

    private static CompoundTag data(ServerPlayer player) {
        var entity = player.getPersistentData();
        var persisted = entity.getCompound(Player.PERSISTED_NBT_TAG);
        var data = persisted.getCompound(KEY);
        persisted.put(KEY, data);
        entity.put(Player.PERSISTED_NBT_TAG, persisted);
        return data;
    }

    private static Stage stage(CompoundTag data) {
        return data.contains("Stage") ? Stage.valueOf(data.getString("Stage")) : Stage.IDLE;
    }

    private static void setStage(CompoundTag data, Stage stage) {
        data.putString("Stage", stage.name());
    }

    private static Sample target(CompoundTag data) {
        if (stage(data) == Stage.IDLE) return data.getBoolean("FirstPaid") && today() % 2 != 0 ? Sample.QUAY : Sample.PIER;
        return Sample.valueOf(data.getString("Sample"));
    }

    private static int atOffice(ServerPlayer player) {
        return reject(player, "Подойди к стойке экспедиций у спавна обычного мира · " + VoyageMarkers.OFFICE.toShortString() + ".");
    }

    private static int reject(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.GOLD));
        return 0;
    }

    private static void tell(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message));
    }

    private static void action(ServerPlayer player, String label, String command) {
        player.sendSystemMessage(Component.literal("[" + label + "]").withStyle(style -> style
                .withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/voyage " + command))));
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.parse(value);
    }
}
