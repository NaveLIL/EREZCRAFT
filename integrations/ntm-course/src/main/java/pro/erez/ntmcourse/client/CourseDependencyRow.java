package pro.erez.ntmcourse.client;

import com.teamresourceful.resourcefullib.client.scissor.ScissorBoxStack;
import com.teamresourceful.resourcefullib.client.screens.CursorScreen;
import com.teamresourceful.resourcefullib.client.utils.CursorUtils;
import com.teamresourceful.resourcefullib.client.utils.ScreenUtils;
import earth.terrarium.heracles.api.tasks.QuestTask;
import earth.terrarium.heracles.client.components.lists.BaseListEntry;
import earth.terrarium.heracles.client.handlers.ClientQuests;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

public final class CourseDependencyRow implements BaseListEntry<QuestTask<?, ?, ?>> {
    private static final int TEXT_LEFT = 42;
    private static final int PADDING = 6;
    private final ClientQuests.QuestEntry prerequisite;
    private final String link;
    private List<FormattedCharSequence> lines = List.of();
    private int lastWidth = -1;

    public CourseDependencyRow(ClientQuests.QuestEntry prerequisite) {
        this.prerequisite = prerequisite;
        this.link = "erezquest:" + prerequisite.key();
    }

    @Override
    public int getHeight(int width) {
        var font = Minecraft.getInstance().font;
        if (width != lastWidth) {
            lines = font.split(prerequisite.value().display().title(), Math.max(1, width - TEXT_LEFT - PADDING));
            lastWidth = width;
        }
        return Math.max(42, PADDING * 2 + lines.size() * font.lineHeight);
    }

    @Override
    public void render(GuiGraphics graphics, ScissorBoxStack scissor, int x, int y, int width, int mouseX, int mouseY,
                       boolean hovered, float partialTicks) {
        BaseListEntry.super.render(graphics, scissor, x, y, width, mouseX, mouseY, hovered, partialTicks);
        var font = Minecraft.getInstance().font;
        int height = getHeight(width);
        boolean over = hovered && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        prerequisite.value().display().icon().render(graphics, x + 5, y + 5, 32, 32);
        int top = y + (height - lines.size() * font.lineHeight) / 2;
        for (var line : lines) {
            graphics.drawString(font, line, x + TEXT_LEFT, top, over ? 0xFFBCFFFF : 0xFF87DADA, false);
            top += font.lineHeight;
        }
        if (over) {
            CursorUtils.setCursor(true, CursorScreen.Cursor.POINTER);
            ScreenUtils.setTooltip(Component.translatable("gui.heracles.open"));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int width) {
        if (button != 0 || mouseX < 0 || mouseX >= width || mouseY < 0 || mouseY >= getHeight(width)) return false;
        CourseLinks.INSTANCE.handle(link);
        return true;
    }

    @Override
    public QuestTask<?, ?, ?> value() {
        return null;
    }
}
