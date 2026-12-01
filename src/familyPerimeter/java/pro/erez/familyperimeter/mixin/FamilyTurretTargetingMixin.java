package pro.erez.familyperimeter.mixin;

import com.hbm.backport.storage.ValueOutput;
import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretMaxwell;
import com.hbm.blockentity.turret.BlockEntityTurretSentry;
import com.hbm.blockentity.turret.BlockEntityTurretTauon;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.familyperimeter.FamilyPerimeter;
import pro.erez.familyperimeter.FamilyArtillery;
import pro.erez.familyperimeter.QuarryDefense;

@Mixin(value = BlockEntityTurretBaseNT.class, remap = false)
abstract class FamilyTurretTargetingMixin {
    @ModifyArg(method = "spawnBullet", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private Entity erez$markQuarryBullet(Entity bullet) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (turret instanceof BlockEntityTurretSentry && QuarryDefense.manages(turret)) {
            bullet.getPersistentData().putLong(QuarryDefense.PROJECTILE_ORIGIN, turret.getBlockPos().asLong());
        }
        return bullet;
    }

    @Inject(method = "entityAcceptableTarget", at = @At("HEAD"), cancellable = true)
    private void erez$selectTargets(Entity target, CallbackInfoReturnable<Boolean> result) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (erez$managed(turret)) result.setReturnValue(erez$eligible(turret, target));
    }

    @Inject(method = "entityInLOS", at = @At("HEAD"), cancellable = true)
    private void erez$restrictLineOfSight(Entity target, CallbackInfoReturnable<Boolean> result) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (!erez$managed(turret)) return;
        if (!erez$eligible(turret, target)) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void erez$resetNativeCategoriesBeforeTick(CallbackInfo callback) {
        erez$clearNativeCategories();
    }

    @Inject(method = "saveAdditional", at = @At("HEAD"))
    private void erez$resetNativeCategoriesBeforeSave(ValueOutput output, CallbackInfo callback) {
        erez$clearNativeCategories();
    }

    @Unique
    private static boolean erez$eligible(BlockEntityTurretBaseNT turret, Entity target) {
        if (FamilyArtillery.manages(turret)) return FamilyArtillery.permits(turret, target);
        if (QuarryDefense.manages(turret)) return QuarryDefense.permits(turret, target);
        return (turret instanceof BlockEntityTurretTauon || turret instanceof BlockEntityTurretMaxwell)
                && FamilyPerimeter.permits(turret, target);
    }

    @Unique
    private static boolean erez$managed(BlockEntityTurretBaseNT turret) {
        return QuarryDefense.manages(turret) || FamilyPerimeter.manages(turret) || FamilyArtillery.manages(turret);
    }

    @Unique
    private void erez$clearNativeCategories() {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (!erez$managed(turret)) return;
        turret.targetPlayers = false;
        turret.targetMobs = false;
        turret.targetAnimals = false;
        turret.targetMachines = false;
    }
}
