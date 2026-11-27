package pro.erez.vanish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pro.erez.vanish.VanishState;

@Mixin(ListPlayersCommand.class)
abstract class VanishPlayerListCommand {
    @WrapOperation(method = "format", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private static List<ServerPlayer> erez$listVisiblePlayers(PlayerList list, Operation<List<ServerPlayer>> original,
                                                              CommandSourceStack source,
                                                              Function<ServerPlayer, Component> formatter) {
        List<ServerPlayer> players = original.call(list);
        if (!(source.getEntity() instanceof ServerPlayer viewer)) {
            // Keep administration through console/RCON authoritative, including restart guards.
            return players;
        }
        return players.stream().filter(player -> VanishState.canSee(viewer, player)).toList();
    }

    @WrapOperation(method = "format", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/chat/ComponentUtils;formatList(Ljava/util/Collection;Ljava/util/function/Function;)Lnet/minecraft/network/chat/Component;"))
    private static Component erez$markListPlayers(Collection<ServerPlayer> players,
                                                    Function<ServerPlayer, Component> formatter,
                                                    Operation<Component> original, CommandSourceStack source,
                                                    Function<ServerPlayer, Component> commandFormatter) {
        if (!(source.getEntity() instanceof ServerPlayer)) {
            return original.call(players, formatter);
        }
        Function<ServerPlayer, Component> markHidden = player -> {
            Component name = formatter.apply(player);
            return VanishState.isHidden(player)
                ? Component.literal("[V] ").withStyle(ChatFormatting.GRAY).append(name.copy())
                : name;
        };
        return original.call(players, markHidden);
    }
}
