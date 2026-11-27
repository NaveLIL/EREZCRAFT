package pro.erez.expedition;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

/** The authored structure uses relative coordinates from the first dry block above the sea. */
public final class OffshoreArchitecture {
    public static final BlockPos MIN = new BlockPos(-24, 0, -18);
    public static final BlockPos MAX = new BlockPos(23, 26, 19);
    public static final BlockPos SKAT_ORIGIN = new BlockPos(30, 0, 1);
    public static final BlockPos BOARDING_LANDING = new BlockPos(22, 4, 10);
    public static final BlockPos RESTORE_CONTROL = new BlockPos(13, 5, 9);
    public static final BlockPos COLLECT_CONTROL = new BlockPos(13, 5, 4);
    public static final BlockPos OUTPUT_HATCH = new BlockPos(12, 5, 4);
    public static final BlockPos LIGHTHOUSE_SIGNAL = new BlockPos(15, 12, -8);
    public static final List<BlockPos> SIGNAL_LAMPS = List.of(LIGHTHOUSE_SIGNAL,
            new BlockPos(18, 21, -11), new BlockPos(21, 6, -11), new BlockPos(11, 6, 8));

    private static final Block FRAME = Blocks.POLISHED_DEEPSLATE;
    private static final Block PANEL = Blocks.DEEPSLATE_BRICKS;
    private static final Block SEAM = Blocks.DEEPSLATE_TILES;
    private static final Block TURQUOISE = Blocks.WAXED_OXIDIZED_COPPER;
    private static final Block VERDIGRIS = Blocks.WAXED_OXIDIZED_CUT_COPPER;
    private static final Block COPPER = Blocks.WAXED_EXPOSED_CUT_COPPER;
    private static final Block OCHRE = Blocks.ORANGE_TERRACOTTA;

    private OffshoreArchitecture() {}

