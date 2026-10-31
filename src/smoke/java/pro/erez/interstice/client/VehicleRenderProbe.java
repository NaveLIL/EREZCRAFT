package pro.erez.interstice.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import pro.erez.interstice.vehicle.EitanController;

/** Owned network probe: visible monitors, hidden monitors, then the driver's view. */
final class VehicleRenderProbe {
    private static Entity previous;
    private static Marker camera;
    private static net.minecraft.client.CameraType previousType;
    private static int stage,ticks;
    private static long tested,culled,shadows,captures;
    static final JsonObject REPORT=new JsonObject();
    static void begin(EitanController c){
        var mc=Minecraft.getInstance();previous=mc.getCameraEntity();previousType=mc.options.getCameraType();camera=new Marker(EntityType.MARKER,mc.level);
        var at=c.world(0,3,26);var centre=c.world(0,1.5,0);camera.setPos(at.x,at.y,at.z);
        double dx=centre.x-at.x,dy=centre.y-at.y,dz=centre.z-at.z;
        camera.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));camera.setXRot((float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
        camera.xo=camera.xOld=at.x;camera.yo=camera.yOld=at.y;camera.zo=camera.zOld=at.z;
        camera.yRotO=camera.getYRot();camera.xRotO=camera.getXRot();mc.setCameraEntity(camera);mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        stage=ticks=0;sample();
    }
    private static void sample(){tested=VehicleRenderVisibility.tested;culled=VehicleRenderVisibility.culled;shadows=VehicleRenderVisibility.shadowBypasses;captures=EitanCameras.captures;}
    static boolean tick(){
        if(++ticks<60)return false;
        long visible=VehicleRenderVisibility.tested-tested-(VehicleRenderVisibility.culled-culled);
        if(stage==0){
            if(visible<10)throw new IllegalStateException("Visible Eitan was incorrectly culled: "+visible);
            REPORT.addProperty("visible_monitor_checks",visible);
            net.minecraft.client.Screenshot.grab(Minecraft.getInstance().gameDirectory,"eitan-render-visible.png",Minecraft.getInstance().getMainRenderTarget(),m->{});
            camera.setYRot(camera.getYRot()+180);camera.yRotO=camera.getYRot();camera.setXRot(0);camera.xRotO=0;
            stage=1;ticks=0;sample();return false;
        }
        if(stage==1){
            REPORT.addProperty("offscreen_monitor_checks",VehicleRenderVisibility.tested-tested);
            REPORT.addProperty("offscreen_capture_grace_frames",EitanCameras.captures-captures);
            net.minecraft.client.Screenshot.grab(Minecraft.getInstance().gameDirectory,"eitan-render-away.png",Minecraft.getInstance().getMainRenderTarget(),m->{});
            stage=2;ticks=0;sample();return false;
        }
        if(stage==2){
            long extra=EitanCameras.captures-captures;REPORT.addProperty("hidden_monitor_captures",extra);
            if(extra!=0)throw new IllegalStateException("Hidden monitor kept rendering: "+REPORT);
            Minecraft.getInstance().setScreen(new EitanScreen(EitanClient.vehicle(),-1));stage=3;ticks=0;sample();return false;
        }
        if(stage==3){
            long extra=EitanCameras.captures-captures;REPORT.addProperty("enlarged_panel_captures",extra);
            if(extra<3)throw new IllegalStateException("Enlarged camera panel did not update: "+REPORT);
            Minecraft.getInstance().setScreen(null);restore();stage=4;ticks=0;sample();return false;
        }
        long resumed=EitanCameras.captures-captures;REPORT.addProperty("resumed_driver_captures",resumed);
        if(resumed<3)throw new IllegalStateException("Driver monitors did not resume: "+REPORT);
        return true;
    }
    static void restore(){if(camera!=null){var mc=Minecraft.getInstance();mc.setCameraEntity(previous);mc.options.setCameraType(previousType);camera.discard();camera=null;}}
    private VehicleRenderProbe(){}
}
