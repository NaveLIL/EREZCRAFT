package pro.erez.vanish.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.vanish.VanishState;
import pro.erez.vanish.VanishTrackedEntity;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
abstract class VanishTracking implements VanishTrackedEntity {
    @Shadow @Final private Entity entity;

    @Shadow
    public abstract void removePlayer(ServerPlayer player);

    @Shadow
    public abstract void updatePlayer(ServerPlayer player);

    @Inject(method = "updatePlayer", at = @At("HEAD"), cancellable = true)
    private void erez$hideFromTracker(ServerPlayer viewer, CallbackInfo callback) {
        if (entity instanceof ServerPlayer target && !VanishState.canSee(viewer, target)) {
            removePlayer(viewer);
            callback.cancel();
        }
    }

    @Override
    public void erez$refresh(ServerPlayer viewer) {
        updatePlayer(viewer);
    }
}
