package pro.erez.social.mixin;

import io.github.lightman314.lightmanscurrency.api.misc.data.CustomData;
import io.github.lightman314.lightmanscurrency.api.misc.data.CustomDataType;
import io.github.lightman314.lightmanscurrency.common.data.CustomSaveData;
import net.minecraft.world.level.saveddata.SavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CustomSaveData.class)
public interface CustomSaveDataAccess {
    @Accessor("data") CustomData erez$data();
    @Invoker("factory") static SavedData.Factory<CustomSaveData> erez$factory(CustomDataType<?> type){throw new AssertionError();}
}
