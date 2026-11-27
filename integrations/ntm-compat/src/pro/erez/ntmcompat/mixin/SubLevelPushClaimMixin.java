package pro.erez.ntmcompat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.ntmcompat.ClaimGuard;

/** Prevent nuclear blast impulses from moving a protected rigid build out of its claim. */
@Mixin(targets="com.hbm.backport.SubLevelPush",remap=false)
public abstract class SubLevelPushClaimMixin {
    @WrapOperation(method="blast",at=@At(value="INVOKE",target="Lcom/hbm/backport/SablePhysics;push(Ldev/ryanhcode/sable/companion/SubLevelAccess;Lnet/minecraft/world/phys/Vec3;DDZ)V"),require=1)
    private static void erez$physicalClaim(SubLevelAccess sub,Vec3 direction,double impulse,double maximum,boolean exposed,
            Operation<Void> original,Level level,Vec3 centre,double reach,double power){
        if(level instanceof ServerLevel server&&ClaimGuard.blocksPhysicsBlast(server,sub))return;
        original.call(sub,direction,impulse,maximum,exposed);
    }
}
