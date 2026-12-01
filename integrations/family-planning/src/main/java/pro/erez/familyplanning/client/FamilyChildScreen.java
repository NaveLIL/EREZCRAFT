package pro.erez.familyplanning.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.familyplanning.ChildPanel;
import pro.erez.familyplanning.FamilyPlanning;

public final class FamilyChildScreen extends Screen {
    private static final int PANEL_HEIGHT = 226;
    private static final int SLOT_SIZE = 22;
    private static final int TEXT = 0xFFF4F1E9;
    private static final int MUTED = 0xFFBEC2C9;
    private final ChildPanel.Slot[] slots = ChildPanel.Slot.values();
    private ChildPanel.View panel;
    private Button home;
    private Button follow;
    private Button guard;
    private CycleButton<ChildPanel.Skin> skin;
    private final ArrayList<AbstractWidget> outfitButtons = new ArrayList<>();
    private final EnumMap<ChildPanel.Action, Button> routineButtons = new EnumMap<>(ChildPanel.Action.class);
    private Button equipmentTab;
    private Button routineTab;
    private Button call;
    private boolean routine;
    private int panelWidth;
    private int left;
    private int top;
    private int slotStep;

    private FamilyChildScreen(ChildPanel.View view) {
        super(label("title"));
        panel = view;
        routine = !view.life().nearby();
    }

    public static void accept(ChildPanel.View view) {
        Minecraft game = Minecraft.getInstance();
        if (game.screen instanceof FamilyChildScreen screen && screen.panel.child().equals(view.child())) {
            if (view.available()) {
                screen.panel = view;
                screen.updateButtons();
            } else game.setScreen(null);
        } else if (view.open() && view.available()) {
            game.setScreen(new FamilyChildScreen(view));
        }
    }

    @Override
    protected void init() {
        outfitButtons.clear();
        routineButtons.clear();
        panelWidth = Math.min(270, width - 16);
        left = (width - panelWidth) / 2;
        top = Math.max(4, (height - PANEL_HEIGHT) / 2);
        slotStep = (panelWidth - 24) / slots.length;
        int modeWidth = (panelWidth - 32) / 3;
        home = actionButton("home", ChildPanel.Action.HOME, left + 12, top + 104, modeWidth);
        follow = actionButton("follow", ChildPanel.Action.FOLLOW, left + 16 + modeWidth, top + 104, modeWidth);
        guard = actionButton("guard", ChildPanel.Action.GUARD, left + 20 + 2 * modeWidth, top + 104, modeWidth);
        int halfWidth = (panelWidth - 28) / 2;
        actionButton("play", ChildPanel.Action.PLAY, left + 12, top + 134, halfWidth);
        skin = addRenderableWidget(CycleButton.<ChildPanel.Skin>builder(value -> label("skin." + value.key()))
            .withValues(java.util.Arrays.stream(ChildPanel.Skin.values())
                .filter(value -> !value.custom() || FamilyPlanningClient.hasCustomChildSkins()).toList())
            .withInitialValue(panel.skin())
            .create(left + 16 + halfWidth, top + 134, halfWidth, 20, label("skin"),
                (button, value) -> send(ChildPanel.Action.SKIN, ChildPanel.Slot.MAINHAND, value)));
        outfitButtons.add(skin);
        equipmentTab = addRenderableWidget(Button.builder(label("tab.equipment"), ignored -> select(false))
            .bounds(left + 12, top + 200, halfWidth, 20).build());
        routineTab = addRenderableWidget(Button.builder(label("tab.routine"), ignored -> select(true))
            .bounds(left + 16 + halfWidth, top + 200, halfWidth, 20).build());
        routineButton("bed", ChildPanel.Action.SET_BED, 86, false, halfWidth);
        routineButton("play_spot", ChildPanel.Action.SET_PLAY, 86, true, halfWidth);
        routineButton("yard", ChildPanel.Action.SET_YARD, 110, false, halfWidth);
        routineButton("garden", ChildPanel.Action.SET_GARDEN, 110, true, halfWidth);
        routineButton("errand", ChildPanel.Action.GARDEN, 134, false, halfWidth);
        routineButton("roam", ChildPanel.Action.ROAM, 134, true, halfWidth);
        call = addRenderableWidget(Button.builder(label("routine.call"), ignored -> {
            if (minecraft != null && minecraft.getConnection() != null) {
                minecraft.getConnection().sendCommand("familyplanning call " + panel.child());
            }
        }).bounds(left + 16 + halfWidth, top + 134, halfWidth, 20).build());
        call.setTooltip(Tooltip.create(label("routine.call.hint")));
        routineButton("board", ChildPanel.Action.BOARD, 158, false, halfWidth);
        routineButton("land", ChildPanel.Action.LAND, 158, true, halfWidth);
        updateButtons();
    }

