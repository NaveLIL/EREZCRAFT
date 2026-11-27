package pro.erez.vanish.mixin;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.vanish.VanishState;

@Pseudo
@Mixin(targets = "me.purpleeast.mods.ppe_essentials.PpeCommands", remap = false)
abstract class VanishPpeTeleports {
    @Inject(method = "teleportMenuTargets", at = @At("RETURN"), cancellable = true)
    private static void erez$visibleTargets(ServerPlayer viewer, CallbackInfoReturnable<List<ServerPlayer>> result) {
        List<ServerPlayer> candidates = result.getReturnValue();
        if (candidates.stream().anyMatch(target -> !erez$canRequest(viewer, target))) {
            result.setReturnValue(candidates.stream().filter(target -> erez$canRequest(viewer, target)).toList());
        }
    }

    @Inject(method = "sendTeleportRequest", at = @At("HEAD"), cancellable = true)
    private static void erez$guardRequest(ServerPlayer sender, ServerPlayer target, @Coerce Object type,
                                          CallbackInfoReturnable<Integer> result) {
        if (!erez$canRequest(sender, target)) {
            sender.sendSystemMessage(Component.translatable("argument.player.unknown"));
            result.setReturnValue(0);
        }
    }

    @Redirect(method = "respondToTeleportRequest", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;getPlayer(Ljava/util/UUID;)Lnet/minecraft/server/level/ServerPlayer;"))
    private static ServerPlayer erez$guardPendingRequest(PlayerList players, UUID requester, ServerPlayer responder,
                                                         @Coerce Object type, boolean accepted) {
        ServerPlayer sender = players.getPlayer(requester);
        return sender != null && erez$canRequest(sender, responder) ? sender : null;
    }

    private static boolean erez$canRequest(ServerPlayer sender, ServerPlayer target) {
        return VanishState.canSee(sender, target) && VanishState.canSee(target, sender);
    }
}
