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
import pro.erez.interstice.vehicle.Rd01SeatEntity;
import pro.erez.interstice.vehicle.Rd01SeatedPose;

/** The renderer resets these flags for each player; armour inherits the model pose. */
@Mixin(HumanoidModel.class)
public abstract class Rd01HumanoidPoseMixin {
    @Shadow public boolean crouching;
    @Shadow public float swimAmount;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Unique private boolean interstice$rd01wasCompact;
    @Unique private float interstice$rd01bodyBaseZ;
    @Unique private float interstice$rd01bodyAppliedZ;

    private static boolean interstice$rd01compact(LivingEntity entity) {
        return entity instanceof Player && entity.getVehicle() instanceof Rd01SeatEntity;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void interstice$rd01compactTorso(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (interstice$rd01wasCompact) { body.z = Rd01SeatedPose.restoreBodyZ(body.z, interstice$rd01bodyBaseZ, interstice$rd01bodyAppliedZ); interstice$rd01wasCompact = false; }
        if (interstice$rd01compact(entity)) { crouching = true; swimAmount = 0; }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void interstice$rd01compactLegs(LivingEntity entity, float limb, float stride, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!interstice$rd01compact(entity)) return;
        // Keep hips over the cushion: vanilla crouching shifts both legs back.
        interstice$rd01bodyBaseZ = body.z;
        body.z -= Rd01SeatedPose.BODY_FORWARD_PIXELS;
        interstice$rd01bodyAppliedZ = body.z;
        rightArm.z -= Rd01SeatedPose.BODY_FORWARD_PIXELS;
        leftArm.z -= Rd01SeatedPose.BODY_FORWARD_PIXELS;
        rightLeg.z = leftLeg.z = Rd01SeatedPose.LEG_Z_PIXELS;
        interstice$rd01wasCompact = true;
        int index = ((Rd01SeatEntity)entity.getVehicle()).seatIndex();
        rightLeg.xRot = leftLeg.xRot = Rd01SeatedPose.LOW_CREW_LEG_PITCH;
        rightLeg.yRot = Rd01SeatedPose.LEG_YAW;
        leftLeg.yRot = -Rd01SeatedPose.LEG_YAW;
        rightLeg.zRot = Rd01SeatedPose.LEG_ROLL;
        leftLeg.zRot = -Rd01SeatedPose.LEG_ROLL;
    }
}
