package pro.erez.createcompat.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import pro.erez.createcompat.TransferScope;

/** Covers assembly, disassembly and other callers of the common Sable transfer. */
@Mixin(value=SubLevelAssemblyHelper.class,remap=false)
public abstract class SableTransferMixin {
 @WrapMethod(method="moveBlocks")
 private static void preserveContainers(ServerLevel source,SubLevelAssemblyHelper.AssemblyTransform transform,Iterable<BlockPos> positions,Operation<Void> original){
  TransferScope.enter(source,positions);
  try{original.call(source,transform,positions);}finally{TransferScope.leave();}
 }
}
