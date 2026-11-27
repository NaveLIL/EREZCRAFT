package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.hermes.libs.minemark.elements.MineMarkElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "earth.terrarium.hermes.HermesWidget", remap = false)
public interface HermesScrollAccess {
    @Accessor("element") MineMarkElement<?, ?> erez$document();
    @Accessor("scrollOffset") float erez$scrollOffset();
}
