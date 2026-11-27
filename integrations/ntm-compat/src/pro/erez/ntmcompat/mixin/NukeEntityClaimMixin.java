package pro.erez.ntmcompat.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.ntmcompat.ClaimGuard;

/** Protect against all three direct effects: damage, ignition and impulse. */
@Mixin(targets="com.hbm.explosion.ExplosionNukeGeneric",remap=false)
public abstract class NukeEntityClaimMixin {
    @Inject(method="isExplosionExempt",at=@At("HEAD"),cancellable=true,require=1)
    private static void erez$claimExemption(Entity entity,CallbackInfoReturnable<Boolean> result){
        if(ClaimGuard.blocksEntityExplosion(entity))result.setReturnValue(true);
    }
}
