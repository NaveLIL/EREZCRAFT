package pro.erez.metro;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The dry envelope, passenger rooms and access towers of the first metro line. */
final class MetroArchitecture {
    static final int STATION_RADIUS = 17;
    static final int MAX_TUNNEL_OFFSET = 6;
    static final int PLATFORM_Y_OFFSET = 2;

    private static final Block FOUNDATION = Blocks.POLISHED_DEEPSLATE;
    private static final Block STRUCTURE = Blocks.DEEPSLATE_TILES;
    private static final Block BASE = Blocks.POLISHED_TUFF;
    private static final Block LINING = Blocks.SMOOTH_QUARTZ;
    private static final Block VERDIGRIS = Blocks.WAXED_WEATHERED_CUT_COPPER;
    private static final Block BRONZE = Blocks.WAXED_EXPOSED_CUT_COPPER;
    private static final Block LIGHT = Blocks.SEA_LANTERN;
    private static final int[][] STAIR_RING = {
            {-2, -2}, {-1, -2}, {0, -2}, {1, -2}, {2, -2}, {2, -1}, {2, 0}, {2, 1},
            {2, 2}, {1, 2}, {0, 2}, {-1, 2}, {-2, 2}, {-2, 1}, {-2, 0}, {-2, -1}
    };

    record Plan(int x, int railY, int north, int south, int panoramaStart, int panoramaEnd) {
        Plan {
            if (south - north < 2 * STATION_RADIUS + 24
                    || panoramaStart < north + STATION_RADIUS + 2
                    || panoramaEnd > south - STATION_RADIUS - 2 || panoramaStart >= panoramaEnd) {
                throw new IllegalArgumentException("Metro station and panorama intervals overlap");
            }
        }

        int firstTrack() { return north - STATION_RADIUS + 1; }
        int lastTrack() { return south + STATION_RADIUS - 1; }
        BlockPos rail(int z) { return new BlockPos(x, railY, z); }
        BlockPos station(int z) { return rail(z).east(5); }
        BlockPos call(int z) { return rail(z + 3).east(4).above(PLATFORM_Y_OFFSET + 1); }
        BlockPos platform(int z) { return rail(z).east(6).above(PLATFORM_Y_OFFSET + 1); }
    }

    private MetroArchitecture() {}

    static Map<BlockPos, BlockState> layout(Plan plan) {
        return layout(plan, Palette.GLASS);
    }

    static Map<BlockPos, BlockState> layout(Plan plan, Block fullGlass) {
        var m = new Model(plan.x, plan.railY, fullGlass);
        for (int z = plan.north - STATION_RADIUS; z <= plan.south + STATION_RADIUS; z++) {
            int stop = z < (plan.north + plan.south) / 2 ? plan.north : plan.south;
            boolean north = stop == plan.north;
            if (Math.abs(z - stop) <= STATION_RADIUS) {
                station(m, z, stop, north);
            } else {
                boolean panorama = z >= plan.panoramaStart && z <= plan.panoramaEnd;
                boolean sealRibs = z == plan.panoramaStart || z == plan.panoramaEnd;
                tube(m, z, panorama, sealRibs);
            }
        }
        northAccess(m, plan.north);
        shoreHall(m, plan.south);
        shoreAccess(m, plan.south);
        stationInterior(m, plan.north, true);
        stationInterior(m, plan.south, false);
        return m.blocks;
    }

    /** The same cutaway and glass used for the production route, for an independent running trial. */
    static Map<BlockPos, BlockState> panoramaSample(BlockPos firstRail, int length) {
        if (length < 12) throw new IllegalArgumentException("A panorama sample needs at least 12 blocks");
        var m = new Model(firstRail.getX(), firstRail.getY(), Palette.GLASS);
        int first = firstRail.getZ();
        for (int z = first; z < first + length; z++) {
            boolean cap = z == first || z == first + length - 1;
            tube(m, z, true, cap);
            if (cap) m.box(-4, 0, z, 4, 6, z, STRUCTURE);
        }
        return m.blocks;
    }

