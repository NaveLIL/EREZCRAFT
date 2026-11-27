package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.hermes.api.image.CustomImage;
import earth.terrarium.hermes.impl.image.HermesImageProvider;
import earth.terrarium.hermes.libs.minemark.providers.ImageProvider;
import java.util.regex.Pattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "earth.terrarium.heracles.client.HeraclesClient", remap = false)
abstract class CourseImages {
    @Unique private static final Pattern erez$courseTexture = Pattern.compile("erez_ntm:textures/course/[a-z0-9_]+\\.png");

    @ModifyArg(method = "getDefaultStyle", at = @At(value = "INVOKE",
        target = "Learth/terrarium/hermes/libs/minemark/style/ImageStyleConfig;<init>(Learth/terrarium/hermes/libs/minemark/providers/ImageProvider;)V"), index = 0)
    private static ImageProvider<CustomImage> erez$allowBundledDiagrams(ImageProvider<CustomImage> defaults) {
        return (source, dimensions, image) -> {
            if (source != null && erez$courseTexture.matcher(source).matches()) {
                HermesImageProvider.INSTANCE.getImage(source, dimensions, image);
            } else {
                defaults.getImage(source, dimensions, image);
            }
        };
    }
}
