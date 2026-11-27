package pro.erez.interstice.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pro.erez.interstice.ship.SkatNavigation;
import pro.erez.interstice.ship.SkatNavigationNetwork;

final class SkatNavigationScreen extends Screen {
    private static final int WIDTH = 248;
    private static final int HEIGHT = 162;
    private final int seat;
    private SkatNavigationClient.Telemetry data;
    private EditBox xCoordinate;
    private EditBox zCoordinate;
    private Button mark;
    private Button clear;
    private Button searchlight;

    SkatNavigationScreen(SkatNavigationClient.Telemetry data) {
        super(label("title"));
        this.seat = data.state().seat();
        this.data = data;
    }

    int seat() { return seat; }

    void update(SkatNavigationClient.Telemetry data) {
        this.data = data;
        if (clear == null) return;
        clear.active = data.state().marked();
        searchlight.setMessage(lightLabel());
    }

    @Override protected void init() {
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2;
        var state = data.state();
        String enteredX = xCoordinate == null ? state.marked() ? Integer.toString(state.x()) : "" : xCoordinate.getValue();
        String enteredZ = zCoordinate == null ? state.marked() ? Integer.toString(state.z()) : "" : zCoordinate.getValue();
        xCoordinate = coordinate("x", x + 12, y + 98, enteredX);
        zCoordinate = coordinate("z", x + 88, y + 98, enteredZ);
        mark = addRenderableWidget(Button.builder(label("mark"), button -> mark())
                .bounds(x + 164, y + 98, 72, 20).build());
        clear = addRenderableWidget(Button.builder(label("clear"), button -> action(SkatNavigationNetwork.CLEAR))
                .bounds(x + 164, y + 130, 72, 20).build());
        searchlight = addRenderableWidget(Button.builder(lightLabel(), button -> action(data.state().searchlight()
                        ? SkatNavigationNetwork.SEARCHLIGHT_OFF : SkatNavigationNetwork.SEARCHLIGHT_ON))
                .bounds(x + 12, y + 130, 148, 20).build());
        update(data);
        updateMarkButton();
    }

    private EditBox coordinate(String name, int x, int y, String value) {
        var box = new EditBox(font, x, y, 72, 20, label(name));
        box.setMaxLength(9);
        box.setFilter(text -> text.matches("-?[0-9]{0,8}"));
        box.setValue(value);
        box.setResponder(text -> updateMarkButton());
        return addRenderableWidget(box);
    }

    private void updateMarkButton() {
        if (mark == null || xCoordinate == null || zCoordinate == null) return;
        try {
            mark.active = SkatNavigation.validCoordinates(Integer.parseInt(xCoordinate.getValue()), Integer.parseInt(zCoordinate.getValue()));
        } catch (NumberFormatException ignored) {
            mark.active = false;
        }
    }

    private void mark() {
        SkatNavigationClient.send(seat, SkatNavigationNetwork.MARK,
                Integer.parseInt(xCoordinate.getValue()), Integer.parseInt(zCoordinate.getValue()));
    }

    private void action(int action) { SkatNavigationClient.send(seat, action, 0, 0); }

    private Component lightLabel() {
        return Component.translatable("interstice.skat.nav.searchlight", Component.translatable(
                data.state().searchlight() ? "options.on" : "options.off"));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderTransparentBackground(graphics);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2;
        graphics.fill(x - 2, y - 2, x + WIDTH + 2, y + HEIGHT + 2, 0xff101b21);
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xf51c2a30);
        graphics.fill(x, y, x + WIDTH, y + 1, 0xff75c6c2);
        graphics.fill(x, y + HEIGHT - 1, x + WIDTH, y + HEIGHT, 0xff8c7959);
        graphics.drawString(font, title, x + 12, y + 10, 0xffb8d9d6, false);
        graphics.drawString(font, data.heading(), x + 12, y + 26, 0xffe0e4dd, false);
        graphics.drawString(font, data.route(), x + 12, y + 38, 0xffe0e4dd, false);
        graphics.drawString(font, data.waypoint(), x + 12, y + 50, 0xffa9bcb7, false);
        graphics.fill(x + 12, y + 63, x + 236, y + 64, 0xff31464c);
        graphics.drawString(font, Component.translatable("interstice.skat.nav.left_fuel", data.leftTime()), x + 12, y + 70, 0xffc8b58b, false);
        graphics.drawString(font, Component.translatable("interstice.skat.nav.right_fuel", data.rightTime()), x + 125, y + 70, 0xffc8b58b, false);
        graphics.drawString(font, label("x"), x + 12, y + 87, 0xffb8d9d6, false);
        graphics.drawString(font, label("z"), x + 88, y + 87, 0xffb8d9d6, false);
        for (var widget : renderables) widget.render(graphics, mouseX, mouseY, delta);
    }

    private static Component label(String key) { return Component.translatable("interstice.skat.nav." + key); }
}
