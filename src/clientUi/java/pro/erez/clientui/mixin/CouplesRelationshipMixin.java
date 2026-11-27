package pro.erez.clientui.mixin;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.linceros.couplesmod.client.RelationshipScreen", remap = false)
public abstract class CouplesRelationshipMixin extends Screen {
    protected CouplesRelationshipMixin(Component title) {
        super(title);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIFFIIII)V"))
    private void erezcraft$drawMenu(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                   float u, float v, int width, int height, int textureWidth, int textureHeight) {
        graphics.blit(texture, x, y, u, v, width, height, textureWidth, textureHeight);
        if (!I18n.get("gui.erezcraft_ui.couples.status").equals("Relationship Status")) {
            // The upstream background has the English title baked between the two hearts.
            graphics.fill(x + 36, y + 15, x + 138, y + 36, 0xFF302C2D);
            graphics.drawCenteredString(font, Component.translatable("gui.erezcraft_ui.couples.status"),
                    x + width / 2, y + 21, 0xFFD19BAC);
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void erezcraft$labelGiftButton(CallbackInfo callback) {
        for (var widget : children()) {
            if (widget instanceof Button button && button.getMessage().getString().isEmpty()) {
                var text = Component.translatable("gui.erezcraft_ui.couples.gift");
                button.setMessage(text);
                button.setTooltip(Tooltip.create(text));
            }
        }
    }
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/chat/Component;literal(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"))
    private static MutableComponent erezcraft$translateTitle(String title) {
        return Component.translatable(title.equals("Send Gift")
                ? "gui.erezcraft_ui.couples.gift" : "gui.erezcraft_ui.couples.status");
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawCenteredString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"),
            index = 1, require = 8)
    private String erezcraft$translateLine(String text) {
        if (text.startsWith("Partner: ")) {
            String name = text.substring("Partner: ".length());
            if (name.equals("§eOffline Partner")) {
                name = "§e" + I18n.get("gui.erezcraft_ui.couples.offline_partner");
            }
            return I18n.get("gui.erezcraft_ui.couples_journal.partner", name);
        }
        if (text.startsWith("§eLevel ")) {
            return "§e" + I18n.get("gui.erezcraft_ui.couples.level",
                    text.substring("§eLevel ".length()).replace(" XP", I18n.get("gui.erezcraft_ui.couples.xp")));
        }
        return switch (text) {
            case "§7You are currently single." -> "§7" + I18n.get("gui.erezcraft_ui.couples.single");
            case "Craft a bouquet and right-click" -> I18n.get("gui.erezcraft_ui.couples.bouquet");
            case "someone to start dating!" -> I18n.get("gui.erezcraft_ui.couples.invite");
            case "Hold an item and click 'Send Gift'" -> I18n.get("gui.erezcraft_ui.couples.hold_gift");
            case "to give it to your partner!" -> I18n.get("gui.erezcraft_ui.couples.send_gift");
            default -> {
                if (text.startsWith("§b") && text.contains("Married")) {
                    yield text.replace("Married", I18n.get("gui.erezcraft_ui.couples.married"));
                }
                if (text.startsWith("§d") && text.contains("Dating")) {
                    yield text.replace("Dating", I18n.get("gui.erezcraft_ui.couples.dating"));
                }
                yield text;
            }
        };
    }
}
