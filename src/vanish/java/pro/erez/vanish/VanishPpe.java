package pro.erez.vanish;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;

public final class VanishPpe {
    private static final String TELEPORT_MENU = "me.purpleeast.mods.ppe_essentials.PpeTeleportMenu";
    private static final Map<ServerPlayer, WeakReference<RefreshableTargets>> menus = new WeakHashMap<>();

    private VanishPpe() {}

    public static void registerMenu(ServerPlayer player, RefreshableTargets targets) {
        menus.put(player, new WeakReference<>(targets));
    }

    public static void refreshMenu(ServerPlayer viewer) {
        var reference = menus.get(viewer);
        if (reference == null) {
            return;
        }
        var targets = reference.get();
        if (targets != null && viewer.containerMenu.getClass().getName().equals(TELEPORT_MENU)) {
            targets.erez$refreshTargets();
        } else {
            menus.remove(viewer);
        }
    }

    public interface RefreshableTargets {
        boolean erez$refreshTargets();
    }
}
