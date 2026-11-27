package pro.erez.portmarket.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import pro.erez.portmarket.PortMarket;
import pro.erez.portmarket.PortMarketView;
import pro.erez.portmarket.PortMarketView.Row;
import pro.erez.portmarket.PortMarketView.Section;

final class PortMarketScreen extends Screen {
    private static final int SURFACE = 0xFF1D292F;
    private static final int HEADER = 0xFF293941;
    private static final int RULE = 0xFF50626A;
    static final int TEXT = 0xFFF5ECD5;
    static final int PAPER = 0xFFEADAB4;
    static final int MUTED = 0xFFA8BDC4;
    static final int COPPER = 0xFFDB9968;
    private static final int INSET = 12;
    private static final int ROW_HEIGHT = 36;

    private PortMarketView view;
    private Section section = Section.PLACES;
    private List<Row> rows = List.of();
    private final List<FormattedCharSequence> previews = new ArrayList<>();
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int selected;
    private int first;
    private int visible;
    private boolean composing;
    private Component feedback;
    private long feedbackUntil;
    private EditBox count;
    private EditBox price;

    PortMarketScreen(PortMarketView view) {
        super(PortMarket.label("title"));
        this.view = view;
    }

    void update(PortMarketView incoming) {
        Row previous = rows.isEmpty() ? null : rows.get(selected);
        view = incoming;
        if (incoming.feedback() != null) {
            feedback = incoming.feedback();
            feedbackUntil = net.minecraft.Util.getMillis() + 6_000;
        }
        List<Row> next = filtered();
        if (!composing && !rows.equals(next)) {
            int index = previous == null ? -1 : next.indexOf(previous);
            if (index >= 0) selected = index;
            rebuild();
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(340, width - 16);
        left = (width - panelWidth) / 2;
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        previews.clear();
        int largest = 1;
        for (Section tab : Section.values()) {
            largest = Math.max(largest, (int) view.rows().stream().filter(row -> row.section() == tab).count());
        }
        panelHeight = Math.min(composing ? 174 : Math.clamp(112 + ROW_HEIGHT * largest, 162, 256), height - 12);
        top = (height - panelHeight) / 2;
        visible = Math.max(1, (panelHeight - 112) / ROW_HEIGHT);
        if (composing) {
            buildComposer();
            return;
        }
        rows = filtered();
        selected = Math.clamp(selected, 0, Math.max(0, rows.size() - 1));
        first = Math.clamp(first, 0, Math.max(0, rows.size() - visible));
        if (selected < first) first = selected;
        if (selected >= first + visible) first = selected - visible + 1;
        int tabWidth = (panelWidth - 2 * INSET - 8) / 3;
        int x = left + INSET;
        for (Section option : new Section[]{Section.PLACES, Section.ORDERS, Section.PROJECT}) {
            button(tab(option), x, top + 31, tabWidth, () -> selectSection(option)).chosen = option == section;
            x += tabWidth + 4;
        }
        for (int i = first; i < Math.min(first + visible, rows.size()); i++) {
            int index = i;
            int y = top + 57 + ROW_HEIGHT * (i - first);
            int rowWidth = panelWidth - 2 * INSET - 8;
            Row row = rows.get(i);
            var rowButton = button(trim(row.title(), rowWidth - 41), left + INSET, y, rowWidth - 32, () -> {
                selected = index;
                rebuild();
            });
            rowButton.chosen = i == selected;
            int available = panelWidth - 2 * INSET;
            var lines = font.split(row.detail(), available);
            if (lines.size() > 1) {
                rowButton.setTooltip(Tooltip.create(row.detail()));
                var firstLine = font.split(row.detail(), Math.max(1, available - font.width("…"))).getFirst();
                previews.add(FormattedCharSequence.composite(firstLine, FormattedCharSequence.forward("…", Style.EMPTY)));
            } else previews.add(lines.isEmpty() ? FormattedCharSequence.EMPTY : lines.getFirst());
        }
        int y = top + panelHeight - 28;
        x = left + INSET;
        if (!rows.isEmpty()) {
            Row row = rows.get(selected);
            if (PortMap.canOpen(row)) button(PortMarket.label("map"), left + 83, top + 3, 58,
                () -> PortMap.open(this, row));
            if (row.waypoint() != null) {
                var label = PortMarket.label(PortMarketClient.isPinned(row) ? "unpin" : "pin");
                button(label, x, y, 74, () -> {
                    PortMarketClient.pin(row);
                    rebuild();
                });
                x += 78;
            }
            for (var action : row.actions()) {
                int buttonWidth = Math.min(92, font.width(action.label()) + 12);
                if (x + buttonWidth > left + panelWidth - INSET) break;
                button(trim(action.label(), buttonWidth - 8), x, y, buttonWidth, () -> {
                    PortMarketClient.command(action.command());
                    if (section == Section.PLACES) onClose();
                });
                x += buttonWidth + 4;
            }
        }
        if (section == Section.ORDERS) {
            int composeX = left + panelWidth - INSET - 88;
            if (composeX >= x) button(PortMarket.label("order.new"), composeX, y, 88, () -> {
                composing = true;
                rebuild();
            });
        }
        if (rows.size() > visible) {
            int end = left + panelWidth - INSET - 14;
            button(Component.literal("<"), end - 18, top + 57, 14, () -> page(-1)).active = first > 0;
            button(Component.literal(">"), end, top + 57, 14, () -> page(1)).active = first + visible < rows.size();
        }
    }

    private List<Row> filtered() {
        return view.rows().stream().filter(row -> row.section() == section).toList();
    }

    private void buildComposer() {
        int x = left + INSET;
        int fieldWidth = (panelWidth - 2 * INSET - 8) / 2;
        count = numberField(x, top + 85, fieldWidth, "order.count", 2, "16");
        price = numberField(x + fieldWidth + 8, top + 85, fieldWidth, "order.price", 6, "");
        var create = button(PortMarket.label("order.reserve"), x, top + panelHeight - 28, 112, () -> {
            PortMarketClient.command("erezmarket order place " + count.getValue() + " " + price.getValue());
            composing = false;
            rebuild();
        });
        create.active = false;
        count.setResponder(value -> validate(create));
        price.setResponder(value -> validate(create));
        button(PortMarket.label("back"), x + 120, top + panelHeight - 28, 64, () -> {
            composing = false;
            rebuild();
        });
    }

    private EditBox numberField(int x, int y, int fieldWidth, String key, int max, String initial) {
        var box = new EditBox(font, x, y, fieldWidth, 20, PortMarket.label(key));
        box.setMaxLength(max);
        box.setFilter(value -> value.chars().allMatch(c -> c >= '0' && c <= '9'));
        box.setValue(initial);
        return addRenderableWidget(box);
    }

    private void validate(Button button) {
        button.active = !count.getValue().isBlank() && !price.getValue().isBlank()
            && Integer.parseInt(count.getValue()) > 0 && Integer.parseInt(count.getValue()) <= 64
            && Integer.parseInt(price.getValue()) > 0 && Integer.parseInt(price.getValue()) <= 100_000;
    }

    private MarketButton button(Component label, int x, int y, int buttonWidth, Runnable action) {
        return addRenderableWidget(new MarketButton(label, x, y, buttonWidth, action));
    }

    private void selectSection(Section option) {
        section = option;
        selected = 0;
        first = 0;
        rebuild();
    }

    private void page(int delta) {
        selected = Math.clamp(first + delta * visible, 0, rows.size() - 1);
        first = selected;
        rebuild();
    }

    private Component trim(Component line, int available) {
        if (font.width(line) <= available) return line;
        return Component.literal(font.plainSubstrByWidth(line.getString(), Math.max(0, available - font.width("…"))) + "…");
    }

    private static Component tab(Section tab) {
        return PortMarket.label(switch (tab) {
            case PLACES -> "places";
            case ORDERS -> "orders";
            case PROJECT -> "projects";
        });
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left, top, left + panelWidth, top + panelHeight, SURFACE);
        g.fill(left, top, left + panelWidth, top + 26, HEADER);
        g.renderOutline(left, top, panelWidth, panelHeight, RULE);
        g.fill(left + INSET, top + 25, left + panelWidth - INSET, top + 26, COPPER);
        int x = left + INSET;
        g.drawString(font, composing ? PortMarket.label("order.new") : title, x, top + 9, TEXT, false);
        Component balance = PortMarket.label("balance", view.balance());
        g.drawString(font, balance, left + panelWidth - INSET - font.width(balance), top + 9, PAPER, false);
        if (feedback != null && net.minecraft.Util.getMillis() <= feedbackUntil) {
            g.drawString(font, trim(feedback, panelWidth - 2 * INSET), x, top + panelHeight - 41, COPPER, false);
        }
        if (composing) {
            var player = Minecraft.getInstance().player;
            var stack = player == null ? net.minecraft.world.item.ItemStack.EMPTY : player.getMainHandItem();
            var sample = stack.isEmpty() ? PortMarket.label("reply.hold_sample") : PortMarket.label("order.sample", stack.getHoverName());
            g.drawString(font, trim(sample, panelWidth - 2 * INSET), x, top + 43, TEXT, false);
            g.drawString(font, PortMarket.label("order.count"), x, top + 72, MUTED, false);
            g.drawString(font, PortMarket.label("order.price"), x + count.getWidth() + 8, top + 72, MUTED, false);
            return;
        }
        if (rows.isEmpty()) {
            g.drawWordWrap(font, PortMarket.label(switch (section) {
                case PLACES -> "empty.places";
                case ORDERS -> "empty.orders";
                case PROJECT -> "empty.project";
            }), x, top + 70, panelWidth - 2 * INSET, MUTED);
            return;
        }
        for (int i = first; i < Math.min(first + visible, rows.size()); i++) {
            int y = top + 57 + ROW_HEIGHT * (i - first);
            if (i == selected) g.fill(x - 4, y, x - 2, y + 32, COPPER);
            g.drawString(font, previews.get(i - first), x, y + 23, PAPER, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class MarketButton extends Button {
        private boolean chosen;

        MarketButton(Component label, int x, int y, int width, Runnable action) {
            super(x, y, width, 20, label, button -> action.run(), DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int width = getWidth();
            boolean focus = active && isHoveredOrFocused();
            graphics.fill(x, y, x + width, y + 20, chosen ? 0xFF564336 : focus ? 0xFF3F5660 : HEADER);
            graphics.renderOutline(x, y, width, 20, focus || chosen ? COPPER : RULE);
            var font = Minecraft.getInstance().font;
            Component text = getMessage();
            graphics.drawCenteredString(font, text, x + width / 2, y + 6, active ? TEXT : MUTED);
        }
    }
}
