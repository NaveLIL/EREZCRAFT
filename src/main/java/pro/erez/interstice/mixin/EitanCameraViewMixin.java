package pro.erez.interstice.mixin;
import net.minecraft.client.Camera;
import org.joml.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.interstice.client.EitanCameras;
@Mixin(value=Camera.class,priority=900)
public abstract class EitanCameraViewMixin {
    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    @Shadow protected abstract void setPosition(double x,double y,double z);
    @Inject(method="setup",at=@At("TAIL")) private void interstice$sensorPose(net.minecraft.world.level.BlockGetter level,net.minecraft.world.entity.Entity entity,boolean detached,boolean mirrored,float partial,CallbackInfo ci){
        if(EitanCameras.CAPTURING){rotation.set(EitanCameras.orientation);forwards.set(0,0,-1).rotate(rotation);up.set(0,1,0).rotate(rotation);left.set(-1,0,0).rotate(rotation);return;}
        if(detached||entity!=net.minecraft.client.Minecraft.getInstance().player)return;
        dev.ryanhcode.sable.sublevel.ClientSubLevel body;
        Vector3d local;
        var eye=(EitanCameraAccess)this;
        double height=net.minecraft.util.Mth.lerp(partial,eye.interstice$getOldEye(),eye.interstice$getEye());
        if(entity.getVehicle() instanceof pro.erez.interstice.vehicle.EitanSeatEntity seat){
            var c=seat.controller();if(c==null||!(c.body() instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel b))return;body=b;
            var s=pro.erez.interstice.vehicle.EitanData.SEATS.get(seat.seatIndex());var o=c.origin();
            local=new Vector3d(o.getX()+s.x(),o.getY()+s.y()-pro.erez.interstice.vehicle.EitanSeatedPose.FOOT_DROP+height,o.getZ()+s.z()+(seat.seatIndex()==0?.16:0));
        }else if(entity.getVehicle() instanceof pro.erez.interstice.ship.SkatSeatEntity seat&&seat.ship() instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel b){body=b;local=seat.localEye(entity,height);}
        else return;
        var point=body.renderPose(partial).transformPosition(local);
        setPosition(point.x,point.y,point.z);
        stableRotation(entity,body,partial);
    }
    // GameRenderer sets rotation again after Camera.setup when applying viewport
    // events. Rebuild the cabin basis there too, from the very same render pose.
    @Inject(method="setRotation(FFF)V",at=@At("RETURN"))
    private void interstice$viewportRotation(float yaw,float pitch,float roll,CallbackInfo ci){
        var mc=net.minecraft.client.Minecraft.getInstance();if(mc.player==null||mc.gameRenderer.getMainCamera()!=(Object)this||!mc.options.getCameraType().isFirstPerson())return;
        if(EitanCameras.CAPTURING){rotation.set(EitanCameras.orientation);axes();return;}
        dev.ryanhcode.sable.sublevel.SubLevel body=null;
        if(mc.player.getVehicle() instanceof pro.erez.interstice.vehicle.EitanSeatEntity s&&s.controller()!=null)body=s.controller().body();
        else if(mc.player.getVehicle() instanceof pro.erez.interstice.ship.SkatSeatEntity s)body=s.ship();
        if(body instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel b)stableRotation(mc.player,b,mc.getTimer().getGameTimeDeltaPartialTick(true));
    }
    private void stableRotation(net.minecraft.world.entity.Entity rider,dev.ryanhcode.sable.sublevel.ClientSubLevel body,float partial){
        var f=body.logicalPose().transformNormal(new Vector3d(0,0,-1));
        float heading=(float)java.lang.Math.toDegrees(java.lang.Math.atan2(-f.x,f.z));
        float yaw=net.minecraft.util.Mth.rotLerp(partial,rider.yRotO,rider.getYRot());
        float pitch=net.minecraft.util.Mth.lerp(partial,rider.xRotO,rider.getXRot());
        rotation.set(body.renderPose(partial).orientation()).rotateY((float)java.lang.Math.toRadians(heading-yaw)).rotateX((float)java.lang.Math.toRadians(-pitch));axes();
    }
    private void axes(){forwards.set(0,0,-1).rotate(rotation);up.set(0,1,0).rotate(rotation);left.set(-1,0,0).rotate(rotation);}
}
