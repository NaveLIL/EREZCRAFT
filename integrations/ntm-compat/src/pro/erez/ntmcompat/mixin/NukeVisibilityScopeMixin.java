package pro.erez.ntmcompat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.ntmcompat.NukeRayChunks;

/** Keep the real Sable-aware clip, including original collision and fluid rules. */
@Mixin(targets="com.hbm.explosion.ExplosionNukeGeneric",remap=false)
public abstract class NukeVisibilityScopeMixin {
    @WrapOperation(method="isObstructed",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"),require=1)
    private static BlockHitResult erez$ray(Level level,ClipContext context,Operation<BlockHitResult> original){
        boolean entered=NukeRayChunks.enterRay(level);
        try{return original.call(level,context);}finally{if(entered)NukeRayChunks.leaveRay();}
    }
}
