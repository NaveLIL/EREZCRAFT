package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.heracles.api.quests.Quest;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "earth.terrarium.heracles.client.components.quest.QuestInfo", remap = false)
abstract class CourseQuestInfo {
    @Shadow @Final private Quest quest;
    @Shadow @Final private static int SECTION_HEIGHT;
    @Unique private boolean erez$course;
    @Unique private boolean erez$tasksOnly;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void erez$fitTaskRow(int width, String id, CallbackInfo ci) {
        erez$course = quest != null && quest.display().groups().keySet().stream().anyMatch(name -> name.startsWith("NTM "));
        erez$tasksOnly = erez$course && quest.rewards().isEmpty();
        if (erez$tasksOnly) ((AbstractWidget) (Object) this).setHeight(SECTION_HEIGHT);
    }

    @Inject(method = "renderWidget", at = @At("HEAD"))
    private void erez$clipUnusedRow(GuiGraphics graphics, int mouseX, int mouseY, float frame, CallbackInfo ci) {
        if (erez$tasksOnly) {
            var widget = (AbstractWidget) (Object) this;
            graphics.enableScissor(widget.getX(), widget.getY(), widget.getRight(), widget.getBottom());
        }
    }

    @Inject(method = "renderWidget", at = @At("RETURN"))
    private void erez$endTaskRow(GuiGraphics graphics, int mouseX, int mouseY, float frame, CallbackInfo ci) {
        if (erez$tasksOnly) graphics.disableScissor();
    }

    @ModifyArg(method = "renderWidget", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"), index = 4)
    private int erez$labelColor(int original) {
        int themeColor = original & 0xFFFFFF;
        return erez$course && (themeColor == 0x696969 || themeColor == 0x686868) ? 0xFFD0D3CD : original;
    }
}
