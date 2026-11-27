package pro.erez.pairedsocial.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.pairedsocial.EmbraceCommands;

@Mixin(targets = "com.seristic.embrace.TestCommandHandler", remap = false)
public abstract class EmbraceCommandsMixin {
    @Inject(method = "register", at = @At("HEAD"), cancellable = true)
    private static void register(CommandDispatcher<CommandSourceStack> dispatcher, CallbackInfo callback) {
        EmbraceCommands.register(dispatcher);
        callback.cancel();
    }
}
