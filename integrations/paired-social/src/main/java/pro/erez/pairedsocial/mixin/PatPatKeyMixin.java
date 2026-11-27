package pro.erez.pairedsocial.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.lopymine.patpat.client.keybinding.KeybindingCombination;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.lopymine.patpat.client.keybinding.PatPatKeybinding", remap = false)
public abstract class PatPatKeyMixin {
    @Inject(method = "getDefaultCombination", at = @At("HEAD"), cancellable = true)
    private static void defaultPatKey(CallbackInfoReturnable<KeybindingCombination> callback) {
        callback.setReturnValue(new KeybindingCombination(
            null, InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F7)));
    }
}
