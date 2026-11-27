package pro.erez.ntmcompat.mixin;

import com.hbm.backport.client.blockmodel.BlockStateModels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Converted source models are scratch data for occlusion/section preparation.
 * Published adapters retain the models they actually render. Drop the redundant
 * lookup cache after publication instead of retaining it until the next bake.
 */
@Mixin(targets="com.hbm.backport.client.blockmodel.BlockModels",remap=false)
public abstract class NtmBakeCacheMixin {
    @Inject(method="bakingCompleted",at=@At("RETURN"),require=1)
    private static void erez$releaseScratchModels(CallbackInfo ci){BlockStateModels.invalidate();}
}
