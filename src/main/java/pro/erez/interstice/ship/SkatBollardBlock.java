package pro.erez.interstice.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SkatBollardBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(box(3, 0, 3, 13, 2, 13),
        box(5, 2, 5, 11, 9, 11), box(3, 8, 4, 13, 11, 12));

    public SkatBollardBlock() {
        super(Properties.ofFullCopy(Blocks.IRON_BLOCK).strength(4, 12).noOcclusion().pushReaction(PushReaction.BLOCK));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos at, CollisionContext collision) {
        return SHAPE;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos at, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server) SkatDock.useBollard(server, at, false);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos at,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.LEAD)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer server) SkatDock.useBollard(server, at, true);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
