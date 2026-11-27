package pro.erez.familyplanning.client.mixin;

import com.linceros.couplesmod.attachment.RelationshipData;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.familyplanning.client.FamilyPlanningClient;

@Pseudo
@Mixin(targets = "com.linceros.couplesmod.client.JournalScreen", remap = false)
public abstract class CouplesJournalNameMixin {
    @Shadow @Final private RelationshipData data;

    @ModifyExpressionValue(method = "render", at = @At(value = "CONSTANT", args = "stringValue=Your Partner"))
    private String erez$journalPartnerName(String fallback) {
        return FamilyPlanningClient.partnerName(data.partnerUuid().orElse(null), fallback);
    }
}
