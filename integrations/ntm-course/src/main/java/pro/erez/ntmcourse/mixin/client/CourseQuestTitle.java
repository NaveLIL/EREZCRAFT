package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.heracles.api.quests.Quest;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "earth.terrarium.heracles.client.components.quest.QuestOverview", remap = false)
abstract class CourseQuestTitle {
    @Shadow @Final private Quest quest;
    @Shadow @Final private Font font;
    @Unique private int erez$extraTitleHeight;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void erez$fitCourseTitle(int width, String id, CallbackInfo ci) {
        if (quest == null || quest.display().groups().keySet().stream().noneMatch(group -> group.startsWith("NTM "))) return;
        // Heracles reserves 31 pixels of width for the icon and padding, and two lines for the title.
        int lines = font.split(quest.display().title(), width - 31).size();
        erez$extraTitleHeight = Math.max(0, lines - 2) * font.lineHeight;
        var widget = (AbstractWidget) (Object) this;
        widget.setHeight(widget.getHeight() + erez$extraTitleHeight);
    }

    @ModifyArg(method = "renderWidget", at = @At(value = "INVOKE",
        target = "Learth/terrarium/heracles/client/utils/UIUtils;drawText(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Ljava/util/List;IIIZ)V",
        ordinal = 1), index = 4)
    private int erez$placeSubtitleBelowTitle(int y) {
        return y + erez$extraTitleHeight;
    }
}
