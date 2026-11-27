package pro.erez.clientui.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.LecternScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.BookPageJump;
import pro.erez.clientui.DarkTheme;

@Mixin(value = {BookViewScreen.class, BookEditScreen.class}, remap = false)
public abstract class DarkBookMixin implements BookPageJump.Book {
    @Shadow(remap = false) private int currentPage;
    @Shadow(remap = false) private int getNumPages() { throw new AssertionError(); }
    @Unique private Rect2i erez$pageNumberBounds;
    @Unique private int erez$mouseX;
    @Unique private int erez$mouseY;

    @Override public Rect2i erez$pageNumberBounds() { return erez$pageNumberBounds; }
    @Override public int erez$pageCount() { return getNumPages(); }
    @Override public int erez$currentPage() { return currentPage; }

    @Override
    public void erez$goToPage(int index) {
        if (index < 0 || index >= getNumPages() || index == currentPage) return;
        Screen screen = (Screen) (Object) this;
        if (screen instanceof BookViewScreen reader) reader.setPage(index);
        else if (screen instanceof BookPageJump.Editor editor) editor.erez$goToDraftPage(index);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void beginBookRender(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo callback) {
        erez$pageNumberBounds = null;
        erez$mouseX = mouseX;
        erez$mouseY = mouseY;
    }

    @Redirect(method = "renderBackground", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"))
    private void darkBook(GuiGraphics graphics, ResourceLocation texture, int x, int y, int u, int v, int width, int height) {
        DarkTheme.book(graphics, texture, x, y, u, v, width, height, 256, 256);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"))
    private int componentText(GuiGraphics graphics, Font font, Component text, int x, int y, int color, boolean shadow) {
        if (text.getContents() instanceof TranslatableContents label && label.getKey().equals("book.pageIndicator")
                && getNumPages() > 1 && !((Object) this instanceof LecternScreen)) {
            // Scribble moves the whole page with a pose translation.
            var position = graphics.pose().last().pose().transformPosition(x, y, 0, new Vector3f());
            erez$pageNumberBounds = new Rect2i(Math.round(position.x) - 2, Math.round(position.y) - 2,
                font.width(text) + 4, font.lineHeight + 4);
            if (erez$pageNumberBounds.contains(erez$mouseX, erez$mouseY)) {
                text = text.copy().withStyle(style -> style.withUnderlined(true));
            }
        }
        // Rich lines may supply colors from their ComponentContents while being laid out.
        return graphics.drawString(font, DarkTheme.readable(text.getVisualOrderText()),
            x, y, DarkTheme.textColor(color), shadow);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I"),
        index = 4)
    private int pageColor(int color) {
        return DarkTheme.textColor(color);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I"),
        index = 1)
    private FormattedCharSequence formattedText(FormattedCharSequence text) {
        return DarkTheme.readable(text);
    }
}
