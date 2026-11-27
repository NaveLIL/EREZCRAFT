package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(PlayerAdvancements.class)
abstract class VanishAdvancements {
    @Shadow private ServerPlayer player;

    @WrapOperation(method = "lambda$award$2", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void erez$scopeAchievementAnnouncement(PlayerList list, Component message, boolean overlay, Operation<Void> original) {
        if (VanishState.isHidden(player)) {
            list.broadcastSystemMessage(message, viewer -> VanishState.canSee(viewer, player) ? message : null, overlay);
        } else {
            original.call(list, message, overlay);
        }
    }
}
