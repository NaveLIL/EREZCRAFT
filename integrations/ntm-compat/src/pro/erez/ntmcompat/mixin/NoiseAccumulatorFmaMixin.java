package pro.erez.ntmcompat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import pro.erez.ntmcompat.ExactFma;

@Mixin(targets="com.hbm.util.noise.SimplexBatchScalar",remap=false)
public abstract class NoiseAccumulatorFmaMixin {
    @Redirect(method="accumulate",at=@At(value="INVOKE",target="Ljava/lang/Math;fma(DDD)D"),require=1)
    private double erez$exactAccumulator(double a,double b,double c){return ExactFma.apply(a,b,c);}
}
