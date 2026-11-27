package pro.erez.clientui.mixin;

import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Pseudo
@Mixin(targets = "ru.svyaton.bookpaste.BookPasteHotkeys", remap = false)
public abstract class BookPasteKeyMixin {
    @ModifyConstant(method = "<clinit>", constant = @Constant(intValue = GLFW.GLFW_KEY_F8))
    private static int erezcraft$unboundBookPasteFormatKey(int originalKey) {
        return GLFW.GLFW_KEY_UNKNOWN;
    }
}
