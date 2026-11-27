package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(ServerPlayer.class)
abstract class VanishDeath {
    @WrapOperation(method = "die", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void erez$scopeDeathAnnouncement(PlayerList list, Component message, boolean overlay, Operation<Void> original) {
        ServerPlayer subject = (ServerPlayer) (Object) this;
        if (VanishState.isHidden(subject)) {
            list.broadcastSystemMessage(message, viewer -> VanishState.canSee(viewer, subject) ? message : null, overlay);
        } else {
            original.call(list, message, overlay);
        }
    }

    @WrapOperation(method = "die", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
    private void erez$scopeTeamDeath(PlayerList list, Player subject, Component message, Operation<Void> original) {
        erez$scopeTeamMessage(list, subject, message, original, true);
    }

    @WrapOperation(method = "die", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToAllExceptTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
    private void erez$scopeOutsideTeamDeath(PlayerList list, Player subject, Component message, Operation<Void> original) {
        erez$scopeTeamMessage(list, subject, message, original, false);
    }

    @Unique
    private static void erez$scopeTeamMessage(PlayerList list, Player subject, Component message,
                                              Operation<Void> original, boolean forTeam) {
        if (!(subject instanceof ServerPlayer hidden) || !VanishState.isHidden(hidden)) {
            original.call(list, subject, message);
            return;
        }
        var team = hidden.getTeam();
        for (ServerPlayer viewer : list.getPlayers()) {
            boolean recipient = team == null ? !forTeam : (viewer.getTeam() == team) == forTeam;
            if (viewer != hidden && recipient && VanishState.canSee(viewer, hidden)) {
                viewer.sendSystemMessage(message);
            }
        }
    }
}
