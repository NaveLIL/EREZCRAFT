package pro.erez.portmarket.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModList;
import pro.erez.portmarket.PortMarket;
import pro.erez.portmarket.PortMarketView.Row;
import xaero.common.XaeroMinimapSession;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.set.WaypointSet;
import xaero.map.WorldMapSession;
import xaero.map.gui.GuiMap;

/** Xaero displays temporary markers on both maps and omits them when saving the waypoint set. */
final class PortMap {
    private PortMap() {}

    static boolean canOpen(Row row) {
        var game = Minecraft.getInstance();
        return row.waypoint() != null && game.level != null && game.level.dimension().location().equals(row.waypoint().dimension())
            && ModList.get().isLoaded("xaeroworldmap") && ModList.get().isLoaded("xaerominimap");
    }

    static void track(Row row) {
        if (ModList.get().isLoaded("xaerominimap")) Xaero.track(row);
    }

    static void open(Screen returnTo, Row row) {
        if (canOpen(row)) {
            PortMarketClient.track(row);
            Xaero.open(returnTo);
        }
    }

    private static class Xaero {
        private static WaypointSet markedSet;
        private static Waypoint marker;

        static void track(Row row) {
            var game = Minecraft.getInstance();
            var session = XaeroMinimapSession.getCurrentSession();
            var world = session == null ? null : session.getMinimapProcessor().getSession().getWorldManager().getCurrentWorld();
            var current = world == null ? null : world.getCurrentWaypointSet();
            if (current == null || row == null || game.level == null
                || !game.level.dimension().location().equals(row.waypoint().dimension())) {
                clear();
                return;
            }
            var pos = row.waypoint().pos();
            if (markedSet == current && marker != null && marker.getX() == pos.getX()
                && marker.getY() == pos.getY() && marker.getZ() == pos.getZ()) return;
            clear();
            marker = new Waypoint(pos.getX(), pos.getY(), pos.getZ(), PortMarket.label("map.marker").getString(), "E",
                WaypointColor.GOLD, WaypointPurpose.NORMAL, true);
            marker.setTemporary(true);
            current.add(marker);
            markedSet = current;
        }

        private static void clear() {
            if (markedSet != null && marker != null) markedSet.remove(marker);
            markedSet = null;
            marker = null;
        }

        static void open(Screen parent) {
            var game = Minecraft.getInstance();
            var session = WorldMapSession.getCurrentSession();
            if (session != null && game.player != null) game.setScreen(new GuiMap(parent, parent, session.getMapProcessor(), game.player));
        }
    }
}
