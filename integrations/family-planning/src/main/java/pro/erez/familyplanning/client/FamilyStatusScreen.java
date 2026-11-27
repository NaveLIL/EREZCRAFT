package pro.erez.familyplanning.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pro.erez.familyplanning.FamilyPlanning;
import pro.erez.familyplanning.FamilyStatusView;
import pro.erez.familyplanning.FamilyStatusView.Entry;

public final class FamilyStatusScreen extends Screen {
    private static final int PANEL_WIDTH = 306;
    private static final int PANEL_HEIGHT = 284;
    private static final int INSET = 12;
    private static final int CONTENT_TOP = 62;
    private static final int FOOTER_HEIGHT = 34;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_SPACING = 4;
    private static final int PANEL = 0xFF252631;
    private static final int FRAME = 0xFF525465;
    private static final int HEADER = 0xFF343443;
    private static final int RULE = 0xFF404252;
    private static final int TEXT = 0xFFF4F1E9;
    private static final int LABEL = 0xFFD1D4DE;
    private static final int ACCENT = 0xFF93CDC6;

    private enum Tab { OVERVIEW, SETTINGS }

    private record Row(FormattedCharSequence text, Entry entry, int height) {}

    private FamilyStatusView view;
    private Tab tab = Tab.OVERVIEW;
    private List<List<Row>> pages = List.of();
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final List<Button> actionButtons = new ArrayList<>();
    private int page;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int tabWidth;

    private FamilyStatusScreen(FamilyStatusView view) {
        super(Component.translatable(FamilyPlanning.ID + ".menu"));
        this.view = view;
    }

