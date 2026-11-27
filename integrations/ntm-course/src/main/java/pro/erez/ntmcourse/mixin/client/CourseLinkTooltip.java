package pro.erez.ntmcourse.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import pro.erez.ntmcourse.NtmCourse;
import pro.erez.ntmcourse.client.CourseLinks;

@Mixin(targets = "earth.terrarium.heracles.client.tags.URLTooltipLinkElement", remap = false)
abstract class CourseLinkTooltip {
    @ModifyArg(method = "drawInternal(FFFFLearth/terrarium/hermes/api/rendering/HtmlRenderer;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/Component;literal(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"),
        index = 0)
    private String erez$questTooltip(String link) {
        return CourseLinks.INSTANCE.destination(link)
            .map(quest -> NtmCourse.label("guide.open_quest", quest.display().title()).getString()).orElse(link);
    }
}
