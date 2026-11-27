package pro.erez.vanish.mixin;

import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.vanish.VanishState;

@Mixin(CommandSourceStack.class)
abstract class VanishSuggestions {
    @Inject(method = "getOnlinePlayerNames", at = @At("RETURN"), cancellable = true)
    private void erez$hideOnlineNames(CallbackInfoReturnable<Collection<String>> result) {
        CommandSourceStack source = (CommandSourceStack) (Object) this;
        if (source.getEntity() instanceof ServerPlayer viewer && !VanishState.canModerate(viewer)) {
            var players = source.getServer().getPlayerList();
            result.setReturnValue(result.getReturnValue().stream().filter(name -> {
                ServerPlayer player = players.getPlayerByName(name);
                return player == null || VanishState.canSee(viewer, player);
            }).toList());
        }
    }
}