    public static Map<BlockPos, BlockState> layout(BlockPos origin) {
        Plans platform = new Plans(origin);
        hullAndDeck(platform);
        embarkation(platform);
        drillTower(platform);
        workshops(platform);
        bridge(platform);
        for (BlockPos sign : signs(origin).keySet()) {
            platform.blocks.put(sign, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 12));
        }
        return platform.blocks;
    }

    static Map<BlockPos, List<String>> signs(BlockPos origin) {
        return Map.of(origin.offset(12, 5, 9), List.of("НАСОС", "Редстоун", "Медный блок", "Уголь"),
                origin.offset(14, 5, 5), List.of("ПРИЁМНЫЙ ЛЮК", "Выдача руды"),
                origin.offset(20, 5, 14), List.of("СТАНЦИЯ «ЯКОРЬ»", "Восточный трап"));
    }

    private static void hullAndDeck(Plans p) {
        // Four independent caissons make the sea visible under the span and through the drilling well.
        for (int x : new int[]{-19, 14}) {
            for (int z : new int[]{-12, 12}) {
                for (int dz = -4; dz <= 4; dz++) {
                    int taper = Math.max(0, Math.abs(dz) - 2);
                    p.fill(x - 4 + taper, x + 4 - taper, 0, 0, z + dz, z + dz, FRAME);
                    for (int dx = -4 + taper; dx <= 4 - taper; dx++) {
                        if (Math.abs(dz) == 4 || Math.abs(dx) == 4 - taper) {
                            p.column(x + dx, z + dz, 1, 2, dx % 3 == 0 ? SEAM : TURQUOISE);
                        }
                    }
                    p.fill(x - 4 + taper, x + 4 - taper, 3, 3, z + dz, z + dz, PANEL);
                }
            }
        }
        for (int z : new int[]{-13, 13}) {
            p.fill(-23, 21, 3, 3, z, z, FRAME);
            p.fill(-22, 20, 2, 2, z, z, VERDIGRIS);
        }
        for (int x : new int[]{-17, 15}) p.fill(x, x, 3, 3, -17, 18, FRAME);

        for (int z = -18; z <= 19; z++) {
            int chamfer = Math.max(0, Math.max(-13 - z, z - 14));
            for (int x = -24 + chamfer; x <= 23 - chamfer; x++) {
                if (x >= -8 && x <= 5 && z >= -7 && z <= 0) continue;
                if (x >= 19 && z >= 6 && z <= 15) continue;
                boolean edge = x == -24 + chamfer || x == 23 - chamfer || z == -18 || z == 19;
                Block material = edge ? VERDIGRIS : (z % 6 == 0 || x % 9 == 0) ? SEAM : PANEL;
                p.put(x, 4, z, material);
                if (edge) {
                    boolean diagonal = chamfer != 0;
                    p.rail(x, 5, z, diagonal || (z == -18 || z == 19) ? Direction.Axis.X : Direction.Axis.Z);
                }
            }
        }
        // Flush light strips preserve a level cart and foot route round both sides of the well.
        for (int x = -22; x <= 20; x += 4) {
            p.put(x, 4, -16, Blocks.SEA_LANTERN);
            p.put(x, 4, 17, Blocks.SEA_LANTERN);
        }
        for (int z = -13; z <= 13; z += 4) {
            p.put(-22, 4, z, Blocks.SEA_LANTERN);
            p.put(17, 4, z, Blocks.SEA_LANTERN);
        }
        for (int x = -9; x <= 6; x++) {
            p.put(x, 4, -8, (x & 1) == 0 ? OCHRE : FRAME);
            p.put(x, 4, 1, (x & 1) == 0 ? OCHRE : FRAME);
            p.rail(x, 5, -8, Direction.Axis.X);
            p.rail(x, 5, 1, Direction.Axis.X);
        }
        for (int z = -7; z <= 0; z++) {
            p.put(-9, 4, z, (z & 1) == 0 ? OCHRE : FRAME);
            p.put(6, 4, z, (z & 1) == 0 ? OCHRE : FRAME);
            p.rail(-9, 5, z, Direction.Axis.Z);
            p.rail(6, 5, z, Direction.Axis.Z);
        }
    }

    private static void embarkation(Plans p) {
        // Nominal boat hull starts at x=24.82. This broad half-height launch edge leaves the fender gap.
        for (int z = 6; z <= 15; z++) {
            int eastEdge = Math.min(23, 37 - z);
            p.fill(19, eastEdge, 3, 3, z, z, FRAME);
            p.put(19, 4, z, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.WEST));
            if (z >= 8 && z <= 13) {
                p.put(20, 4, z, Blocks.POLISHED_DEEPSLATE_SLAB);
                p.put(23, 4, z, Blocks.WAXED_EXPOSED_CUT_COPPER_SLAB);
            } else {
                p.rail(eastEdge, 4, z, Direction.Axis.Z);
            }
            if (z == 6 || z == 15) {
                p.put(22, 4, z, OCHRE);
                p.put(22, 5, z, Blocks.SEA_LANTERN);
            }
        }
        for (int z : new int[]{5, 15}) {
            p.column(22, z, 0, 2, FRAME);
            p.column(23, z, 0, 2, COPPER);
        }
        // Shipward yard is lit independently of expedition power, so crews can always board in the dark.
        p.put(21, 3, 8, Blocks.SEA_LANTERN);
        p.put(21, 3, 13, Blocks.SEA_LANTERN);
        p.put(20, 4, 7, Blocks.LANTERN);
        p.put(20, 4, 14, Blocks.LANTERN);
    }

    private static void drillTower(Plans p) {
        // Riveted open derrick with stepped upper trusses. The suspended spindle aligns with the well.
        for (int x : new int[]{-11, 8}) {
            for (int z : new int[]{-10, 3}) {
                p.fill(x - 1, x + 1, 4, 5, z - 1, z + 1, FRAME);
                p.column(x, z, 6, 19, PANEL);
                p.column(x + Integer.signum(x), z, 6, 14, VERDIGRIS);
                p.column(x - Integer.signum(x), z, 15, 19, VERDIGRIS);
                int inward = x == -11 ? 1 : -1;
                p.column(x + inward, z, 20, 22, COPPER);
                p.put(x + 2 * inward, 23, z, COPPER);
                p.put(x + 3 * inward, 24, z, COPPER);
            }
        }
        for (int z : new int[]{-10, 3}) {
            for (int y : new int[]{9, 15, 19}) p.fill(-11, 8, y, y, z, z, y == 19 ? OCHRE : FRAME);
            p.fill(-8, 5, 24, 24, z, z, COPPER);
            for (int step = 0; step < 9; step++) {
                p.put(-10 + step, 10 + step, z, VERDIGRIS);
                p.put(7 - step, 10 + step, z, VERDIGRIS);
            }
        }
        for (int x : new int[]{-11, 8}) {
            for (int y : new int[]{9, 15, 19}) p.fill(x, x, y, y, -10, 3, VERDIGRIS);
            for (int step = 0; step < 10; step++) {
                p.put(x, 9 + step, -9 + step, FRAME);
                p.put(x, 9 + step, 2 - step, FRAME);
            }
        }
        p.fill(-3, 0, 24, 24, -9, 2, COPPER);
        p.fill(-4, 1, 25, 25, -6, -1, SEAM);
        p.fill(-3, 0, 26, 26, -5, -2, Blocks.WAXED_EXPOSED_COPPER);
        p.fill(-3, 0, 21, 21, -7, 0, FRAME);
        p.fill(-2, -1, 19, 20, -5, -2, OCHRE);
        p.fill(-2, -1, 10, 18, -4, -3, Blocks.POLISHED_BASALT);
        p.fill(-3, 0, 8, 9, -5, -2, PANEL);
        p.fill(-3, 0, 7, 7, -4, -3, COPPER);
        p.fill(-2, -1, 5, 6, -4, -3, FRAME);
        p.put(-2, 4, -4, Blocks.DEEPSLATE_TILE_WALL);
        p.put(-1, 4, -3, Blocks.DEEPSLATE_TILE_WALL);
        for (int z : new int[]{-10, 3}) for (int x : new int[]{-8, -2, 4}) p.put(x, 18, z, Blocks.SEA_LANTERN);

        // A maintenance walk connects the workshop side to the derrick below its moving equipment.
        p.fill(-13, 8, 10, 10, 4, 6, SEAM);
        for (int x = -13; x <= 8; x++) {
            if (x != -13 && x != 8) p.rail(x, 11, 6, Direction.Axis.X);
            p.rail(x, 11, 4, Direction.Axis.X);
        }
        p.column(-13, 5, 5, 10, FRAME);
        for (int y = 5; y <= 10; y++) {
            p.put(-14, y, 5, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        p.fill(-14, -13, 10, 10, 4, 4, SEAM);
        p.put(-14, 11, 4, Blocks.LANTERN);
    }

    private static void workshops(Plans p) {
        // Accommodation and mess beneath the west deckhouse. Bench and berth are harmless dimension-safe furnishings.
        p.shell(-22, -12, 5, 8, 6, 14, VERDIGRIS);
        p.fill(-22, -12, 9, 9, 6, 14, FRAME);
        p.fill(-21, -13, 10, 10, 7, 13, OCHRE);
        for (int x : new int[]{-22, -12}) for (int z : new int[]{6, 14}) p.column(x, z, 5, 9, FRAME);
        for (int z : new int[]{8, 9, 11, 12}) p.put(-22, 7, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
        for (int x = -20; x <= -14; x++) p.put(x, 7, 14, Blocks.LIGHT_BLUE_STAINED_GLASS);
        for (int z = 9; z <= 11; z++) p.erase(-12, -12, 5, 7, z, z);
        p.put(-13, 8, 10, Blocks.SEA_LANTERN);
        p.put(-20, 8, 12, Blocks.SEA_LANTERN);
        p.fill(-17, -17, 5, 7, 6, 8, PANEL);
        p.fill(-17, -17, 5, 7, 12, 14, PANEL);
        for (int x = -21; x <= -19; x++) {
            p.put(x, 5, 7, Blocks.SPRUCE_PLANKS);
            p.put(x, 6, 7, x == -21 ? Blocks.WHITE_CARPET : Blocks.BLUE_CARPET);
            p.put(x, 5, 13, Blocks.SPRUCE_PLANKS);
            p.put(x, 6, 13, x == -21 ? Blocks.WHITE_CARPET : Blocks.BLUE_CARPET);
        }
        p.put(-14, 5, 7, Blocks.BLAST_FURNACE);
        p.put(-15, 5, 7, Blocks.CAULDRON);
        p.put(-16, 5, 7, Blocks.CRAFTING_TABLE);
        p.fill(-16, -14, 5, 5, 13, 13, Blocks.SPRUCE_SLAB);

        // Sheltered repair and extraction console. Both floor levers are visible from the east landings.
        p.shell(9, 17, 5, 8, 0, 13, Blocks.WAXED_WEATHERED_COPPER);
        p.fill(9, 17, 9, 9, 0, 13, FRAME);
        p.fill(10, 16, 10, 10, 4, 12, TURQUOISE);
        p.erase(16, 17, 5, 10, 0, 3);
        p.erase(17, 17, 5, 7, 7, 11);
        p.erase(12, 14, 5, 7, 13, 13);
        for (int x = 10; x <= 16; x++) p.put(x, 7, 13, Blocks.LIGHT_BLUE_STAINED_GLASS);
        for (int x = 12; x <= 14; x++) p.erase(x, x, 7, 7, 13, 13);
        for (int z = 3; z <= 6; z++) p.put(17, 7, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
        for (int z : new int[]{2, 6, 10, 12}) p.put(11, 8, z, Blocks.SEA_LANTERN);
        for (int z : new int[]{3, 7, 11}) {
            p.put(10, 5, z, Blocks.POLISHED_BASALT);
            p.put(10, 6, z, Blocks.WAXED_EXPOSED_COPPER_GRATE);
        }
        p.fill(11, 11, 4, 4, 3, 10, OCHRE);
        p.fill(12, 14, 4, 4, 3, 5, Blocks.SMOOTH_STONE);
        p.fill(12, 14, 4, 4, 8, 10, VERDIGRIS);
        p.put(RESTORE_CONTROL, lever());
        p.put(COLLECT_CONTROL, lever());
        p.put(OUTPUT_HATCH, Blocks.WAXED_COPPER_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP));
        p.put(11, 5, 4, COPPER);
        p.put(11, 5, 8, Blocks.WAXED_CUT_COPPER);
        p.put(12, 5, 10, Blocks.WAXED_COPPER_GRATE);
    }

    private static void bridge(Plans p) {
        // The rising conning tower faces incoming traffic north of the gangway.
        for (int x : new int[]{8, 19}) for (int z : new int[]{-15, -1}) {
            p.column(x, z, 5, 11, FRAME);
            p.column(x + (x == 8 ? 1 : -1), z, 8, 11, VERDIGRIS);
        }
        p.fill(8, 19, 11, 11, -15, -1, SEAM);
        p.erase(16, 17, 11, 15, -3, -1);
        p.shell(8, 19, 12, 15, -15, -1, VERDIGRIS);
        p.erase(16, 17, 12, 15, -3, -1);
        for (int x = 9; x <= 18; x++) {
            for (int y = 13; y <= 14; y++) p.put(x, y, -15, Blocks.LIGHT_BLUE_STAINED_GLASS);
        }
        for (int z = -13; z <= -4; z++) {
            for (int y = 13; y <= 14; y++) {
                p.put(8, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
                p.put(19, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
            }
        }
        p.fill(7, 20, 16, 16, -16, -1, FRAME);
        for (int x = 8; x <= 19; x += 3) p.put(x, 15, -12, Blocks.SEA_LANTERN);
        p.fill(8, 19, 17, 17, -15, -4, TURQUOISE);
        p.fill(10, 13, 12, 12, -13, -13, COPPER);
        p.fill(15, 17, 12, 12, -13, -13, COPPER);
        p.put(10, 12, -10, Blocks.SPRUCE_STAIRS);
        p.put(11, 12, -10, Blocks.SPRUCE_STAIRS);
        p.put(17, 13, -13, Blocks.LANTERN);
        for (int step = 0; step <= 6; step++) {
            for (int x = 16; x <= 17; x++) p.put(x, 5 + step, 2 - step, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.NORTH));
            p.put(18, 5 + step, 2 - step, FRAME);
        }
        p.fill(16, 17, 11, 11, -6, -5, SEAM);
        p.column(18, -11, 18, 20, FRAME);
        p.fill(17, 19, 20, 20, -12, -10, OCHRE);
        p.put(17, 21, -11, Blocks.LIGHT_BLUE_STAINED_GLASS);
        p.put(19, 21, -11, Blocks.LIGHT_BLUE_STAINED_GLASS);
        p.put(18, 21, -12, Blocks.LIGHT_BLUE_STAINED_GLASS);
        p.put(18, 21, -10, Blocks.LIGHT_BLUE_STAINED_GLASS);
        p.fill(17, 19, 22, 22, -12, -10, COPPER);
        p.column(18, -11, 23, 25, FRAME);
        p.put(18, 26, -11, Blocks.END_ROD);
        p.column(21, -11, 5, 7, FRAME);
        for (BlockPos lamp : SIGNAL_LAMPS) p.put(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
    }

    private static BlockState lever() {
        return Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
    }

    private static BlockState stair(Block block, Direction direction) {
        return block.defaultBlockState().setValue(StairBlock.FACING, direction);
    }

    private static final class Plans {
        private final BlockPos origin;
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

        private Plans(BlockPos origin) {
            this.origin = origin.immutable();
        }

        private void put(BlockPos pos, BlockState state) {
            blocks.put(origin.offset(pos), state);
        }

        private void put(int x, int y, int z, BlockState state) {
            blocks.put(origin.offset(x, y, z), state);
        }

        private void put(int x, int y, int z, Block block) {
            put(x, y, z, block.defaultBlockState());
        }

        private void column(int x, int z, int minY, int maxY, Block block) {
            for (int y = minY; y <= maxY; y++) put(x, y, z, block);
        }

        private void fill(int minX, int maxX, int minY, int maxY, int minZ, int maxZ, Block block) {
            BlockState state = block.defaultBlockState();
            for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) put(x, y, z, state);
            }
        }

        private void erase(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) blocks.remove(origin.offset(x, y, z));
            }
        }

        private void shell(int minX, int maxX, int minY, int maxY, int minZ, int maxZ, Block block) {
            fill(minX, maxX, minY, maxY, minZ, minZ, block);
            fill(minX, maxX, minY, maxY, maxZ, maxZ, block);
            fill(minX, minX, minY, maxY, minZ + 1, maxZ - 1, block);
            fill(maxX, maxX, minY, maxY, minZ + 1, maxZ - 1, block);
        }

        private void rail(int x, int y, int z, Direction.Axis axis) {
            boolean eastWest = axis == Direction.Axis.X;
            put(x, y, z, Blocks.IRON_BARS.defaultBlockState().setValue(PipeBlock.EAST, eastWest)
                    .setValue(PipeBlock.WEST, eastWest).setValue(PipeBlock.NORTH, !eastWest)
                    .setValue(PipeBlock.SOUTH, !eastWest));
        }
    }
}
