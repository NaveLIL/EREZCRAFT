package pro.erez.freight;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import com.mojang.authlib.GameProfile;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Construction and native Create commissioning for the first corridor beside the installed relay. */
final class FreightWorks {
    static final BlockPos SKAT_ORIGIN = new BlockPos(22, 35, 5);
    static final int PLATFORM_Y = 146;
    private static final int TRACK_Z = 10;
    private static final BlockState STEEL = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    private static final BlockState BRACE = Blocks.WAXED_CUT_COPPER.defaultBlockState();
    private static final BlockState GRATING = Blocks.IRON_BARS.defaultBlockState();

    private FreightWorks() {}

    static FreightData.Route layout(UUID owner, int top) {
        return new FreightData.Route(owner, new BlockPos(24, 38, 14), new BlockPos(5, 40, 10),
                new BlockPos(36, 37, 14), new BlockPos(36, top, 14), new BlockPos(32, top, 12),
                new BlockPos(6, top, 12), new BlockPos(8, top, 18));
    }

    static Map<BlockPos, BlockState> structure(FreightData.Route route) {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        int top = route.liftTop().getY();
        BlockPos grid = route.factoryGrid();
        BlockState rail = property(block("create:track"), "shape", "xo");
        for (int x = 14; x <= 40; x++) {
            for (int z = 19; z <= 22; z++) put(blocks, x, 36, z, STEEL);
            put(blocks, x, 37, 22, GRATING);
            if (x % 5 == 0) put(blocks, x, 37, 21, Blocks.SOUL_LANTERN.defaultBlockState());
        }
        for (int z = 16; z <= 19; z++) for (int x = 14; x <= 15; x++) put(blocks, x, 36, z, STEEL);
        for (int z = 18; z <= 19; z++) for (int x = 30; x <= 40; x++) put(blocks, x, 36, z, STEEL);
        for (int x = 21; x <= 24; x++) {
            put(blocks, x, 37, 19, Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(
                    net.minecraft.world.level.block.StairBlock.FACING, Direction.NORTH));
            put(blocks, x, 38, 18, Blocks.WAXED_CUT_COPPER_SLAB.defaultBlockState());
            put(blocks, x, 37, 18, STEEL);
        }
        for (int x = 32; x <= 40; x++) {
            for (int z = 11; z <= 17; z++) put(blocks, x, 36, z, x == 36 ? BRACE : STEEL);
        }
        for (int x : new int[]{34, 38}) {
            for (int z : new int[]{12, 16}) {
                for (int y = 37; y <= top + 2; y++) put(blocks, x, y, z, (y - 37) % 9 == 0 ? BRACE : STEEL);
            }
        }
        for (int y = 46; y < top; y += 9) {
            for (int x = 35; x <= 37; x++) for (int z : new int[]{12, 16}) put(blocks, x, y, z, BRACE);
        }
        for (int y = 37; y < top; y++) {
            put(blocks, 38, y, 17, property(Blocks.LADDER.defaultBlockState(), "facing", "south"));
        }
        put(blocks, 38, top - 1, 18, STEEL);
        for (int z : new int[]{11, 17}) {
            for (int y = 37; y <= 45; y++) put(blocks, 29, y, z, y == 37 ? STEEL : BRACE);
            for (int x = 22; x <= 38; x++) put(blocks, x, 45, z, BRACE);
        }
        for (int x = 22; x <= 35; x++) put(blocks, x, 45, 14, BRACE);
        for (int x : new int[]{22, 29, 37}) for (int z = 11; z <= 17; z++) put(blocks, x, 45, z, BRACE);
        for (int x = -9; x <= 50; x++) {
            for (int z = 9; z <= 13; z++) put(blocks, x, top - 1, z, STEEL);
            put(blocks, x, top, TRACK_Z, rail);
            put(blocks, x, top, 9, GRATING);
        }
        for (int x = 0; x <= 16; x++) {
            for (int z = 14; z <= 23; z++) {
                put(blocks, x, top - 1, z, STEEL);
                if ((z == 23 && x != 12) || x == 0 || x == 16) put(blocks, x, top, z, GRATING);
            }
        }
        for (int x = 34; x <= 39; x++) {
            for (int z = 13; z <= 17; z++) {
                if ((x != 36 || z != 14) && (x != 38 || z != 17)) put(blocks, x, top - 1, z, STEEL);
            }
        }
        blocks.put(route.loadStation(), block("create:track_station"));
        blocks.put(route.factoryStation(), block("create:track_station"));
        blocks.put(FreightLine.dockControl(route), property(Blocks.LEVER.defaultBlockState(), "face", "floor"));
        blocks.put(FreightLine.factoryControl(route), property(Blocks.LEVER.defaultBlockState(), "face", "floor"));
        for (int x : new int[]{1, 15}) for (int z : new int[]{14, 22}) {
            for (int dy = 0; dy < 4; dy++) put(blocks, x, top + dy, z, STEEL);
            put(blocks, x, top + 4, z, Blocks.SEA_LANTERN.defaultBlockState());
        }
        for (int x = 1; x <= 15; x++) {
            for (int z = 14; z <= 22; z++) put(blocks, x, top + 4, z,
                    (x + z) % 7 == 0 ? Blocks.SEA_LANTERN.defaultBlockState() : BRACE);
        }
        for (int y = top - 13; y < top; y++) {
            put(blocks, 12, y, 24, STEEL);
            put(blocks, 12, y, 25, property(Blocks.LADDER.defaultBlockState(), "facing", "south"));
        }
        put(blocks, 11, top - 1, 25, STEEL);
        put(blocks, 11, top - 1, 24, STEEL);
        put(blocks, 11, top - 1, 23, STEEL);
        blocks.remove(new BlockPos(11, top, 23));
        blocks.put(grid.east(), AEBlocks.ENERGY_ACCEPTOR.block().defaultBlockState());
        blocks.put(grid.north(), AEBlocks.ENERGY_CELL.block().defaultBlockState());
        blocks.put(grid.east(2), property(block("mekanismgenerators:heat_generator"), "facing", "west"));
        BlockPos lava = generatorLava(grid);
        blocks.put(lava, Blocks.LAVA.defaultBlockState());
        blocks.put(lava.east(), STEEL);
        blocks.put(lava.north(), STEEL);
        blocks.put(lava.west(), STEEL);
        blocks.put(lava.above(), STEEL);
        return blocks;
    }