    private Button actionButton(String key, ChildPanel.Action action, int x, int y, int w) {
        Button button = addRenderableWidget(Button.builder(label(key), clicked -> send(action, ChildPanel.Slot.MAINHAND))
            .bounds(x, y, w, 20).build());
        outfitButtons.add(button);
        return button;
    }

    private void routineButton(String key, ChildPanel.Action action, int offset, boolean right, int width) {
        Button button = addRenderableWidget(Button.builder(label("routine." + key), clicked -> send(action, ChildPanel.Slot.MAINHAND))
            .bounds(left + 12 + (right ? width + 4 : 0), top + offset, width, 20).build());
        button.setTooltip(Tooltip.create(label("routine." + key + ".hint")));
        routineButtons.put(action, button);
    }

    private void select(boolean routine) {
        this.routine = routine;
        updateButtons();
    }

    private void updateButtons() {
        if (home == null) return;
        var life = panel.life();
        boolean nearby = life.nearby() && !life.aboard() && !life.transit();
        for (var widget : outfitButtons) {
            widget.visible = !routine;
            widget.active = nearby;
        }
        home.active = nearby && panel.mode() != ChildPanel.Mode.HOME;
        boolean followsYou = minecraft != null && minecraft.player != null
            && life.leader().equals(minecraft.player.getGameProfile().getName());
        follow.active = (nearby || life.nearby() && life.transit()) && !followsYou;
        String followHint = life.aboard() ? "child.follow.aboard"
            : !life.hasHome() ? "child.follow.home_missing"
            : life.age() == ChildPanel.Age.INFANT ? "child.follow.infant"
            : panel.activity() == ChildPanel.Activity.AWAY && !life.nearby() ? "child.follow.not_present"
            : !life.nearby() ? "child.follow.too_far"
            : followsYou ? "panel.follow.active"
            : !life.leader().isEmpty() ? "panel.follow.handoff" : null;
        follow.setTooltip(followHint == null ? null : Tooltip.create(Component.translatable(FamilyPlanning.ID + "." + followHint)));
        guard.active = nearby;
        guard.setMessage(label(life.guard() ? "guard_on" : "guard"));
        equipmentTab.active = routine;
        routineTab.active = !routine;
        skin.setValue(panel.skin());
        call.visible = routine && !life.nearby() && life.hasHome() && life.age() != ChildPanel.Age.INFANT
            && panel.activity() != ChildPanel.Activity.CRADLE && panel.activity() != ChildPanel.Activity.RECOVERING
            && !life.aboard() && !life.transit();
        call.active = call.visible;
        for (var entry : routineButtons.entrySet()) {
            Button button = entry.getValue();
            button.visible = routine && (entry.getKey() != ChildPanel.Action.ROAM || !call.visible);
            button.active = switch (entry.getKey()) {
                case SET_BED, SET_PLAY, SET_YARD, SET_GARDEN -> life.hasHome() && !life.aboard() && !life.transit();
                case ROAM -> nearby && panel.mode() != ChildPanel.Mode.ROAM;
                case GARDEN -> nearby && (life.parcel() || (life.age() == ChildPanel.Age.HELPER && (life.places() & 8) != 0));
                case BOARD -> nearby && life.voyageAvailable();
                case LAND -> life.voyageAvailable() && life.aboard();
                default -> false;
            };
        }
        String[] labels = {"bed", "play_spot", "yard", "garden"};
        for (int index = 0; index < labels.length; index++) {
            ChildPanel.Action action = ChildPanel.Action.values()[ChildPanel.Action.SET_BED.ordinal() + index];
            routineButtons.get(action).setMessage(label("routine." + labels[index]).copy()
                .append((life.places() & (1 << index)) != 0 ? " ✓" : ""));
        }
        routineButtons.get(ChildPanel.Action.GARDEN).setMessage(label(life.parcel() ? "routine.collect" : "routine.errand"));
    }

