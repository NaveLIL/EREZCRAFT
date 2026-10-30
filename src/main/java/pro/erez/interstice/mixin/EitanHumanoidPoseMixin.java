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
import pro.erez.interstice.vehicle.EitanSeatEntity;
import pro.erez.interstice.vehicle.EitanSeatedPose;

/** The renderer resets these flags for each player; armour inherits the model pose. */
@Mixin(HumanoidModel.class)
public abstract class EitanHumanoidPoseMixin {
    @Shadow public boolean crouching;
    @Shadow public float swimAmount;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Unique private boolean interstice$wasCompact;
    @Unique private float interstice$bodyBaseZ;
    @Unique private float interstice$bodyAppliedZ;

    private static boolean interstice$compact(LivingEntity entity) {
        return entity instanceof Player && entity.getVehicle() instanceof EitanSeatEntity;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void interstice$compactTorso(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (interstice$wasCompact) { body.z = EitanSeatedPose.restoreBodyZ(body.z, interstice$bodyBaseZ, interstice$bodyAppliedZ); interstice$wasCompact = false; }
        if (interstice$compact(entity)) { crouching = true; swimAmount = 0; }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void interstice$compactLegs(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!interstice$compact(entity)) return;
        // Keep hips over the cushion: vanilla crouching shifts both legs back.
        interstice$bodyBaseZ = body.z;
        body.z -= EitanSeatedPose.BODY_FORWARD_PIXELS;
        interstice$bodyAppliedZ = body.z;
        rightArm.z -= EitanSeatedPose.BODY_FORWARD_PIXELS;
        leftArm.z -= EitanSeatedPose.BODY_FORWARD_PIXELS;
        rightLeg.z = leftLeg.z = EitanSeatedPose.LEG_Z_PIXELS;
        interstice$wasCompact = true;
        int index = ((EitanSeatEntity)entity.getVehicle()).seatIndex();
        rightLeg.xRot = leftLeg.xRot = index >= 3 ? EitanSeatedPose.TROOP_LEG_PITCH : index < 2 ? EitanSeatedPose.LOW_CREW_LEG_PITCH : EitanSeatedPose.LEG_PITCH;
        if (index >= 3) { rightLeg.y = leftLeg.y = EitanSeatedPose.TROOP_LEG_Y; rightLeg.z = leftLeg.z = EitanSeatedPose.TROOP_LEG_Z; }
        rightLeg.yRot = EitanSeatedPose.LEG_YAW;
        leftLeg.yRot = -EitanSeatedPose.LEG_YAW;
        rightLeg.zRot = EitanSeatedPose.LEG_ROLL;
        leftLeg.zRot = -EitanSeatedPose.LEG_ROLL;
    }
}
