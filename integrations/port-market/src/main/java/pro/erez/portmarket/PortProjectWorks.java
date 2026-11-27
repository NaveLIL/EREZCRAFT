package pro.erez.portmarket;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pro.erez.interstice.ship.SkatShips;

/** Construction only alters the surveyed air above a fixed foundation. Saved progress can recreate a missing stage. */
final class PortProjectWorks {
    record Cell(BlockState state, int phase, boolean needsFoundation, String sign) {}

    private PortProjectWorks() {}

    static Map<BlockPos, Cell> plan(PortProjectData.Site site) {
        Map<BlockPos, Cell> plan = new LinkedHashMap<>();
        var counter = site.counter();
        var bollard = site.bollard();
        var front = face(counter, bollard);
        var back = front.getOpposite();
        var side = front.getClockWise();
        put(plan, counter, Blocks.SMOOTH_STONE.defaultBlockState(), 0, true);
        var rotation = front.get2DDataValue() * 4;
        sign(plan, counter.above(), rotation, 0, false, "erez_port_market.project.sign.building");
        put(plan, site.source(), Blocks.POLISHED_ANDESITE.defaultBlockState(), 0, true);
        var sourceRotation = face(site.source(), site.sourceBollard()).get2DDataValue() * 4;
        sign(plan, site.source().above(), sourceRotation, 0, false, "erez_port_market.project.sign.freight");
        for (int z = 1; z <= 3; z++) {
            for (int x = -2; x <= 2; x++) {
                var base = counter.relative(back, z).relative(side, x);
                BlockState state = z == 1 && x == 0 ? Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, back)
                        : (x & 1) == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState();
                put(plan, base, state, 1, true);
            }
        }
        for (int x : new int[]{-2, 2}) {
            for (int z : new int[]{1, 3}) {
                var pole = counter.relative(back, z).relative(side, x).above();
                put(plan, pole, Blocks.ANDESITE_WALL.defaultBlockState(), 2, false);
                put(plan, pole.above(), Blocks.LANTERN.defaultBlockState(), 2, false);
            }
        }
        var pump = counter.relative(back, 2).above();
        put(plan, pump, Blocks.WAXED_CUT_COPPER.defaultBlockState(), 3, false);
        put(plan, pump.above(), Blocks.LIGHTNING_ROD.defaultBlockState(), 3, false);
        var separator = counter.relative(back, 3).above();
        put(plan, separator, Blocks.BARREL.defaultBlockState(), 3, false);
        for (int x : new int[]{-1, 1}) {
            put(plan, separator.relative(side, x), Blocks.WAXED_CUT_COPPER.defaultBlockState(), 3, false);
        }
        return plan;
    }

    private static Direction face(BlockPos counter, BlockPos bollard) {
        int dx = bollard.getX() - counter.getX();
        int dz = bollard.getZ() - counter.getZ();
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST)
                : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private static void put(Map<BlockPos, Cell> plan, BlockPos pos, BlockState state, int phase, boolean needsFoundation) {
        plan.put(pos, new Cell(state, phase, needsFoundation, null));
    }

    private static void sign(Map<BlockPos, Cell> plan, BlockPos pos, int rotation, int phase, boolean needsFoundation, String key) {
        plan.put(pos, new Cell(Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rotation), phase,
                needsFoundation, key));
    }

    static boolean suitable(ServerLevel level, PortProjectData.Site site) {
        if (plan(site).containsKey(site.bollard()) || plan(site).containsKey(site.sourceBollard())) return false;
        if (!bollard(level, site.bollard()) || !bollard(level, site.sourceBollard())) return false;
        for (var entry : plan(site).entrySet()) {
            var pos = entry.getKey();
            if (!PortProject.loaded(level, pos) || !level.getBlockState(pos).isAir() || !level.getFluidState(pos).isEmpty()) return false;
            if (entry.getValue().needsFoundation() && !dryFoundation(level, pos.below())) return false;
        }
        return true;
    }

    static boolean reconcile(ServerLevel level, PortProjectData.Site site, int stage, boolean source) {
        var plan = plan(site);
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            var cell = entry.getValue();
            if (cell.phase() > stage || atSource(site, pos) != source) continue;
            if (!PortProject.loaded(level, pos) || !level.getFluidState(pos).isEmpty()) return false;
            var current = level.getBlockState(pos);
            if (!current.isAir() && !current.is(cell.state().getBlock())) return false;
            if (cell.needsFoundation() && !dryFoundation(level, pos.below())) return false;
        }
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            var cell = entry.getValue();
            if (cell.phase() > stage || atSource(site, pos) != source) continue;
            if (level.getBlockState(pos).isAir()) level.setBlockAndUpdate(pos, cell.state());
            if (cell.sign() == null || !(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) continue;
            String label = pos.equals(site.counter().above()) && stage == PortProject.COMPLETE
                    ? "erez_port_market.project.sign.fuel" : cell.sign();
            var line = Component.translatable(label);
            if (!line.equals(sign.getFrontText().getMessage(0, false))) {
                sign.setText(sign.getFrontText().setMessage(0, line), true);
                sign.setWaxed(true);
                var state = level.getBlockState(pos);
                level.sendBlockUpdated(pos, state, state, 3);
            }
        }
        return true;
    }

    private static boolean atSource(PortProjectData.Site site, BlockPos pos) {
        return pos.equals(site.source()) || pos.equals(site.source().above());
    }

    private static boolean dryFoundation(ServerLevel level, BlockPos pos) {
        return PortProject.loaded(level, pos) && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)
                && !level.getBlockState(pos).is(Blocks.MAGMA_BLOCK);
    }

    private static boolean bollard(ServerLevel level, BlockPos at) {
        return PortProject.loaded(level, at) && level.getBlockState(at).is(SkatShips.BOLLARD.get())
                && level.getFluidState(at).isEmpty() && dryFoundation(level, at.below());
    }
}
