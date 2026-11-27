package pro.erez.vanish.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.vanish.VanishPpe;

@Pseudo
@Mixin(targets = "me.purpleeast.mods.ppe_essentials.PpeTeleportMenuContent", remap = false)
abstract class VanishPpeMenuContent implements VanishPpe.RefreshableTargets {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void erez$trackTargets(SimpleContainer container, ServerPlayer owner, boolean summon, int page,
                                  CallbackInfo callback) {
        VanishPpe.registerMenu(owner, this);
    }

    @Override
    @Invoker("refreshCurrentPage")
    public abstract boolean erez$refreshTargets();
}
