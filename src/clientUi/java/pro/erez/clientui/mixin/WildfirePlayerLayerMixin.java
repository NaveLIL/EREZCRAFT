package pro.erez.clientui.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tom.cpm.shared.MinecraftClientAccess;
import com.tom.cpm.shared.definition.ModelDefinitionLoader;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.wildfire.render.GenderLayer", remap = false)
public abstract class WildfirePlayerLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void erezcraft$preserveCustomModel(PoseStack pose, MultiBufferSource buffers, int light,
            LivingEntity entity, float swing, float swingAmount, float partialTick, float age,
            float headYaw, float headPitch, CallbackInfo callback) {
        if (entity instanceof AbstractClientPlayer player && ModList.get().isLoaded("cpm")
                && erezcraft$hasRenderedModel(player.getGameProfile())) {
            callback.cancel();
        }
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static boolean erezcraft$hasRenderedModel(GameProfile profile) {
        var access = MinecraftClientAccess.get();
        if (access == null) return false;
        // CPM's 1.21 NeoForge loader uses GameProfile as its cache key.
        var loader = (ModelDefinitionLoader<GameProfile>) access.getDefinitionLoader();
        var player = loader.getLoadedPlayer(profile);
        return player != null && player.getModelDefinition() != null;
    }
}
