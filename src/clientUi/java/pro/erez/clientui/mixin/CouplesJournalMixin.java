package pro.erez.clientui.mixin;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import pro.erez.clientui.DarkTheme;

@Pseudo
@Mixin(targets = "com.linceros.couplesmod.client.JournalScreen", remap = false)
public abstract class CouplesJournalMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"))
    private void erezcraft$darkJournal(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                     int u, int v, int width, int height) {
        DarkTheme.book(graphics, texture, x, y, u, v, width, height, 256, 256);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"),
            index = 4)
    private int erezcraft$darkJournalText(int color) {
        return DarkTheme.textColor(color);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"),
            index = 1, require = 8)
    private String erezcraft$translateDrawnText(String text) {
        String translated = erezcraft$translateJournalLine(text);
        return DarkTheme.active() ? translated.replace("\u00a75", "\u00a7d").replace("\u00a78", "\u00a77") : translated;
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"),
            index = 0, require = 2)
    private String erezcraft$translateMeasuredText(String text) {
        return erezcraft$translateJournalLine(text);
    }

    @Unique
    private static String erezcraft$translateJournalLine(String text) {
        if (text.endsWith("True love lasts forever.")) {
            return text.replace("True love lasts forever.", I18n.get("gui.erezcraft_ui.couples_journal.motto"));
        }
        if (!text.startsWith("Partner: ") && text.contains("Anniversary Journal")) {
            return text.replace("Anniversary Journal", I18n.get("gui.erezcraft_ui.couples_journal.title"));
        }
        return erezcraft$translateJournalLabel(text);
    }

    @Unique
    private static String erezcraft$translateJournalLabel(String text) {
        int separator = text.indexOf(": ");
        if (separator < 0) return text;
        String key = switch (text.substring(0, separator)) {
            case "Partner" -> "partner";
            case "Level" -> "level";
            case "Days Together" -> "days";
            case "Kisses Given" -> "kisses";
            case "Gifts Exchanged" -> "gifts";
            case "Times Slept Together" -> "sleep";
            default -> null;
        };
        if (key == null) return text;
        String value = text.substring(separator + 2);
        if (key.equals("partner") && value.equals("§5Your Partner")) {
            value = "§5" + I18n.get("gui.erezcraft_ui.couples_journal.unknown_partner");
        }
        return I18n.get("gui.erezcraft_ui.couples_journal." + key, value);
    }
}
