package pro.erez.ntmcompat;

import com.sun.management.HotSpotDiagnosticMXBean;
import java.lang.management.ManagementFactory;

/**
 * Conservative software fast path for the normal finite inputs used by NTM radiation.
 * Dekker TwoProduct and Knuth TwoSum retain the rounding errors. A result is returned only
 * when an outward-rounded error bound lies strictly inside its rounding interval.
 * Midpoints, zeros, extreme exponents and exceptional values use the JDK implementation.
 * Java 21 evaluates each operation with strict binary64 semantics.
 */
public final class ExactFma {
    public static final boolean HARDWARE = hardware();
    private static final double SPLITTER = 134217729.0;
    private ExactFma() {}

    private static boolean hardware() {
        try {
            var bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            return Boolean.parseBoolean(bean.getVMOption("UseFMA").getValue());
        } catch (RuntimeException | LinkageError failure) { return true; }
    }
    public static double apply(double a, double b, double c) {
        return HARDWARE ? Math.fma(a,b,c) : software(a,b,c);
    }
    public static double software(double a, double b, double c) {
        if(c==0.0&&Double.isFinite(a)&&Double.isFinite(b)){
            double product=a*b;
            if(product!=0.0)return product;
        }
        if(Double.isFinite(a)&&Double.isFinite(c)){
            if(b==1.0)return a+c;
            if(b==-1.0)return -a+c;
        }
        int ea=Math.getExponent(a), eb=Math.getExponent(b), ec=Math.getExponent(c);
        // This fence also excludes NaNs, infinities, zeros, subnormals, and under/overflow
        // of the intermediate products used by the error-free transforms.
        if(ea < -400 || ea > 400 || eb < -400 || eb > 400 || ec < -400 || ec > 400)
            return Math.fma(a,b,c);
        double p=a*b;
        double split=SPLITTER*a;
        double ah=split-(split-a), al=a-ah;
        split=SPLITTER*b;
        double bh=split-(split-b), bl=b-bh;
        double err1=p-ah*bh;
        double err2=err1-al*bh;
        double err3=err2-ah*bl;
        double pe=al*bl-err3;
        if(pe==0.0)return p+c;
        double s=p+c;
        double z=s-p;
        double se=(p-(s-z))+(c-z);
        double t=se+pe;
        z=t-se;
        double te=(se-(t-z))+(pe-z);
        if(Math.abs(s)<Math.abs(t))return Math.fma(a,b,c);
        double result=s+t;
        if(result==0.0)return Math.fma(a,b,c);
        double error=(s-result)+t;
        // The narrower interval is used on both sides, including at powers of two.
        double halfGap=Math.min(Math.nextUp(result)-result,result-Math.nextDown(result))*.5;
        double errorBound=Math.nextUp(Math.abs(error)+Math.abs(te));
        return errorBound < halfGap ? result : Math.fma(a,b,c);
    }
}
