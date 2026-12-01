package pro.erez.metro;

import com.google.gson.JsonObject;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;

final class M2MainlineLayout {
    static final int SPACING = 16;
    static final int BOARD_HEIGHT = 5;
    static final int MIN_ORIGIN_Y = -45;
    static final int MAX_ORIGIN_Y = 15;
    private static final int MAX_LENGTH = 3200;

    record Curve(BlockPos from, BlockPos to) {}
    record Signal(BlockPos post, BlockPos rail, boolean positive) {}

    final int y, homeX, homeZ, bunkerX, bunkerZ, diagonalStart, diagonalEnd;
    final boolean reflected;
    final int trainCount, carriageCount;
    final String code;
    final List<MetroTrain.Stop> stops;
    final List<M2MainlineLift.Site> lifts;
    final List<Curve> turns;
    final List<Curve> crossovers;
    final List<Signal> signals;

    M2MainlineLayout(int y, int homeX, int homeZ, int bunkerX, int bunkerZ,
                     int homeLiftZ, int homeElevatedFloor, int bunkerLiftZ, int bunkerElevatedFloor) {
        this("М2", y, homeX, homeZ, bunkerX, bunkerZ, "Семейный дом", "Бункер",
                homeLiftZ, homeElevatedFloor, 7, bunkerLiftZ, bunkerElevatedFloor, 2, false, 2, 3);
    }

    M2MainlineLayout(String code, int y, int homeX, int homeZ, int bunkerX, int bunkerZ,
                     String start, String end, int homeLiftZ, int homeElevatedFloor, int homeSteps,
                     int bunkerLiftZ, int bunkerElevatedFloor, int bunkerSteps, boolean reflected,
                     int trainCount, int carriageCount) {
        int offset = bunkerX - homeX;
        if (offset < 32 || offset > 1500 || y < MIN_ORIGIN_Y || y > MAX_ORIGIN_Y
                || homeZ - bunkerZ < offset + 120 || homeZ - bunkerZ > MAX_LENGTH
                || trainCount < 1 || trainCount > 2 || carriageCount < 2 || carriageCount > 3) {
            throw new IllegalArgumentException("Invalid M2 map bounds");
        }
        this.code = code;
        this.reflected = reflected;
        this.trainCount = trainCount;
        this.carriageCount = carriageCount;
        this.y = y;
        this.homeX = homeX;
        this.homeZ = homeZ;
        this.bunkerX = bunkerX;
        this.bunkerZ = bunkerZ;
        diagonalStart = homeZ - 50;
        diagonalEnd = diagonalStart - (offset - 16);
        stops = List.of(
                stop(homeX, homeZ + 41, 4, false, start + " · Прибытие"),
                stop(homeX, homeZ + 153, -4, false, (code.equals("М2") ? "Дом" : start) + " · Оборот"),
                stop(homeX + SPACING, homeZ, -4, true, start + " · Отправление"),
                stop(bunkerX + SPACING, bunkerZ - 46, -4, true, end + " · Прибытие"),
                stop(bunkerX + SPACING, bunkerZ - 158, 4, true, end + " · Оборот"),
                stop(bunkerX, bunkerZ, 4, false, end + " · Отправление"));
        lifts = List.of(new M2MainlineLift.Site(start, worldX(homeX + 7), homeLiftZ, homeElevatedFloor, y + 2, homeSteps),
                new M2MainlineLift.Site(end, worldX(bunkerX + 8), bunkerLiftZ, bunkerElevatedFloor, y + 2, bunkerSteps));
        turns = List.of(
                curve(homeX, diagonalStart + 20, homeX + 8, diagonalStart),
                curve(bunkerX - 8, diagonalEnd, bunkerX, diagonalEnd - 20),
                curve(homeX + SPACING, diagonalStart + 20, homeX + SPACING + 8, diagonalStart),
                curve(bunkerX + SPACING - 8, diagonalEnd, bunkerX + SPACING, diagonalEnd - 20));
        crossovers = List.of(
                curve(homeX, homeZ + 103, homeX + 8, homeZ + 79),
                curve(homeX + 8, homeZ + 79, homeX + SPACING, homeZ + 55),
                curve(bunkerX + SPACING, bunkerZ - 108, bunkerX + 8, bunkerZ - 84),
                curve(bunkerX + 8, bunkerZ - 84, bunkerX, bunkerZ - 60));
        signals = List.of(
                signal(homeX, homeZ + 60, -4, false),
                signal(homeX + SPACING, homeZ + 49, 4, true),
                signal(homeX + SPACING, homeZ - 7, 4, true),
                signal(bunkerX + SPACING, bunkerZ - 65, 4, true),
                signal(bunkerX, bunkerZ - 54, -4, false),
                signal(bunkerX, bunkerZ + 9, -4, false));
    }

