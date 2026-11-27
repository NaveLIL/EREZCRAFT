package pro.erez.ntmcompat.mixin;

import pro.erez.ntmcompat.ExactFma;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Avoid BigDecimal in the four hot scalar FMA sites on CPUs without hardware FMA. */
@Mixin(targets="com.hbm.handler.radiation.RadiationSystemNT",remap=false)
public abstract class RadiationFmaMixin {
    @Redirect(method={"exchangeUniExactXZ","exchangeUniExactY"},
            at=@At(value="INVOKE",target="Ljava/lang/Math;fma(DDD)D"),require=4)
    private static double erez$exactSoftwareFma(double a,double b,double c){return ExactFma.apply(a,b,c);}
}
