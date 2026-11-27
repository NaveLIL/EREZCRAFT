package pro.erez.interstice.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.interstice.ship.SkatNavigation;
import pro.erez.interstice.ship.SkatNavigationNetwork;
import pro.erez.interstice.ship.SkatSeatEntity;

public final class SkatNavigationClient {
    private static final KeyMapping PANEL = new KeyMapping("key.interstice.skat_nav", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.KEY_F7, "key.categories.interstice");
    private static ClientLevel level;
    private static long receivedAt;
    private static Telemetry telemetry;

    static void register(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(PANEL));
        NeoForge.EVENT_BUS.addListener(SkatNavigationClient::tick);
        NeoForge.EVENT_BUS.addListener(SkatNavigationClient::hud);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            level = null;
            telemetry = null;
        });
    }

    public static void receive(SkatNavigationNetwork.Status packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || seatId(mc) != packet.seat()) return;
        level = mc.level;
        receivedAt = level.getGameTime();
        telemetry = Telemetry.read(packet);
        if (mc.screen instanceof SkatNavigationScreen screen && screen.seat() == packet.seat()) {
            screen.update(telemetry);
        } else if (packet.navigator() && packet.open() && (mc.screen == null || mc.screen instanceof SkatLightingScreen)) {
            mc.setScreen(new SkatNavigationScreen(telemetry));
        }
    }

    static void send(int seat, int action, int x, int z) {
        var mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        if (seatId(mc) == seat && connection != null && connection.hasChannel(SkatNavigationNetwork.Action.TYPE)) {
            PacketDistributor.sendToServer(new SkatNavigationNetwork.Action(seat, action, x, z));
        }
    }

    private static int seatId(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof SkatSeatEntity seat ? seat.getId() : -1;
    }

    private static Telemetry current(Minecraft mc) {
        if (telemetry == null || mc.level == null || mc.level != level || seatId(mc) != telemetry.state().seat()
                || mc.level.getGameTime() - receivedAt > 20) return null;
        return telemetry;
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var data = current(mc);
        if (mc.screen instanceof SkatNavigationScreen screen && (data == null || !data.state().navigator())) {
            screen.onClose();
        }
        boolean pressed = false;
        while (PANEL.consumeClick()) pressed = true;
        if (pressed && data != null && data.state().navigator() && mc.screen == null) {
            send(data.state().seat(), SkatNavigationNetwork.OPEN, 0, 0);
        }
    }

    private static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var data = current(mc);
        if (data == null || mc.screen != null || mc.options.hideGui) return;
        var graphics = event.getGuiGraphics();
        boolean navigator = data.state().navigator();
        var hint = Component.translatable("interstice.skat.nav.open", PANEL.getTranslatedKeyMessage());
        int x = 10, y = graphics.guiHeight() - (navigator ? 94 : 129);
        graphics.fill(x, y, x + 222, y + (navigator ? 54 : 31), 0xe51c2a30);
        graphics.fill(x, y, x + 222, y + 1, 0xff75c6c2);
        graphics.drawString(mc.font, data.heading(), x + 8, y + 6, 0xffb8d9d6, false);
        graphics.drawString(mc.font, data.route(), x + 8, y + 18, 0xffe0e4dd, false);
        if (navigator) {
            graphics.drawString(mc.font, data.fuel(), x + 8, y + 30, 0xffc8b58b, false);
            graphics.drawString(mc.font, hint, x + 8, y + 42, 0xffb8d9d6, false);
        }
    }

    record Telemetry(SkatNavigationNetwork.Status state, Component heading, Component route, Component fuel,
                     Component waypoint, String leftTime, String rightTime) {
        private static Telemetry read(SkatNavigationNetwork.Status state) {
            var heading = Component.translatable("interstice.skat.nav.heading", degrees(state.heading()));
            Component route;
            if (!state.marked()) route = Component.translatable("interstice.skat.nav.no_waypoint");
            else if (state.distance() <= SkatNavigation.ARRIVAL_RADIUS) route = Component.translatable("interstice.skat.nav.arrived");
            else route = Component.translatable("interstice.skat.nav.bearing", degrees(state.bearing()), state.distance());

            var waypoint = state.marked() ? Component.translatable("interstice.skat.nav.coordinates", state.x(), state.z())
                    : Component.empty();
            String leftTime = fuelTime(state.leftFuel()), rightTime = fuelTime(state.rightFuel());
            var fuel = Component.translatable("interstice.skat.nav.fuel", leftTime, rightTime);
            return new Telemetry(state, heading, route, fuel, waypoint, leftTime, rightTime);
        }

        private static String degrees(int value) {
            if (value < 0 || value > 359) return "—";
            return (value < 10 ? "00" : value < 100 ? "0" : "") + value + "°";
        }

        private static String fuelTime(int ticks) {
            if (ticks < 0) return "—";
            int seconds = (ticks + 19) / 20;
            return seconds / 60 + (seconds % 60 < 10 ? ":0" : ":") + seconds % 60;
        }
    }

    private SkatNavigationClient() { }
}
