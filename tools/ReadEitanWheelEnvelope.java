import pro.erez.interstice.vehicle.EitanDynamics;
public class ReadEitanWheelEnvelope {
 public static void main(String[] args){int checks=0;double maximum=0;
  for(int a=0;a<=120;a++){double anchor=.20+a*.008;
   for(int i=-400;i<=400;i++){double distance=i*.01,limited=EitanDynamics.terrainDistance(distance,anchor),extension=limited-EitanDynamics.RADIUS,travel=anchor-extension-EitanDynamics.RADIUS;
    if(travel>EitanDynamics.MAX_COMPRESSION+1e-9)throw new AssertionError("Compression escape");
    if(distance>=anchor-EitanDynamics.MAX_COMPRESSION&&limited!=distance)throw new AssertionError("Free contact changed");
    double eased=(extension-.40)*.5+extension*.5;
    double visible=EitanDynamics.terrainDistance(eased+EitanDynamics.RADIUS,anchor)-EitanDynamics.RADIUS;
    if(anchor-visible-EitanDynamics.RADIUS>EitanDynamics.MAX_COMPRESSION+1e-9)throw new AssertionError("Interpolated escape");
    maximum=Math.max(maximum,travel);checks++;
   }
  }
  if(!Double.isInfinite(EitanDynamics.terrainDistance(Double.POSITIVE_INFINITY,1.1)))throw new AssertionError("Air ray changed");
  System.out.printf(java.util.Locale.ROOT,"{\"checks\":%d,\"maximum_compression_m\":%.9f,\"radius_m\":%.9f}%n",checks,maximum,EitanDynamics.RADIUS);
 }
}
