package pro.erez.vanish.mixin;

import de.maxhenkel.voicechat.voice.common.MicPacket;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.vanish.VanishState;

@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.voice.server.Server", remap = false)
abstract class VanishVoiceMicrophone {
    @Shadow public abstract MinecraftServer getServer();

    // UDP can arrive on the voice thread. The UUID check uses the immutable visibility snapshot.
    @Inject(method = "onMicPacket", at = @At("HEAD"), cancellable = true)
    private void erez$muteHiddenMicrophone(UUID sender, MicPacket packet, CallbackInfo result) {
        if (VanishState.isHidden(getServer(), sender)) {
            result.cancel();
        }
    }
}
