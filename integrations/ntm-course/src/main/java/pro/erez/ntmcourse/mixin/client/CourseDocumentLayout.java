package pro.erez.ntmcourse.mixin.client;

import earth.terrarium.heracles.api.quests.Quest;
import earth.terrarium.heracles.api.client.theme.QuestsScreenTheme;
import earth.terrarium.heracles.client.ui.QuestTab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.SpacerElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "earth.terrarium.heracles.client.ui.quest.AbstractQuestScreen", remap = false)
abstract class CourseDocumentLayout {
    @Unique private static final int EREZ_MARGIN = 5;
    @Unique private AbstractWidget erez$documentWidget;

    @Shadow public abstract Quest quest();
    @Shadow @Final protected QuestTab tab;

    @Inject(method = "init", at = @At("RETURN"))
    private void erez$insetDocument(CallbackInfo ci) {
        erez$documentWidget = null;
        if (!((Object) this).getClass().getName().equals("earth.terrarium.heracles.client.ui.quest.DescriptionQuestScreen")
            || erez$readingQuest() == null) return;

        for (var child : ((Screen) (Object) this).children()) {
            if (!(child instanceof AbstractWidget widget) || !(widget instanceof HermesScrollAccess)) continue;
            widget.setPosition(widget.getX() + EREZ_MARGIN, widget.getY() + EREZ_MARGIN);
            widget.setWidth(widget.getWidth() - 2 * EREZ_MARGIN);
            widget.setHeight(widget.getHeight() - 2 * EREZ_MARGIN);
            erez$documentWidget = widget;
            break;
        }
    }

    @Unique
    private Quest erez$readingQuest() {
        var quest = quest();
        return quest != null && quest.display().groups().keySet().stream().anyMatch(name -> name.startsWith("NTM ")) ? quest : null;
    }

    @ModifyArg(method = "initContent", at = @At(value = "INVOKE",
        target = "Learth/terrarium/heracles/client/components/string/TextWidget;<init>(IILnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/Font;)V"),
        index = 2)
    private Component erez$readerHeading(Component original) {
        var minecraft = Minecraft.getInstance();
        var quest = erez$readingQuest();
        if (quest == null || minecraft.player == null || minecraft.player.hasPermissions(2)) return original;
        var heading = tab.getTitle().copy();
        int themeColor = QuestsScreenTheme.getHeaderTitle() & 0xFFFFFF;
        if (themeColor == 0x404040 || themeColor == 0xAAAAAA) {
            heading.withStyle(style -> style.withColor(0x363636));
        }
        return heading;
    }

    @ModifyArg(method = "initContent", slice = @Slice(
        from = @At(value = "FIELD", target = "Learth/terrarium/heracles/client/ui/UIConstants;FILE:Learth/terrarium/heracles/client/components/widgets/WidgetSprites;"),
        to = @At(value = "FIELD", target = "Learth/terrarium/heracles/client/ui/UIConstants;CLOSE:Learth/terrarium/heracles/client/components/widgets/WidgetSprites;")),
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/GridLayout;addChild(Lnet/minecraft/client/gui/layouts/LayoutElement;IILnet/minecraft/client/gui/layouts/LayoutSettings;)Lnet/minecraft/client/gui/layouts/LayoutElement;"),
        index = 0, require = 2)
    private LayoutElement erez$readerTools(LayoutElement tool) {
        var player = Minecraft.getInstance().player;
        return erez$readingQuest() != null && player != null && !player.hasPermissions(2) ? SpacerElement.width(0) : tool;
    }

    @Inject(method = "actuallyRender", at = @At("TAIL"))
    private void erez$drawScrollPosition(GuiGraphics graphics, int mouseX, int mouseY, float frame, CallbackInfo ci) {
        var widget = erez$documentWidget;
        if (widget == null) return;
        var scroll = (HermesScrollAccess) widget;
        float documentHeight = scroll.erez$document().getHeight();
        int viewport = widget.getHeight();
        if (documentHeight <= viewport) return;

        int thumb = Math.clamp(Math.round(viewport * (viewport / documentHeight)), 6, viewport);
        float progress = Math.clamp(scroll.erez$scrollOffset() / (documentHeight - viewport), 0F, 1F);
        int top = widget.getY() + Math.round((viewport - thumb) * progress);
        int x = widget.getRight() + 2;
        graphics.fill(x, widget.getY(), x + 1, widget.getBottom(), 0xFF494949);
        graphics.fill(x, top, x + 1, top + thumb, 0xFFB9B9B9);
    }
}
