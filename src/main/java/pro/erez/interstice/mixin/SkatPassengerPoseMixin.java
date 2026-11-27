package pro.erez.interstice.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.interstice.client.SkatPassengerPose;

@Mixin(PlayerRenderer.class)
public abstract class SkatPassengerPoseMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At("HEAD"))
    private void interstice$skatBodyTilt(AbstractClientPlayer player, PoseStack stack, float age, float bodyYaw,
                                         float partialTick, float scale, CallbackInfo ci) {
        if (!(player instanceof RemotePlayer remote)) return;
        var mods = ModList.get();
        if (mods.isLoaded("aeronautics") && mods.isLoaded("sable") && mods.isLoaded("create")) {
            SkatPassengerPose.apply(remote, stack, partialTick);
        }
    }
}
