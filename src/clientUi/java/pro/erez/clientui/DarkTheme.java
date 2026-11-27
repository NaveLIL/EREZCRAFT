package pro.erez.clientui;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = ClientUi.ID, value = Dist.CLIENT)
public final class DarkTheme {
    public static final String PACK_ID = "file/erezcraft-dark-mode.zip";
    public static final int PAGE_TEXT = 0xFFE0E6EB;
    private static boolean offered;

    private DarkTheme() {}

    @SubscribeEvent
    public static void offerDefault(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        if (offered || minecraft.options == null || minecraft.screen == null || minecraft.getOverlay() != null) return;
        offered = true;
        var repository = minecraft.getResourcePackRepository();
        var marker = minecraft.gameDirectory.toPath().resolve("config/erezcraft-dark-theme.initialized");
        if (Files.exists(marker) || repository.getPack(PACK_ID) == null) return;
        try {
            repository.addPack(PACK_ID);
            minecraft.options.updateResourcePacks(repository);
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "Default Dark Mode offered. Selection is managed in Resource Packs.\n",
                StandardOpenOption.CREATE_NEW);
        } catch (IOException exception) {
            LogUtils.getLogger().warn("Could not remember the initial dark-theme selection", exception);
        }
    }

    public static boolean active() {
        return Minecraft.getInstance().getResourcePackRepository().getSelectedIds().contains(PACK_ID);
    }

    public static int textColor(int original) {
        return active() && (original & 0xFFFFFF) == 0 ? PAGE_TEXT : original;
    }

    public static void book(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                            float u, float v, int width, int height, int textureWidth, int textureHeight) {
        boolean dark = active();
        if (dark) graphics.setColor(0.16F, 0.20F, 0.25F, 1);
        graphics.blit(texture, x, y, u, v, width, height, textureWidth, textureHeight);
        if (dark) graphics.setColor(1, 1, 1, 1);
    }

    public static FormattedCharSequence readable(FormattedCharSequence text) {
        if (!active()) return text;
        return sink -> text.accept((index, style, codePoint) -> sink.accept(index, readable(style), codePoint));
    }

    public static Component readable(Component text) {
        if (!active()) return text;
        var copy = text.plainCopy().setStyle(readable(text.getStyle()));
        for (var sibling : text.getSiblings()) copy.append(readable(sibling));
        return copy;
    }

    private static Style readable(Style style) {
        var color = style.getColor();
        if (color == null) return style;
        int rgb = color.getValue();
        int red = rgb >> 16 & 255;
        int green = rgb >> 8 & 255;
        int blue = rgb & 255;
        if (red * 299 + green * 587 + blue * 114 >= 96000) return style;
        return style.withColor(Math.max(150, red) << 16 | Math.max(150, green) << 8 | Math.max(150, blue));
    }
}
