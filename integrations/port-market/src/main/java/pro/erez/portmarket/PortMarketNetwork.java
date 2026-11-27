package pro.erez.portmarket;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import pro.erez.portmarket.client.PortMarketClient;

final class PortMarketNetwork {
    private PortMarketNetwork() {}

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(PortMarketView.TYPE, PortMarketView.CODEC,
            (packet, context) -> context.enqueueWork(() -> PortMarketClient.accept(packet)));
    }

    static boolean connected(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(PortMarketView.TYPE);
    }

    static void send(ServerPlayer player, PortMarketView view) {
        if (connected(player)) PacketDistributor.sendToPlayer(player, view);
    }
}