    public static void accept(FamilyStatusView view) {
        Minecraft game = Minecraft.getInstance();
        if (game.screen instanceof FamilyStatusScreen screen) {
            screen.updateView(view);
        } else if (view.open()) {
            game.setScreen(new FamilyStatusScreen(view));
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(PANEL_WIDTH, width - 12);
        panelHeight = Math.min(PANEL_HEIGHT, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        tabWidth = (panelWidth - 2 * INSET - ROW_SPACING) / 2;
        pages = paginate();
        page = Math.clamp(page, 0, pages.size() - 1);
        rebuildButtons();
    }

    private void updateView(FamilyStatusView incoming) {
        List<Row> previous = pages.get(page);
        int pageCount = pages.size();
        view = incoming;
        pages = paginate();
        page = Math.clamp(page, 0, pages.size() - 1);
        List<Row> current = pages.get(page);
        if (pageCount == pages.size() && sameRowPositions(previous, current)) {
            updateActions(current);
        } else {
            rebuildButtons();
        }
    }

    private static boolean sameRowPositions(List<Row> previous, List<Row> current) {
        if (previous.size() != current.size()) return false;
        for (int i = 0; i < previous.size(); i++) {
            Row before = previous.get(i);
            Row after = current.get(i);
            if (before.height() != after.height()) return false;
            String beforeAction = before.entry() == null ? null : before.entry().action();
            String afterAction = after.entry() == null ? null : after.entry().action();
            if (!java.util.Objects.equals(beforeAction, afterAction)) return false;
        }
        return true;
    }

    private List<List<Row>> paginate() {
        List<Row> rows = new ArrayList<>();
        if (tab == Tab.OVERVIEW) {
            for (Component status : view.overview()) {
                for (FormattedCharSequence line : font.split(status, panelWidth - 2 * INSET)) {
                    rows.add(new Row(line, null, font.lineHeight + 3));
                }
            }
        }
        List<Entry> entries = tab == Tab.OVERVIEW ? view.actions() : view.settings();
        for (Entry entry : entries) rows.add(new Row(null, entry, BUTTON_HEIGHT + ROW_SPACING));

        List<List<Row>> result = new ArrayList<>();
        List<Row> group = new ArrayList<>();
        int available = panelHeight - CONTENT_TOP - FOOTER_HEIGHT;
        int used = 0;
        for (Row row : rows) {
            if (!group.isEmpty() && used + row.height() > available) {
                result.add(List.copyOf(group));
                group.clear();
                used = 0;
            }
            group.add(row);
            used += row.height();
        }
        result.add(List.copyOf(group));
        return result;
    }

    private void rebuildButtons() {
        String focused = null;
        for (var entry : buttons.entrySet()) {
            if (entry.getValue() == getFocused()) {
                focused = entry.getKey();
                break;
            }
        }
        clearWidgets();
        buttons.clear();
        actionButtons.clear();
        addButton("overview", label("overview"), left + INSET, top + 32, tabWidth, () -> select(Tab.OVERVIEW));
        addButton("settings", label("settings"), left + INSET + tabWidth + ROW_SPACING, top + 32,
            tabWidth, () -> select(Tab.SETTINGS));

        int y = top + CONTENT_TOP;
        for (Row row : pages.get(page)) {
            if (row.entry() != null) {
                String action = row.entry().action();
                actionButtons.add(addButton(actionFocusKey(action), row.entry().label(), left + INSET, y,
                    panelWidth - 2 * INSET, () -> send(action)));
            }
            y += row.height();
        }
        updateActions(pages.get(page));

        int footerY = top + panelHeight - BUTTON_HEIGHT - 6;
        int closeWidth = Math.min(72, (panelWidth - 2 * INSET) / 3);
        addButton("close", label("close"), left + panelWidth - INSET - closeWidth, footerY, closeWidth, this::onClose);
        if (pages.size() > 1) {
            int arrowWidth = Math.min(48, (panelWidth - 2 * INSET - closeWidth - 8) / 3);
            var previous = addButton("previous", label("previous"), left + INSET, footerY, arrowWidth, () -> movePage(-1));
            var next = addButton("next", label("next"), left + INSET + arrowWidth + ROW_SPACING,
                footerY, arrowWidth, () -> movePage(1));
            previous.active = page > 0;
            next.active = page + 1 < pages.size();
        }
        if (focused != null && buttons.containsKey(focused)) {
            setFocused(buttons.get(focused));
        } else if (focused != null) {
            setFocused(buttons.get(tab == Tab.OVERVIEW ? "overview" : "settings"));
        }
    }

    private static String actionFocusKey(String action) {
        if (action.endsWith(" true") || action.endsWith(" false")) {
            return "action " + action.substring(0, action.lastIndexOf(' '));
        }
        return "action " + action;
    }

    private Button addButton(String key, Component title, int x, int y, int w, Runnable action) {
        Button button = addRenderableWidget(Button.builder(title, ignored -> action.run()).bounds(x, y, w, BUTTON_HEIGHT).build());
        buttons.put(key, button);
        return button;
    }

    private void updateActions(List<Row> rows) {
        int buttonIndex = 0;
        for (Row row : rows) {
            if (row.entry() == null) continue;
            Entry entry = row.entry();
            Button button = actionButtons.get(buttonIndex++);
            button.active = entry.enabled();
            button.setMessage(entry.destructive() && entry.enabled()
                ? entry.label().copy().withStyle(ChatFormatting.RED) : entry.label());
            button.setTooltip(font.width(entry.label()) + 12 > button.getWidth() ? Tooltip.create(entry.label()) : null);
        }
    }

    private void select(Tab next) {
        if (tab == next) return;
        tab = next;
        page = 0;
        pages = paginate();
        rebuildButtons();
    }

    private void movePage(int direction) {
        int next = Math.clamp(page + direction, 0, pages.size() - 1);
        if (page == next) return;
        page = next;
        rebuildButtons();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0 && pages.size() > 1 && x >= left && x < left + panelWidth
                && y >= top + CONTENT_TOP && y < top + panelHeight) {
            movePage(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void renderBackground(GuiGraphics gui, int x, int y, float delta) {
        super.renderBackground(gui, x, y, delta);
        int right = left + panelWidth;
        int bottom = top + panelHeight;
        gui.fill(left - 1, top - 1, right + 1, bottom + 1, FRAME);
        gui.fill(left, top, right, bottom, PANEL);
        gui.fill(left, top, right, top + 25, HEADER);
        gui.drawString(font, title, left + INSET, top + 9, TEXT, false);
        int activeTabX = left + INSET + (tab == Tab.OVERVIEW ? 0 : tabWidth + ROW_SPACING);
        gui.fill(activeTabX + 1, top + 53, activeTabX + tabWidth - 1, top + 55, ACCENT);
        gui.fill(left + INSET, bottom - FOOTER_HEIGHT + 2, right - INSET, bottom - FOOTER_HEIGHT + 3, RULE);

        int rowY = top + CONTENT_TOP;
        for (Row row : pages.get(page)) {
            if (row.text() != null) gui.drawString(font, row.text(), left + INSET, rowY + 1, LABEL, false);
            rowY += row.height();
        }
        Button next = buttons.get("next");
        Button close = buttons.get("close");
        if (next != null && close != null) {
            Component pageLabel = label("page", page + 1, pages.size());
            int pageLeft = next.getX() + next.getWidth() + ROW_SPACING;
            int pageWidth = close.getX() - pageLeft - ROW_SPACING;
            if (pageWidth >= font.width(pageLabel)) {
                gui.drawString(font, pageLabel, pageLeft, next.getY() + 6, LABEL, false);
            }
        }
    }

    private void send(String action) {
        if (minecraft != null && minecraft.getConnection() != null && !action.isBlank() && !action.contains("\n")) {
            var connection = minecraft.getConnection();
            if (action.startsWith("child ") || action.equals("birth")) onClose();
            connection.sendCommand("familyplanning " + action);
        }
    }

    private static Component label(String key, Object... args) {
        return Component.translatable(FamilyPlanning.ID + ".family_screen." + key, args);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        send("screen_close");
        super.removed();
    }
}
