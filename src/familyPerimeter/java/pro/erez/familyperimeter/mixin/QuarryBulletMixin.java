package pro.erez.familyperimeter.mixin;

import com.hbm.entity.projectile.EntityBulletBaseMK4;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.familyperimeter.QuarryDefense;

@Mixin(value = EntityBulletBaseMK4.class, remap = false)
abstract class QuarryBulletMixin {
    @Inject(method = "onImpact", at = @At("HEAD"), cancellable = true)
    private void erez$checkQuarryImpact(HitResult hit, CallbackInfo callback) {
        var bullet = (EntityBulletBaseMK4) (Object) this;
        if (bullet.level() instanceof ServerLevel level
                && bullet.getPersistentData().contains(QuarryDefense.PROJECTILE_ORIGIN)
                && hit instanceof EntityHitResult entityHit
                && !QuarryDefense.permitsProjectile(level,
                    BlockPos.of(bullet.getPersistentData().getLong(QuarryDefense.PROJECTILE_ORIGIN)), entityHit.getEntity())) {
            bullet.discard();
            callback.cancel();
        }
    }
}
