package pro.erez.familyplanning.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.familyplanning.client.FamilyPlanningClient;

@Pseudo
@Mixin(targets = "com.wildfire.render.GenderLayer", remap = false)
public abstract class WildfireStageMixin {
    // Wildfire 3.2.2 reads this value once, after its own render guards, for the mesh and both transforms.
    @ModifyExpressionValue(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lcom/wildfire/physics/BreastPhysics;getBreastSize(F)F"),
            remap = false, require = 0)
    private float erez$previewStage(float original, @Local(argsOnly = true) LivingEntity entity) {
        return FamilyPlanningClient.resizeWildfireAppearance(entity, original);
    }
}