    private static BlockPos generatorLava(BlockPos grid) { return grid.east(2).north(); }

    private static void put(Map<BlockPos, BlockState> blocks, int x, int y, int z, BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
    }

    static void build(ServerLevel level, FreightData.Route route) {
        var blocks = structure(route);
        BlockPos grid = route.factoryGrid();
        if (!level.getBlockState(route.dockLamp()).is(Blocks.REDSTONE_LAMP)) {
            throw new IllegalStateException("Missing NS-01 signal lamp");
        }
        checkEmpty(level, grid);
        for (BlockPos pos : blocks.keySet()) checkEmpty(level, pos);
        blocks.forEach((pos, state) -> {
            if (!state.is(Blocks.LAVA) && !level.setBlockAndUpdate(pos, state)) {
                throw new IllegalStateException("Failed to place " + pos.toShortString());
            }
        });
        level.setBlockAndUpdate(generatorLava(grid), Blocks.LAVA.defaultBlockState());
        var cable = PartHelper.setPart(level, grid, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        var terminal = PartHelper.setPart(level, grid, Direction.SOUTH, null, AEParts.TERMINAL.asItem());
        if (cable == null || terminal == null) throw new IllegalStateException("AE2 cable or terminal placement failed");
    }

    private static void checkEmpty(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)
                || !level.getBlockState(pos).isAir() || level.getBlockEntity(pos) != null) {
            throw new IllegalStateException("Occupied or unloaded " + pos.toShortString());
        }
    }

    static void alignStations(ServerLevel level, FreightData.Route route) {
        // Create uses the far node of the arriving train's edge as the station face.
        align(level, route.loadStation(), false);
        align(level, route.factoryStation(), true);
    }

    static void restoreRelay(ServerLevel level, FreightData.Route route) {
        if (FreightRun.dockReady(level, route)) return;
        BlockPos console = new BlockPos(7, 37, 12);
        BlockPos piston = new BlockPos(7, 37, 14);
        BlockPos power = new BlockPos(6, 37, 14);
        if (!level.hasChunkAt(console) || !level.getBlockState(console).is(Blocks.LEVER)
                || !level.getBlockState(route.dockLamp()).is(Blocks.REDSTONE_LAMP)
                || !level.getBlockState(power).isAir() || !level.getBlockState(piston.south()).isAir()) {
            throw new IllegalStateException("NS-01 repair sockets do not match the relay");
        }
        var operator = FakePlayerFactory.get(level,
                new GameProfile(UUID.fromString("1bfe1b83-a6a3-4678-abd2-4b0e49665d23"), "NS01Commission"));
        var hit = new BlockHitResult(Vec3.atCenterOf(console), Direction.NORTH, console, false);
        operator.setPos(console.getX() + .5, console.getY(), console.getZ() - .5);
        try {
            if (level.getBlockState(piston).isAir()) {
                operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PISTON));
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(operator, InteractionHand.MAIN_HAND, console, hit));
            }
            if (!level.getBlockState(piston).is(Blocks.PISTON)) throw new IllegalStateException("NS-01 did not accept the piston");
            operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE_BLOCK));
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(operator, InteractionHand.MAIN_HAND, console, hit));
            if (!level.getBlockState(power).is(Blocks.REDSTONE_BLOCK)) throw new IllegalStateException("NS-01 did not accept the power block");
        } finally {
            operator.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
    }

    private static void align(ServerLevel level, BlockPos pos, boolean direction) {
        var station = station(level, pos);
        var target = new CompoundTag();
        target.put("TargetTrack", NbtUtils.writeBlockPos(new BlockPos(0, 0, TRACK_Z - pos.getZ())));
        target.putBoolean("TargetDirection", direction);
        target.putBoolean("Ortho", true);
        station.edgePoint.read(target, level.registryAccess(), false);
        station.setChanged();
    }

    static void prepareTrain(ServerLevel level, FreightData.Route route) {
        var station = station(level, route.loadStation());
        if (FreightRail.station(level, route.factoryStation()) == null || station.getStation() == null
                || !station.edgePoint.hasValidTrack()) {
            throw new IllegalStateException("Create stations did not link to the track");
        }
        if (!station.enterAssemblyMode(null)) throw new IllegalStateException("Create assembly mode refused");
        var facing = station.getAssemblyDirection();
        BlockPos bogey = new BlockPos(route.loadStation().getX(), route.loadStation().getY(), TRACK_Z).relative(facing).above();
        for (BlockPos pos : BlockPos.betweenClosed(bogey.east(2), bogey.west(2).above(2))) checkEmpty(level, pos);
        level.setBlockAndUpdate(bogey, property(block("create:small_bogey"), "axis", "x"));
        for (int offset = -2; offset <= 2; offset++) level.setBlockAndUpdate(bogey.above().east(offset), STEEL);
        level.setBlockAndUpdate(bogey.above(2).relative(facing, 2), property(block("create:controls"), "facing", facing.getName()));
        level.setBlockAndUpdate(bogey.above(2).relative(facing.getOpposite(), 2), property(block("create:controls"), "facing", facing.getOpposite().getName()));
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(bogey.west(2), bogey.east(2).above(2))));
    }

    static Train assembleTrain(ServerLevel level, FreightData.Route route) {
        var station = station(level, route.loadStation());
        station.assemble(route.owner());
        var atStation = station.getStation();
        Train train = Create.RAILWAYS.trains.values().stream().filter(value -> value.getCurrentStation() == atStation
                && FreightRail.suitable(value, route.owner())).findFirst().orElseThrow(() -> new IllegalStateException("Native Create freight train did not assemble"));
        station.exitAssemblyMode();
        atStation.name = "НС-01 · Подъёмник";
        station(level, route.factoryStation()).getStation().name = "НС-01 · Завод";
        train.name = Component.literal("НС-01 · Грузовой");
        Create.RAILWAYS.markTracksDirty();
        return train;
    }

    private static StationBlockEntity station(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof StationBlockEntity station) return station;
        throw new IllegalStateException("Missing Create station " + pos.toShortString());
    }

    private static BlockState block(String name) {
        var id = ResourceLocation.parse(name);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new IllegalStateException("Missing block " + id);
        return BuiltInRegistries.BLOCK.get(id).defaultBlockState();
    }

    private static BlockState property(BlockState state, String name, String value) {
        var property = state.getBlock().getStateDefinition().getProperty(name);
        if (property == null) throw new IllegalStateException("Missing property " + name + " on " + state);
        return stateWithValue(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState stateWithValue(BlockState state,
            net.minecraft.world.level.block.state.properties.Property<T> property, String value) {
        return state.setValue(property, property.getValue(value).orElseThrow());
    }
}
