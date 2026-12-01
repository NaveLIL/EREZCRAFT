package pro.erez.metro;

import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

@EventBusSubscriber(modid = Metro.ID)
public final class VoyageMarkers {
    static final BlockPos OFFICE = new BlockPos(-187, 70, 464);
    static final BlockPos PIER = new BlockPos(24, 36, 226);
    static final BlockPos QUAY = new BlockPos(29, 37, 200);
    private static final BlockPos NS01 = new BlockPos(24, 26, 54);
    private static final BlockPos COAST = new BlockPos(21, 26, 208);

    private record Fixture(BlockPos pos, BlockState block, String... text) {}

    private static final List<Fixture> DESK = List.of(
            new Fixture(OFFICE.below(), Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState()),
            new Fixture(OFFICE.below().north(), Blocks.POLISHED_TUFF.defaultBlockState()),
            new Fixture(OFFICE.below().south(), Blocks.POLISHED_TUFF.defaultBlockState()),
            new Fixture(OFFICE.north(), Blocks.LANTERN.defaultBlockState()),
            new Fixture(OFFICE.south(), Blocks.LANTERN.defaultBlockState()),
            marker(OFFICE, 4, "ЭКСПЕДИЦИИ", "Рейс на НС-01", "ПКМ · билет", "/voyage"));

    private static final List<Fixture> STATIONS = List.of(
            marker(NS01, 4, "НС-01 · М1", "Вагон до", "Маячной ←", "ПКМ · маршрут"),
            marker(COAST, 0, "МАЯЧНАЯ · М1", "Пробы наверху", "ПКМ · где искать", "/voyage"),
            marker(PIER, 4, "ПРОБА", "Морской причал", "ПКМ · взять", "/voyage"),
            marker(QUAY, 4, "ПРОБА", "Набережная", "ПКМ · взять", "/voyage"));

    private static Fixture marker(BlockPos pos, int rotation, String... text) {
        return new Fixture(pos, Blocks.WARPED_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation), text);
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("voyageoffice").requires(source -> source.hasPermission(4))
                .then(Commands.literal("status").executes(context -> {
                    var source = context.getSource();
                    String value = ready(source.getServer()) ? "Voyage markers ready" : "Voyage markers missing";
                    source.sendSuccess(() -> Component.literal(value), false);
                    return 1;
                }))
                .then(Commands.literal("install").executes(context -> {
                    var source = context.getSource();
                    var world = source.getServer().getLevel(Metro.REGION);
                    var home = source.getServer().overworld();
                    if (world == null || !MetroData.get(world).built() || !placeable(home, DESK) || !placeable(world, STATIONS)) {
                        source.sendFailure(Component.literal("Voyage marker preflight failed"));
                        return 0;
                    }
                    place(home, DESK);
                    place(world, STATIONS);
                    if (!ready(source.getServer())) {
                        source.sendFailure(Component.literal("Voyage markers incomplete"));
                        return 0;
                    }
                    source.sendSuccess(() -> Component.literal("Voyage markers ready"), true);
                    return 1;
                })));
    }

    static boolean ready(MinecraftServer server) {
        var world = server.getLevel(Metro.REGION);
        return world != null && matches(server.overworld(), DESK) && matches(world, STATIONS);
    }

    private static boolean matches(ServerLevel level, List<Fixture> fixtures) {
        return fixtures.stream().allMatch(f -> level.getBlockState(f.pos).equals(f.block)
                && (f.text.length == 0 || isSigned(level, f)));
    }

    private static boolean isSigned(ServerLevel level, Fixture fixture) {
        return level.getBlockEntity(fixture.pos) instanceof SignBlockEntity sign && sign.isWaxed()
                && sign.getFrontText().getMessage(0, false).getString().equals(fixture.text[0])
                && sign.getFrontText().getMessage(1, false).getString().equals(fixture.text[1]);
    }

    private static boolean placeable(ServerLevel level, List<Fixture> fixtures) {
        for (Fixture fixture : fixtures) {
            var state = level.getBlockState(fixture.pos);
            if (state.equals(fixture.block) && (fixture.text.length == 0 || isSigned(level, fixture))) continue;
            if (!state.isAir()) return false;
            var support = fixture.pos.below();
            if (!level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)
                    && fixtures.stream().noneMatch(other -> other.pos.equals(support) && other.text.length == 0)) return false;
        }
        return true;
    }

    private static void place(ServerLevel level, List<Fixture> fixtures) {
        for (Fixture fixture : fixtures) {
            if (!level.getBlockState(fixture.pos).isAir()) continue;
            level.setBlockAndUpdate(fixture.pos, fixture.block);
            if (fixture.text.length != 0 && level.getBlockEntity(fixture.pos) instanceof SignBlockEntity sign) {
                SignText text = new SignText().setHasGlowingText(true);
                for (int row = 0; row < fixture.text.length; row++) text = text.setMessage(row, Component.literal(fixture.text[row]));
                sign.setText(text, true);
                sign.setText(text, false);
                sign.setWaxed(true);
                sign.setChanged();
                level.sendBlockUpdated(fixture.pos, fixture.block, fixture.block, 3);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void click(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND || !player.canInteractWithBlock(event.getPos(), 0)) return;
        BlockPos point = event.getPos();
        var world = player.serverLevel();
        var fixtures = world.dimension().equals(Level.OVERWORLD) ? DESK : world.dimension().equals(Metro.REGION) ? STATIONS : List.<Fixture>of();
        if (fixtures.stream().noneMatch(fixture -> fixture.pos.equals(point) && fixture.text.length != 0 && isSigned(world, fixture))) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (point.equals(PIER) || point.equals(QUAY)) FirstVoyage.sample(player);
        else FirstVoyage.status(player);
    }

    @SubscribeEvent
    public static void protect(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || player.hasPermissions(4)) return;
        var fixtures = player.level().dimension().equals(Level.OVERWORLD) ? DESK
                : player.level().dimension().equals(Metro.REGION) ? STATIONS : List.<Fixture>of();
        if (fixtures.stream().anyMatch(fixture -> fixture.pos.equals(event.getPos()) && fixture.block.equals(event.getState()))) {
            event.setCanceled(true);
        }
    }
}
