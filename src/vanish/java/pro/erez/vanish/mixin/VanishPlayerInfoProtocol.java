package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(ServerCommonPacketListenerImpl.class)
abstract class VanishPlayerInfoProtocol {
    @WrapOperation(
        method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/Connection;send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Z)V")
    )
    private void erez$sendVisiblePlayerInfo(Connection connection, Packet<?> packet, PacketSendListener listener,
                                           boolean flush, Operation<Void> original) {
        if (packet instanceof ClientboundPlayerInfoUpdatePacket info
                && (Object) this instanceof ServerGamePacketListenerImpl play) {
            packet = erez$filterPlayerInfo(info, play.player);
            if (((ClientboundPlayerInfoUpdatePacket) packet).entries().isEmpty() && listener == null) {
                return;
            }
        }
        original.call(connection, packet, listener, flush);
    }

    @Unique
    private static ClientboundPlayerInfoUpdatePacket erez$filterPlayerInfo(ClientboundPlayerInfoUpdatePacket packet,
                                                                          ServerPlayer viewer) {
        List<Entry> entries = packet.entries();
        List<Entry> filtered = null;
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            Entry visible = erez$visibleEntry(packet, viewer, entry);
            if (visible != entry && filtered == null) {
                filtered = new ArrayList<>(entries.size());
                filtered.addAll(entries.subList(0, index));
            }
            if (filtered != null && visible != null) {
                filtered.add(visible);
            }
        }
        if (filtered == null) {
            return packet;
        }
        // A broadcast shares one input packet between viewers. Keep its entries intact.
        ClientboundPlayerInfoUpdatePacket copy =
            new ClientboundPlayerInfoUpdatePacket(packet.actions(), List.<ServerPlayer>of());
        ((VanishPlayerInfoEntries) copy).erez$setEntries(List.copyOf(filtered));
        return copy;
    }

    @Unique
    private static Entry erez$visibleEntry(ClientboundPlayerInfoUpdatePacket packet, ServerPlayer viewer, Entry entry) {
        if (!VanishState.isHidden(viewer.server, entry.profileId())) {
            return entry;
        }
        if (!VanishState.canSee(viewer, entry.profileId())) {
            return null;
        }
        if (!packet.actions().contains(Action.UPDATE_DISPLAY_NAME)) {
            return entry;
        }
        Component name = entry.displayName();
        if (name == null) {
            ServerPlayer target = entry.profileId().equals(viewer.getUUID())
                ? viewer
                : viewer.server.getPlayerList().getPlayer(entry.profileId());
            if (target != null) {
                name = target.getDisplayName();
            } else if (entry.profile() != null && entry.profile().getName() != null) {
                name = Component.literal(entry.profile().getName());
            }
        }
        if (name == null) {
            return entry;
        }
        Component marked = Component.literal("[V] ").withStyle(ChatFormatting.GRAY).append(name.copy());
        return new Entry(entry.profileId(), entry.profile(), entry.listed(), entry.latency(), entry.gameMode(),
            marked, entry.chatSession());
    }
}
