import java.util.SplittableRandom;
import pro.erez.ntmcompat.ExactFma;

/** Compare exact bits with the JDK, including cancellation, midpoint and IEEE edge cases. */
public final class ExactFmaCheck {
    static long cases;
    static volatile double sink;
    static void check(double a,double b,double c){
        double want=Math.fma(a,b,c),got=ExactFma.software(a,b,c);cases++;
        if(Double.doubleToLongBits(want)!=Double.doubleToLongBits(got)||Double.doubleToLongBits(want)!=Double.doubleToLongBits(ExactFma.apply(a,b,c)))
            throw new AssertionError("Mismatch "+Double.toHexString(a)+" "+Double.toHexString(b)+" "+Double.toHexString(c)+" expected "+Double.toHexString(want)+" got "+Double.toHexString(got));
    }
    public static void main(String[] args){
        var random=new SplittableRandom(0x4552455a4e544dL);
        int count=args.length>0&&args[0].equals("quick")?10_000:2_000_000;
        if(args.length>0&&args[0].equals("bench")){
            double[] a=new double[4096],b=new double[4096],c=new double[4096];
            for(int i=0;i<a.length;i++){double ra=random.nextDouble(1e6),rb=random.nextDouble(1e6);a[i]=(ra-rb)*.5;b[i]=random.nextDouble();c[i]=(ra+rb)*.5;}
            for(int k=0;k<4;k++)for(int i=0;i<a.length;i++)sink+=ExactFma.software(a[i],b[i],c[i]);
            long begin=System.nanoTime();for(int k=0;k<24;k++)for(int i=0;i<a.length;i++)sink+=ExactFma.software(a[i],b[i],c[i]);long soft=System.nanoTime()-begin;
            begin=System.nanoTime();for(int k=0;k<24;k++)for(int i=0;i<a.length;i++)sink+=Math.fma(a[i],b[i],c[i]);long jdk=System.nanoTime()-begin;
            System.out.println("{\"hardware_fma\":"+ExactFma.HARDWARE+",\"operations\":98304,\"software_ms\":"+soft/1e6+",\"jdk_ms\":"+jdk/1e6+",\"speedup\":"+(double)jdk/soft+"}");return;
        }
        double[] edge={0.0,-0.0,1,-1,Double.MIN_VALUE,-Double.MIN_VALUE,Double.MIN_NORMAL,-Double.MIN_NORMAL,Double.MAX_VALUE,-Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN,Math.nextDown(1.0),Math.nextUp(1.0)};
        for(double a:edge)for(double b:edge)for(double c:edge)check(a,b,c);
        for(int i=0;i<count;i++){
            double ra=random.nextDouble(-.1,1e12),rb=random.nextDouble(-.1,1e12),e=random.nextDouble();
            double avg=(ra+rb)*.5,diff=(ra-rb)*.5;
            check(diff,e,avg);check(-diff,e,avg);
        }
        for(int i=0;i<count;i++){
            double a=Math.scalb(random.nextDouble(-1,1),random.nextInt(-400,401));
            double b=Math.scalb(random.nextDouble(-1,1),random.nextInt(-400,401));
            double c=Math.scalb(random.nextDouble(-1,1),random.nextInt(-400,401));
            check(a,b,c);check(a,b,-(a*b));check(a,b,Math.nextUp(-(a*b)));check(a,b,Math.nextDown(-(a*b)));
        }
        for(int i=0;i<count/10;i++)check(Double.longBitsToDouble(random.nextLong()),Double.longBitsToDouble(random.nextLong()),Double.longBitsToDouble(random.nextLong()));
        System.out.println("{\"passed\":true,\"bit_identical_cases\":"+cases+",\"hardware_fma\":"+ExactFma.HARDWARE+"}");
    }
}