    static M2MainlineLayout overworld() {
        return new M2MainlineLayout(-16, -795, 3002, -103, 1588, 3019, 72, 1602, 64);
    }

    static M2MainlineLayout extension(JsonObject row) {
        var p = row.getAsJsonArray("params");
        if (p == null || p.size() != 13) throw new IllegalArgumentException("Invalid metro extension layout");
        return new M2MainlineLayout(row.get("line").getAsString(), p.get(0).getAsInt(),
                p.get(1).getAsInt(), p.get(2).getAsInt(), p.get(3).getAsInt(), p.get(4).getAsInt(),
                row.get("start").getAsString(), row.get("end").getAsString(),
                p.get(5).getAsInt(), p.get(6).getAsInt(), p.get(7).getAsInt(),
                p.get(8).getAsInt(), p.get(9).getAsInt(), p.get(10).getAsInt(),
                p.get(11).getAsBoolean(), 1, p.get(12).getAsInt());
    }

    boolean isPlatform(int index) {
        return index != 1 && index != 4;
    }

    int minimumZ() {
        return bunkerZ - 175;
    }

    int maximumZ() {
        return homeZ + 170;
    }

    int axisX(int z) {
        if (z >= diagonalStart + 12) return homeX;
        if (z > diagonalStart) {
            int fromAnchor = diagonalStart + 12 - z;
            return homeX + (int) Math.round(8 * Math.pow(fromAnchor / 12.0, 1.6));
        }
        if (z >= diagonalEnd) return homeX + 8 + diagonalStart - z;
        if (z <= diagonalEnd - 12) return bunkerX;
        int fromAnchor = z - (diagonalEnd - 12);
        return bunkerX - (int) Math.round(8 * Math.pow(fromAnchor / 12.0, 1.6));
    }

    int worldX(int x) {
        return reflected ? -x : x;
    }

