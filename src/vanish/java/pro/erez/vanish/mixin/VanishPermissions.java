package pro.erez.vanish.mixin;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.vanish.VanishState;

@Mixin(PlayerList.class)
abstract class VanishPermissions {
    @Inject(method = {"op", "deop"}, at = @At("RETURN"))
    private void erez$refreshVisibilityAfterPermissionChange(GameProfile profile, CallbackInfo callback) {
        VanishState.permissionsChanged(((PlayerList) (Object) this).getServer(), profile.getId());
    }
}
