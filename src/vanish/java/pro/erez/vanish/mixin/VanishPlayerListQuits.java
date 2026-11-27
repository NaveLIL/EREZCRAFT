package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class VanishPlayerListQuits {
    @Shadow public ServerPlayer player;

    @WrapOperation(method = "removePlayerFromWorld", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void erez$quietQuit(PlayerList list, Component message, boolean overlay, Operation<Void> original) {
        if (VanishState.isHidden(player)) {
            list.broadcastSystemMessage(message, viewer -> VanishState.canSee(viewer, player) ? message : null, overlay);
        } else {
            original.call(list, message, overlay);
        }
    }
}
