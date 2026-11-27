package pro.erez.worldeditcompat.mixin;

import com.google.common.cache.CacheBuilder;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.sk89q.worldedit.neoforge.internal.NeoForgeTransmogrifier", remap = false)
abstract class PropertyCacheMixin {
    @ModifyExpressionValue(method = "<clinit>", at = @At(value = "INVOKE",
            target = "Lcom/google/common/cache/CacheBuilder;newBuilder()Lcom/google/common/cache/CacheBuilder;"))
    private static CacheBuilder<Object, Object> erez$cacheByPropertyIdentity(CacheBuilder<Object, Object> builder) {
        // Guava weak keys use identity. Equal vanilla and modded properties can need different adapters.
        return builder.weakKeys();
    }
}
