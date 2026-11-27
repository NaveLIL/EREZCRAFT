package pro.erez.ntmcompat.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.ntmcompat.NukeRayChunks;

@Mixin(Level.class)
public abstract class NukeRayLevelMixin {
    @Inject(method="getBlockState",at=@At("HEAD"),cancellable=true,require=1)
    private void erez$unknownBlock(BlockPos pos,CallbackInfoReturnable<BlockState> result){
        if(NukeRayChunks.unknown((Level)(Object)this,pos))result.setReturnValue(Blocks.BARRIER.defaultBlockState());
    }
    @Inject(method="getFluidState",at=@At("HEAD"),cancellable=true,require=1)
    private void erez$unknownFluid(BlockPos pos,CallbackInfoReturnable<FluidState> result){
        if(NukeRayChunks.unknown((Level)(Object)this,pos))result.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }
}
