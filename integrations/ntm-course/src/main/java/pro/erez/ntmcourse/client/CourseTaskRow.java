package pro.erez.ntmcourse.client;

import com.teamresourceful.resourcefullib.client.scissor.ScissorBoxStack;
import com.teamresourceful.resourcefullib.client.screens.CursorScreen;
import com.teamresourceful.resourcefullib.client.utils.CursorUtils;
import com.teamresourceful.resourcefullib.client.utils.ScreenUtils;
import earth.terrarium.heracles.Heracles;
import earth.terrarium.heracles.api.CustomizableQuestElement;
import earth.terrarium.heracles.api.client.DisplayWidget;
import earth.terrarium.heracles.api.client.ItemDisplayWidget;
import earth.terrarium.heracles.api.client.WidgetUtils;
import earth.terrarium.heracles.api.client.theme.QuestScreenTheme;
import earth.terrarium.heracles.api.tasks.CollectionType;
import earth.terrarium.heracles.api.tasks.QuestTask;
import earth.terrarium.heracles.api.tasks.QuestTaskDisplayFormatter;
import earth.terrarium.heracles.api.tasks.client.QuestTaskWidgets;
import earth.terrarium.heracles.api.tasks.client.defaults.CheckTaskWidget;
import earth.terrarium.heracles.api.tasks.client.display.TaskTitleFormatter;
import earth.terrarium.heracles.api.tasks.defaults.AdvancementTask;
import earth.terrarium.heracles.api.tasks.defaults.GatherItemTask;
import earth.terrarium.heracles.client.handlers.ClientAdvancementDisplays;
import earth.terrarium.heracles.client.widgets.buttons.ThemedButton;
import earth.terrarium.heracles.common.constants.ConstantComponents;
import earth.terrarium.heracles.common.handlers.progress.TaskProgress;
import earth.terrarium.heracles.common.utils.ModUtils;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public final class CourseTaskRow<T extends Tag> implements DisplayWidget {
    private static final ResourceLocation CHECK = Heracles.id("textures/item/check.png");
    private static final int TEXT_LEFT = 42;
    private static final int PADDING = 6;
    private final DisplayWidget original;
    private final QuestTask<?, T, ?> task;
    private final TaskProgress<T> progress;
    private final CustomizableQuestElement element;
    private final Component title;
    private final ItemStack advancementIcon;
    private int lastTextWidth = -1;
    private List<FormattedCharSequence> lines = List.of();

    private CourseTaskRow(DisplayWidget original, QuestTask<?, T, ?> task, TaskProgress<T> progress,
                          CustomizableQuestElement element, ItemStack advancementIcon) {
        this.original = original;
        this.task = task;
        this.progress = progress;
        this.element = element;
        this.title = element.title().isEmpty() ? TaskTitleFormatter.create(task) : Component.translatable(element.title());
        this.advancementIcon = advancementIcon;
    }

    public static <T extends Tag> DisplayWidget create(String id, QuestTask<?, T, ?> task, TaskProgress<T> progress, ModUtils.QuestStatus status) {
        if (task instanceof AdvancementTask advancement && advancement.advancements().size() == 1) {
            // Heracles 2.0.3 assumes every advancement has a display. Both course milestones are hidden.
            var display = ClientAdvancementDisplays.get(advancement.advancements().iterator().next());
            var icon = display.map(DisplayInfo::getIcon).orElseGet(Items.KNOWLEDGE_BOOK::getDefaultInstance);
            return new CourseTaskRow<>(null, task, progress, advancement, icon);
        }
        var original = QuestTaskWidgets.create(id, task, progress, status);
        if (task instanceof CustomizableQuestElement element && (original instanceof CheckTaskWidget || original instanceof ItemDisplayWidget
            && task instanceof GatherItemTask item && item.collectionType() == CollectionType.AUTOMATIC)) {
            return new CourseTaskRow<>(original, task, progress, element, ItemStack.EMPTY);
        }
        return original;
    }

    private List<FormattedCharSequence> titleLines(int width) {
        int right = original instanceof CheckTaskWidget && !progress.isComplete() ? 34 : PADDING;
        int textWidth = Math.max(1, width - TEXT_LEFT - right);
        if (textWidth != lastTextWidth) {
            lines = Minecraft.getInstance().font.split(title, textWidth);
            lastTextWidth = textWidth;
        }
        return lines;
    }

    @Override
    public int getHeight(int width) {
        int lineHeight = Minecraft.getInstance().font.lineHeight;
        int footer = original instanceof CheckTaskWidget ? 0 : PADDING + lineHeight;
        return Math.max(42, PADDING * 2 + lineHeight * titleLines(width).size() + footer);
    }

    @Override
    public void render(GuiGraphics graphics, ScissorBoxStack scissor, int x, int y, int width,
                       int mouseX, int mouseY, boolean hovered, float partialTicks) {
        var font = Minecraft.getInstance().font;
        var titleLines = titleLines(width);
        int height = getHeight(width);
        int titleY = original instanceof CheckTaskWidget ? y + (height - titleLines.size() * font.lineHeight) / 2 : y + PADDING;
        for (var line : titleLines) {
            graphics.drawString(font, line, x + TEXT_LEFT, titleY, QuestScreenTheme.getTaskTitle(), false);
            titleY += font.lineHeight;
        }

        if (original instanceof CheckTaskWidget check) {
            if (!element.icon().render(graphics, x + 5, y + 5, 32, 32)) {
                graphics.blit(CHECK, x + 5, y + 5, 0, 0, 32, 32, 32, 32);
            }
            if (!progress.isComplete()) drawCheckButton(graphics, x + width - 30, y + 11, mouseX, mouseY, check.status());
            return;
        }

        if (original instanceof ItemDisplayWidget item) {
            element.icon().renderOrStack(item.getCurrentItem(), graphics, x + 5, y + 5, 32, mouseX, mouseY);
        } else {
            element.icon().renderOrStack(advancementIcon, graphics, x + 5, y + 5, 32);
        }
        String counter = QuestTaskDisplayFormatter.create(task, progress);
        int counterX = x + width - PADDING - font.width(counter);
        int footerY = y + height - PADDING - font.lineHeight;
        if (counterX - PADDING > x + TEXT_LEFT) {
            WidgetUtils.drawProgressBar(graphics, x + TEXT_LEFT, footerY + 1, counterX - PADDING, footerY + font.lineHeight - 1, task, progress);
        }
        int color = QuestScreenTheme.getTaskProgress();
        if ((color & 0xFFFFFF) == 0x696969 || (color & 0xFFFFFF) == 0x686868) color = 0xFFD0D3CD;
        graphics.drawString(font, counter, counterX, footerY, color, false);
    }

    private static void drawCheckButton(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, ModUtils.QuestStatus status) {
        boolean active = status != ModUtils.QuestStatus.LOCKED;
        boolean over = mouseX > x && mouseX < x + 20 && mouseY > y && mouseY < y + 20;
        var sprite = !active ? ThemedButton.SPRITE_DISABLED
            : over ? ThemedButton.SPRITE_COMPLETABLE_HOVERED : ThemedButton.SPRITE_COMPLETABLE;
        graphics.blitSprite(sprite, x, y, 20, 20);
        graphics.blit(CHECK, x + 2, y + 2, 0, 0, 16, 16, 16, 16);
        if (over) {
            CursorUtils.setCursor(true, active ? CursorScreen.Cursor.POINTER : CursorScreen.Cursor.DISABLED);
            if (active) ScreenUtils.setTooltip(ConstantComponents.Tasks.CHECK);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int width) {
        return original != null && original.mouseClicked(mouseX, mouseY, button, width);
    }
}
