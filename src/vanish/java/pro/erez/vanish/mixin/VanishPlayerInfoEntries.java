package pro.erez.vanish.mixin;

import java.util.List;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface VanishPlayerInfoEntries {
    @Mutable
    @Accessor("entries")
    void erez$setEntries(List<ClientboundPlayerInfoUpdatePacket.Entry> entries);
}
