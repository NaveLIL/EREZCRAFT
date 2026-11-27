package pro.erez.interstice.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import pro.erez.interstice.vehicle.HummerWheelEntity;

/** Scoped to our subclass; ordinary Offroad vehicles keep their original paths. */
@Pseudo
@Mixin(targets="dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity",remap=false)
public abstract class HummerWheelContactMixin {
    @ModifyExpressionValue(method={"sable$physicsTick","computeMaxExtensionToTerrain"},at=@At(value="INVOKE",target="Lnet/minecraft/core/BlockPos;getCenter()Lnet/minecraft/world/phys/Vec3;",remap=true))
    private Vec3 interstice$h01physicalHub(Vec3 original){return (Object)this instanceof HummerWheelEntity wheel?wheel.physicalAnchor():original;}
    @ModifyExpressionValue(method="tick",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/companion/math/JOMLConversion;atCenterOf(Lnet/minecraft/core/Vec3i;)Lorg/joml/Vector3d;"))
    private Vector3d interstice$h01hubVelocity(Vector3d original){if((Object)this instanceof HummerWheelEntity wheel){var p=wheel.physicalAnchor();return original.set(p.x,p.y,p.z);}return original;}
    @ModifyArg(method="computeMaxExtensionToTerrain",at=@At(value="INVOKE",target="Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;",remap=true),index=0)
    private double interstice$h01smallTyreProbes(double distance){return (Object)this instanceof HummerWheelEntity?distance*pro.erez.interstice.vehicle.HummerDynamics.RADIUS:distance;}
    @ModifyExpressionValue(method="sable$physicsTick",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/companion/math/Pose3d;transformNormalInverse(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"))
    private Vector3d interstice$h01chassisDamping(Vector3d velocity){if((Object)this instanceof HummerWheelEntity wheel)velocity.y*=wheel.dampingMultiplier();return velocity;}
    @ModifyExpressionValue(method="computeMaxExtensionToTerrain",at=@At(value="INVOKE",target="Ldev/ryanhcode/sable/companion/math/Pose3dc;transformPositionInverse(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 interstice$h01roundTerrain(Vec3 raw,@Local(argsOnly=true)org.joml.Vector3dc rolling,@Local(argsOnly=true)dev.ryanhcode.sable.companion.math.Pose3dc pose,@Local net.minecraft.world.phys.BlockHitResult hit,@Local(ordinal=0)Vec3 anchor){return (Object)this instanceof HummerWheelEntity wheel?pro.erez.interstice.vehicle.HummerTerrainContact.support(wheel,raw,rolling,pose,hit,anchor):raw;}
    @ModifyExpressionValue(method="sable$physicsTick",at=@At(value="INVOKE",target="Ldev/ryanhcode/offroad/content/blocks/wheel_mount/WheelMountBlockEntity$TerrainCastResult;maxExtension()D"))
    private double interstice$h01physicalCompressionStop(double distance){return interstice$h01stop(distance);}
    @ModifyExpressionValue(method="computeMaxExtension",at=@At(value="FIELD",target="Ldev/ryanhcode/offroad/content/blocks/wheel_mount/WheelMountBlockEntity$TerrainCastResult;maxExtension:D"))
    private double interstice$h01clientCompressionStop(double distance){return interstice$h01stop(distance);}
    @Unique private double interstice$h01stop(double distance){if((Object)this instanceof HummerWheelEntity wheel){var c=wheel.controller();if(c!=null)return pro.erez.interstice.vehicle.HummerDynamics.terrainDistance(distance,c.suspensionAnchor);}return distance;}
}
