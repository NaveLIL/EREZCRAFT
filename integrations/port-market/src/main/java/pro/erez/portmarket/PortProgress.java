package pro.erez.portmarket;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

final class PortProgress {
    private PortProgress() {}

    static void completed(ServerPlayer player, String step) {
        var advancement = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(PortMarket.ID, step));
        if (advancement != null && !player.getAdvancements().getOrStartProgress(advancement).isDone()) {
            player.getAdvancements().award(advancement, "server");
        }
    }

    static boolean done(ServerPlayer player, String step) {
        var advancement = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(PortMarket.ID, step));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
}
