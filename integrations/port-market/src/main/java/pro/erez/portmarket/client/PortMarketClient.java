package pro.erez.portmarket.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import pro.erez.portmarket.PortMarket;
import pro.erez.portmarket.PortMarketView;
import pro.erez.portmarket.PortMarketView.Row;

@EventBusSubscriber(modid = PortMarket.ID, value = Dist.CLIENT)
public final class PortMarketClient {
    private static final int UPDATE_TICKS = 80;
    private static boolean supported;
    private static Row pinned;
    private static int nextPoll;
    private static net.minecraft.resources.ResourceLocation mapDimension;

    private PortMarketClient() {}

    public static void accept(PortMarketView view) {
        Minecraft game = Minecraft.getInstance();
        supported = true;
        if (game.screen instanceof PortMarketScreen screen) {
            screen.update(view);
        } else if (view.open()) {
            game.setScreen(new PortMarketScreen(view));
        }
        if (pinned != null) {
            track(view.rows().stream().filter(row -> sameTarget(row, pinned)).findFirst().orElse(null));
        }
    }

    static void command(String command) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) connection.sendCommand(command);
    }

    static void pin(Row row) {
        track(isPinned(row) ? null : row);
    }

    static void track(Row row) {
        pinned = row;
        PortMap.track(row);
    }

    static boolean isPinned(Row row) {
        return pinned != null && sameTarget(pinned, row);
    }

    private static boolean sameTarget(Row a, Row b) {
        return a.waypoint() != null && a.waypoint().equals(b.waypoint()) && a.section() == b.section()
            && (a.actions().isEmpty() ? a.title().equals(b.title()) : a.actions().equals(b.actions()));
    }

    @SubscribeEvent
    public static void menu(ScreenEvent.Init.Post event) {
        if (!supported || !(event.getScreen() instanceof PauseScreen)) return;
        event.addListener(Button.builder(PortMarket.label("title"), button -> command("erezmarket"))
            .bounds(8, 8, 76, 20).build());
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        supported = false;
        pinned = null;
        nextPoll = 0;
        mapDimension = null;
        PortMap.track(null);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (pinned != null && game.level != null && !game.level.dimension().location().equals(mapDimension)) {
            mapDimension = game.level.dimension().location();
            PortMap.track(pinned);
        }
        if (supported && game.player != null && (pinned != null || game.screen instanceof PortMarketScreen)) {
            int tick = game.player.tickCount;
            if (tick >= nextPoll || tick + UPDATE_TICKS < nextPoll) {
                command("erezmarket refresh");
                nextPoll = tick + UPDATE_TICKS;
            }
        }
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (pinned == null || game.screen != null || game.options.hideGui || game.player == null || game.level == null) return;
        var graphics = event.getGuiGraphics();
        var waypoint = pinned.waypoint();
        Component status;
        if (game.level.dimension().location().equals(waypoint.dimension())) {
            double dx = waypoint.pos().getX() + 0.5 - game.player.getX();
            double dz = waypoint.pos().getZ() + 0.5 - game.player.getZ();
            String direction = direction(dx, dz);
            status = PortMarket.label("hud.distance", Math.round(Math.hypot(dx, dz)), direction);
        } else {
            status = PortMarket.label("hud.other_world", PortMarket.label(
                waypoint.dimension().getNamespace().equals("interstice") ? "world.interstice" : "world.overworld"));
        }
        int width = Math.min(176, graphics.guiWidth() - 20);
        int x = graphics.guiWidth() - width - 8;
        int y = 8;
        graphics.fill(x, y, x + width, y + 39, 0xDE17242A);
        graphics.fill(x, y, x + 2, y + 39, PortMarketScreen.COPPER);
        graphics.drawString(game.font, game.font.plainSubstrByWidth(pinned.title().getString(), width - 13), x + 7, y + 5,
            PortMarketScreen.TEXT, false);
        graphics.drawString(game.font, game.font.plainSubstrByWidth(pinned.detail().getString(), width - 13), x + 7, y + 16,
            PortMarketScreen.PAPER, false);
        graphics.drawString(game.font, status, x + 7, y + 27, PortMarketScreen.MUTED, false);
    }

    private static String direction(double dx, double dz) {
        if (Math.abs(dx) + Math.abs(dz) < 3) return "•";
        String[] points = {"↓", "↙", "←", "↖", "↑", "↗", "→", "↘"};
        int octant = Mth.floor(Math.atan2(-dx, dz) / (Math.PI / 4) + 0.5);
        return points[Math.floorMod(octant, points.length)];
    }
}
