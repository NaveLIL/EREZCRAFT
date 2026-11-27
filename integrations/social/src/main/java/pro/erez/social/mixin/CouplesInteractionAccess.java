package pro.erez.social.mixin;

import com.linceros.couplesmod.events.InteractionEvents;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = InteractionEvents.class, remap = false)
public interface CouplesInteractionAccess {
    @Invoker("syncRelationship")
    static void erez$syncRelationship(Player player) {
        throw new AssertionError();
    }

    @Invoker("applyConfigEffects")
    static void erez$applyConfigEffects(Player player, List<? extends String> effects) {
        throw new AssertionError();
    }
}
