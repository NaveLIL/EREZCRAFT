package pro.erez.ntmcourse.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import pro.erez.ntmcourse.NtmCourse;

final class GuideFigure extends Screen {
    private final Screen parent;
    private final ResourceLocation image;
    private int sourceWidth;
    private int sourceHeight;

    GuideFigure(Screen parent, String image) {
        super(NtmCourse.label("guide.figure"));
        this.parent = parent;
        this.image = NtmCourse.id("textures/course/" + image + ".png");
    }

    @Override
    protected void init() {
        var resource = minecraft.getResourceManager().getResource(image);
        if (resource.isEmpty()) return;
        try (var stream = resource.get().open(); var png = NativeImage.read(stream)) {
            sourceWidth = png.getWidth();
            sourceHeight = png.getHeight();
        } catch (IOException ignored) {
            sourceWidth = 0;
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float delta) {
        super.renderBackground(graphics, x, y, delta);
        if (sourceWidth == 0 || sourceHeight == 0) {
            graphics.drawCenteredString(font, NtmCourse.label("guide.figure_unavailable"), width / 2, height / 2, GuideScreen.INK);
            return;
        }
        double scale = Math.min((width - 20.0) / sourceWidth, (height - 20.0) / sourceHeight);
        int w = (int) (sourceWidth * scale);
        int h = (int) (sourceHeight * scale);
        graphics.blit(image, (width - w) / 2, (height - h) / 2, w, h, 0, 0, sourceWidth, sourceHeight, sourceWidth, sourceHeight);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
