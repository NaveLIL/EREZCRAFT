package pro.erez.ntmcourse.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import pro.erez.ntmcourse.NtmCourse;

final class GuideScreen extends Screen {
    static final int BASE = 0xFF202725;
    static final int TOP = 0xFF2E3932;
    static final int EDGE = 0xFF68786C;
    static final int INK = 0xFFF4EBD3;
    static final int MUTED = 0xFFC0CFC3;
    static final int ACCENT = 0xFFEBC475;
    static final int PAD = 12;
    private static final int ROW = 22;
    private final Screen returnTo;
    private GuideIndex.Dataset data;
    private enum Tab {
        RECIPES("guide.recipes", "guide.find_recipe"),
        QUESTIONS("guide.questions", "guide.find_question"),
        ARMORY("guide.armory", "guide.find_armory");

        final String label;
        final String hint;
        Tab(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    private record Entry(String title, String subtitle, String haystack, GuideIndex.Recipe recipe,
                         GuideIndex.Question question, GuideIndex.ArmoryItem armoryItem) {}

    private final List<Button> rows = new ArrayList<>();
    private List<Entry> recipeEntries = List.of();
    private List<Entry> questionEntries = List.of();
    private List<Entry> armoryEntries = List.of();
    private List<Entry> matches = List.of();
    private Tab tab = Tab.RECIPES;
    private boolean failed;
    private boolean requested;
    private String query = "";
    private int page;
    private int left;
    private int top;
    private int span;
    private int depth;
    private Button prev;
    private Button next;

    GuideScreen(Screen parent) {
        super(NtmCourse.label("guide.title"));
        this.returnTo = parent;
    }

    @Override
    protected void init() {
        span = Math.min(width - 16, 388);
        depth = Math.min(height - 12, 284);
        left = (width - span) / 2;
        top = (height - depth) / 2;
        rows.clear();
        if (data == null) {
            if (!requested && !failed) {
                requested = true;
                GuideIndex.dataset().whenComplete((result, error) -> minecraft.execute(() -> {
                    if (error == null) prepare(result);
                    else failed = true;
                    if (minecraft.screen == this) rebuildWidgets();
                }));
            }
            return;
        }
        var tabs = Tab.values();
        int freeWidth = span - 2 * PAD - 4 * (tabs.length - 1);
        int[] labelWidths = new int[tabs.length];
        for (int i = 0; i < tabs.length; i++) {
            labelWidths[i] = font.width(NtmCourse.label(tabs[i].label));
            freeWidth -= labelWidths[i];
        }
        int tabX = left + PAD;
        for (int i = 0; i < tabs.length; i++) {
            var target = tabs[i];
            int padding = freeWidth / (tabs.length - i);
            int tabWidth = labelWidths[i] + padding;
            Button control = button(NtmCourse.label(target.label), tabX, top + 27, tabWidth,
                () -> selectTab(target));
            control.active = target != tab;
            tabX += tabWidth + 4;
            freeWidth -= padding;
        }
        var search = new EditBox(font, left + PAD, top + 53, span - 2 * PAD, 20, NtmCourse.label("guide.search"));
        search.setMaxLength(80);
        search.setHint(NtmCourse.label(tab.hint));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            page = 0;
            filter();
            refreshRows();
        });
        addRenderableWidget(search);
        setInitialFocus(search);
        int visibleCount = Math.max(1, (depth - 109) / ROW);
        for (int i = 0; i < visibleCount; i++) {
            int offset = i;
            rows.add(button(Component.empty(), left + PAD, top + 79 + i * ROW, span - 2 * PAD, () -> details(offset)));
        }
        int controlY = top + depth - 25;
        prev = button(Component.literal("<"), left + PAD, controlY, 26, () -> changePage(-1));
        next = button(Component.literal(">"), left + span - PAD - 26, controlY, 26, () -> changePage(1));
        filter();
        refreshRows();
    }

    private void prepare(GuideIndex.Dataset dataset) {
        data = dataset;
        recipeEntries = dataset.recipes().stream().map(recipe -> {
            var result = recipe.special() != null ? recipe.special().title()
                : recipe.outputs().isEmpty() ? recipe.id() : itemName(recipe.outputs().getFirst());
            var station = recipe.station(dataset);
            var title = result + "  ·  " + station;
            var search = new StringBuilder(title).append(' ').append(recipe.id()).append(' ').append(recipe.group());
            for (String value : recipe.inputs()) search.append(' ').append(value).append(' ').append(itemName(value));
            for (String value : recipe.outputs()) search.append(' ').append(value).append(' ').append(itemName(value));
            return new Entry(title, recipe.id(), GuideIndex.key(search.toString()), recipe, null, null);
        }).toList();
        questionEntries = dataset.questions().stream().map(question -> new Entry(question.question(), question.chapter(),
            GuideIndex.key(question.question() + ' ' + question.answer() + ' ' + question.chapter()), null, question, null)).toList();
        armoryEntries = dataset.armory().stream().map(item -> {
            String title = itemName(item.id());
            return new Entry(title, item.id(), GuideIndex.key(title + ' ' + item.english() + ' ' + item.id() + ' ' + item.group()),
                null, null, item);
        }).toList();
    }