    static Map<BlockPos, List<String>> signs(Plan p) {
        return Map.ofEntries(
                Map.entry(p.rail(p.north + 4).east(5).above(3), List.of("М1 · НС-01", "До Маячной", "Кнопка у кромки", "Вызов / старт")),
                Map.entry(p.rail(p.south + 4).east(5).above(3), List.of("М1 · Маячная", "До НС-01", "Кнопка у кромки", "Вызов / старт")),
                Map.entry(p.rail(p.north + 8).east(8).above(3), List.of("Выход к заводу", "Верхний терминал", "НС-01")),
                Map.entry(p.rail(p.south - 11).east(12).above(14), List.of("Маячная", "Причал и маяк", "Выход →")),
                Map.entry(new BlockPos(p.x - 3, 138, p.north - 2), List.of("М1 · Нижнее море", "Вниз к поезду", "Маячная")),
                Map.entry(new BlockPos(p.x - 2, 37, p.south - 3), List.of("На поверхность", "Лестница в башне")),
                Map.entry(new BlockPos(p.x, 143, p.south - 12), List.of("М1 · Маячная", "Причал и метро", "Вход в башню ↓")));
    }

    private static void tube(Model m, int z, boolean panorama, boolean sealGap) {
        boolean beam = Math.floorMod(z, 12) == 0;
        int hull = panorama ? MAX_TUNNEL_OFFSET : 5;
        for (int x = -hull; x <= hull; x++) {
            int side = Math.abs(x);
            m.set(x, -2, z, beam ? FOUNDATION : STRUCTURE);
            m.set(x, -1, z, side == 4 ? VERDIGRIS : BASE);
            for (int y = 0; y <= 6; y++) {
                boolean bottomRail = y <= 1;
                boolean window = y >= 2 && y <= 5;
                Block block = Blocks.AIR;
                if (side == hull) {
                    block = panorama && window ? m.glass : bottomRail && beam ? BRONZE : STRUCTURE;
                } else if (panorama && side == 5) {
                    if (bottomRail || y == 6) block = VERDIGRIS;
                    if (sealGap) block = STRUCTURE;
                    if (beam && y == 2) block = LIGHT;
                    if (beam && y == 3) block = BRONZE;
                } else if (panorama && side == 4) {
                    block = window ? m.glass : y == 0 && beam ? LIGHT : FOUNDATION;
                } else if (y == 0 && side >= 3) {
                    block = beam && side == 3 ? LIGHT : BASE;
                }
                m.set(x, y, z, block);
            }
            m.set(x, 7, z, panorama && side <= 2 ? m.glass : beam ? VERDIGRIS : STRUCTURE);
            if (side == 3 && z % 6 == 0) m.set(x, 6, z, LIGHT);
        }
    }

    private static void station(Model m, int z, int stop, boolean north) {
        int along = z - stop;
        boolean end = Math.abs(along) == STATION_RADIUS;
        boolean portal = end && (north ? along > 0 : along < 0);
        boolean rib = end || Math.floorMod(along, 6) == 0;
        for (int x = -11; x <= 11; x++) {
            int side = Math.abs(x);
            int roof = side <= 7 ? 14 : side <= 9 ? 12 : 10;
            m.set(x, -3, z, FOUNDATION);
            m.set(x, -2, z, side < 3 ? STRUCTURE : VERDIGRIS);
            m.set(x, -1, z, side < 3 ? BASE : FOUNDATION);
            for (int y = 0; y < roof; y++) {
                Block material = Blocks.AIR;
                if (side == 11 || (end && !(portal && side <= 4 && y < 7))) {
                    material = y >= 4 && y <= 7 && side >= 4 && !rib ? m.glass : y == 8 ? BRONZE : STRUCTURE;
                } else if (y <= PLATFORM_Y_OFFSET && side >= 3 && !(portal && side <= 4)) {
                    material = side == 3 && y == PLATFORM_Y_OFFSET ? Blocks.OCHRE_FROGLIGHT : y == PLATFORM_Y_OFFSET ? BASE : FOUNDATION;
                }
                m.set(x, y, z, material);
            }
            m.set(x, roof, z, rib ? VERDIGRIS : side <= 4 ? m.glass : STRUCTURE);
            if (side == 8 || side == 10) {
                int join = side == 8 ? 14 : 12;
                for (int y = roof + 1; y < join; y++) m.set(x, y, z, VERDIGRIS);
            }
            if (!end && side == 9 && rib) m.set(x, 7, z, LIGHT);
            if (!end && side == 10 && rib) m.set(x, 5, z, BRONZE);
            if (!end && side == 6 && z % 5 == 0) m.set(x, 10, z, LIGHT);
        }
    }

