package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;
import xaero.pac.common.packet.PacketHandlerNeoForge;
import xaero.pac.common.packet.payload.PacketPayload;
import xaero.pac.common.parties.party.PartyMemberDynamicInfoSyncable;

@Pseudo
@Mixin(targets = "xaero.pac.common.packet.PacketHandlerNeoForge", remap = false)
abstract class VanishOpacMap {
    @WrapOperation(method = "sendToPlayer",
        at = @At(value = "INVOKE",
            target = "Lxaero/pac/common/packet/PacketHandlerNeoForge;createPayload(Ljava/lang/Object;)Lxaero/pac/common/packet/payload/PacketPayload;"))
    private PacketPayload<?> erez$hidePartyPosition(PacketHandlerNeoForge handler, Object packet,
                                                     Operation<PacketPayload<?>> next,
                                                     @Local(argsOnly = true) ServerPlayer viewer) {
        if (packet instanceof PartyMemberDynamicInfoSyncable position && position.isActive()
            && !VanishState.canSee(viewer, position.getPlayerId())) {
            packet = position.getRemover();
        }
        return next.call(handler, packet);
    }
}
