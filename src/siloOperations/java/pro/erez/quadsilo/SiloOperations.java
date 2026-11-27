package pro.erez.quadsilo;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.hbm.blockentity.bomb.BlockEntityLaunchPadLarge;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Local operations and the native ME-to-pad loading path for the authored Minecraft cells. */
@Mod(SiloOperations.ID)
public final class SiloOperations {
    static final String ID = "erez_silo_operations";
    static final String CONFIG = "erez_silo_operations.json";
    static final BlockPos PAD = new BlockPos(0, 42, 0);
    static final BlockPos CONTROLS = new BlockPos(-19, 53, -8);
    private final Map<String, Cell> cells = new LinkedHashMap<>();
    private ServerLevel level;
    private UUID owner;
    private DispatchHall dispatch;

    public SiloOperations() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::started);
        bus.addListener(this::stopping);
        bus.addListener(this::tick);
        bus.addListener(this::commands);
        bus.addListener(this::usePanel);
        bus.addListener(DispatchHall::prepareLoadedDisplay);
    }

    private void started(ServerStartedEvent event) {
        var server = event.getServer();
        var path = server.getWorldPath(LevelResource.ROOT).resolve(CONFIG);
        if (!Files.isRegularFile(path)) return;
        var parsed = new LinkedHashMap<String, Cell>();
        var activeLevel = server.overworld();
        try (var file = Files.newBufferedReader(path)) {
            var plan = JsonParser.parseReader(file).getAsJsonObject();
            var ownerId = UUID.fromString(plan.get("owner").getAsString());
            var point = plan.getAsJsonArray("network");
            if (point.size() != 3) throw new IllegalArgumentException("Expected three AE2 block coordinates");
            var network = new BlockPos(point.get(0).getAsInt(), point.get(1).getAsInt(), point.get(2).getAsInt());
            var entries = plan.getAsJsonArray("cells");
            if (entries.isEmpty() || entries.size() > 4) throw new IllegalArgumentException("Expected one to four cells");
            for (var row : entries) {
                var entry = row.getAsJsonObject();
                var id = entry.get("name").getAsString();
                var offset = new BlockPos(entry.get("x").getAsInt(), 0, entry.get("z").getAsInt());
                if (!id.matches("[A-D]") || parsed.containsKey(id) || Math.abs((long) offset.getX()) > 29_999_900
                        || Math.abs((long) offset.getZ()) > 29_999_900) {
                    throw new IllegalArgumentException("Invalid or repeated cell " + id);
                }
                for (var installed : parsed.values()) {
                    if (Math.abs((long) installed.offset.getX() - offset.getX()) < 44
                            && Math.abs((long) installed.offset.getZ() - offset.getZ()) < 34) {
                        throw new IllegalArgumentException("The surveyed cells overlap");
                    }
                }
                boolean eastRecess = entry.has("eastRecess") && entry.get("eastRecess").getAsBoolean();
                parsed.put(id, new Cell(activeLevel, id, offset, network, eastRecess));
            }
            cells.putAll(parsed);
            level = activeLevel;
            owner = ownerId;
            if (plan.has("dispatch")) {
                try {
                    dispatch = readDispatch(activeLevel, plan.get("dispatch"));
                } catch (RuntimeException failure) {
                    LogUtils.getLogger().error("Cannot read the Minecraft dispatch hall mount", failure);
                }
            }
        } catch (Exception failure) {
            LogUtils.getLogger().error("Cannot read Minecraft silo configuration {}", path.getFileName(), failure);
        }
    }

    private void stopping(ServerStoppingEvent event) {
        if (dispatch != null) dispatch.stop(level);
        for (var cell : cells.values()) cell.supply.stop();
        cells.clear();
        level = null;
        owner = null;
        dispatch = null;
    }

    private void tick(ServerTickEvent.Post event) {
        if (level == null || level != event.getServer().overworld()) return;
        long now = level.getGameTime();
        for (var cell : cells.values()) {
            if (!cell.available(level)) continue;
            try {
                if (!cell.initialized) {
                    var center = cell.offset.offset(PAD);
                    if (!(level.getBlockEntity(center) instanceof BlockEntityLaunchPadLarge)) continue;
                    if (cell.eastRecess) TurnPad.faceSouth(level, center);
                    cell.mechanics.install();
                    cell.initialized = true;
                }
                cell.mechanics.tick();
                if (now % 5 == 0) cell.supply.tick(cell.transferAllowed());
                if (now % 10 == 0) cell.panel.update(level, cell.hatch(), cell.lift(), cell.supply.status());
            } catch (RuntimeException failure) {
                cell.fault = true;
                cell.supply.stop();
                LogUtils.getLogger().error("Minecraft silo cell {} paused after an internal error", cell.id, failure);
            }
        }
        if (dispatch != null && now % 10 == 0) {
            dispatch.update(level, name -> {
                var cell = cells.get(name);
                return cell == null ? DispatchHall.Status.unavailable("Ячейка не установлена", false)
                        : cell.dispatchStatus(level);
            });
        }
    }

    private static DispatchHall readDispatch(ServerLevel level, JsonElement value) {
        var coords = value.getAsJsonArray();
        if (coords.size() != 3) throw new IllegalArgumentException("Expected three dispatch board coordinates");
        int x = coords.get(0).getAsBigDecimal().intValueExact();
        int y = coords.get(1).getAsBigDecimal().intValueExact();
        int z = coords.get(2).getAsBigDecimal().intValueExact();
        if (Math.abs((long) x) > 29_999_900 || Math.abs((long) z) > 29_999_900
                || level.isOutsideBuildHeight(y)) {
            throw new IllegalArgumentException("The dispatch mount is outside Overworld build bounds");
        }
        return new DispatchHall(new BlockPos(x, y, z));
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezsilo").requires(this::authorized)
                .then(Commands.literal("status").executes(context -> {
                    if (cells.isEmpty()) return fail(context.getSource(), "Нет настроенных ячеек.");
                    for (var cell : cells.values()) announce(context.getSource(), cell.status());
                    return cells.size();
                }))
                .then(Commands.literal("request").then(Commands.argument("cell", StringArgumentType.word())
                        .executes(context -> operate(context.getSource(), StringArgumentType.getString(context, "cell"), 4))))
                .then(Commands.literal("hatch").then(Commands.argument("cell", StringArgumentType.word())
                        .executes(context -> operate(context.getSource(), StringArgumentType.getString(context, "cell"), 0))))
                .then(Commands.literal("lift").then(Commands.argument("cell", StringArgumentType.word())
                        .then(Commands.argument("floor", IntegerArgumentType.integer(0, 2))
                                .executes(context -> operate(context.getSource(), StringArgumentType.getString(context, "cell"),
                                        IntegerArgumentType.getInteger(context, "floor") + 1))))));
    }

    private void usePanel(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() != level || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        var at = event.getPos();
        var block = level.getBlockState(at);
        if (!block.is(Blocks.LEVER) && !block.is(BlockTags.BUTTONS)) return;
        for (var cell : cells.values()) {
            var first = cell.offset.offset(CONTROLS);
            int control = at.getZ() - first.getZ();
            if (control < 0 || control > 4 || at.getX() != first.getX() || at.getY() != first.getY()) continue;
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            if (player.canInteractWithBlock(at, 0) && level.mayInteract(player, at)) {
                operate(player.createCommandSourceStack(), cell.id, control);
            }
            return;
        }
    }

    private int operate(CommandSourceStack source, String id, int control) {
        if (source.getLevel() != level || !authorized(source)) return fail(source, "Управление доступно владельцу.");
        var cell = cells.get(id.toUpperCase(java.util.Locale.ROOT));
        if (cell == null || !cell.initialized || !cell.available(level)) {
            return fail(source, "Ячейка недоступна.");
        }
        boolean accepted = switch (control) {
            case 0 -> cell.mechanics.requestHatch(cell.mechanics.hatchProgress() < .5);
            case 4 -> cell.supply.request();
            default -> cell.mechanics.requestLift(control - 1);
        };
        if (!accepted) return fail(source, "Операция недоступна. " + cell.status());
        return announce(source, cell.status());
    }

    private boolean authorized(CommandSourceStack source) {
        return source.hasPermission(4) || source.getEntity() instanceof ServerPlayer player && player.getUUID().equals(owner);
    }

    private static int announce(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String line) {
        source.sendFailure(Component.literal(line));
        return 0;
    }

    private static final class Cell {
        final String id;
        final BlockPos offset;
        final CellMechanics mechanics;
        final CellSupply supply;
        final CellPanel panel;
        final List<ChunkPos> chunks;
        final boolean eastRecess;
        boolean initialized;
        boolean fault;

        Cell(ServerLevel level, String id, BlockPos offset, BlockPos network, boolean eastRecess) {
            this.id = id;
            this.offset = offset;
            this.eastRecess = eastRecess;
            String stableId = id + "_" + Long.toUnsignedString(offset.asLong(), 36);
            mechanics = new CellMechanics(level, stableId, offset);
            supply = new CellSupply(level, stableId, offset.offset(PAD), network);
            panel = new CellPanel(id, offset.offset(CONTROLS).south(2).above());
            chunks = ChunkPos.rangeClosed(new ChunkPos(offset.offset(-20, 0, -8)),
                    new ChunkPos(offset.offset(14, 0, 4))).toList();
        }

        boolean available(ServerLevel level) {
            if (fault) return false;
            for (var chunk : chunks) {
                if (!level.areEntitiesLoaded(chunk.toLong())) return false;
            }
            return true;
        }

        boolean transferAllowed() {
            return !mechanics.hatchBlocked() && !mechanics.liftBlocked()
                    && mechanics.hatchProgress() == 0 && mechanics.hatchSolid() && mechanics.liftSolid();
        }

        String hatch() {
            if (mechanics.hatchBlocked()) return "Препятствие";
            if (mechanics.hatchMoving()) return Math.round(100 * mechanics.hatchProgress()) + "%";
            return mechanics.hatchProgress() > .5 ? "Открыта" : "Закрыта";
        }

        String lift() {
            if (mechanics.liftBlocked()) return "Препятствие";
            if (mechanics.liftMoving()) return "В движении";
            return "Этаж " + (mechanics.liftFloor() - 2);
        }

        DispatchHall.Status dispatchStatus(ServerLevel level) {
            if (fault) return DispatchHall.Status.unavailable("Аварийная остановка", true);
            if (!available(level)) return DispatchHall.Status.unavailable("Чанки ячейки выгружены", false);
            if (!initialized) return DispatchHall.Status.unavailable("Ожидает площадку NTM", false);
            return DispatchHall.Status.live(hatch(), lift(), supply.status());
        }

        String status() {
            if (fault) return "Ячейка " + id + " · Требуется обслуживание";
            if (!initialized) return "Ячейка " + id + " · Ожидает загрузки";
            return "Ячейка " + id + " · Крышка " + hatch() + " · " + lift() + " · " + supply.status();
        }
    }
}
