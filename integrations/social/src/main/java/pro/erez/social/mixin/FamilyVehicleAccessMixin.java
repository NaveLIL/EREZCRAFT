package pro.erez.social.mixin;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.erez.social.FamilyStore;

/** Optional owner grant only. Ownership, PIN changes and dismantling stay owner-only. */
@Mixin(targets="pro.erez.interstice.vehicle.VehicleSecurity")
public abstract class FamilyVehicleAccessMixin {
    @Shadow private UUID owner;
    @Inject(method="allowed",at=@At("RETURN"),cancellable=true)
    private void erez$householdAccess(Player visitor,CallbackInfoReturnable<Boolean> cir){
        if(!cir.getReturnValueZ()&&owner!=null&&visitor instanceof ServerPlayer p&&FamilyStore.get(p.server).registry.vehicleAllowed(owner,p.getUUID()))cir.setReturnValue(true);
    }
}
