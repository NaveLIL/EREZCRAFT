package pro.erez.vanish;

import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

@Mod(value = "erez_vanish", dist = Dist.DEDICATED_SERVER)
public final class ErezVanish {
    private static final Logger LOGGER = LogUtils.getLogger();

    public ErezVanish() {
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> VanishState.start(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> VanishState.stop(event.getServer()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::routeHiddenChat);
    }

    private void routeHiddenChat(ServerChatEvent event) {
        ServerPlayer sender = event.getPlayer();
        if (!VanishState.isHidden(sender)) {
            return;
        }
        event.setCanceled(true);
        Component message = Component.literal("[V] ").withStyle(ChatFormatting.GRAY)
            .append(Component.translatable("chat.type.text", sender.getDisplayName(), event.getMessage()));
        for (ServerPlayer viewer : sender.server.getPlayerList().getPlayers()) {
            if (VanishState.canSee(viewer, sender)) {
                viewer.sendSystemMessage(message);
            }
        }
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vanish")
            .requires(source -> source.getEntity() instanceof ServerPlayer player && VanishState.canModerate(player))
            .executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                return set(ctx.getSource(), player, !VanishState.isHidden(player));
            })
            .then(Commands.literal("on").executes(ctx ->
                set(ctx.getSource(), ctx.getSource().getPlayerOrException(), true)))
            .then(Commands.literal("off").executes(ctx ->
                set(ctx.getSource(), ctx.getSource().getPlayerOrException(), false)))
            .then(Commands.literal("status").executes(ctx -> {
                boolean hidden = VanishState.isHidden(ctx.getSource().getPlayerOrException());
                sendStatus(ctx.getSource(), hidden);
                return hidden ? 1 : 0;
            })));
        LOGGER.info("EREZ Vanish commands registered");
    }

    private static int set(CommandSourceStack source, ServerPlayer player, boolean hidden) {
        if (VanishState.setHidden(player, hidden)) {
            LOGGER.info("Vanish {} by {} ({})", hidden ? "enabled" : "disabled",
                player.getGameProfile().getName(), player.getUUID());
        }
        sendStatus(source, hidden);
        return 1;
    }

    private static void sendStatus(CommandSourceStack source, boolean hidden) {
        source.sendSuccess(() -> Component.literal(hidden ? "Vanish включён. Игровой чат видят операторы." : "Vanish выключен.")
            .withStyle(hidden ? ChatFormatting.GOLD : ChatFormatting.GRAY), false);
    }
}
