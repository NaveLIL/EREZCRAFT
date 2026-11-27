package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.maxhenkel.voicechat.net.Packet;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.voice.server.PlayerStateManager", remap = false)
abstract class VanishVoiceDisconnect {
    @WrapOperation(method = "broadcastRemoveState", at = @At(value = "INVOKE",
        target = "Lde/maxhenkel/voicechat/net/NetManager;sendToClient(Lnet/minecraft/server/level/ServerPlayer;Lde/maxhenkel/voicechat/net/Packet;)V"))
    private void erez$hideVoiceDisconnect(ServerPlayer viewer, Packet<?> packet, Operation<Void> next,
                                          @Local(argsOnly = true) ServerPlayer subject) {
        if (VanishState.canSee(viewer, subject)) {
            next.call(viewer, packet);
        }
    }
}
