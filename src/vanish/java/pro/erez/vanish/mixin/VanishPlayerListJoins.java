package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(PlayerList.class)
abstract class VanishPlayerListJoins {
    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void erez$quietJoin(PlayerList list, Component message, boolean overlay, Operation<Void> original,
                                 Connection connection, ServerPlayer joining, CommonListenerCookie cookie) {
        if (VanishState.isHidden(joining)) {
            list.broadcastSystemMessage(message, viewer -> VanishState.canSee(viewer, joining) ? message : null, overlay);
        } else {
            original.call(list, message, overlay);
        }
    }

    @WrapOperation(method = "remove", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"))
    private void erez$sendHiddenRemoval(PlayerList list, Packet<?> packet, Operation<Void> original,
                                        ServerPlayer leaving) {
        if (!VanishState.isHidden(leaving)) {
            original.call(list, packet);
            return;
        }
        for (ServerPlayer viewer : list.getPlayers()) {
            if (VanishState.canSee(viewer, leaving)) {
                viewer.connection.send(packet);
            }
        }
    }
}