    private static void stationInterior(Model m, int stop, boolean north) {
        m.set(4, 3, stop + 3, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
                .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
        m.standingSign(5, 3, stop + 4, 4);
        for (int z : new int[]{stop - 10, stop - 8, stop + 12}) {
            m.stair(-8, 3, z, Direction.WEST, Blocks.DARK_OAK_STAIRS);
            m.stair(9, 3, z, Direction.EAST, Blocks.DARK_OAK_STAIRS);
        }
        for (int x : new int[]{-8, 8}) {
            m.set(x, 3, stop - 13, Blocks.CARTOGRAPHY_TABLE);
            m.set(x, 3, stop - 12, Blocks.BOOKSHELF);
            m.set(x, 4, stop - 13, Blocks.LANTERN);
        }
        if (north) m.standingSign(8, 3, stop + 8, 0);
    }

    private static void northAccess(Model m, int z) {
        int bottomFoot = m.y + 10;
        int topFoot = 138;
        int relativeTop = topFoot - m.y;
        int bottomSide = stairsTower(m, 0, z, bottomFoot, topFoot);
        int lowerZ = z + bottomSide * 5;

        // The short upper bridge meets the existing terminal's lower vestibule at its south wall.
        m.box(-6, relativeTop - 1, z - 3, -2, relativeTop - 1, z - 1, BASE);
        m.box(-6, relativeTop, z - 3, -3, relativeTop + 2, z - 1, Blocks.AIR);
        m.box(-6, relativeTop, z - 4, -4, relativeTop + 2, z - 4, Blocks.AIR);
        m.box(-6, relativeTop + 3, z - 3, -3, relativeTop + 3, z - 1, VERDIGRIS);
        m.box(-6, relativeTop, z, -3, relativeTop + 2, z, FOUNDATION);
        m.set(-2, relativeTop - 1, z - 3, BASE);
        m.box(-2, relativeTop, z - 3, -2, relativeTop + 1, z - 3, Blocks.AIR);
        m.standingSign(-3, relativeTop, z - 2, 4);

        // A bridge over the track enters the east platform by two parallel stair treads.
        int lower = bottomFoot - m.y;
        m.box(-2, lower - 1, lowerZ, 2, lower - 1, lowerZ + 1, BASE);
        m.box(-2, lower, lowerZ, 2, lower + 1, lowerZ + 1, Blocks.AIR);
        for (int step = 0; step < 7; step++) {
            int x = 3 + step;
            for (int dz = 0; dz <= 1; dz++) {
                m.stair(x, lower - 1 - step, lowerZ + dz, Direction.WEST, Blocks.POLISHED_DEEPSLATE_STAIRS);
            }
        }
    }

    /** A walkable enclosed stair. Corners are full platforms, so every turn has level footing. */
    private static int stairsTower(Model m, int centerX, int z, int lowerFoot, int upperFoot) {
        int lo = lowerFoot - m.y;
        int hi = upperFoot - m.y;
        for (int y = lo - 1; y <= hi + 3; y++) {
            for (int x = -3; x <= 3; x++) {
                for (int dz = -3; dz <= 3; dz++) {
                    int edge = Math.max(Math.abs(x), Math.abs(dz));
                    Block material = edge == 3 ? (y % 8 == 0 ? VERDIGRIS : Math.abs(x) != 3 || Math.abs(dz) != 3 ? m.glass : FOUNDATION) : Blocks.AIR;
                    if (edge <= 1) material = y % 6 == 0 && edge == 1 ? LIGHT : BASE;
                    if (y == hi + 3 || y == lo - 1) material = edge == 3 ? VERDIGRIS : FOUNDATION;
                    m.set(centerX + x, y, z + dz, material);
                }
            }
        }
        int foot = hi;
        int index = 0;
        for (; foot > lo; index++) {
            int[] at = STAIR_RING[index % STAIR_RING.length];
            if (index % 4 == 0) {
                m.set(centerX + at[0], foot - 1, z + at[1], BRONZE);
            } else {
                int[] before = STAIR_RING[(index - 1) % STAIR_RING.length];
                var higher = Direction.fromDelta(before[0] - at[0], 0, before[1] - at[1]);
                m.stair(centerX + at[0], foot - 1, z + at[1], higher, Blocks.POLISHED_DEEPSLATE_STAIRS);
                foot--;
            }
        }
        int[] last = STAIR_RING[index % STAIR_RING.length];
        int side = Integer.signum(last[1]);
        if (Math.abs(last[1]) != 2) throw new IllegalArgumentException("Stair landing must face the platform");
        m.set(centerX + last[0], lo - 1, z + last[1], BRONZE);
        m.box(centerX + last[0], lo, z + 3 * side, centerX + last[0], lo + 1, z + 3 * side, Blocks.AIR);
        m.set(centerX + last[0], lo - 1, z + 4 * side, BASE);
        m.box(centerX + last[0], lo, z + 4 * side, centerX + last[0], lo + 1, z + 4 * side, Blocks.AIR);
        m.box(centerX - 2, hi, z - 3, centerX - 2, hi + 1, z - 3, Blocks.AIR);
        return side;
    }

    private static void shoreHall(Model m, int stop) {
        // The stair rises from the east platform to the quay; its sealed outer wall lies below sea level.
        for (int i = 0; i < 10; i++) {
            int z = stop + 1 - i;
            m.box(7, 3 + i, z, 9, 3 + i, z, Blocks.AIR);
            for (int x = 7; x <= 9; x++) m.stair(x, 3 + i, z, Direction.NORTH, Blocks.POLISHED_DEEPSLATE_STAIRS);
            m.box(7, 4 + i, z, 9, 5 + i, z, Blocks.AIR);
        }
        m.box(7, 12, stop - 15, 10, 12, stop - 9, BASE);
        m.box(7, 13, stop - 15, 10, 16, stop - 9, Blocks.AIR);
        m.box(6, 12, stop - 15, 6, 16, stop - 9, VERDIGRIS);
        m.box(11, 12, stop - 15, 11, 16, stop - 9, FOUNDATION);
        m.standingSign(12, 14, stop - 11, 0);

        // A daylight pavilion and long promenade, with a slip for small vessels to the south.
        m.box(-12, 13, stop - 14, 14, 13, stop + 16, FOUNDATION);
        m.box(-11, 13, stop - 13, 13, 13, stop + 15, BASE);
        m.box(7, 13, stop - 15, 10, 13, stop - 9, Blocks.AIR);
        m.stair(10, 13, stop - 9, Direction.EAST, Blocks.POLISHED_DEEPSLATE_STAIRS);
        m.box(11, 14, stop - 9, 11, 16, stop - 9, Blocks.AIR);
        for (int z = stop - 15; z <= stop + 16; z += 5) {
            for (int x : new int[]{-11, 12}) {
                m.box(x, 14, z, x, 17, z, VERDIGRIS);
                m.set(x, 16, z, LIGHT);
            }
        }
        for (int z = stop - 12; z <= stop + 3; z++) {
            boolean end = z == stop - 12 || z == stop + 3;
            boolean beam = end || z % 5 == 0;
            for (int x = -10; x <= 5; x++) {
                int side = Math.min(x + 10, 5 - x);
                if (side == 0) m.box(x, 14, z, x, 18, z, beam ? VERDIGRIS : m.glass);
                if (end && (x < -5 || x > 0)) m.box(x, 14, z, x, 18, z, m.glass);
                int top = side < 2 ? 19 : side < 4 ? 20 : 21;
                m.set(x, top, z, beam ? VERDIGRIS : m.glass);
                if (side == 2 || side == 4) m.set(x, top - 1, z, VERDIGRIS);
                if (x % 5 == 0 && beam) m.set(x, top - 1, z, LIGHT);
            }
        }
        for (int z = stop + 5; z <= stop + 16; z++) {
            var barrier = Blocks.IRON_BARS.defaultBlockState()
                    .setValue(BlockStateProperties.NORTH, z > stop + 5)
                    .setValue(BlockStateProperties.SOUTH, z < stop + 16);
            m.set(-11, 14, z, barrier);
            m.set(13, 14, z, barrier);
        }
        m.box(-7, 13, stop + 16, 11, 13, stop + 16, BRONZE);
        for (int x = 4; x <= 10; x++) m.stair(x, 13, stop + 17, Direction.NORTH, Blocks.POLISHED_DEEPSLATE_STAIRS);
        m.box(4, 12, stop + 18, 10, 12, stop + 21, FOUNDATION);
        m.box(4, 13, stop + 18, 4, 13, stop + 21, BRONZE);
        m.box(10, 13, stop + 18, 10, 13, stop + 21, BRONZE);
        m.set(5, 13, stop + 21, LIGHT);
        m.set(9, 13, stop + 21, LIGHT);
        beacon(m, -8, stop - 13);
        m.box(7, 13, stop - 8, 9, 14, stop - 5, Blocks.AIR);
        // The stair opens to the high side of the pier and a short ramp leads into the pavilion.
        m.box(5, 15, stop - 3, 7, 17, stop - 2, Blocks.AIR);
        m.box(7, 14, stop - 3, 7, 14, stop - 2, Blocks.AIR);
        for (int z = stop - 3; z <= stop - 2; z++) {
            m.set(5, 14, z, BASE);
            m.stair(6, 14, z, Direction.WEST, Blocks.POLISHED_DEEPSLATE_STAIRS);
        }
    }

    private static void shoreAccess(Model m, int stop) {
        int x = -1;
        int z = stop - 8;
        int hi = 143 - m.y;
        stairsTower(m, x, z, 38, 143);
        m.set(x - 2, 14, z + 4, BASE);
        m.box(x - 2, 15, z + 4, x - 2, 16, z + 4, Blocks.AIR);
        m.box(x - 2, 15, z + 5, x - 2, 16, z + 7, Blocks.AIR);
        m.standingSign(-2, 14, stop - 3, 0);

        // The summit opens onto the existing cliff. Its new blocks are above the natural turf.
        m.box(x - 2, hi - 1, z - 3, x + 1, hi - 1, z - 3, BASE);
        m.box(x - 2, hi, z - 3, x - 2, hi + 1, z - 3, Blocks.AIR);
        for (int ledge = x - 2; ledge <= x; ledge++) {
            m.stair(ledge, hi - 1, z - 4, Direction.SOUTH, Blocks.POLISHED_DEEPSLATE_STAIRS);
        }
        m.set(0, hi - 1, z - 4, BASE);
        m.standingSign(0, hi, z - 4, 0);
        m.set(x - 2, hi - 1, z - 5, BASE);
        m.set(x + 1, hi, z - 3, LIGHT);
    }

    private static void beacon(Model m, int x, int z) {
        m.box(x - 2, 14, z - 2, x + 2, 14, z + 2, VERDIGRIS);
        for (int y = 15; y <= 29; y++) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                m.set(x + dx, y, z + dz, y >= 26 && !corner ? m.glass : y % 6 == 0 ? VERDIGRIS : STRUCTURE);
            }
        }
        m.box(x - 2, 25, z - 2, x + 2, 25, z + 2, BRONZE);
        m.box(x - 2, 30, z - 2, x + 2, 30, z + 2, VERDIGRIS);
        m.set(x, 28, z, LIGHT);
        m.set(x, 31, z, Blocks.LIGHTNING_ROD);
    }

    private static final class Palette {
        // Full connected blocks suppress the glass grid without opening waterlogged pane joints.
        static final Block GLASS = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "framed_glass"));
    }

    private static final class Model {
        final int x;
        final int y;
        final Block glass;
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

        Model(int x, int y, Block glass) { this.x = x; this.y = y; this.glass = glass; }
        void set(int x, int y, int z, Block block) { set(x, y, z, block.defaultBlockState()); }
        void set(int x, int y, int z, BlockState state) { blocks.put(new BlockPos(this.x + x, this.y + y, z), state); }
        void box(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, block);
        }
        void stair(int x, int y, int z, Direction higher, Block block) {
            set(x, y, z, block.defaultBlockState().setValue(StairBlock.FACING, higher));
        }
        void standingSign(int x, int y, int z, int rotation) {
            set(x, y, z, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation));
        }
    }
}
