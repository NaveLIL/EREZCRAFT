package pro.erez.pairedsocial;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.seristic.embrace.network.PlayAnimationPacket;
import com.seristic.embrace.util.EmbraceConfig;
import com.seristic.embrace.util.InteractionRequests;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class EmbraceCommands {
    private static final String[] ACTIONS = {"hug", "kiss"};
    private static final double MAX_REACH = 3.0;

    private EmbraceCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var request = Commands.literal("request").then(animationArgument()
            .then(Commands.argument("target", EntityArgument.player())
                .executes(context -> request(context, animationName(context)))));
        var accept = Commands.literal("accept").then(animationArgument()
            .then(Commands.argument("requester", EntityArgument.player())
                .executes(context -> reply(context, animationName(context)))));
        var deny = Commands.literal("deny").then(Commands.argument("requester", EntityArgument.player())
            .executes(context -> reply(context, null)));
        dispatcher.register(Commands.literal("embrace").then(request).then(accept).then(deny));
        dispatcher.register(Commands.literal("hug")
            .then(Commands.argument("target", EntityArgument.player())
                .executes(context -> request(context, "hug"))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> animationArgument() {
        return Commands.argument("animation", StringArgumentType.word())
            .suggests((context, builder) -> SharedSuggestionProvider.suggest(ACTIONS, builder));
    }

    private static String animationName(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "animation");
    }

    private static int request(CommandContext<CommandSourceStack> context, String action) throws CommandSyntaxException {
        ServerPlayer from = context.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(context, "target");
        if (!action.equals("hug") && !action.equals("kiss")) return fail(from, "unknown");
        if (!canInteract(from, to)) return fail(from, "nearby");
        if (InteractionRequests.getRequest(to.getUUID()) != null) return fail(from, "pending");

        InteractionRequests.addRequest(from.getUUID(), to.getUUID(), ResourceLocation.fromNamespaceAndPath("embrace", action),
            EmbraceConfig.REQUEST_TIMEOUT_SECONDS.get());
        String fromName = from.getGameProfile().getName();
        to.sendSystemMessage(Component.translatable("erez_paired_social.request." + action, from.getDisplayName())
            .append(" ").append(button("accept", "/embrace accept " + action + " " + fromName, ChatFormatting.GREEN))
            .append(" ").append(button("deny", "/embrace deny " + fromName, ChatFormatting.RED)));
        from.sendSystemMessage(Component.translatable("erez_paired_social.sent", to.getDisplayName()));
        return 1;
    }

    private static int reply(CommandContext<CommandSourceStack> context, String action) throws CommandSyntaxException {
        ServerPlayer to = context.getSource().getPlayerOrException();
        ServerPlayer from = EntityArgument.getPlayer(context, "requester");
        var pending = InteractionRequests.getRequest(to.getUUID());
        if (pending == null || !pending.fromPlayer().equals(from.getUUID())
            || (action != null && !pending.animation().getPath().equals(action))) return fail(to, "missing");

        InteractionRequests.clearRequest(to.getUUID());
        if (action == null) {
            from.sendSystemMessage(Component.translatable("erez_paired_social.declined", to.getDisplayName()));
            to.sendSystemMessage(Component.translatable("erez_paired_social.denied"));
            return 1;
        }
        if (!canInteract(from, to) || !align(from, to)) {
            fail(from, "nearby");
            return fail(to, "nearby");
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(from, new PlayAnimationPacket(pending.animation(), from.getUUID()));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(to, new PlayAnimationPacket(pending.animation(), to.getUUID()));
        return 1;
    }

    private static boolean canInteract(ServerPlayer from, ServerPlayer to) {
        double reach = Math.min(MAX_REACH, EmbraceConfig.MAX_INTERACTION_DISTANCE.get());
        return from != to && from.serverLevel() == to.serverLevel()
            && from.isAlive() && to.isAlive() && !from.isSpectator() && !to.isSpectator()
            && !from.isPassenger() && !to.isPassenger() && !from.isSleeping() && !to.isSleeping()
            && from.onGround() && to.onGround() && !from.isSwimming() && !to.isSwimming()
            && Math.abs(from.getY() - to.getY()) < 0.125
            && from.distanceToSqr(to) <= reach * reach && from.hasLineOfSight(to);
    }

    private static boolean align(ServerPlayer from, ServerPlayer to) {
        Vec3 horizontal = new Vec3(to.getX() - from.getX(), 0, to.getZ() - from.getZ());
        if (horizontal.lengthSqr() < 0.01) return false;
        Vec3 direction = horizontal.normalize();
        Vec3 midpoint = from.position().add(horizontal.scale(0.5));
        Vec3 offset = direction.scale(0.5);
        Vec3 start = midpoint.subtract(offset);
        Vec3 end = midpoint.add(offset);
        if (!canStand(from, start) || !canStand(to, end)) return false;

        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        return from.teleportTo(from.serverLevel(), start.x, start.y, start.z, Set.of(), yaw, 0)
            && to.teleportTo(to.serverLevel(), end.x, end.y, end.z, Set.of(), yaw + 180, 0);
    }

    private static boolean canStand(ServerPlayer player, Vec3 position) {
        var level = player.serverLevel();
        var box = player.getBoundingBox().move(position.subtract(player.position())).deflate(0.001);
        return level.getWorldBorder().isWithinBounds(box) && level.noCollision(player, box)
            && !level.containsAnyLiquid(box) && !level.noCollision(player, box.move(0, -0.05, 0));
    }

    private static Component button(String label, String command, ChatFormatting color) {
        return Component.translatable("erez_paired_social." + label).withStyle(style -> style
            .withColor(color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static int fail(ServerPlayer player, String reason) {
        player.sendSystemMessage(Component.translatable("erez_paired_social." + reason).withStyle(ChatFormatting.RED));
        return 0;
    }
}
