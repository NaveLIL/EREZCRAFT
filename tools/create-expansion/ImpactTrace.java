package pro.erez.launcher.ocean.observe;
import pro.erez.launcher.ocean.FunctionalCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
/** Observes real collision dispatch only; never changes the projectile or hit result. */
@Mixin(value=AbstractBigCannonProjectile.class,remap=false)
public abstract class ImpactTrace {
 @Inject(method="calculateBlockPenetration",at=@At("HEAD"))
 private void trace(ProjectileContext ctx,BlockState state,BlockHitResult hit,CallbackInfoReturnable<?> ci){
  var row=new com.google.gson.JsonObject();row.addProperty("pos",hit.getBlockPos().toShortString());row.addProperty("block",net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());row.addProperty("velocity",ctx.projectile.getDeltaMovement().toString());boolean sub=false;
  for(var body:FunctionalCheck.targets){var b=body.getPlot().getBoundingBox();var p=hit.getBlockPos();if(p.getX()>=b.minX()&&p.getX()<=b.maxX()&&p.getY()>=b.minY()&&p.getY()<=b.maxY()&&p.getZ()>=b.minZ()&&p.getZ()<=b.maxZ())sub=true;}
  row.addProperty("sable_target",sub);FunctionalCheck.impacts.add(row);
 }
}