    private void selectTab(Tab next) {
        tab = next;
        page = 0;
        query = "";
        rebuildWidgets();
    }

    private void filter() {
        var source = switch (tab) {
            case RECIPES -> recipeEntries;
            case QUESTIONS -> questionEntries;
            case ARMORY -> armoryEntries;
        };
        String[] terms = GuideIndex.key(query.strip()).split("\\s+");
        matches = query.isBlank() ? source : source.stream()
            .filter(entry -> Arrays.stream(terms).allMatch(entry.haystack()::contains)).toList();
    }

    private int pageCount() {
        return Math.max(1, (matches.size() + rows.size() - 1) / rows.size());
    }

    private void refreshRows() {
        page = Math.clamp(page, 0, pageCount() - 1);
        for (int i = 0; i < rows.size(); i++) {
            var button = rows.get(i);
            int position = page * rows.size() + i;
            button.visible = position < matches.size();
            if (button.visible) {
                var entry = matches.get(position);
                button.setMessage(Component.literal(font.plainSubstrByWidth(entry.title(), span - 2 * PAD - 14)));
                button.setTooltip(Tooltip.create(Component.literal(entry.title() + "\n" + entry.subtitle())));
            }
        }
        prev.active = page > 0;
        next.active = page + 1 < pageCount();
    }

    private void details(int offset) {
        int index = page * rows.size() + offset;
        if (index >= matches.size()) return;
        Entry entry = matches.get(index);
        minecraft.setScreen(new GuideDetail(this, data, entry.recipe(), entry.question(), entry.armoryItem()));
    }

    private void changePage(int direction) {
        page = Math.clamp(page + direction, 0, pageCount() - 1);
        refreshRows();
    }

    private Button button(Component text, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(text, ignored -> action.run()).bounds(x, y, width, 20).build());
    }

    private String itemName(String id) {
        return displayName(data, id);
    }

    static String displayName(GuideIndex.Dataset data, String id) {
        String name = data.names().get(id.startsWith("#") ? id.substring(1) : id);
        if (name != null) return name;
        var stack = rawStack(id);
        return stack.isEmpty() ? id : stack.getHoverName().getString();
    }

    static ItemStack rawStack(String id) {
        if (id == null || id.startsWith("#")) return ItemStack.EMPTY;
        var name = ResourceLocation.tryParse(id);
        return name == null || !BuiltInRegistries.ITEM.containsKey(name) ? ItemStack.EMPTY
            : BuiltInRegistries.ITEM.get(name).getDefaultInstance();
    }

    static void panel(GuiGraphics graphics, int left, int top, int span, int depth) {
        graphics.fill(left, top, left + span, top + depth, BASE);
        graphics.fill(left, top, left + span, top + 23, TOP);
        graphics.renderOutline(left, top, span, depth, EDGE);
        graphics.fill(left + PAD, top + 22, left + span - PAD, top + 23, ACCENT);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float delta) {
        super.renderBackground(graphics, x, y, delta);
        panel(graphics, left, top, span, depth);
        graphics.drawString(font, title, left + PAD, top + 8, INK, false);
        if (data == null || rows.isEmpty()) {
            graphics.drawWordWrap(font, NtmCourse.label(failed ? "guide.error" : "guide.loading"),
                left + PAD, top + 40, span - 2 * PAD, MUTED);
            return;
        }
        if (matches.isEmpty()) {
            graphics.drawWordWrap(font, NtmCourse.label("guide.none"), left + PAD, top + 83, span - 2 * PAD, MUTED);
        }
        graphics.drawCenteredString(font, NtmCourse.label("guide.pages", matches.size(), page + 1, pageCount()),
            left + span / 2, top + depth - 19, INK);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (data == null || rows.isEmpty() || scrollY == 0) return super.mouseScrolled(x, y, scrollX, scrollY);
        changePage(scrollY < 0 ? 1 : -1);
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(returnTo);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
