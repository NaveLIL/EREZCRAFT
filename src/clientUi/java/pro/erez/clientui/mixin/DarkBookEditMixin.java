package pro.erez.clientui.mixin;

import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import pro.erez.clientui.BookPageJump;
import pro.erez.clientui.DarkTheme;

@Mixin(value = BookEditScreen.class, remap = false)
public abstract class DarkBookEditMixin implements BookPageJump.Editor {
    @Shadow(remap = false) private int currentPage;
    @Shadow(remap = false) private boolean isSigning;
    @Shadow(remap = false) private int getNumPages() { throw new AssertionError(); }
    @Shadow(remap = false) private void updateButtonVisibility() { throw new AssertionError(); }
    @Shadow(remap = false) private void clearDisplayCacheAfterPageChange() { throw new AssertionError(); }

    @Override
    public void erez$goToDraftPage(int index) {
        if (isSigning || index < 0 || index >= getNumPages() || index == currentPage) return;
        currentPage = index;
        updateButtonVisibility();
        clearDisplayCacheAfterPageChange();
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawWordWrap(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/FormattedText;IIII)V"),
        index = 5)
    private int signingText(int color) {
        return DarkTheme.textColor(color);
    }

    @ModifyArg(method = "renderCursor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V"), index = 4)
    private int cursor(int color) {
        return DarkTheme.textColor(color);
    }

    @ModifyArg(method = "renderCursor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"),
        index = 4)
    private int endCursor(int color) {
        return DarkTheme.textColor(color);
    }
}
