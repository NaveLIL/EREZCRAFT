package pro.erez.social.mixin;

import java.io.File;
import io.github.lightman314.lightmanscurrency.common.data.CustomSaveData;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.social.AtomicBank;

/** Only LC personal-bank data uses this path; other world saved data is untouched. */
@Mixin(SavedData.class)
public abstract class AtomicBankSaveMixin {
    @Inject(method="save(Ljava/io/File;Lnet/minecraft/core/HolderLookup$Provider;)V",at=@At("HEAD"),cancellable=true)
    private void erez$atomicBank(File file,HolderLookup.Provider lookup,CallbackInfo ci){
        var self=(SavedData)(Object)this;
        if(!(self instanceof CustomSaveData)||!(((CustomSaveDataAccess)self).erez$data() instanceof BankDataCache))return;
        if(self.isDirty())try{AtomicBank.write(self,file.toPath(),lookup);self.setDirty(false);}catch(Exception e){self.setDirty();LoggerFactory.getLogger("EREZ Social").error("Bank save failed; currency requests remain pending",e);}
        ci.cancel();
    }
}