    Map<BlockPos, BlockState> blueprint() {
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        int previousCenter = axisX(minimumZ());
        for (int z = minimumZ(); z <= maximumZ(); z++) {
            int west = axisX(z);
            boolean diagonal = west != previousCenter || z >= diagonalEnd - 17 && z <= diagonalStart + 17;
            int margin = diagonal ? 7 : 5;
            int a = west - margin, b = west + SPACING + margin;
            if (z < bunkerZ - 108) a = west + SPACING - margin;
            if (z > homeZ + 103) b = west + margin;
            tunnelRow(plan, z, a, b, z == minimumZ() || z == maximumZ());
            if (z >= bunkerZ + 23 && z <= homeZ - 15) {
                // Offset changes by at most one block per row. The shared column seals the diagonal seam.
                for (int x = Math.min(west, previousCenter) + SPACING / 2;
                        x <= Math.max(west, previousCenter) + SPACING / 2; x++) {
                    for (int wallY = y; wallY < y + 8; wallY++) {
                        put(plan, x, wallY, z, (wallY == y + 3 ? Blocks.TUFF_BRICKS : Blocks.POLISHED_TUFF));
                    }
                }
            }
            previousCenter = west;
        }
        for (var shift : new int[]{0, SPACING}) {
            for (int z = diagonalStart + 20; z <= (shift == 0 ? maximumZ() - 1 : homeZ + 55); z++)
                track(plan, homeX + shift, z, TrackShape.ZO);
            for (int z = diagonalEnd; z <= diagonalStart; z++)
                track(plan, homeX + shift + 8 + diagonalStart - z, z, TrackShape.ND);
            for (int z = shift == 0 ? bunkerZ - 60 : minimumZ() + 1; z <= diagonalEnd - 20; z++)
                track(plan, bunkerX + shift, z, TrackShape.ZO);
        }
        for (var c : crossovers) track(plan, worldX(c.to().getX()), c.to().getZ(), TrackShape.ZO);

        island(plan, homeX, homeZ - 12, homeZ + 53);
        island(plan, bunkerX, bunkerZ - 58, bunkerZ + 21);
        if (reflected) {
            var mirrored = new LinkedHashMap<BlockPos, BlockState>();
            plan.forEach((p, state) -> mirrored.put(new BlockPos(worldX(p.getX()), p.getY(), p.getZ()),
                    state.mirror(Mirror.FRONT_BACK)));
            plan = mirrored;
        }
        for (int i = 0; i < stops.size(); i++) {
            if (!isPlatform(i)) continue;
            var wall = FamilyMetroBoard.wallAt(stops.get(i), BOARD_HEIGHT);
            for (int offset = -2; offset <= 2; offset++) {
                put(plan, wall.getX(), wall.getY(), wall.getZ() + offset, Blocks.POLISHED_DEEPSLATE);
                put(plan, wall.getX(), wall.getY() + 1, wall.getZ() + offset, Blocks.TUFF_BRICKS);
                if (offset == 0 || Math.abs(offset) == 2) put(plan, wall.getX(), wall.getY() + 2, wall.getZ() + offset,
                        Blocks.VERDANT_FROGLIGHT);
            }
        }
        for (var lift : lifts) lift.plan(plan);
        return plan;
    }

    private void tunnelRow(Map<BlockPos, BlockState> plan, int z, int a, int b, boolean cap) {
        for (int x = a; x <= b; x++) {
            boolean edge = x - a < 2 || b - x < 2;
            for (int atY = y - 2; atY <= y + 8; atY++) {
                Block material = Blocks.AIR;
                if (atY == y - 2) material = Blocks.DEEPSLATE_BRICKS;
                else if (atY == y - 1) material = Blocks.POLISHED_DEEPSLATE;
                else if (atY == y + 8 || edge || cap) material = z % 12 == 0 ? Blocks.TUFF_BRICKS : Blocks.POLISHED_TUFF;
                if (atY == y + 8 && z % 9 == 0 && (x == a + 3 || x == b - 3))
                    material = Blocks.PEARLESCENT_FROGLIGHT;
                put(plan, x, atY, z, material);
            }
        }
    }

    private void island(Map<BlockPos, BlockState> plan, int west, int start, int end) {
        for (int x = west + 3; x <= west + SPACING - 3; x++) {
            for (int z = start; z <= end; z++) {
                put(plan, x, y, z, Blocks.POLISHED_DEEPSLATE);
                put(plan, x, y + 1, z, Blocks.DEEPSLATE_BRICKS);
                boolean edge = x == west + 3 || x == west + SPACING - 3;
                Block surface = edge ? (z % 5 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.YELLOW_CONCRETE)
                        : z % 8 == 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE;
                put(plan, x, y + 2, z, surface);
            }
        }
    }

    private void track(Map<BlockPos, BlockState> plan, int x, int z, TrackShape shape) {
        plan.put(new BlockPos(x, y, z), AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, shape));
    }

    private MetroTrain.Stop stop(int x, int z, int offset, boolean positive, String name) {
        return new MetroTrain.Stop(new BlockPos(worldX(x + offset), y, z), new BlockPos(worldX(x), y, z), positive, name);
    }

    private Curve curve(int x, int z, int otherX, int otherZ) {
        return new Curve(new BlockPos(worldX(x), y, z), new BlockPos(worldX(otherX), y, otherZ));
    }

    private Signal signal(int x, int z, int offset, boolean positive) {
        return new Signal(new BlockPos(worldX(x + offset), y, z), new BlockPos(worldX(x), y, z), positive);
    }

    static void put(Map<BlockPos, BlockState> plan, int x, int y, int z, Block block) {
        plan.put(new BlockPos(x, y, z), block.defaultBlockState());
    }
}