    private void send(ChildPanel.Action action, ChildPanel.Slot slot) {
        send(action, slot, panel.skin());
    }

    private void send(ChildPanel.Action action, ChildPanel.Slot slot, ChildPanel.Skin value) {
        if (minecraft != null && minecraft.getConnection() != null
                && minecraft.getConnection().hasChannel(ChildPanel.Input.TYPE)) {
            PacketDistributor.sendToServer(new ChildPanel.Input(panel.child(), action, slot, value));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int target = slotAt(x, y);
        if (target >= 0 && panel.life().nearby() && !panel.life().aboard() && (button == 0 || button == 1)) {
            send(button == 0 && !panel.slots().get(target).isEmpty() ? ChildPanel.Action.TAKE : ChildPanel.Action.EQUIP,
                slots[target]);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float delta) {
        super.renderBackground(gui, mouseX, mouseY, delta);
        gui.fill(left - 1, top - 1, left + panelWidth + 1, top + PANEL_HEIGHT + 1, 0xFF484854);
        gui.fill(left, top, left + panelWidth, top + PANEL_HEIGHT, 0xFF252631);
        gui.fill(left + 1, top + 1, left + panelWidth - 1, top + 31, 0xFF343443);
        Component name = panel.name().isBlank() ? Component.translatable(FamilyPlanning.ID + ".child.unnamed")
            : Component.literal(panel.name());
        gui.drawString(font, font.plainSubstrByWidth(name.getString(), panelWidth - 50), left + 12, top + 8, TEXT);
        gui.drawString(font, label("activity." + panel.activity().name().toLowerCase(Locale.ROOT)), left + 12, top + 20,
            panel.activity() == ChildPanel.Activity.DANGER ? 0xFFFF8990 : MUTED);
        var portrait = FamilyChildRenderer.texture(panel.skin());
        int faceX = left + panelWidth - 36;
        gui.blit(portrait, faceX, top + 4, 24, 24, 8F, 8F, 8, 8, 64, 64);
        gui.blit(portrait, faceX, top + 4, 24, 24, 40F, 8F, 8, 8, 64, 64);
        if (routine) {
            renderRoutine(gui);
            return;
        }

        var health = label("health", (int) Math.ceil(panel.health()), (int) panel.maximumHealth());
        int healthX = left + panelWidth - 12 - font.width(health);
        int barEnd = healthX - 8;
        int barWidth = barEnd - left - 12;
        gui.fill(left + 12, top + 40, barEnd, top + 48, 0xFF111119);
        float fraction = panel.maximumHealth() > 0 ? Math.clamp(panel.health() / panel.maximumHealth(), 0F, 1F) : 0F;
        gui.fill(left + 13, top + 41, left + 13 + Math.round((barWidth - 2) * fraction), top + 47, 0xFFCF626A);
        gui.drawString(font, health, healthX, top + 40, TEXT);

        int hovered = slotAt(mouseX, mouseY);
        for (int index = 0; index < slots.length; index++) {
            int x = slotX(index);
            int y = top + 60;
            gui.fill(x, y, x + SLOT_SIZE, y + SLOT_SIZE, hovered == index ? 0xFFA8A3BE : 0xFF575768);
            gui.fill(x + 1, y + 1, x + SLOT_SIZE - 1, y + SLOT_SIZE - 1, 0xFF181920);
            var stack = panel.slots().get(index);
            if (!stack.isEmpty()) {
                gui.renderItem(stack, x + 3, y + 3);
                gui.renderItemDecorations(font, stack, x + 3, y + 3);
            }
            gui.drawCenteredString(font, label("slot." + slots[index].key()), x + SLOT_SIZE / 2, top + 86, MUTED);
        }

        if (panel.life().notice() != null) {
            renderNotice(gui, 164);
            return;
        }
        gui.drawString(font, label("history"), left + 12, top + 164, TEXT);
        if (panel.moments().isEmpty()) gui.drawString(font, label("history.empty"), left + 12, top + 177, MUTED);
        for (int index = 0; index < Math.min(2, panel.moments().size()); index++) {
            gui.drawString(font, label("history.play", panel.moments().get(index)), left + 12, top + 176 + 9 * index, MUTED);
        }
    }

    private void renderRoutine(GuiGraphics gui) {
        var life = panel.life();
        int food = panel.slots().get(ChildPanel.Slot.FOOD.ordinal()).getCount();
        int health = (int) Math.ceil(panel.health());
        drawLine(gui, label("routine.vitals", label("age." + life.age().name().toLowerCase(Locale.ROOT)),
            health, (int) panel.maximumHealth(), food), 42);
        var pos = life.position();
        drawLine(gui, pos == null ? label("routine.no_location")
            : label("routine.location", pos.getX(), pos.getY(), pos.getZ(), life.dimension()), 56);
        if (life.notice() != null) renderNotice(gui, 182);
        if (!life.leader().isEmpty()) drawLine(gui, label("routine.leader", life.leader()), 70);
        var album = Component.empty().append(label("routine.album"));
        for (int index = 0; index < 3; index++) {
            if ((life.milestones() & (1 << index)) != 0) album.append("  ").append(label("milestone." + index));
        }
        if (life.notice() == null) drawLine(gui, album, 185);
    }

    private void renderNotice(GuiGraphics gui, int y) {
        var lines = font.split(panel.life().notice(), panelWidth - 24);
        for (int index = 0; index < Math.min(2, lines.size()); index++) {
            gui.drawString(font, lines.get(index), left + 12, top + y + 9 * index, TEXT, false);
        }
    }

    private void drawLine(GuiGraphics gui, Component text, int y) {
        gui.drawString(font, font.plainSubstrByWidth(text.getString(), panelWidth - 24), left + 12, top + y, MUTED);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float delta) {
        super.render(gui, mouseX, mouseY, delta);
        int hovered = slotAt(mouseX, mouseY);
        if (hovered >= 0) {
            var stack = panel.slots().get(hovered);
            if (stack.isEmpty()) gui.renderTooltip(font, label("give"), mouseX, mouseY);
            else {
                var lines = new java.util.ArrayList<>(getTooltipFromItem(minecraft, stack));
                lines.add(label("take"));
                gui.renderComponentTooltip(font, lines, mouseX, mouseY);
            }
        }
    }

    private int slotAt(double x, double y) {
        if (routine || y < top + 60 || y >= top + 60 + SLOT_SIZE) return -1;
        for (int index = 0; index < slots.length; index++) {
            if (x >= slotX(index) && x < slotX(index) + SLOT_SIZE) return index;
        }
        return -1;
    }

    private int slotX(int index) {
        return left + 12 + index * slotStep + (slotStep - SLOT_SIZE) / 2;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable(FamilyPlanning.ID + ".panel." + key, args);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        send(ChildPanel.Action.CLOSE, ChildPanel.Slot.MAINHAND);
        super.removed();
    }
}
