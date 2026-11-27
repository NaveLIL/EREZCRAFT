package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(MinecraftServer.class)
abstract class VanishPlayerListStatus {
    @ModifyExpressionValue(method = "buildPlayerStatus", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private List<ServerPlayer> erez$publicPlayerStatus(List<ServerPlayer> players) {
        return players.stream().filter(player -> !VanishState.isHidden(player)).toList();
    }
}
