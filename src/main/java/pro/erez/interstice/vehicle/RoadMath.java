package pro.erez.interstice.vehicle;

import java.util.List;

/** Shared geometric contract. Heights are sixteenths; distances are metres. */
public final class RoadMath {
    public static final int WIDTH=5,MAX_LENGTH=100,MAX_DEPTH=16,MAX_CUT=6;
    public static final int PREPARED_HALF_WIDTH=3; // 5 m asphalt plus a paid 1 m shoulder on either side.
    public static final List<Integer> LENGTHS=List.of(16,32,64,96,100);
    public static double height(int base,int rise,double u){return Math.clamp((base+rise*u)/16.,0,1);}
    public static int profile(int distance,int length,int rise){
        // Keep the initial wheelbase/nose on the existing plane while preparing.
        int lead=Math.min(12,length-4);double span=length-lead;
        double t=Math.clamp(distance-lead,0,span),r=Math.min(8,span/2.);
        double integrated=t<r?t*t/(2*r):t<=span-r?t-r/2:span-r-(span-t)*(span-t)/(2*r);
        return (int)Math.round(integrated*rise);
    }
    /** Maximum circular support over a finite straight surface patch. */
    public static double support(double y0,double slope,double min,double max,double radius){
        min=Math.max(min,-radius);max=Math.min(max,radius);if(min>max+1e-8)return Double.NEGATIVE_INFINITY;
        double q=Math.clamp(slope*radius/Math.sqrt(1+slope*slope),min,max);
        return y0+slope*q+Math.sqrt(Math.max(0,radius*radius-q*q))-radius;
    }
    public static double cruise(boolean working,boolean earthworks){return working?(earthworks?3.3:6.667):9.2;}
    /** Approach the end of the prepared runway with room for tyre reach and braking. */
    public static double workSpeed(double requested,double lead){return Math.min(requested,Math.max(0,(lead-4.5)/1.3));}
    private RoadMath(){}
}
