package pro.erez.interstice.client;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

/** Cull only the main colour pass, using the same interpolated pose as Sable.
 * Offscreen vehicles can still cast visible shadows, so shadow passes fail open. */
public final class VehicleRenderVisibility {
    public static long tested,culled,shadowBypasses;
    private static final java.util.function.BooleanSupplier IRIS_SHADOW=irisShadow();

    public static boolean visible(BlockEntity entity,float partial,AABB localBounds){
        if(shadowPass()){shadowBypasses++;return true;}
        var frustum=Minecraft.getInstance().levelRenderer.getFrustum();
        if(frustum==null||!(dev.ryanhcode.sable.Sable.HELPER.getContaining(entity) instanceof ClientSubLevel body))return true;
        var pose=body.renderPose(partial);
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
        double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
        var point=new Vector3d();
        for(int i=0;i<8;i++){
            point.set((i&1)==0?localBounds.minX:localBounds.maxX,(i&2)==0?localBounds.minY:localBounds.maxY,(i&4)==0?localBounds.minZ:localBounds.maxZ);
            pose.transformPosition(point);
            minX=Math.min(minX,point.x);minY=Math.min(minY,point.y);minZ=Math.min(minZ,point.z);
            maxX=Math.max(maxX,point.x);maxY=Math.max(maxY,point.y);maxZ=Math.max(maxZ,point.z);
        }
        // Invalid or incomplete poses must never hide a model.
        if(!Double.isFinite(minX+minY+minZ+maxX+maxY+maxZ))return true;
        tested++;boolean visible=frustum.isVisible(new AABB(minX,minY,minZ,maxX,maxY,maxZ));
        if(!visible)culled++;
        return visible;
    }

    public static boolean shadowPass(){
        if(dev.ryanhcode.sable.render.sky_light_shadow.SableSkyLightShadows.renderingShadowMap())return true;
        return IRIS_SHADOW.getAsBoolean();
    }
    private static java.util.function.BooleanSupplier irisShadow(){
        try{
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance=api.getMethod("getInstance").invoke(null);
            var check=java.lang.invoke.MethodHandles.publicLookup().unreflect(api.getMethod("isRenderingShadowPass")).bindTo(instance);
            return ()->{try{return (boolean)check.invokeExact();}catch(Throwable unavailable){return true;}};
        }catch(ClassNotFoundException absent){return ()->false;}
        catch(ReflectiveOperationException|LinkageError unavailable){return ()->true;}
    }
    private VehicleRenderVisibility(){}
}
