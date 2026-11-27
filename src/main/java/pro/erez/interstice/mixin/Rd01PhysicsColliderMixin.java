package pro.erez.interstice.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.interstice.vehicle.Rd01PhysicsColliders;

/** Position-aware RD01 geometry on Sable 2.0.6's physics thread. All other blocks
 * retain the original memoized bakery and neighbourhood/collision processing. */
@Pseudo
@Mixin(targets="dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline",remap=false)
public abstract class Rd01PhysicsColliderMixin {
    @Shadow @Final private ServerLevel level;
    @Unique private RapierVoxelColliderData interstice$rd01Shape(RapierVoxelColliderBakery bakery,BlockState state,Operation<RapierVoxelColliderData> original,BlockPos at){
        var own=Rd01PhysicsColliders.resolve(level,at,state);
        return own==null?original.call(bakery,state):own==RapierVoxelColliderData.EMPTY?null:own;
    }
    @WrapOperation(method="handleChunkSectionAddition",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderBakery;getPhysicsDataForBlock(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderData;"))
    private RapierVoxelColliderData interstice$rd01Section(RapierVoxelColliderBakery bakery,BlockState state,Operation<RapierVoxelColliderData> original,@Local BlockPos at){return interstice$rd01Shape(bakery,state,original,at);}
    @WrapOperation(method="handleBlockChange",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderBakery;getPhysicsDataForBlock(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderData;",ordinal=0))
    private RapierVoxelColliderData interstice$rd01Neighbour(RapierVoxelColliderBakery bakery,BlockState state,Operation<RapierVoxelColliderData> original,@Local(ordinal=1) BlockPos at){return interstice$rd01Shape(bakery,state,original,at);}
    @WrapOperation(method="handleBlockChange",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderBakery;getPhysicsDataForBlock(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderData;",ordinal=1))
    private RapierVoxelColliderData interstice$rd01Changed(RapierVoxelColliderBakery bakery,BlockState state,Operation<RapierVoxelColliderData> original,@Local(ordinal=0) BlockPos at){return interstice$rd01Shape(bakery,state,original,at);}
}
