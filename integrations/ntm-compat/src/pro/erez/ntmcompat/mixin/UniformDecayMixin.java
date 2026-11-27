package pro.erez.ntmcompat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.ntmcompat.ExactFma;
import pro.erez.ntmcompat.UniformDecayKernel;

@Mixin(targets="com.hbm.handler.radiation.UniformDecayVector",remap=false)
public abstract class UniformDecayMixin {
    @Inject(method="decay",at=@At("HEAD"),cancellable=true,require=1)
    private void erez$smallUniformBatch(double[] values,int off,int n,double retention,double minBound,double fogRad,double destroyRad,long[] out,CallbackInfo ci){
        // Java 21 preferred double vectors have at most 8 lanes. These lengths have no scalar tail.
        // Other CPUs and invalid/ragged inputs keep the upstream path and its exception behaviour.
        if(ExactFma.HARDWARE||values==null||out==null||out.length<4||n<0||n>64||(n&7)!=0||off<0||(long)off+n>values.length)return;
        UniformDecayKernel.decay(values,off,n,retention,minBound,fogRad,destroyRad,out);ci.cancel();
    }
}
