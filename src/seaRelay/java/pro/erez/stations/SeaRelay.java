package pro.erez.stations;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@Mod(SeaRelay.ID)
@EventBusSubscriber(modid = SeaRelay.ID)
public final class SeaRelay {
    public static final String ID = "erez_sea_relay";
    private static final ResourceLocation V6 = ResourceLocation.parse("interstice:islands_v6");
    private static final ResourceLocation SKAT_SEAT = ResourceLocation.parse("interstice:skat_seat");
    private static final ResourceLocation TEMPLATE = ResourceLocation.parse("interstice:sea_relay/first_pump");
    private static final Vec3i SIZE = new Vec3i(15, 10, 19);
    private static final int SEA_LEVEL = 35;
    private static final BlockPos CONSOLE = new BlockPos(7, 2, 12);
    private static final BlockPos PISTON = new BlockPos(7, 2, 14);
    private static final BlockPos POWER = new BlockPos(6, 2, 14);
    private static final List<BlockPos> LAMPS = List.of(new BlockPos(5, 5, 10),
            new BlockPos(9, 5, 10), new BlockPos(7, 7, 15));
    private static final List<BlockPos> GATE = gatePositions();
    private static final String[] DIRECTIONS = {"С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ"};

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezstation")
                .then(Commands.literal("signal").executes(context -> signal(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("install").requires(source -> source.hasPermission(4))
                        .then(Commands.argument("origin", BlockPosArgument.blockPos())
                                .executes(context -> install(context.getSource(), BlockPosArgument.getBlockPos(context, "origin"))))));
    }

    private static int install(CommandSourceStack source, BlockPos origin) {
        ServerLevel level = source.getLevel();
        if (!inRealm(level)) return fail(source, "Насосную можно поставить в Междуморье V6.");
        StationData station = StationData.get(level);
        if (station.origin != null) return fail(source, "Насосная НС-01 уже установлена.");
        if (origin.getY() != SEA_LEVEL || (origin.getX() & 15) != 0 || (origin.getZ() & 15) != 0) {
            return fail(source, "Нужна площадка на Y=35. X и Z должны быть кратны 16, чтобы механизмы стояли в одном чанке.");
        }

        BlockPos far = origin.offset(SIZE.offset(-1, -1, -1));
        if (!level.getWorldBorder().isWithinBounds(origin) || !level.getWorldBorder().isWithinBounds(far)
                || !level.hasChunksAt(origin, far)) {
            return fail(source, "Нужны загруженные чанки для всей насосной в границах мира.");
        }
        for (BlockPos pos : BlockPos.betweenClosed(origin, far)) {
            if (!level.isEmptyBlock(pos)) return fail(source, "Место занято у " + pos.toShortString() + ". Нужна свободная площадка 15×10×19.");
        }

        var template = level.getStructureManager().get(TEMPLATE).orElse(null);
        if (template == null || !template.getSize().equals(SIZE)) return fail(source, "Шаблон насосной недоступен.");
        var settings = new StructurePlaceSettings().setIgnoreEntities(true).addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
        if (!template.placeInWorld(level, origin, origin, settings, level.random, Block.UPDATE_ALL)) {
            return fail(source, "Насосную не удалось установить.");
        }
        station.origin = origin.immutable();
        station.setDirty();
        source.sendSuccess(() -> Component.literal("Насосная НС-01 установлена. Подход с севера. /erezstation signal"), false);
        return 1;
    }

    private static int signal(CommandSourceStack source) {
        if (!inRealm(source.getLevel())) return fail(source, "Сигнал насосной слышен в Междуморье V6.");
        StationData station = StationData.get(source.getLevel());
        if (station.origin == null) return fail(source, "Станция не отвечает. Маяк ещё не установлен.");
        source.sendSuccess(() -> bearing(station, source.getPosition().x, source.getPosition().z), false);
        return 1;
    }

