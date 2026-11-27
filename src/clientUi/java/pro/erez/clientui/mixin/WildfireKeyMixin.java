package pro.erez.clientui.mixin;

import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Pseudo
@Mixin(targets = "com.wildfire.main.WildfireEventHandler", remap = false)
public abstract class WildfireKeyMixin {
    @ModifyConstant(method = "<clinit>", constant = @Constant(intValue = GLFW.GLFW_KEY_G))
    private static int erezcraft$appearanceKey(int originalKey) {
        return GLFW.GLFW_KEY_F8;
    }
}
