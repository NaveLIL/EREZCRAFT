package pro.erez.expedition;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The upper hall at NS-01. Coordinates are measured from its north-west corner at floor level. */
final class TerminalArchitecture {
    static final BlockPos ORIGIN = new BlockPos(-4, 146, 26);
    static final BlockPos ME_SOURCE = new BlockPos(8, 146, 18);
    static final BlockPos ME_TERMINAL = new BlockPos(12, 0, 7);
    static final BlockPos OVERLOOK = new BlockPos(18, 0, 20);
    static final BlockPos METRO_LANDING = new BlockPos(14, -8, 20);

    private static final Block PLINTH = Blocks.POLISHED_DEEPSLATE;
    private static final Block FRAME = Blocks.DEEPSLATE_BRICKS;
    private static final Block CREST = Blocks.WAXED_WEATHERED_CUT_COPPER;
    private static final Block BAND = Blocks.WAXED_EXPOSED_CUT_COPPER;
    private static final Block LIGHT = Blocks.SEA_LANTERN;
    private static final Block WALL = Blocks.SMOOTH_QUARTZ;
    private static final Block VERTICAL_WALL = Blocks.POLISHED_TUFF;
    private static final Block WINDOW = Blocks.LIGHT_GRAY_STAINED_GLASS;
    private static final Block RAIL = Blocks.IRON_BARS;

    private TerminalArchitecture() {}