    @SubscribeEvent
    public static void bridgeBearing(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || !player.getMainHandItem().is(Items.COMPASS) || !inRealm(player.serverLevel())
                || player.getVehicle() == null || !SKAT_SEAT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(player.getVehicle().getType()))) {
            return;
        }
        StationData station = StationData.get(player.serverLevel());
        if (station.origin != null) player.displayClientMessage(bearing(station, player.getX(), player.getZ()), true);
    }

    private static Component bearing(StationData station, double x, double z) {
        double dx = station.origin.getX() + 7.5 - x;
        double dz = station.origin.getZ() + 0.5 - z;
        String name = station.online ? "НС-01 · причал открыт" : "…НС-01 · нижнее море…";
        if (Math.hypot(dx, dz) < 5) return Component.literal(name + " · причал рядом");
        int degrees = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz))), 360);
        return Component.literal(name + " · " + DIRECTIONS[((degrees + 22) / 45) % 8] + " " + degrees + "°");
    }

    private static int status(CommandSourceStack source) {
        if (!inRealm(source.getLevel())) return fail(source, "Насосная находится в Междуморье V6.");
        StationData station = StationData.get(source.getLevel());
        if (station.origin == null) return fail(source, "Насосная НС-01 ещё не установлена.");
        source.sendSuccess(() -> Component.literal(station.online
                ? "НС-01 на связи. Причал открыт. В журнале маяка — обрывок сигнала с верхнего моря."
                : "НС-01 не работает. Возьмите поршень и блок красного камня, подойдите к рычагу в машинном отделении."), false);
        return 1;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useConsole(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !inRealm(player.serverLevel())) return;
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        if (!level.getBlockState(pos).is(Blocks.LEVER)) return;
        StationData station = StationData.get(level);
        if (station.origin == null || !pos.equals(station.origin.offset(CONSOLE))) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (event.getHand() == InteractionHand.MAIN_HAND && !player.isSpectator() && level.mayInteract(player, pos)) {
            repair(level, player, station);
        }
    }

    private static void repair(ServerLevel level, ServerPlayer player, StationData station) {
        if (station.online) {
            tell(player, "НС-01 работает. Причал открыт. Маяк слышит сигнал с верхнего моря.");
            return;
        }
        BlockPos origin = station.origin;
        BlockPos piston = origin.offset(PISTON);
        BlockPos power = origin.offset(POWER);
        var held = player.getMainHandItem();
        if (level.isEmptyBlock(piston)) {
            if (!held.is(Items.PISTON)) {
                tell(player, "У насоса отсутствует привод. Нажмите на рычаг с поршнем в руке.");
                return;
            }
            if (!level.isEmptyBlock(piston.south()) || !level.isEmptyBlock(power)
                    || !level.setBlockAndUpdate(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.SOUTH))) {
                tell(player, "Освободите гнездо привода и место для его хода.");
                return;
            }
            held.consume(1, player);
            tell(player, "Привод установлен. Подайте питание блоком красного камня через тот же рычаг.");
            return;
        }
        if (!held.is(Items.REDSTONE_BLOCK)) {
            tell(player, "Для пуска насоса нужен блок красного камня в руке.");
            return;
        }
        var state = level.getBlockState(piston);
        if (!state.is(Blocks.PISTON) || state.getValue(PistonBaseBlock.FACING) != Direction.SOUTH
                || !level.isEmptyBlock(piston.south()) || !level.isEmptyBlock(power) || !mechanismsClear(level, origin)) {
            tell(player, "Пуск заблокирован. Проверьте гнездо питания, привод, створку и места над лампами.");
            return;
        }
        if (!level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState())) return;
        held.consume(1, player);
        for (BlockPos lamp : LAMPS) level.setBlockAndUpdate(origin.offset(lamp).above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        for (BlockPos gate : GATE) {
            BlockPos pos = origin.offset(gate);
            if (level.getBlockState(pos).is(Blocks.IRON_BARS)) level.removeBlock(pos, false);
        }
        station.online = true;
        station.setDirty();
        level.playSound(null, origin.offset(CONSOLE), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, 0.7F);
        tell(player, "Насос запущен. Ворота открыты. НС-01 снова на связи.");
    }

    private static boolean mechanismsClear(ServerLevel level, BlockPos origin) {
        for (BlockPos offset : LAMPS) {
            BlockPos lamp = origin.offset(offset);
            if (!level.getBlockState(lamp).is(Blocks.REDSTONE_LAMP) || !level.isEmptyBlock(lamp.above())) return false;
        }
        for (BlockPos offset : GATE) {
            BlockPos pos = origin.offset(offset);
            if (!level.isEmptyBlock(pos) && !level.getBlockState(pos).is(Blocks.IRON_BARS)) return false;
        }
        return true;
    }

    private static List<BlockPos> gatePositions() {
        List<BlockPos> gate = new ArrayList<>(9);
        for (int y = 2; y <= 4; y++) {
            for (int x = 6; x <= 8; x++) gate.add(new BlockPos(x, y, 4));
        }
        return List.copyOf(gate);
    }

    private static boolean inRealm(ServerLevel level) {
        return V6.equals(level.dimension().location());
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static void tell(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal(message), true);
    }

    private static final class StationData extends SavedData {
        private static final Factory<StationData> FACTORY = new Factory<>(StationData::new, StationData::load);
        private BlockPos origin;
        private boolean online;

        static StationData get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "erez_sea_relay");
        }

        static StationData load(CompoundTag tag, HolderLookup.Provider registries) {
            StationData station = new StationData();
            if (tag.contains("Origin", Tag.TAG_LONG)) station.origin = BlockPos.of(tag.getLong("Origin"));
            station.online = tag.getBoolean("Online");
            return station;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            if (origin != null) tag.putLong("Origin", origin.asLong());
            tag.putBoolean("Online", online);
            return tag;
        }
    }
}
