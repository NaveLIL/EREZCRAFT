package pro.erez.interstice.mixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** A rigid-body passenger is not walking. Keep chassis suspension/sea motion,
 * but never apply the player's accumulated walking bob to the whole cabin. */
@Mixin(GameRenderer.class)
public abstract class VehicleViewBobbingMixin {
 @Inject(method="bobView",at=@At("HEAD"),cancellable=true)
 private void interstice$seatedView(PoseStack stack,float partial,CallbackInfo ci){
  var mc=Minecraft.getInstance();if(mc.getCameraEntity()!=mc.player||mc.player==null)return;
  var seat=mc.player.getVehicle();
  if(seat instanceof pro.erez.interstice.vehicle.Rd01SeatEntity||seat instanceof pro.erez.interstice.vehicle.HummerSeatEntity||seat instanceof pro.erez.interstice.vehicle.EitanSeatEntity||seat instanceof pro.erez.interstice.ship.SkatSeatEntity)ci.cancel();
 }
}
