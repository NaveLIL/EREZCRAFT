package pro.erez.interstice.vehicle;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Analytic circle/plane contact, bounded to the road cell already hit by Offroad. */
public final class RoadContact {
    private static final class Scratch {final Vector3d p=new Vector3d();final double[] q=new double[4],v=new double[4],y=new double[4];}
    private static final ThreadLocal<Scratch> SCRATCH=ThreadLocal.withInitial(Scratch::new);
    public static Vec3 support(Level level,Vec3 raw,Vector3dc rolling,Pose3dc pose,BlockHitResult hit,Vec3 anchor,double radius){
        var pos=hit.getBlockPos();var state=level.getBlockState(pos);if(!(state.getBlock() instanceof RoadSurfaceBlock))return null;
        if(dev.ryanhcode.sable.Sable.HELPER.getContaining(level,hit.getLocation())!=null)return null;
        var scratch=SCRATCH.get();scratch.p.set(0,1,0);pose.transformNormalInverse(scratch.p);if(scratch.p.y<.65)return null;
        int base=RoadSurfaceBlock.base(state),rise=RoadSurfaceBlock.rise(state);var facing=state.getValue(RoadSurfaceBlock.FACING);
        double low=0,high=1;
        if(rise>0){low=Math.max(0,-base/(double)rise);high=Math.min(1,(16-base)/(double)rise);}
        if(rise<0){low=Math.max(0,(16-base)/(double)rise);high=Math.min(1,-base/(double)rise);}
        double best=Double.NEGATIVE_INFINITY;
        if(high>low+1e-8)best=patch(pos,facing,low,high,base/16.,rise/16.,rolling,pose,anchor,radius);
        if(rise==0&&base>0)best=patch(pos,facing,0,1,Math.min(1,base/16.),0,rolling,pose,anchor,radius);
        if(rise>0&&high<1)best=Math.max(best,patch(pos,facing,Math.max(0,high),1,1,0,rolling,pose,anchor,radius));
        if(rise<0&&low>0)best=Math.max(best,patch(pos,facing,0,Math.min(1,low),1,0,rolling,pose,anchor,radius));
        return Double.isFinite(best)?new Vec3(raw.x,best,raw.z):raw;
    }
    private static double patch(BlockPos at,Direction d,double a,double b,double base,double slope,Vector3dc rolling,Pose3dc pose,Vec3 anchor,double radius){
        var s=SCRATCH.get();for(int i=0;i<4;i++){
            double u=i<2?a:b,v=(i==0||i==3)?0:1;
            s.p.set(at.getX()+RoadSurfaceBlock.x(d,u,v),at.getY()+base+slope*u,at.getZ()+RoadSurfaceBlock.z(d,u,v));pose.transformPositionInverse(s.p);
            double dx=s.p.x-anchor.x,dz=s.p.z-anchor.z;s.q[i]=dx*rolling.x()+dz*rolling.z();s.v[i]=dx*rolling.z()-dz*rolling.x();s.y[i]=s.p.y;
        }
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY,ymin=0,ymax=0;
        for(int i=0;i<4;i++){
            int j=(i+1)%4;double q=0,y=0;boolean crossing=false;
            if(Math.abs(s.v[i])<1e-7){q=s.q[i];y=s.y[i];crossing=true;}
            else if(s.v[i]*s.v[j]<0){double t=s.v[i]/(s.v[i]-s.v[j]);q=s.q[i]+t*(s.q[j]-s.q[i]);y=s.y[i]+t*(s.y[j]-s.y[i]);crossing=true;}
            if(crossing){if(q<min){min=q;ymin=y;}if(q>max){max=q;ymax=y;}}
        }
        if(max-min<1e-8)return Double.NEGATIVE_INFINITY;
        double gradient=(ymax-ymin)/(max-min);return RoadMath.support(ymin-gradient*min,gradient,min,max,radius);
    }
    private RoadContact(){}
}
