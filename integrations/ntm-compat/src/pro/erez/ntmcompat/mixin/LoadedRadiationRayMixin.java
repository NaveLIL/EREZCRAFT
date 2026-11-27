package pro.erez.ntmcompat.mixin;

import com.hbm.backport.SubLevelSpace;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Honor upstream's loaded-only shielding rule: a pending holder is not a FULL chunk. */
@Mixin(targets="com.hbm.util.ContaminationUtil",remap=false)
public abstract class LoadedRadiationRayMixin {
    @Redirect(method="radiate(Lnet/minecraft/world/level/Level;DDDDDLcom/hbm/util/ContaminationUtil$ContaminationType;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;isLoaded(Lnet/minecraft/core/BlockPos;)Z"),require=1)
    private static boolean erez$fullyLoaded(Level level,BlockPos pos){
        if(level instanceof ServerLevel server&&server.getServer().isSameThread()&&!SubLevelSpace.inSubLevel(level,pos.getX(),pos.getZ()))
            return !server.isOutsideBuildHeight(pos)&&server.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
        return level.isLoaded(pos);
    }
}
