package pro.erez.expedition;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.ship.SkatSeatEntity;

@Mod(ExpeditionPort.ID)
@EventBusSubscriber(modid = ExpeditionPort.ID)
public final class ExpeditionPort {
    static final String ID = "erez_expedition_port";
    static final ResourceKey<Level> REGION = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("interstice:islands_v6"));
    private static final Map<ServerLevel, PortConstruction> CONSTRUCTION = new HashMap<>();
    private static final String[] DIRECTIONS = {"С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ"};

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezexpedition")
                .then(Commands.literal("signal").executes(context -> signal(context.getSource())))
                .then(Commands.literal("route").executes(context -> route(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("build_status").requires(source -> source.hasPermission(4))
                        .executes(context -> buildStatus(context.getSource())))
                .then(Commands.literal("build").requires(source -> source.hasPermission(4))
                        .then(Commands.literal("platform").then(Commands.argument("anchor", BlockPosArgument.blockPos())
                                .executes(context -> build(context.getSource(), ExpeditionData.Site.PLATFORM,
                                        BlockPosArgument.getBlockPos(context, "anchor")))))
                        .then(Commands.literal("terminal").then(Commands.argument("anchor", BlockPosArgument.blockPos())
                                .executes(context -> build(context.getSource(), ExpeditionData.Site.TERMINAL,
                                        BlockPosArgument.getBlockPos(context, "anchor")))))));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().getLevel(REGION);
        if (level == null) return;
        ExpeditionData data = ExpeditionData.get(level);
        if (data.build(ExpeditionData.Site.PLATFORM) != null || data.build(ExpeditionData.Site.TERMINAL) != null) {
            construction(level, data).tick();
        }
        if (!data.ready()) return;
        BlockPos anchor = data.build(ExpeditionData.Site.PLATFORM).origin;
        BlockPos console = anchor.offset(OffshoreArchitecture.RESTORE_CONTROL);
        if (!level.isPositionEntityTicking(console)) return;
        if (data.tick()) {
            level.playSound(null, console, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, .8F, .8F);
        }
        if (level.getGameTime() % 8 == 0) updateSignal(level, data, anchor);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        CONSTRUCTION.remove(event.getServer().getLevel(REGION));
    }

    @SubscribeEvent
    public static void displayBearing(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || !REGION.equals(player.level().dimension()) || !(player.getVehicle() instanceof SkatSeatEntity)
                || !player.getMainHandItem().is(Items.SPYGLASS)) return;
        var data = ExpeditionData.get(player.serverLevel());
        if (data.ready()) player.displayClientMessage(bearing(data, player.position()), true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !REGION.equals(player.level().dimension())
                || player.isSpectator() || event.getHand() != InteractionHand.MAIN_HAND) return;
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        if (!level.getBlockState(pos).is(Blocks.LEVER) || !level.mayInteract(player, pos)
                || !player.canInteractWithBlock(pos, 0)) return;
        ExpeditionData data = ExpeditionData.get(level);
        if (!data.ready()) return;
        BlockPos anchor = data.build(ExpeditionData.Site.PLATFORM).origin;
        boolean restore = pos.equals(anchor.offset(OffshoreArchitecture.RESTORE_CONTROL));
        boolean collect = pos.equals(anchor.offset(OffshoreArchitecture.COLLECT_CONTROL));
        if (!restore && !collect) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (restore) restoreOrStart(player, data, anchor);
        else openOutput(player, data, anchor, pos);
    }

    private static void restoreOrStart(ServerPlayer player, ExpeditionData data, BlockPos anchor) {
        ItemStack held = player.getMainHandItem();
        int repairs = data.repairs();
        String result;
        if (repairs < 2) {
            if (!held.is(repairs == 0 ? Items.REDSTONE_BLOCK : Items.COPPER_BLOCK)) {
                tell(player, repairs == 0 ? "Для запуска питания нужен редстоуновый блок." : "Для замены обмотки нужен медный блок.");
                return;
            }
            data.repair();
            held.consume(1, player);
            result = repairs == 0 ? "Питание подключено. Вставь медный блок." : "Насос восстановлен. Для прогона нужен уголь.";
        } else {
            if (data.remaining() != 0 || !data.stock.isEmpty() || !held.is(Items.COAL)) {
                tell(player, operation(data));
                return;
            }
            if (ExpeditionBerth.authorized(player, anchor) == null) {
                tell(player, "Останови свой «Скат» у восточного трапа добывающей станции.");
                return;
            }
            if (!data.start()) return;
            held.consume(1, player);
            result = "Насос запущен. Проба поступит в приёмный люк.";
        }
        updateSignal(player.serverLevel(), data, anchor);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, .65F, repairs == 2 ? .75F : 1.0F);
        tell(player, result);
    }

    private static void openOutput(ServerPlayer player, ExpeditionData data, BlockPos anchor, BlockPos console) {
        if (data.stock.isEmpty()) {
            tell(player, operation(data));
            return;
        }
        var vessel = ExpeditionBerth.authorized(player, anchor);
        if (vessel == null) {
            tell(player, "Люк открывается для экипажа «Ската» у восточного трапа.");
            return;
        }
        player.openMenu(new SimpleMenuProvider((sync, inventory, ignored) -> new OutputMenu(sync, inventory, data.stock, vessel, anchor, console),
                Component.literal("«Якорь» · приёмный люк")));
    }

    private static void updateSignal(ServerLevel level, ExpeditionData data, BlockPos anchor) {
        boolean running = data.remaining() > 0;
        int phase = (int) (level.getGameTime() / 8 % 2);
        int index = 0;
        for (BlockPos light : OffshoreArchitecture.SIGNAL_LAMPS) {
            BlockPos at = anchor.offset(light);
            if (!level.hasChunkAt(at)) continue;
            var state = level.getBlockState(at);
            if (!state.is(Blocks.REDSTONE_LAMP)) continue;
            boolean on = running ? (index++ & 1) == phase : data.repairs() >= 2 || (data.repairs() == 1 && index++ == 0);
            if (state.getValue(RedstoneLampBlock.LIT) != on) {
                level.setBlock(at, state.setValue(RedstoneLampBlock.LIT, on), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static String operation(ExpeditionData data) {
        if (data.repairs() == 0) return "Питание отключено. Нужен редстоуновый блок.";
        if (data.repairs() == 1) return "Ожидается медный блок для обмотки насоса.";
        if (data.remaining() > 0) return "Идёт добыча. До выхода партии " + ((data.remaining() + 19) / 20) + " с.";
        if (!data.stock.isEmpty()) return "Партия ждёт в приёмном люке.";
        return "Насос готов. Подай уголь с причала.";
    }

    private static int signal(CommandSourceStack source) {
        var data = inRealm(source);
        if (data == null || !data.ready()) return fail(source, "Сигнал добывающей станции пока не слышен.");
        source.sendSuccess(() -> bearing(data, source.getPosition()), false);
        return 1;
    }

    private static int route(CommandSourceStack source) {
        var data = inRealm(source);
        if (data == null || !data.ready()) return fail(source, "Маршрут появится после включения добывающей станции в V6.");
        ok(source, "Карта рейса НС-01 — «Якорь» · точки X/Z");
        ok(source, "22/5 → 22/−28 → 52/−28 → 52/48 → 192/48");
        ok(source, "192/1192 → 223/1192 → 223/1281 · восточный трап");
        return ok(source, "Обратный рейс — по тем же точкам. У трапа останови «Скат».");
    }

    private static Component bearing(ExpeditionData data, Vec3 from) {
        BlockPos berth = data.build(ExpeditionData.Site.PLATFORM).origin.offset(OffshoreArchitecture.SKAT_ORIGIN);
        double dx = berth.getX() + .5 - from.x;
        double dz = berth.getZ() + .5 - from.z;
        int degree = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz))), 360);
        return Component.literal("Маяк «Якорь» · " + DIRECTIONS[((degree + 22) / 45) % 8] + " " + degree + "° · "
                + Math.round(Math.hypot(dx, dz)) + " м · причал с востока");
    }

    private static int status(CommandSourceStack source) {
        var data = inRealm(source);
        if (data == null || !data.ready()) return fail(source, "Добывающая станция доступна в Междуморье V6.");
        return ok(source, "«Якорь» · " + operation(data));
    }

    private static int build(CommandSourceStack source, ExpeditionData.Site site, BlockPos anchor) {
        var data = inRealm(source);
        if (data == null) return fail(source, "Expedition sites belong to Interstice V6");
        try {
            construction(source.getLevel(), data).queue(site, anchor);
            return ok(source, "Expedition build queued: " + site.name().toLowerCase(Locale.ROOT));
        } catch (IllegalStateException rejected) {
            return fail(source, rejected.getMessage());
        }
    }

    private static int buildStatus(CommandSourceStack source) {
        var data = inRealm(source);
        if (data == null) return fail(source, "Expedition sites belong to Interstice V6");
        var running = construction(source.getLevel(), data);
        return ok(source, "platform=" + running.state(ExpeditionData.Site.PLATFORM) + " terminal=" + running.state(ExpeditionData.Site.TERMINAL)
                + " me=" + (running.terminalOnline() ? "online" : "waiting"));
    }

    private static ExpeditionData inRealm(CommandSourceStack source) {
        return REGION.equals(source.getLevel().dimension()) ? ExpeditionData.get(source.getLevel()) : null;
    }

    private static PortConstruction construction(ServerLevel level, ExpeditionData data) {
        return CONSTRUCTION.computeIfAbsent(level, ignored -> new PortConstruction(level, data));
    }

    private static int ok(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static void tell(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal(message), false);
    }

    private static final class OutputMenu extends ChestMenu {
        private final ExpeditionBerth vessel;
        private final BlockPos anchor;
        private final BlockPos console;

        OutputMenu(int sync, Inventory inventory, ExpeditionData.Stock stock, ExpeditionBerth vessel, BlockPos anchor, BlockPos console) {
            super(MenuType.GENERIC_9x1, sync, inventory, stock, 1);
            this.vessel = vessel;
            this.anchor = anchor;
            this.console = console;
        }

        @Override protected Slot addSlot(Slot slot) {
            if (slot.container instanceof ExpeditionData.Stock stock) {
                return super.addSlot(new Slot(stock, slot.getContainerSlot(), slot.x, slot.y) {
                    @Override public boolean mayPlace(ItemStack stack) { return false; }
                });
            }
            return super.addSlot(slot);
        }

        @Override public boolean stillValid(Player player) {
            return player instanceof ServerPlayer serverPlayer && player.canInteractWithBlock(console, 0)
                    && vessel.canCollect(serverPlayer, anchor);
        }
    }
}
