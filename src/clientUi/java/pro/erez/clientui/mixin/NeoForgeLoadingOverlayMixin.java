package pro.erez.clientui.mixin;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.neoforged.fml.earlydisplay.DisplayWindow;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.neoforge.client.loading.NeoForgeLoadingOverlay;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.clientui.*;

/** Initial NeoForge reload has its own renderer and owns the early-window lifecycle. */
@Mixin(NeoForgeLoadingOverlay.class)
public abstract class NeoForgeLoadingOverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private Consumer<Optional<Throwable>> onFinish;
    @Shadow @Final private DisplayWindow displayWindow;
    @Shadow @Final private ProgressMeter progressMeter;
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;

    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void erez$initialLoading(GuiGraphics graphics,int mouseX,int mouseY,float partial,CallbackInfo ci) {
        if(!ClientUi.loadingEnabled())return;
        ci.cancel();
        long now=Util.getMillis();
        float out=fadeOutStart<0?-1:(now-fadeOutStart)/1000f;
        if(out>=2){
            progressMeter.complete();
            minecraft.setOverlay(null);
            displayWindow.close();
            return;
        }
        currentProgress=Math.clamp(currentProgress*.95f+reload.getActualProgress()*.05f,0,1);
        progressMeter.setAbsolute((int)Math.ceil(currentProgress*1000));
        if(out>=1&&minecraft.screen!=null)minecraft.screen.render(graphics,mouseX,mouseY,partial);
        BrandAssets.loading(graphics,currentProgress,out>=1?Math.max(0,2-out):1);
        if(fadeOutStart<0&&reload.isDone()){
            // Set before the callback: resource recovery may replace the overlay reentrantly.
            fadeOutStart=now;
            Optional<Throwable> error;
            try{reload.checkExceptions();error=Optional.empty();}
            catch(Throwable ex){error=Optional.of(ex);}
            onFinish.accept(error);
            if(minecraft.screen!=null)minecraft.screen.init(minecraft,graphics.guiWidth(),graphics.guiHeight());
        }
    }
}
