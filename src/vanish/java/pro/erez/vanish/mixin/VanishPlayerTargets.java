package pro.erez.vanish.mixin;

import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.vanish.VanishState;

@Mixin(EntitySelector.class)
abstract class VanishPlayerTargets {
    @Inject(method = "findPlayers", at = @At("RETURN"), cancellable = true)
    private void erez$hidePlayerTargets(CommandSourceStack source, CallbackInfoReturnable<List<ServerPlayer>> callback) {
        if (!(source.getEntity() instanceof ServerPlayer viewer) || VanishState.canModerate(viewer)) {
            return;
        }
        List<ServerPlayer> players = callback.getReturnValue();
        if (players.stream().anyMatch(player -> !VanishState.canSee(viewer, player))) {
            callback.setReturnValue(players.stream().filter(player -> VanishState.canSee(viewer, player)).toList());
        }
    }
}
