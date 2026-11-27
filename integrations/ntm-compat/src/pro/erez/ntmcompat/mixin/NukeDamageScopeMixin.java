package pro.erez.ntmcompat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.ntmcompat.NukeRayChunks;

/** Other weapons with one-shot damage keep their original visibility semantics. */
@Mixin(targets="com.hbm.entity.logic.EntityNukeExplosionMK5",remap=false)
public abstract class NukeDamageScopeMixin {
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lcom/hbm/explosion/ExplosionNukeGeneric;dealDamage(Lnet/minecraft/world/level/Level;DDDD)V"),require=1)
    private void erez$mk5Damage(Level level,double x,double y,double z,double radius,Operation<Void> original){
        boolean old=NukeRayChunks.enterMk5();
        try{original.call(level,x,y,z,radius);}finally{NukeRayChunks.leaveMk5(old);}
    }
}