    static Map<BlockPos, BlockState> layout(BlockPos origin) {
        var model = new Model(origin);
        base(model);
        walls(model);
        galleries(model);
        vault(model);
        signalTowers(model);
        interiors(model);
        metro(model);
        for (BlockPos sign : signs(origin).keySet()) {
            model.blocks.put(sign, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 8));
        }
        model.blocks.remove(origin.offset(ME_TERMINAL));
        for (BlockPos point : cableRoute(origin)) model.blocks.remove(point);
        return model.blocks;
    }

    static Map<BlockPos, List<String>> signs(BlockPos origin) {
        return Map.of(
                origin.offset(16, 0, 3), List.of("НС-01", "Грузовой", "терминал"),
                origin.offset(14, 0, 7), List.of("МЕ-склад", "Сеть НС-01"),
                origin.offset(25, 0, 21), List.of("Нижний уровень", "Вход к метро"),
                origin.offset(5, 0, 10), List.of("Карты и связь", "Добыча «Якорь»", "/erezexpedition", "route"));
    }

    static Iterable<BlockPos> cableRoute(BlockPos origin) {
        var points = new java.util.ArrayList<BlockPos>();
        for (int y = 147; y <= 149; y++) points.add(new BlockPos(8, y, 18));
        BlockPos terminal = origin.offset(ME_TERMINAL);
        for (int z = 19; z <= terminal.getZ(); z++) points.add(new BlockPos(8, 149, z));
        for (int y = 148; y >= terminal.getY(); y--) points.add(new BlockPos(8, y, terminal.getZ()));
        return points;
    }

    private static void base(Model m) {
        m.box(0, -1, 0, 35, -1, 25, PLINTH);
        m.box(1, -1, 1, 34, -1, 24, Blocks.SMOOTH_STONE);
        m.box(14, -1, 0, 21, -1, 24, Blocks.POLISHED_TUFF);
        for (int z = 0; z <= 25; z += 5) {
            m.box(0, -2, z, 35, -2, z, FRAME);
            Block brace = z % 10 == 0 ? FRAME : CREST;
            m.box(2, -4, z, 4, -3, z, brace);
            m.box(31, -4, z, 33, -3, z, brace);
        }
        for (int z : new int[]{5, 15, 25}) {
            for (int x : new int[]{3, 32}) {
                m.box(x - 1, -8, z - 1, x + 1, -5, Math.min(25, z + 1), PLINTH);
                m.box(x - 1, -5, z - 1, x + 1, -5, Math.min(25, z + 1), BAND);
                m.one(x, -6, z, LIGHT);
            }
        }
        for (int z = 2; z <= 24; z++) {
            m.one(13, -1, z, z % 6 == 0 ? LIGHT : BAND);
            m.one(22, -1, z, z % 6 == 0 ? LIGHT : BAND);
        }
        m.box(17, -1, -2, 20, -1, 0, PLINTH);
        m.one(17, 0, -2, RAIL);
        m.one(20, 0, -2, RAIL);
    }

    private static void walls(Model m) {
        for (int x : new int[]{0, 35}) {
            m.box(x, 0, 0, x, 1, 25, FRAME);
            m.box(x, 2, 1, x, 6, 24, WINDOW);
            m.box(x, 7, 0, x, 7, 25, CREST);
            for (int z : new int[]{0, 5, 10, 15, 20, 25}) {
                m.box(x, 0, z, x, 7, z, VERTICAL_WALL);
                m.one(x, 5, z, LIGHT);
            }
        }
        for (int z : new int[]{1, 24}) {
            for (int x = 0; x <= 35; x++) {
                int ceiling = roofHeight(x);
                boolean entry = z == 1 && x >= 14 && x <= 21;
                for (int y = 0; y < ceiling; y++) {
                    if (entry && y < 5) continue;
                    Block finish = (y == 0 || x % 5 == 0) ? VERTICAL_WALL : y >= 3 ? WINDOW : WALL;
                    if (y == ceiling - 1 || (entry && y == 5)) finish = BAND;
                    m.one(x, y, z, finish);
                }
            }
        }
        for (int x : new int[]{13, 22}) {
            m.box(x, 0, 0, x, 5, 2, WALL);
            m.one(x, 4, 0, LIGHT);
        }
        m.box(13, 6, 0, 22, 6, 2, CREST);
        m.box(16, 6, 0, 19, 6, 0, LIGHT);
        m.one(14, 2, 2, Blocks.WAXED_COPPER_BLOCK);
        m.one(21, 2, 2, Blocks.WAXED_COPPER_BLOCK);
    }

    private static void galleries(Model m) {
        for (int edge : new int[]{0, 28}) {
            m.box(edge + 1, 4, 5, edge + 6, 4, 22, PLINTH);
            int rail = edge == 0 ? 6 : 29;
            m.box(rail, 5, 8, rail, 5, 22, RAIL);
            int steps = edge == 0 ? 3 : 32;
            for (int i = 0; i < 5; i++) {
                for (int x = steps - 1; x <= steps; x++) m.stair(x, i, 3 + i, Direction.SOUTH);
            }
            for (int x = steps - 1; x <= steps; x++) {
                for (int z = 5; z <= 6; z++) m.blocks.remove(m.origin.offset(x, 4, z));
            }
        }
        m.box(6, 4, 21, 29, 4, 23, Blocks.POLISHED_TUFF);
        m.box(6, 5, 21, 29, 5, 21, RAIL);
        m.box(6, 5, 23, 29, 5, 23, RAIL);
        m.blocks.remove(m.origin.offset(6, 5, 22));
        m.blocks.remove(m.origin.offset(29, 5, 22));
        for (int x : new int[]{8, 13, 18, 23, 28}) m.one(x, 4, 22, LIGHT);
    }

    private static void vault(Model m) {
        for (int z = 1; z <= 24; z++) {
            boolean rib = z == 1 || z == 24 || (z - 3) % 5 == 0;
            for (int x = 0; x <= 35; x++) {
                int y = roofHeight(x);
                int inner = Math.min(x, 35 - x);
                Block material = rib ? CREST : inner < 6 ? VERTICAL_WALL : WINDOW;
                m.one(x, y, z, material);
                if (inner < 17 && roofHeight(inner + 1) > y) m.one(x, y + 1, z, material);
            }
            if (rib) {
                for (int x : new int[]{6, 29}) m.box(x, 0, z, x, 9, z, WALL);
                m.box(6, 9, z, 10, 9, z, CREST);
                m.box(25, 9, z, 29, 9, z, CREST);
                m.one(10, 8, z, LIGHT);
                m.one(25, 8, z, LIGHT);
            }
        }
        m.box(16, 16, 2, 19, 16, 23, CREST);
        for (int z = 3; z < 24; z += 5) m.box(16, 16, z, 19, 16, z, LIGHT);
    }

    private static int roofHeight(int x) {
        int inner = Math.min(x, 35 - x);
        return 8 + Math.min(7, (inner + 1) / 2 - (inner >= 11 ? 1 : 0));
    }

    private static void signalTowers(Model m) {
        for (int x : new int[]{3, 32}) {
            m.box(x - 2, 8, 0, x + 2, 16, 4, FRAME);
            m.box(x - 1, 10, 0, x + 1, 15, 4, WALL);
            m.box(x - 1, 13, 0, x + 1, 14, 0, LIGHT);
            m.box(x - 2, 16, 0, x + 2, 16, 4, CREST);
            m.box(x - 1, 17, 1, x + 1, 20, 3, WINDOW);
            m.one(x, 19, 2, LIGHT);
            m.box(x - 2, 21, 0, x + 2, 21, 4, BAND);
            m.box(x - 1, 22, 1, x + 1, 22, 3, CREST);
            m.box(x, 23, 2, x, 25, 2, RAIL);
        }
    }

    private static void interiors(Model m) {
        // Chart room and benches on the west, a sorting hall on the east.
        m.box(2, 0, 9, 4, 0, 12, Blocks.DARK_OAK_PLANKS);
        m.one(2, 1, 11, Blocks.CARTOGRAPHY_TABLE);
        m.one(3, 1, 10, Blocks.LANTERN);
        for (int z : new int[]{10, 12, 15}) {
            m.one(7, 0, z, Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
            m.one(8, 0, z, Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
        }
        for (int x = 30; x <= 33; x++) {
            m.one(x, 0, 18, Blocks.BARREL);
            m.one(x, 0, 19, WALL);
        }
        m.one(30, 1, 19, Blocks.LANTERN);
        m.one(33, 1, 19, Blocks.LANTERN);
        m.box(23, 0, 7, 26, 0, 7, CREST);
        m.one(23, 1, 7, Blocks.LANTERN);
        m.one(26, 1, 7, Blocks.LANTERN);
        m.one(11, 0, 7, VERTICAL_WALL);
        m.one(13, 0, 7, VERTICAL_WALL);
        m.one(11, 1, 7, LIGHT);
        m.one(13, 1, 7, LIGHT);
    }

    private static void metro(Model m) {
        m.box(13, -9, 18, 24, -9, 22, FRAME);
        m.box(13, -8, 18, 24, -1, 18, PLINTH);
        m.box(13, -8, 22, 24, -1, 22, PLINTH);
        m.box(13, -8, 19, 13, -4, 21, FRAME);
        for (int x = 15; x <= 24; x++) {
            for (int z = 19; z <= 21; z++) m.blocks.remove(m.origin.offset(x, -1, z));
        }
        for (int step = 0; step < 8; step++) {
            for (int z = 19; z <= 21; z++) m.stair(24 - step, -1 - step, z, Direction.EAST);
            for (int y = -step; y <= 0; y++) {
                for (int z = 19; z <= 21; z++) m.blocks.remove(m.origin.offset(24 - step, y, z));
            }
        }
        m.box(14, -9, 19, 16, -9, 21, WALL);
        m.one(13, -6, 20, LIGHT);
        m.box(15, 0, 18, 23, 0, 18, RAIL);
        m.box(15, 0, 22, 23, 0, 22, RAIL);
        m.box(15, 0, 19, 15, 0, 21, RAIL);
        m.one(24, 0, 18, LIGHT);
        m.one(24, 0, 22, LIGHT);
    }

    private static final class Model {
        final BlockPos origin;
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

        Model(BlockPos origin) { this.origin = origin; }

        void one(int x, int y, int z, Block block) { one(x, y, z, block.defaultBlockState()); }

        void one(int x, int y, int z, BlockState state) { blocks.put(origin.offset(x, y, z), state); }

        void box(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) one(x, y, z, block);
        }

        void stair(int x, int y, int z, Direction upper) {
            one(x, y, z, Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, upper));
        }
    }
}
