package pro.erez.worldeditcompat.mixin;

import com.google.common.collect.Table;
import java.util.HashMap;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.sk89q.worldedit.world.block.BlockState", remap = false)
abstract class BlockStateNeighboursMixin {
    @Shadow @Final private Map<?, ?> values;
    @Unique private Map<?, ?> erez$variants;

    @Inject(method = "populate", at = @At("HEAD"), cancellable = true)
    private void erez$shareLargeStateMap(Map<?, ?> variants, CallbackInfo callback) {
        // Each entry is already a canonical state indexed by all its property values.
        // For large families, a table of transitions on every entry dominates the server heap.
        if (variants.size() > 64) {
            erez$variants = variants;
            callback.cancel();
        }
    }

    @Redirect(method = "with(Lcom/sk89q/worldedit/registry/state/Property;Ljava/lang/Object;)Lcom/sk89q/worldedit/world/block/BlockState;",
            at = @At(value = "INVOKE", target = "Lcom/google/common/collect/Table;get(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object erez$findNeighbour(Table<?, ?, ?> transitions, Object property, Object value) {
        if (erez$variants == null) {
            return transitions.get(property, value);
        }
        // WorldEdit's with() keeps this state when get() returns null.
        if (value == null || !values.containsKey(property) || value.equals(values.get(property))) {
            return null;
        }
        Map<Object, Object> changed = new HashMap<>(values);
        changed.put(property, value);
        return erez$variants.get(changed);
    }
}
