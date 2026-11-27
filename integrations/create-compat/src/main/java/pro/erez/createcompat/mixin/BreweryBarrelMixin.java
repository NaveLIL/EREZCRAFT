package pro.erez.createcompat.mixin;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.createcompat.TransferScope;

/** Relocation copies NBT first; a removal callback must not drop it again or dismantle peers. */
@Mixin(targets={"net.satisfy.brewery.core.block.BigBarrelMainBlock","net.satisfy.brewery.core.block.BigBarrelMainHeadBlock","net.satisfy.brewery.core.block.BigBarrelRightBlock","net.satisfy.brewery.core.block.BigBarrelRightHeadBlock"},remap=false)
public abstract class BreweryBarrelMixin {
 @Inject(method="onRemove",at=@At("HEAD"),cancellable=true)
 private void keepTransferredContents(BlockState before,Level level,BlockPos pos,BlockState after,boolean moving,CallbackInfo ci){
  if(!TransferScope.active(level,pos))return;
  // Preserve vanilla block-entity cleanup; only the destructive Brewery callback is bypassed.
  if(before.hasBlockEntity()&&!before.is(after.getBlock()))level.removeBlockEntity(pos);
  ci.cancel();
 }
}
