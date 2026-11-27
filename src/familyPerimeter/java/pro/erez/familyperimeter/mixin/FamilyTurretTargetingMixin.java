package pro.erez.familyperimeter.mixin;

import com.hbm.backport.storage.ValueOutput;
import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretMaxwell;
import com.hbm.blockentity.turret.BlockEntityTurretTauon;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.familyperimeter.FamilyPerimeter;

@Mixin(value = BlockEntityTurretBaseNT.class, remap = false)
abstract class FamilyTurretTargetingMixin {
    @Inject(method = "entityAcceptableTarget", at = @At("HEAD"), cancellable = true)
    private void erez$selectTargets(Entity target, CallbackInfoReturnable<Boolean> result) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (FamilyPerimeter.manages(turret)) result.setReturnValue(erez$eligible(turret, target));
    }

    @Inject(method = "entityInLOS", at = @At("HEAD"), cancellable = true)
    private void erez$restrictLineOfSight(Entity target, CallbackInfoReturnable<Boolean> result) {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (!FamilyPerimeter.manages(turret)) return;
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
        return (turret instanceof BlockEntityTurretTauon || turret instanceof BlockEntityTurretMaxwell)
                && FamilyPerimeter.permits(turret, target);
    }

    @Unique
    private void erez$clearNativeCategories() {
        var turret = (BlockEntityTurretBaseNT) (Object) this;
        if (!FamilyPerimeter.manages(turret)) return;
        turret.targetPlayers = false;
        turret.targetMobs = false;
        turret.targetAnimals = false;
        turret.targetMachines = false;
    }
}
