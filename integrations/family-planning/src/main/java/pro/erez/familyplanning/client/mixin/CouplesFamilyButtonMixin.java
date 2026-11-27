package pro.erez.familyplanning.client.mixin;

import com.linceros.couplesmod.client.RelationshipDataCache;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.erez.familyplanning.client.FamilyPlanningClient;

@Pseudo
@Mixin(targets = "com.linceros.couplesmod.client.RelationshipScreen", remap = false)
public abstract class CouplesFamilyButtonMixin extends Screen {
    @Shadow @Final private boolean showGiftMenu;
    @Shadow @Final private int imageHeight;

    protected CouplesFamilyButtonMixin(Component title) {
        super(title);
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "CONSTANT", args = "stringValue=Offline Partner"))
    private String erez$partnerName(String fallback) {
        return FamilyPlanningClient.partnerName(RelationshipDataCache.partnerUuid, fallback);
    }

    @Inject(method = "init()V", at = @At("TAIL"), remap = false, require = 0)
    private void erez$addFamilyButton(CallbackInfo callback) {
        if (showGiftMenu || minecraft == null || !FamilyPlanningClient.isAvailable(minecraft.getConnection())) return;
        int buttonWidth = Math.min(90, width - 8);
        int y = Math.min((height + imageHeight) / 2 + 4, height - 24);
        addRenderableWidget(Button.builder(Component.translatable("erez_family_planning.menu"), button -> {
            if (minecraft == null) return;
            var connection = minecraft.getConnection();
            if (!FamilyPlanningClient.isAvailable(connection)) return;
            minecraft.setScreen(new ChatScreen(""));
            connection.sendCommand("familyplanning");
        }).bounds((width - buttonWidth) / 2, y, buttonWidth, 20).build());
    }
}
