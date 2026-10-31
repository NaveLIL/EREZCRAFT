package pro.erez.clientui.mixin;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.*;

/** Render changes only: preserve actual reload completion, exceptions and fade lifecycle. */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin{
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private Consumer<Optional<Throwable>> onFinish;
    @Shadow @Final private boolean fadeIn;
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;
    @Shadow private long fadeInStart;
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$loading(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){
        if(!ClientUi.loadingEnabled())return;ci.cancel();long now=Util.getMillis();if(fadeIn&&fadeInStart<0)fadeInStart=now;
        float in=fadeIn?(now-fadeInStart)/500f:1,out=fadeOutStart<0?-1:(now-fadeOutStart)/1000f;
        if(out>=2){minecraft.setOverlay(null);return;}
        if((fadeIn&&in<1||out>=1)&&minecraft.screen!=null)minecraft.screen.render(g,mx,my,partial);
        float opacity=out>=1?Math.max(0,2-out):fadeIn?Math.clamp(in,.15f,1f):1;
        currentProgress=Math.clamp(currentProgress*.95f+reload.getActualProgress()*.05f,0,1);
        BrandAssets.loading(g,currentProgress,opacity);
        if(fadeOutStart<0&&reload.isDone()&&(!fadeIn||in>=2)){
            fadeOutStart=now;Optional<Throwable> error;try{reload.checkExceptions();error=Optional.empty();}catch(Throwable ex){error=Optional.of(ex);}
            onFinish.accept(error);if(minecraft.screen!=null)minecraft.screen.init(minecraft,g.guiWidth(),g.guiHeight());
        }
    }
}
