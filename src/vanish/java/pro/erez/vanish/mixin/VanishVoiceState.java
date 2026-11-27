package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.maxhenkel.voicechat.net.NetManager;
import de.maxhenkel.voicechat.net.Packet;
import de.maxhenkel.voicechat.net.PlayerStatePacket;
import de.maxhenkel.voicechat.net.PlayerStatesPacket;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.net.NetManager", remap = false)
abstract class VanishVoiceState {
    @WrapOperation(method = "sendToClient(Lnet/minecraft/server/level/ServerPlayer;Lde/maxhenkel/voicechat/net/Packet;)V",
        at = @At(value = "INVOKE",
            target = "Lde/maxhenkel/voicechat/net/NetManager;sendToClient(Lde/maxhenkel/voicechat/net/Packet;Lnet/minecraft/server/level/ServerPlayer;)V"))
    private static void erez$filterVoiceStates(NetManager manager, Packet<?> packet, ServerPlayer viewer,
                                              Operation<Void> next) {
        if (packet instanceof PlayerStatePacket update) {
            if (!VanishState.canSee(viewer, update.getPlayerState().getUuid())) {
                return;
            }
        } else if (packet instanceof PlayerStatesPacket snapshot) {
            packet = new PlayerStatesPacket(snapshot.getPlayerStates().stream()
                .filter(state -> VanishState.canSee(viewer, state.getUuid())).toList());
        }
        next.call(manager, packet, viewer);
    }
}
