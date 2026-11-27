package pro.erez.interstice.vehicle;

/** Continuous SAT for a translating world AABB against a rotated vehicle box.
 * Inputs are metres and metres/tick; no game state or shared scratch vectors. */
public final class VehicleImpactMath {
    public record Hit(double time,double nx,double ny,double nz,double correction) {}
    public static Hit sweep(double[] delta,double[] half,double[] boxHalf,double[][] axes,double[] step) {
        double enter=0,exit=1,minDepth=Double.POSITIVE_INFINITY;
        double[] entryAxis=null,overlapAxis=null;
        for(int index=0;index<15;index++) {
            double[] n=new double[3];
            if(index<3)n[index]=1;
            else if(index<6)System.arraycopy(axes[index-3],0,n,0,3);
            else {int a=(index-6)/3,b=(index-6)%3;n[(a+1)%3]=axes[b][(a+2)%3];n[(a+2)%3]=-axes[b][(a+1)%3];}
            double length=Math.sqrt(dot(n,n));if(length<1e-8)continue;
            for(int i=0;i<3;i++)n[i]/=length;
            double radius=half[0]*Math.abs(n[0])+half[1]*Math.abs(n[1])+half[2]*Math.abs(n[2]);
            for(int i=0;i<3;i++)radius+=boxHalf[i]*Math.abs(dot(n,axes[i]));
            radius+=.012; // Contact skin, not a bounding-box damage aura.
            double current=dot(delta,n),motion=dot(step,n),start=current-motion;
            double depth=radius-Math.abs(current);
            if(depth<minDepth){minDepth=depth;overlapAxis=signed(n,current);}
            if(Math.abs(motion)<1e-10){if(Math.abs(start)>radius)return null;continue;}
            double t0=(-radius-start)/motion,t1=(radius-start)/motion;
            if(t0>t1){double t=t0;t0=t1;t1=t;}
            if(t0>enter){enter=t0;entryAxis=signed(n,start+motion*t0);}
            exit=Math.min(exit,t1);if(enter>exit||exit<0||enter>1)return null;
        }
        double[] normal=entryAxis==null?overlapAxis:entryAxis;if(normal==null)return null;
        double correction=entryAxis==null?Math.max(0,minDepth):Math.max(0,-dot(step,normal)*(1-enter));
        return new Hit(enter,normal[0],normal[1],normal[2],Math.min(1.5,correction+.018));
    }
    private static double[] signed(double[] n,double side){double sign=side<0?-1:1;return new double[]{n[0]*sign,n[1]*sign,n[2]*sign};}
    private static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
    public static float damage(double closingMps,double vehicleMps){
        if(!Double.isFinite(closingMps)||!Double.isFinite(vehicleMps)||vehicleMps<.5||closingMps<2.5)return 0;
        return (float)Math.min(24,(closingMps-2.5)*(closingMps-2.5)*.22+1);
    }
    private VehicleImpactMath(){}
}
