package pro.erez.vanish;

import de.maxhenkel.voicechat.Voicechat;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

public final class VanishVoice {
    private VanishVoice() {}

    public static void refreshPair(ServerPlayer target, ServerPlayer viewer, boolean visible) {
        if (target == viewer || !ModList.get().isLoaded("voicechat")
            || Voicechat.SERVER == null || Voicechat.SERVER.getServer() == null) {
            return;
        }
        if (visible) {
            Voicechat.SERVER.onPlayerShow(target, viewer);
        } else {
            Voicechat.SERVER.onPlayerHide(target, viewer);
        }
    }
}
