package pro.erez.worldeditcompat;

import com.mojang.logging.LogUtils;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.function.RegionFunction;
import com.sk89q.worldedit.function.block.ExtentBlockCopy;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.Transform;
import com.sk89q.worldedit.neoforge.CommandWrapper;
import com.sk89q.worldedit.neoforge.NeoForgeAdapter;
import com.sk89q.worldedit.neoforge.NeoForgePlayer;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.session.request.Request;
import com.sk89q.worldedit.util.SideEffect;
import com.sk89q.worldedit.world.block.BlockTypes;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(value = "erez_worldedit_compat", dist = Dist.DEDICATED_SERVER)
public final class QueuedBuilds {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MAX_VOLUME = 150_000_000;
    private static final int MAX_CHANGES = 4_000_000;
    private static final String NO_JOB = "Очередь WorldEdit свободна.";
    private BuildJob active;

    public QueuedBuilds() {
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::stopping);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::guardHistory);
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezbuild")
            .requires(source -> source.getEntity() == null ? source.hasPermission(2) : isBuilder(source))
            .then(Commands.literal("clear").requires(QueuedBuilds::isBuilder)
                .executes(command -> submit(command.getSource(), false, false)))
            .then(Commands.literal("paste").requires(QueuedBuilds::isBuilder)
                .executes(command -> submit(command.getSource(), true, false))
                .then(Commands.literal("with-air").executes(command -> submit(command.getSource(), true, true))))
            .then(Commands.literal("status").executes(command -> status(command.getSource())))
            .then(Commands.literal("cancel").requires(QueuedBuilds::isBuilder)
                .executes(command -> cancel(command.getSource()))));
    }

    private static boolean isBuilder(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player && canBuild(player);
    }

    private static boolean canBuild(ServerPlayer player) {
        return player.hasPermissions(2) && player.server.getPlayerList().isOp(player.getGameProfile());
    }

    private int submit(CommandSourceStack source, boolean paste, boolean includeAir) {
        if (active != null) {
            source.sendFailure(Component.literal("WorldEdit уже выполняет правку. Подробнее — /erezbuild status."));
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        NeoForgePlayer actor = NeoForgeAdapter.adaptPlayer(player);
        LocalSession session = WorldEdit.getInstance().getSessionManager().get(actor);
        ServerLevel level = player.serverLevel();
        try {
            if (session.hasWorldOverride() && !actor.getWorld().equals(session.getWorldOverride())) {
                throw new IllegalArgumentException("Перейди в выбранное измерение перед запуском правки.");
            }
            BuildPlan plan = paste ? pastePlan(actor, session, includeAir) : clearPlan(actor, session);
            validate(level, plan);
            Request.request().setSession(session);
            Request.request().setWorld(actor.getWorld());
            EditSession edit = session.createEditSession(actor);
            int configuredLimit = edit.getBlockChangeLimit();
            edit.setBlockChangeLimit(configuredLimit < 0 ? MAX_CHANGES : Math.min(configuredLimit, MAX_CHANGES));
            var effects = session.getSideEffectSet();
            if (effects.getState(SideEffect.LIGHTING) == SideEffect.State.DELAYED) {
                edit.setSideEffectApplier(effects.with(SideEffect.LIGHTING, SideEffect.State.ON));
            }
            active = new BuildJob(level, player.getUUID(), actor, session, edit, plan);
            source.sendSuccess(() -> Component.literal("Правка WorldEdit в очереди. /erezbuild status — прогресс, /erezbuild cancel — остановка."), false);
            return 1;
        } catch (WorldEditException | IllegalArgumentException error) {
            source.sendFailure(Component.literal("WorldEdit: " + error.getMessage()));
            return 0;
        } finally {
            Request.reset();
        }
    }

    private static BuildPlan clearPlan(NeoForgePlayer actor, LocalSession session) throws WorldEditException {
        Region region = session.getSelection(actor.getWorld());
        return new BuildPlan("очистка", region, position -> position, position -> true,
            edit -> position -> !edit.getBlock(position).getBlockType().getMaterial().isAir()
                && edit.setBlock(position, BlockTypes.AIR.getDefaultState()));
    }

    private static BuildPlan pastePlan(NeoForgePlayer actor, LocalSession session, boolean includeAir)
            throws WorldEditException {
        ClipboardHolder holder = session.getClipboard();
        Clipboard clipboard = holder.getClipboard();
        Transform transform = holder.getTransform();
        BlockVector3 origin = clipboard.getOrigin();
        BlockVector3 destination = session.getPlacementPosition(actor);
        return new BuildPlan("вставка", clipboard.getRegion(),
            position -> transform.apply(position.subtract(origin).toVector3()).toBlockPoint().add(destination),
            position -> {
                var type = clipboard.getBlock(position).getBlockType();
                return type != BlockTypes.STRUCTURE_VOID && (includeAir || !type.getMaterial().isAir());
            },
            edit -> new ExtentBlockCopy(new BlockTransformExtent(clipboard, transform), origin, edit, destination, transform));
    }

    private static void validate(ServerLevel level, BuildPlan plan) {
        if (!(plan.region() instanceof CuboidRegion)) {
            throw new IllegalArgumentException("Для очереди нужно прямоугольное выделение //sel cuboid.");
        }
        if (plan.volume() > MAX_VOLUME) {
            throw new IllegalArgumentException("Допустимо до 150 000 000 ячеек за одну операцию.");
        }
        BlockVector3 min = plan.region().getMinimumPoint();
        BlockVector3 max = plan.region().getMaximumPoint();
        for (int x : new int[]{min.x(), max.x()}) {
            for (int y : new int[]{min.y(), max.y()}) {
                for (int z : new int[]{min.z(), max.z()}) {
                    BlockVector3 point = plan.target().apply(BlockVector3.at(x, y, z));
                    BlockPos block = new BlockPos(point.x(), point.y(), point.z());
                    if (!level.isInWorldBounds(block) || !level.getWorldBorder().isWithinBounds(block)) {
                        throw new IllegalArgumentException("Область выходит за высоту или границу мира.");
                    }
                }
            }
        }
    }

    private int status(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(active == null ? NO_JOB : active.describe()), false);
        return active == null ? 0 : 1;
    }

    private int cancel(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (active == null || player == null || !active.owner().equals(player.getUUID())) {
            source.sendFailure(Component.literal(active == null ? NO_JOB : "Остановить правку может запустивший её оператор."));
            return 0;
        }
        finish("Остановлено", null);
        return 1;
    }

    private void tick(ServerTickEvent.Post event) {
        if (active == null || active.level().getServer() != event.getServer()) {
            return;
        }
        ServerPlayer player = event.getServer().getPlayerList().getPlayer(active.owner());
        if (player == null || !canBuild(player)) {
            finish("Остановлено после выхода оператора или изменения прав", null);
            return;
        }
        if (!event.hasTime() && event.getServer().getTickCount() % 5 != 0) {
            return;
        }
        try {
            active.handleTick();
            if (active.done()) {
                finish("Готово", null);
            } else if (event.getServer().getTickCount() % 100 == 0) {
                player.displayClientMessage(Component.literal(active.describe()), true);
            }
        } catch (WorldEditException | RuntimeException error) {
            finish("Правка остановилась", error);
        }
    }

    private void stopping(ServerStoppingEvent event) {
        if (active != null && active.level().getServer() == event.getServer()) {
            finish("Остановлено при завершении сервера", null);
        }
    }

    private void guardHistory(CommandEvent event) {
        if (active == null || event.getParseResults().getContext().getNodes().isEmpty()) {
            return;
        }
        var context = event.getParseResults().getContext();
        String name = context.getNodes().getFirst().getNode().getName();
        String normalized = name.startsWith("/") ? name.substring(1) : name;
        boolean history = switch (normalized) {
            case "undo", "redo", "clearhistory" -> true;
            default -> false;
        };
        if (context.getCommand() == CommandWrapper.FAKE_COMMAND && (history
                || context.getSource().getEntity() instanceof ServerPlayer player
                    && active.owner().equals(player.getUUID()) && !normalized.equals("size"))) {
            context.getSource().sendFailure(Component.literal("Дождись текущей правки WorldEdit или останови её через /erezbuild cancel."));
            event.setCanceled(true);
        }
    }

    private void finish(String reason, Exception error) {
        BuildJob job = active;
        active = null;
        if (error != null) {
            LOGGER.warn("Queued WorldEdit job stopped after {} cells", job.scanned(), error);
        }
        try {
            job.close();
        } catch (RuntimeException closeError) {
            LOGGER.error("Could not save queued edit history", closeError);
            reason = "Правка остановилась с ошибкой записи истории";
        }
        ServerPlayer player = job.level().getServer().getPlayerList().getPlayer(job.owner());
        if (player != null) {
            player.sendSystemMessage(Component.literal(reason + ". " + job.describe()
                + (error == null ? "" : " " + error.getMessage())));
        }
    }

    record BuildPlan(String name, Region region, UnaryOperator<BlockVector3> target,
                     Predicate<BlockVector3> includes, java.util.function.Function<EditSession, RegionFunction> apply) {
        long volume() {
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            long x = max.x() - (long) min.x() + 1;
            long y = max.y() - (long) min.y() + 1;
            long z = max.z() - (long) min.z() + 1;
            if (x <= 0 || y <= 0 || z <= 0 || x > MAX_VOLUME / y / z) {
                return MAX_VOLUME + 1;
            }
            return x * y * z;
        }
    }
}
