package pro.erez.ntmcourse.client;

import com.google.gson.GsonBuilder;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import pro.erez.ntmcourse.NtmCourse;

final class GuideDetail extends Screen {
    private final Screen parent;
    private final GuideIndex.Dataset data;
    private final GuideIndex.Recipe recipe;
    private final GuideIndex.Question question;
    private final GuideIndex.ArmoryItem armoryItem;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int start;
    private int count;
    private int left;
    private int top;
    private int span;
    private int depth;
    private Button prev;
    private Button next;
    private boolean technical;
    private ItemStack icon = ItemStack.EMPTY;

    GuideDetail(Screen parent, GuideIndex.Dataset data, GuideIndex.Recipe recipe, GuideIndex.Question question,
                GuideIndex.ArmoryItem armoryItem) {
        super(NtmCourse.label(armoryItem != null ? "guide.armory" : recipe != null ? "guide.recipe" : "guide.answer"));
        this.parent = parent;
        this.data = data;
        this.recipe = recipe;
        this.question = question;
        this.armoryItem = armoryItem;
    }

    @Override
    protected void init() {
        span = Math.min(width - 16, 388);
        depth = Math.min(height - 12, 284);
        left = (width - span) / 2;
        top = (height - depth) / 2;
        count = Math.max(1, (depth - 65) / 11);
        lines.clear();
        if (question != null) {
            line(Component.literal(question.question()).withStyle(net.minecraft.ChatFormatting.BOLD));
            line(Component.literal(question.chapter()).withStyle(net.minecraft.ChatFormatting.GRAY));
            gap();
            Arrays.stream(question.answer().split("\\R")).forEach(text -> line(Component.literal(text)));
        } else if (armoryItem != null) {
            icon = GuideScreen.rawStack(armoryItem.id());
            line(Component.literal(GuideScreen.displayName(data, armoryItem.id())).withStyle(net.minecraft.ChatFormatting.BOLD));
            line(Component.literal(armoryItem.english()));
            gap();
            line(Component.literal(armoryItem.id()));
            line(Component.literal(armoryItem.group()));
            gap();
            line(armoryItem.recipeCount() == 0 ? NtmCourse.label("guide.armory_no_result")
                : NtmCourse.label("guide.armory_results", armoryItem.recipeCount()));
        } else {
            itemDetails();
        }
        int y = top + depth - 26;
        int leftControl = left + GuideScreen.PAD;
        addButton(NtmCourse.label("guide.back"), leftControl, y, 59, this::onClose);
        if (recipe != null) {
            addButton(NtmCourse.label(technical ? "guide.summary" : "guide.data"), leftControl + 64, y, 75, () -> {
                technical = !technical;
                start = 0;
                rebuildWidgets();
            });
            if (!icon.isEmpty()) {
                addButton(NtmCourse.label("guide.jei"), leftControl + 144, y, 55,
                    () -> GuideJei.show(icon)).active = GuideJei.available();
            }
        } else if (question != null && question.image() != null && !question.image().isBlank()) {
            addButton(NtmCourse.label("guide.figure"), leftControl + 64, y, 88,
                () -> minecraft.setScreen(new GuideFigure(this, question.image())));
        }
        prev = addButton(Component.literal("<"), left + span - 68, y, 24, () -> scroll(-count));
        next = addButton(Component.literal(">"), left + span - 39, y, 24, () -> scroll(count));
        scroll(0);
    }

