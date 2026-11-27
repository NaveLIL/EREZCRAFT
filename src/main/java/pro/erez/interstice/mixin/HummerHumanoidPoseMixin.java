package pro.erez.interstice.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.interstice.vehicle.HummerSeatEntity;
import pro.erez.interstice.vehicle.HummerSeatedPose;

/** The renderer resets these flags for each player; armour inherits the model pose. */
@Mixin(HumanoidModel.class)
public abstract class HummerHumanoidPoseMixin {
    @Shadow public boolean crouching;
    @Shadow public float swimAmount;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Unique private boolean interstice$h01wasCompact;
    @Unique private float interstice$h01bodyBaseZ;
    @Unique private float interstice$h01bodyAppliedZ;

    private static boolean interstice$h01compact(LivingEntity entity) {
        return entity instanceof Player && entity.getVehicle() instanceof HummerSeatEntity;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void interstice$h01compactTorso(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (interstice$h01wasCompact) { body.z = HummerSeatedPose.restoreBodyZ(body.z, interstice$h01bodyBaseZ, interstice$h01bodyAppliedZ); interstice$h01wasCompact = false; }
        if (interstice$h01compact(entity)) { crouching = true; swimAmount = 0; }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void interstice$h01compactLegs(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!interstice$h01compact(entity)) return;
        // Keep hips over the cushion: vanilla crouching shifts both legs back.
        interstice$h01bodyBaseZ = body.z;
        body.z -= HummerSeatedPose.BODY_FORWARD_PIXELS;
        interstice$h01bodyAppliedZ = body.z;
        rightArm.z -= HummerSeatedPose.BODY_FORWARD_PIXELS;
        leftArm.z -= HummerSeatedPose.BODY_FORWARD_PIXELS;
        rightLeg.z = leftLeg.z = HummerSeatedPose.LEG_Z_PIXELS;
        interstice$h01wasCompact = true;
        int index = ((HummerSeatEntity)entity.getVehicle()).seatIndex();
        rightLeg.xRot = leftLeg.xRot = HummerSeatedPose.LOW_CREW_LEG_PITCH;
        rightLeg.yRot = HummerSeatedPose.LEG_YAW;
        leftLeg.yRot = -HummerSeatedPose.LEG_YAW;
        rightLeg.zRot = HummerSeatedPose.LEG_ROLL;
        leftLeg.zRot = -HummerSeatedPose.LEG_ROLL;
    }
}
