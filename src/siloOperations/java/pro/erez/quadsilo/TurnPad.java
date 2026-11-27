package pro.erez.quadsilo;

import com.hbm.blockentity.bomb.BlockEntityLaunchPadLarge;
import com.hbm.blocks.bomb.LaunchPadLarge;
import com.hbm.blocks.multiblock.BlockMultiblockCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** Changes only the facing of an installed, inactive square NTM platform. */
public final class TurnPad {
    private TurnPad() {}

    public static boolean faceSouth(ServerLevel level, BlockPos center) {
        if (!level.getServer().isSameThread() || !level.hasChunkAt(center)) {
            throw new IllegalStateException("The platform chunk must be loaded on the server thread");
        }
        var current = level.getBlockState(center);
        if (!(current.getBlock() instanceof LaunchPadLarge) ||
                !(level.getBlockEntity(center) instanceof BlockEntityLaunchPadLarge platform)) {
            throw new IllegalStateException("No installed large platform at " + center.toShortString());
        }
        Direction facing = BlockMultiblockCore.coreFacing(current);
        if (facing == Direction.SOUTH) return false;
        if (facing != Direction.NORTH || platform.hasFuel() || platform.canLaunch()
                || level.hasNeighborSignal(center)) {
            throw new IllegalStateException("The installed platform must be inactive and face north");
        }
        return level.setBlock(center, current.setValue(BlockMultiblockCore.FACING, Direction.SOUTH),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
