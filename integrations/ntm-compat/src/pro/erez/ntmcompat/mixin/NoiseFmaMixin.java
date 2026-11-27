package pro.erez.ntmcompat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import pro.erez.ntmcompat.ExactFma;

/** Keep the same scalar noise results when FMA has to be emulated on older server CPUs. */
@Mixin(targets="com.hbm.util.noise.SimplexBatch",remap=false)
public interface NoiseFmaMixin {
    @Redirect(method={"value([I[D[DIDD)D","cornerWeight","cornerDot"},
            at=@At(value="INVOKE",target="Ljava/lang/Math;fma(DDD)D"),require=9)
    private static double erez$exactNoiseFma(double a,double b,double c){return ExactFma.apply(a,b,c);}
}
