package pro.erez.ntmcompat.mixin;

import com.hbm.backport.SubLevelNuke;
import com.hbm.util.ChunkUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import pro.erez.ntmcompat.ClaimGuard;

/** The explicit NTM Sable pass bypasses the world-chunk bulk pipeline. */
@Mixin(value=SubLevelNuke.class,remap=false)
public abstract class SubLevelNukeClaimMixin {
    @Redirect(method={"craterIn","fallout"},at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),require=4)
    private static boolean erez$protectPlotCell(ServerLevel level,BlockPos pos,BlockState state,int flags){
        return !ClaimGuard.blocksAt(level,pos)&&level.setBlock(pos,state,flags);
    }
    @Redirect(method="craterIn",at=@At(value="INVOKE",target="Lcom/hbm/util/ChunkUtil;dispatchRemovalHook(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"),require=1)
    private static void erez$retainProtectedInventory(ServerLevel level,BlockPos pos,BlockState oldState,BlockState newState){
        if(!ClaimGuard.blocksAt(level,pos))ChunkUtil.dispatchRemovalHook(level,pos,oldState,newState);
    }
}
