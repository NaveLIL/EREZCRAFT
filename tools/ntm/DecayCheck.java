import java.util.*;
import pro.erez.ntmcompat.UniformDecayKernel;

/** Compare with the real unmodified beta14 vector class, loaded without any mixins. */
public final class DecayCheck {
    public static void main(String[] args)throws Exception{
        var type=Class.forName("com.hbm.handler.radiation.UniformDecayVector");var constructor=type.getDeclaredConstructor();constructor.setAccessible(true);var reference=constructor.newInstance();
        var method=type.getDeclaredMethod("decay",double[].class,int.class,int.class,double.class,double.class,double.class,double.class,long[].class);method.setAccessible(true);
        var random=new Random(20261105);long cases=0,elements=0;
        double[] special={0.,-0.,Double.NaN,Double.longBitsToDouble(0xfff8000000000042L),Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.MIN_VALUE,-Double.MIN_VALUE,Double.MIN_NORMAL,-Double.MIN_NORMAL,Double.MAX_VALUE,-Double.MAX_VALUE,1e-5,-1e-5,1.,-1.};
        for(int round=0;round<100000;round++){
            int n=new int[]{0,8,16,24,32,48,64}[round%7],off=round%5;double[] expected=new double[n+9];
            for(int i=0;i<expected.length;i++)expected[i]=(round&3)==0?Double.longBitsToDouble(random.nextLong()):(round&3)==1?special[random.nextInt(special.length)]:Math.scalb(random.nextDouble()*2-1,random.nextInt(1800)-900);
            double retention=round%9==0?special[round/9%special.length]:random.nextDouble()*1.4;
            double bound=round%3==0?0.:round%3==1?-random.nextDouble():random.nextDouble();
            double fog=round%11==0?Double.NaN:random.nextDouble()*4,destroy=round%13==0?Double.POSITIVE_INFINITY:random.nextDouble()*8;
            var actual=expected.clone();long[] expectedMasks=new long[4],actualMasks=new long[4];
            method.invoke(reference,expected,off,n,retention,bound,fog,destroy,expectedMasks);
            UniformDecayKernel.decay(actual,off,n,retention,bound,fog,destroy,actualMasks);
            if(!Arrays.equals(expectedMasks,actualMasks))throw new AssertionError("Mask mismatch at "+round+" "+Arrays.toString(expectedMasks)+" "+Arrays.toString(actualMasks));
            for(int i=0;i<actual.length;i++)if(Double.doubleToRawLongBits(actual[i])!=Double.doubleToRawLongBits(expected[i]))throw new AssertionError("Raw bits differ at "+round+" index "+i+" "+Long.toHexString(Double.doubleToRawLongBits(expected[i]))+" "+Long.toHexString(Double.doubleToRawLongBits(actual[i])));
            cases++;elements+=actual.length;
        }
        System.out.println("{\"passed\":true,\"arrays\":"+cases+",\"bit_identical_elements\":"+elements+",\"mask_comparisons\":"+(cases*4)+"}");
    }
}
