package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.heracles.client.ui.quest.DescriptionQuestScreen;
import earth.terrarium.hermes.api.rendering.HtmlStyle;
import earth.terrarium.hermes.impl.HermesStyle;
import java.awt.Color;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import pro.erez.ntmcourse.client.CourseLinks;

@Mixin(value = DescriptionQuestScreen.class, remap = false)
abstract class CourseDocumentLinks {
    @ModifyArg(method = "initContent", at = @At(value = "INVOKE",
        target = "Learth/terrarium/hermes/elements/Parser;<init>(Learth/terrarium/hermes/api/rendering/HtmlStyle;)V"), index = 0)
    private HtmlStyle erez$courseLinks(HtmlStyle style) {
        var quest = ((DescriptionQuestScreen) (Object) this).quest();
        if (quest == null || quest.display().groups().keySet().stream().noneMatch(group -> group.startsWith("NTM "))) return style;
        var course = new HermesStyle(style.getTextStyle(), style.getParagraphStyle(), new Color(0x87DADA),
            style.getHeadingStyle(), style.getHorizontalRuleStyle(), style.getImageStyle(), style.getListStyle(),
            style.getBlockquoteStyle(), style.getCodeBlockStyle(), style.getTableStyle());
        course.addLinkHandler(CourseLinks.INSTANCE);
        return course;
    }
}
