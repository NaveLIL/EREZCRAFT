package pro.erez.metro;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

final class M2RollingStock {
    private M2RollingStock() {}

    private static BlockPos p(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    static void place(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    }

    static void buildCar(ServerLevel level, int center, int floor, int origin, boolean northCab, boolean southCab,
                         Block stripe, DyeColor seatColor) {
        BlockState shell = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        BlockState skirt = AllBlocks.RAILWAY_CASING.getDefaultState();
        BlockState window = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        BlockState windscreen = Blocks.LIGHT_GRAY_STAINED_GLASS.defaultBlockState();
        BlockState upperRoof = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState roofEdge = Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState bogey = AllBlocks.SMALL_BOGEY.getDefaultState().setValue(AbstractBogeyBlock.AXIS, Direction.Axis.Z);
        place(level, p(center, floor - 1, origin + 1), bogey);
        place(level, p(center, floor - 1, origin + 9), bogey);
        for (int z = -2; z <= 12; z++) {
            boolean end = z == -2 || z == 12;
            boolean nose = z == -2 && northCab || z == 12 && southCab;
            int halfWidth = nose ? 1 : 2;
            for (int x = -halfWidth; x <= halfWidth; x++) {
                boolean edge = Math.abs(x) == halfWidth;
                place(level, p(center + x, floor, origin + z), edge ? skirt : Blocks.POLISHED_ANDESITE.defaultBlockState());
                place(level, p(center + x, floor + 3, origin + z), edge ? roofEdge : x == 0 && (z == 2 || z == 6 || z == 10)
                        ? Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState() : upperRoof);
            }
            if (end) {
                for (int x = -halfWidth; x <= halfWidth; x++) {
                    place(level, p(center + x, floor + 1, origin + z), nose
                            ? (x == 0 ? stripe : Blocks.PEARLESCENT_FROGLIGHT).defaultBlockState() : skirt);
                    place(level, p(center + x, floor + 2, origin + z), nose || x == 0 ? windscreen : skirt);
                }
                continue;
            }
            for (int x : new int[]{-2, 2}) {
                Direction outward = x < 0 ? Direction.WEST : Direction.EAST;
                boolean doors = z == 3 || z == 4 || z == 9 || z == 10;
                if (doors) {
                    boolean northLeaf = z == 3 || z == 9;
                    // Each leaf slides behind its adjacent wall, away from the center of the doorway.
                    door(level, p(center + x, floor + 1, origin + z), AllBlocks.TRAIN_DOOR.get(), outward, northLeaf == (x > 0));
                } else {
                    BlockState sidePaint = z == -1 || z == 11 ? shell : stripe.defaultBlockState();
                    place(level, p(center + x, floor + 1, origin + z), sidePaint);
                    place(level, p(center + x, floor + 2, origin + z), z == -1 || z == 11 ? shell : window);
                }
            }
        }
        for (int z : new int[]{0, 11}) {
            if (z == 0 && !northCab || z == 11 && !southCab) continue;
            Direction facing = z == 0 ? Direction.NORTH : Direction.SOUTH;
            if (northCab != southCab) facing = facing.getOpposite();
            place(level, p(center, floor + 1, origin + z), AllBlocks.TRAIN_CONTROLS.getDefaultState()
                    .setValue(HorizontalDirectionalBlock.FACING, facing));
            if (northCab != southCab) {
                place(level, p(center, floor + 1, origin + (z == 0 ? 1 : 10)),
                        AllBlocks.SEATS.get(DyeColor.GRAY).getDefaultState());
            }
        }
        int[] rows = northCab || southCab ? new int[]{5, 6, 7} : new int[]{1, 5, 6, 7};
        for (int z : rows) {
            for (int x : new int[]{-1, 1}) {
                place(level, p(center + x, floor + 1, origin + z), AllBlocks.SEATS.get(seatColor).getDefaultState());
            }
        }
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(
                p(center - 2, floor - 1, origin - 2), p(center + 2, floor + 3, origin + 12))));
    }

    static void door(ServerLevel level, BlockPos lower, DoorBlock block, Direction side, boolean left) {
        BlockState state = block.defaultBlockState().setValue(DoorBlock.FACING, side)
                .setValue(DoorBlock.HINGE, left ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
        place(level, lower, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        place(level, lower.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

}