    private void itemDetails() {
        icon = recipe.outputs().stream().map(GuideScreen::rawStack).filter(stack -> !stack.isEmpty()).findFirst()
            .orElse(ItemStack.EMPTY);
        if (technical) {
            line(Component.literal(recipe.id()));
            line(NtmCourse.label("guide.serializer", recipe.type()));
            line(NtmCourse.label("guide.source", recipe.origin()));
            gap();
            if (recipe.data() != null && !recipe.data().isJsonNull()) {
                String serialized = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create().toJson(recipe.data());
                Arrays.stream(serialized.split("\\R")).forEach(text -> line(Component.literal(text)));
            } else {
                line(NtmCourse.label("guide.runtime_data"));
            }
            return;
        }
        line(NtmCourse.label("guide.station", recipe.station(data)));
        line(Component.literal(recipe.id()).withStyle(net.minecraft.ChatFormatting.GRAY));
        gap();
        if (recipe.special() != null) {
            line(Component.literal(recipe.special().explanation()));
        } else {
            entries("guide.ingredients", recipe.inputSlots(), false);
            gap();
            entries("guide.products", recipe.outputSlots(), true);
            var raw = recipe.data().getAsJsonObject();
            if (raw.has("stamp")) {
                String stamp = raw.get("stamp").getAsString();
                String example = "hbm:stamp_" + (stamp.startsWith("printing") ? "book_" : "iron_") + stamp;
                ItemStack stack = GuideScreen.rawStack(example);
                line(NtmCourse.label("guide.stamp", stack.isEmpty() ? stamp : stack.getHoverName()));
            }
            if (recipe.type().equals("hbm:refinery")) line(NtmCourse.label("guide.refinery_solid"));
            if (recipe.inputSlots().isEmpty() || recipe.outputSlots().isEmpty()
                || raw.has("input_state") || raw.has("stage") || raw.has("laser_strength")) {
                gap();
                line(NtmCourse.label("guide.recipe_special"));
            }
        }
    }

    private void entries(String key, List<List<GuideIndex.Portion>> slots, boolean output) {
        line(NtmCourse.label(key).copy().withStyle(net.minecraft.ChatFormatting.BOLD));
        for (var slot : slots) {
            boolean alternatives = slot.size() > 1;
            if (alternatives) line(NtmCourse.label(output ? "guide.one_result" : "guide.one_input"));
            int totalWeight = slot.stream().mapToInt(GuideIndex.Portion::weight).sum();
            for (var part : slot) {
                var text = Component.literal(alternatives ? "  • " : "");
                String name = GuideScreen.displayName(data, part.id());
                text.append(part.id().startsWith("#") ? NtmCourse.label("guide.tag", name) : Component.literal(name));
                if (part.containerMb() != null) {
                    text.append(NtmCourse.label("guide.containers", part.count(), part.containerMb()));
                } else if (part.unit() != null) {
                    text.append(NtmCourse.label("guide.unit." + part.unit(), part.count()));
                } else if (part.count() != null) {
                    text.append(" ×" + part.count());
                }
                if (part.pressure() > 0) text.append(NtmCourse.label("guide.pressure", part.pressure()));
                if (part.exclude() != null) text.append(NtmCourse.label("guide.exclude", GuideScreen.displayName(data, part.exclude())));
                if (part.state()) text.append(NtmCourse.label("guide.state"));
                if (part.chance() != null) {
                    String percent = BigDecimal.valueOf(part.chance()).movePointRight(2).stripTrailingZeros().toPlainString();
                    text.append(NtmCourse.label("guide.chance", percent));
                }
                if (part.weight() > 0) text.append(NtmCourse.label("guide.weight", part.weight(), totalWeight));
                line(text);
            }
        }
    }

    private void gap() {
        lines.add(FormattedCharSequence.EMPTY);
    }

    private void line(Component text) {
        lines.addAll(font.split(text, span - 2 * GuideScreen.PAD));
    }

    private void scroll(int movement) {
        start = Math.clamp(start + movement, 0, Math.max(0, lines.size() - count));
        prev.active = start > 0;
        next.active = start + count < lines.size();
    }

    private Button addButton(Component label, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(label, button -> action.run()).bounds(x, y, width, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float delta) {
        super.renderBackground(graphics, x, y, delta);
        GuideScreen.panel(graphics, left, top, span, depth);
        graphics.drawString(font, title, left + GuideScreen.PAD, top + 8, GuideScreen.INK, false);
        if (!icon.isEmpty()) graphics.renderItem(icon, left + span - 32, top + 3);
        for (int i = start; i < Math.min(start + count, lines.size()); i++) {
            graphics.drawString(font, lines.get(i), left + GuideScreen.PAD, top + 30 + 11 * (i - start), GuideScreen.INK, false);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return super.mouseScrolled(x, y, dx, dy);
        scroll(dy > 0 ? -2 : 2);
        return true;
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
