package pro.erez.portmarket;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class PortSites {
    private static final String PLAZA = "plaza";
    static final String MARKET_CLOSED = "Рынок пока закрыт.";
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{1,23}");
    private static final Set<Block> PAVING = Set.of(Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE,
            Blocks.DEEPSLATE_TILES, Blocks.SMOOTH_STONE, Blocks.COBBLESTONE, Blocks.BRICKS,
            Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, Blocks.STONE);
    private static final TicketType<UUID> WARP_TICKET = TicketType.create("erez_port_warp", UUID::compareTo, 120);
    private static final Map<MinecraftServer, Runtime> RUNTIME = new WeakHashMap<>();
    private static final int MAX_PENDING_WARPS = 8;
    private static final int WARP_COOLDOWN = 100;
    private static final int MAX_SHOP_DISTANCE = 8_192;

    public record Destination(String id, String name, String ownerName, BlockPos pos, String description) {}

    private record Pending(String id, BlockPos expected, Vec3 start, List<ChunkPos> chunks, long deadline) {}

    private static final class Runtime {
        final Map<UUID, Pending> pending = new HashMap<>();
        final Map<UUID, Long> cooldowns = new HashMap<>();
        Work work;
    }

    private static final class Work {
        final PortSitesPlaza plaza;
        final List<Map.Entry<BlockPos, BlockState>> cells;
        int cursor;
        String status = "";

        Work(BlockPos origin) {
            plaza = new PortSitesPlaza(origin);
            cells = plaza.placements();
        }
    }

    private PortSites() {}

    static boolean validId(String id) {
        return ID.matcher(id).matches() && !id.equals(PLAZA) && !id.equals("spawn");
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("spawn").executes(context -> travel(context.getSource().getPlayerOrException(), PLAZA) ? 1 : 0));
        dispatcher.register(literal("warp")
                .executes(context -> list(context.getSource().getPlayerOrException()))
                .then(argument("id", StringArgumentType.word())
                        .suggests((context, suggestions) -> {
                            var player = context.getSource().getPlayer();
                            return SharedSuggestionProvider.suggest(player == null ? List.of()
                                    : destinations(player).stream().map(Destination::id).toList(), suggestions);
                        })
                        .executes(context -> travel(context.getSource().getPlayerOrException(), getString(context, "id")) ? 1 : 0)));
        dispatcher.register(literal("portwarp")
                .then(literal("publish").then(argument("id", StringArgumentType.word())
                        .then(argument("name", StringArgumentType.greedyString()).executes(context ->
                                publish(context.getSource().getPlayerOrException(), getString(context, "id"), getString(context, "name"))))))
                .then(literal("describe").then(argument("id", StringArgumentType.word())
                        .then(argument("description", StringArgumentType.greedyString()).executes(context ->
                                describe(context.getSource().getPlayerOrException(), getString(context, "id"), getString(context, "description"))))))
                .then(literal("close").then(argument("id", StringArgumentType.word()).executes(context ->
                        close(context.getSource().getPlayerOrException(), getString(context, "id"))))));
        dispatcher.register(literal("portmarketadmin").requires(source -> source.hasPermission(4))
                .then(literal("plaza")
                        .then(literal("check").executes(context -> build(context.getSource(), false, false)))
                        .then(literal("build").executes(context -> build(context.getSource(), true, false)))
                        .then(literal("preview").executes(context -> build(context.getSource(), true, true)))
                        .then(literal("open").executes(context -> openPreview(context.getSource())))
                        .then(literal("status").executes(context -> status(context.getSource())))
                        .then(literal("setspawn").executes(context -> setSpawn(context.getSource()))))
                .then(literal("merchants").executes(context -> PortMarketMerchants.install(context.getSource())))
                .then(PortMarketCatalog.adminCommands())
                .then(literal("booth").then(argument("number", IntegerArgumentType.integer(1, 2))
                        .then(argument("owner", EntityArgument.player()).executes(context ->
                                assign(context.getSource(), IntegerArgumentType.getInteger(context, "number"),
                                        EntityArgument.getPlayer(context, "owner")))))));
    }

    public static Optional<BlockPos> plaza(MinecraftServer server) {
        PortSitesSavedData data = PortSitesSavedData.get(server);
        return data.built && data.origin != null && !data.previewOnly
                ? Optional.of(PortSitesPlaza.arrival(data.origin)) : Optional.empty();
    }

    static boolean canUseMarket(ServerPlayer player) {
        var data = PortSitesSavedData.get(player.server);
        return data.built && (!data.previewOnly || player.hasPermissions(4));
    }

    public static Optional<BlockPos> booth(MinecraftServer server, int number) {
        PortSitesSavedData data = PortSitesSavedData.get(server);
        return data.built && data.origin != null && number >= 1 && number <= 2
                ? Optional.of(PortSitesPlaza.stall(data.origin, number)) : Optional.empty();
    }

    public static boolean nearPlaza(ServerPlayer player) {
        PortSitesSavedData data = PortSitesSavedData.get(player.server);
        return player.level().dimension() == Level.OVERWORLD && canUseMarket(player) && data.origin != null
                && PortSitesPlaza.contains(data.origin, player.blockPosition());
    }

    static boolean isBoard(ServerPlayer player, BlockPos pos) {
        if (player.serverLevel().dimension() != Level.OVERWORLD) return false;
        var data = PortSitesSavedData.get(player.server);
        return canUseMarket(player) && data.origin != null && data.origin.offset(-1, 0, -6).equals(pos)
                && player.serverLevel().getBlockEntity(pos) instanceof SignBlockEntity sign && sign.isWaxed();
    }

    public static List<Destination> destinations(ServerPlayer player) {
        PortSitesSavedData data = PortSitesSavedData.get(player.server);
        List<Destination> result = new ArrayList<>();
        plaza(player.server).ifPresent(pos -> result.add(new Destination(PLAZA, "Портовый рынок",
                "EREZCRAFT", pos, "Заказы и торговые лавки")));
        ServerLevel world = player.server.overworld();
        for (var shop : data.shops.values()) {
            if (!stillPublic(world, data, shop)) continue;
            var online = player.server.getPlayerList().getPlayer(shop.owner());
            String ownerName = online == null ? shop.ownerName() : online.getGameProfile().getName();
            result.add(new Destination(shop.id(), shop.name(), ownerName, shop.pos(), shop.description()));
        }
        return List.copyOf(result);
    }

    public static boolean travel(ServerPlayer player, String id) {
        if (!canTravel(player)) {
            return notify(player, "Для варпа встаньте на сушу в обычном мире и покиньте транспорт.");
        }
        if (!PLAZA.equals(id) && !validId(id)) return notify(player, "Торговая точка недоступна.");
        ServerLevel world = player.server.overworld();
        BlockPos target = target(world, id);
        if (target == null) return notify(player, "Торговая точка недоступна.");
        Runtime runtime = runtime(player.server);
        UUID playerId = player.getUUID();
        if (runtime.cooldowns.getOrDefault(playerId, 0L) > world.getGameTime()) {
            return notify(player, "Следующий переход через несколько секунд.");
        }
        if (runtime.pending.containsKey(playerId)) return notify(player, "Переход уже подготавливается.");
        if (padChunks(target).stream().allMatch(chunk -> loaded(world, chunk))) return arrive(player, world, target, runtime);
        if (runtime.pending.size() >= MAX_PENDING_WARPS) return notify(player, "Переход занят. Попробуйте через несколько секунд.");
        List<ChunkPos> chunks = padChunks(target);
        runtime.pending.put(playerId, new Pending(id, target, player.position(), chunks, world.getGameTime() + 100));
        for (ChunkPos chunk : chunks) world.getChunkSource().addRegionTicket(WARP_TICKET, chunk, 0, playerId);
        player.sendSystemMessage(Component.literal("Подготавливаем площадку. Останьтесь на месте."));
        return true;
    }

    private static boolean arrive(ServerPlayer player, ServerLevel world, BlockPos pos, Runtime runtime) {
        if (!safePad(world, pos)) return notify(player, "Площадка прибытия перекрыта. Переход отменён.");
        if (!player.teleportTo(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, Set.of(), 180, 0)) {
            return notify(player, "Переход не удался.");
        }
        player.resetFallDistance();
        runtime.cooldowns.put(player.getUUID(), world.getGameTime() + WARP_COOLDOWN);
        return true;
    }

    private static boolean canTravel(ServerPlayer player) {
        return player.level().dimension() == Level.OVERWORLD && player.isAlive() && !player.isSpectator()
                && !player.isPassenger() && !player.isSleeping() && player.onGround() && !player.isInWaterOrBubble()
                && !player.isInLava() && !player.isFallFlying();
    }

    private static BlockPos target(ServerLevel world, String id) {
        PortSitesSavedData data = PortSitesSavedData.get(world.getServer());
        if (PLAZA.equals(id)) return plaza(world.getServer()).orElse(null);
        var shop = data.shops.get(id);
        return shop != null && stillPublic(world, data, shop) ? shop.pos() : null;
    }

    private static boolean stillPublic(ServerLevel world, PortSitesSavedData data, PortSitesSavedData.Shop shop) {
        if (data.origin == null || !data.built || data.previewOnly || !withinMarketArea(data.origin, shop.pos())) return false;
        if (shop.booth() > 0) {
            return shop.owner().equals(data.booths.get(shop.booth()))
                    && shop.pos().equals(PortSitesPlaza.stallArrival(data.origin, shop.booth()));
        }
        return !PortSitesPlaza.contains(data.origin, shop.pos()) && ownsPad(world, shop.pos(), shop.owner());
    }

    private static boolean ownsPad(ServerLevel world, BlockPos pos, UUID owner) {
        return claimsLoaded() && PortSitesClaims.owns(world, padChunks(pos), owner);
    }

    private static boolean withinMarketArea(BlockPos origin, BlockPos pos) {
        return Math.abs((long) pos.getX() - origin.getX()) <= MAX_SHOP_DISTANCE
                && Math.abs((long) pos.getZ() - origin.getZ()) <= MAX_SHOP_DISTANCE;
    }

    private static boolean safePad(ServerLevel world, BlockPos center) {
        if (world.isOutsideBuildHeight(center.below()) || world.isOutsideBuildHeight(center.above())) return false;
        if (padChunks(center).stream().anyMatch(chunk -> !loaded(world, chunk))) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos pos = center.offset(dx, 0, dz);
                if (!world.getWorldBorder().isWithinBounds(pos) || !PAVING.contains(world.getBlockState(pos.below()).getBlock())
                        || !world.getBlockState(pos).isAir() || !world.getBlockState(pos.above()).isAir()) return false;
            }
        }
        return true;
    }

    private static List<ChunkPos> padChunks(BlockPos center) {
        List<ChunkPos> chunks = new ArrayList<>(4);
        for (int z = (center.getZ() - 1) >> 4; z <= (center.getZ() + 1) >> 4; z++) {
            for (int x = (center.getX() - 1) >> 4; x <= (center.getX() + 1) >> 4; x++) {
                chunks.add(new ChunkPos(x, z));
            }
        }
        return chunks;
    }

    private static boolean loaded(ServerLevel world, ChunkPos chunk) {
        return world.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    private static int list(ServerPlayer player) {
        var destinations = destinations(player);
        if (destinations.isEmpty()) return reject(player, "Портовый рынок ещё строится.");
        player.sendSystemMessage(Component.literal("Торговые точки"));
        for (Destination site : destinations) {
            player.sendSystemMessage(Component.literal(site.name() + " · " + site.ownerName())
                    .append(site.description().isBlank() ? Component.empty() : Component.literal(" · " + site.description()))
                    .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/warp " + site.id()))));
        }
        return destinations.size();
    }

    private static int publish(ServerPlayer owner, String id, String name) {
        name = name.strip();
        if (!validId(id) || !validText(name, 42)) {
            return reject(owner, "Укажите код латиницей длиной 2–24 символа и название до 42 символов.");
        }
        MinecraftServer server = owner.server;
        ServerLevel world = server.overworld();
        PortSitesSavedData data = PortSitesSavedData.get(server);
        if (owner.serverLevel() != world || data.origin == null || !data.built || data.previewOnly) {
            return reject(owner, "Публикация доступна после открытия рынка в обычном мире.");
        }
        var existing = data.shops.get(id);
        if (existing != null && !existing.owner().equals(owner.getUUID())) {
            return reject(owner, "Этот код торговой точки уже занят.");
        }
        if (existing == null && (data.shops.size() >= PortSitesSavedData.MAX_SHOPS
                || data.shops.values().stream().filter(shop -> shop.owner().equals(owner.getUUID())).count() >= 3)) {
            return reject(owner, "Каталог заполнен или у вас уже есть три торговые точки.");
        }
        BlockPos pad = owner.blockPosition();
        int stall = 0;
        for (int i = 1; i <= 2; i++) {
            BlockPos arrival = PortSitesPlaza.stallArrival(data.origin, i);
            if (pad.distSqr(arrival) <= 4 && owner.getUUID().equals(data.booths.get(i))) {
                pad = arrival;
                stall = i;
                break;
            }
        }
        if (!withinMarketArea(data.origin, pad) || stall == 0 && (PortSitesPlaza.contains(data.origin, pad)
                || !ownsPad(world, pad, owner.getUUID()))) {
            return reject(owner, "Встаньте у своей лавки или в собственном привате в пределах 8192 блоков от рынка.");
        }
        if (!safePad(world, pad)) {
            return reject(owner, "Нужна ровная площадка 3×3 из каменных кирпичей, гладкого камня или полированного андезита и два блока воздуха над ней.");
        }
        String description = existing == null ? "" : existing.description();
        data.shops.put(id, new PortSitesSavedData.Shop(id, name, description, owner.getUUID(),
                owner.getGameProfile().getName(), pad, stall));
        data.setDirty();
        owner.sendSystemMessage(Component.literal("Точка открыта для всех · /warp " + id));
        return 1;
    }

    private static int describe(ServerPlayer owner, String id, String description) {
        PortSitesSavedData data = PortSitesSavedData.get(owner.server);
        var shop = data.shops.get(id);
        if (shop == null || !shop.owner().equals(owner.getUUID())) return reject(owner, "Торговая точка вам не принадлежит.");
        description = description.strip();
        if (!validText(description, 80)) return reject(owner, "Укажите товары или часы работы, до 80 символов.");
        data.shops.put(id, new PortSitesSavedData.Shop(id, shop.name(), description, shop.owner(), shop.ownerName(),
                shop.pos(), shop.booth()));
        data.setDirty();
        owner.sendSystemMessage(Component.literal("Описание обновлено."));
        return 1;
    }

    private static boolean validText(String text, int max) {
        return !text.isBlank() && text.length() <= max
                && text.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == '§');
    }

    private static int close(ServerPlayer owner, String id) {
        PortSitesSavedData data = PortSitesSavedData.get(owner.server);
        var shop = data.shops.get(id);
        if (shop == null || !shop.owner().equals(owner.getUUID()) && !owner.hasPermissions(4)) {
            return reject(owner, "Торговая точка вам не принадлежит.");
        }
        data.shops.remove(id);
        data.setDirty();
        owner.sendSystemMessage(Component.literal("Точка закрыта."));
        return 1;
    }

    private static boolean notify(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message));
        return false;
    }

    private static int reject(ServerPlayer player, String message) {
        notify(player, message);
        return 0;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static boolean claimsLoaded() {
        return ModList.get().isLoaded("openpartiesandclaims");
    }

    private static Runtime runtime(MinecraftServer server) {
        return RUNTIME.computeIfAbsent(server, ignored -> new Runtime());
    }

    private static int build(CommandSourceStack source, boolean confirm, boolean previewOnly) {
        var data = PortSitesSavedData.get(source.getServer());
        if (data.origin != null) return status(source);
        ServerLevel world = source.getLevel();
        if (world.dimension() != Level.OVERWORLD) return fail(source, "Рынок размещается в обычном мире.");
        BlockPos origin = BlockPos.containing(source.getPosition());
        // Check the entire public square, including open space between stalls and approach lanes.
        for (int z = PortSitesPlaza.MIN_Z; z <= PortSitesPlaza.MAX_Z; z++) {
            for (int x = PortSitesPlaza.MIN_X; x <= PortSitesPlaza.MAX_X; x++) {
                BlockPos floor = origin.offset(x, -1, z);
                if (!loaded(world, new ChunkPos(floor)) || world.isOutsideBuildHeight(floor)
                        || world.isOutsideBuildHeight(floor.above(6)) || !world.getWorldBorder().isWithinBounds(floor)
                        || claimsLoaded() && PortSitesClaims.isClaimed(world, floor) || world.getBlockEntity(floor) != null
                        || !PortSitesPlaza.replaceableFloor(world.getBlockState(floor))) {
                    return fail(source, "Нужна свободная ровная площадка 29×23. Проверьте блок " + floor.toShortString());
                }
                for (int y = 1; y <= 5; y++) {
                    BlockPos above = floor.above(y);
                    if (!world.getBlockState(above).isAir()) {
                        return fail(source, "Площадка занята у " + above.toShortString());
                    }
                }
            }
        }
        if (confirm) {
            data.origin = origin;
            data.previewOnly = previewOnly;
            data.setDirty();
            runtime(source.getServer()).work = new Work(origin);
        }
        source.sendSuccess(() -> Component.literal((confirm ? "Работы начаты. Центр рынка " : "Площадка подходит. Центр рынка ")
                + origin.toShortString()), false);
        return 1;
    }

    private static int status(CommandSourceStack source) {
        var data = PortSitesSavedData.get(source.getServer());
        if (data.origin == null) return fail(source, "У рынка ещё нет площадки.");
        var work = runtime(source.getServer()).work;
        String label = data.built ? "Рынок готов" : work == null ? "Строительство ждёт загрузки площадки"
                : "Строительство " + work.cursor + "/" + work.cells.size() + " " + work.status;
        source.sendSuccess(() -> Component.literal(label + (data.previewOnly ? " · закрыт для игроков" : "")
                + " · " + data.origin.toShortString()), false);
        return 1;
    }

    private static int openPreview(CommandSourceStack source) {
        var data = PortSitesSavedData.get(source.getServer());
        if (!data.built || !data.previewOnly || data.origin == null) return status(source);
        var world = source.getServer().overworld();
        if (!safePad(world, PortSitesPlaza.arrival(data.origin))) {
            return fail(source, "Освободи и загрузи площадку прибытия перед открытием рынка.");
        }
        data.previewOnly = false;
        data.setDirty();
        return status(source);
    }

    private static int setSpawn(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        BlockPos arrival = plaza(server).orElse(null);
        ServerLevel world = server.overworld();
        if (arrival == null || !safePad(world, arrival)) return fail(source, "Площадка рынка ещё не готова.");
        // A random spread can spawn newcomers on the market roofs or behind the signs.
        world.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
        world.setDefaultSpawnPos(arrival, 180);
        source.sendSuccess(() -> Component.literal("Точка входа в обычный мир установлена у рынка."), true);
        return 1;
    }

    private static int assign(CommandSourceStack source, int number, ServerPlayer owner) {
        var data = PortSitesSavedData.get(source.getServer());
        if (!data.built) return fail(source, "Рынок ещё строится.");
        UUID previous = data.booths.putIfAbsent(number, owner.getUUID());
        if (previous != null && !previous.equals(owner.getUUID())) {
            return fail(source, "Лавка уже занята. Её товары и торговый автомат остаются у текущего хозяина.");
        }
        data.setDirty();
        BlockPos arrival = PortSitesPlaza.stallArrival(data.origin, number);
        source.sendSuccess(() -> Component.literal("Лавка №" + number + " · " + owner.getGameProfile().getName()
                + " · площадка у " + arrival.toShortString()), false);
        owner.sendSystemMessage(Component.literal("Вам выделена лавка №" + number + ". Для публикации встаньте у входа "
                + arrival.toShortString() + " и введите /portwarp publish <код> <название>"));
        return 1;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (claimsLoaded()) PortSitesClaims.protectMarket(event.getServer());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel world = server.overworld();
        var data = PortSitesSavedData.get(server);
        Runtime runtime = RUNTIME.get(server);
        if (data.origin != null && !data.built) tickWork(world, data, runtime(server));
        if (runtime != null && !runtime.pending.isEmpty()) tickWarp(world, runtime);
        if (runtime != null && world.getGameTime() % 40 == 0) runtime.cooldowns.values().removeIf(tick -> tick <= world.getGameTime());
    }

    private static void tickWork(ServerLevel world, PortSitesSavedData data, Runtime runtime) {
        if (runtime.work == null) runtime.work = new Work(data.origin);
        Work work = runtime.work;
        work.status = "";
        int stop = Math.min(work.cursor + PortSitesPlaza.BATCH, work.cells.size());
        for (; work.cursor < stop; work.cursor++) {
            var cell = work.cells.get(work.cursor);
            BlockPos pos = cell.getKey();
            if (!loaded(world, new ChunkPos(pos))) {
                work.status = "ожидание чанка " + pos.toShortString();
                return;
            }
            BlockState current = world.getBlockState(pos);
            if (current.is(cell.getValue().getBlock())) continue;
            boolean floor = pos.getY() == data.origin.getY() - 1;
            if (world.getBlockEntity(pos) != null || (floor ? !PortSitesPlaza.replaceableFloor(current) : !current.isAir())
                    || claimsLoaded() && PortSitesClaims.isClaimed(world, pos)) {
                work.status = "препятствие у " + pos.toShortString();
                return;
            }
            if (!floor && !world.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
                work.status = "площадка занята у " + pos.toShortString();
                return;
            }
            if (!world.setBlock(pos, cell.getValue(), Block.UPDATE_ALL)) {
                work.status = "ожидание установки блока у " + pos.toShortString();
                return;
            }
        }
        if (work.cursor == work.cells.size()) {
            if (!work.plaza.writeSigns(world)) {
                work.status = "ожидание табличек";
                return;
            }
            data.built = true;
            data.setDirty();
            runtime.work = null;
        }
    }

    private static void tickWarp(ServerLevel world, Runtime runtime) {
        var requests = runtime.pending.entrySet().iterator();
        while (requests.hasNext()) {
            var item = requests.next();
            UUID id = item.getKey();
            Pending pending = item.getValue();
            ServerPlayer player = world.getServer().getPlayerList().getPlayer(id);
            if (player != null && canTravel(player) && player.position().distanceToSqr(pending.start()) <= 4
                    && world.getGameTime() < pending.deadline()) {
                if (pending.chunks().stream().anyMatch(chunk -> !loaded(world, chunk))) continue;
                BlockPos actual = target(world, pending.id());
                if (pending.expected().equals(actual)) arrive(player, world, actual, runtime);
                else notify(player, "Владелец изменил точку. Переход отменён.");
            } else if (player != null) notify(player, "Переход отменён. Встаньте на суше и попробуйте ещё раз.");
            requests.remove();
            release(world, id, pending);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Runtime runtime = RUNTIME.get(player.server);
        if (runtime == null) return;
        Pending pending = runtime.pending.remove(player.getUUID());
        if (pending != null) release(player.server.overworld(), player.getUUID(), pending);
    }

    private static void release(ServerLevel world, UUID id, Pending pending) {
        for (ChunkPos chunk : pending.chunks()) world.getChunkSource().removeRegionTicket(WARP_TICKET, chunk, 0, id);
    }

    @SubscribeEvent
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel world && locked(world, event.getPos(), event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel world)) return;
        var player = event.getEntity() instanceof ServerPlayer actor ? actor : null;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> locked(world, snapshot.getPos(), player))
                || locked(world, event.getPos(), player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel world) || !(event.getEntity() instanceof ServerPlayer player)) return;
        var site = PortSitesSavedData.get(player.server);
        if (site.previewOnly && !canUseMarket(player) && site.origin != null && world.dimension() == Level.OVERWORLD
                && PortSitesPlaza.contains(site.origin, event.getPos())) {
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                player.displayClientMessage(Component.literal(MARKET_CLOSED), true);
            }
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        } else if (event.getHand() == InteractionHand.MAIN_HAND && isBoard(player, event.getPos())) {
            PortMarket.show(player, true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        } else if (event.getItemStack().getItem() instanceof BucketItem
                && (locked(world, event.getPos(), player) || locked(world, event.getPos().relative(event.getFace()), player))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        BlockPos origin = PortSitesSavedData.get(world.getServer()).origin;
        if (origin == null) return;
        int x = event.getPos().getX() - origin.getX();
        int z = event.getPos().getZ() - origin.getZ();
        if (x < PortSitesPlaza.MIN_X - 13 || x > PortSitesPlaza.MAX_X + 13
                || z < PortSitesPlaza.MIN_Z - 13 || z > PortSitesPlaza.MAX_Z + 13) return;
        if (PortSitesPlaza.contains(origin, event.getPos()) || PortSitesPlaza.contains(origin, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var moved = event.getStructureHelper();
        if (moved != null && moved.resolve() && (moved.getToDestroy().stream().anyMatch(pos -> PortSitesPlaza.contains(origin, pos))
                || moved.getToPush().stream().anyMatch(pos -> PortSitesPlaza.contains(origin, pos)
                || PortSitesPlaza.contains(origin, pos.relative(moved.getPushDirection()))))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel world && world.dimension() == Level.OVERWORLD) {
            BlockPos origin = PortSitesSavedData.get(world.getServer()).origin;
            if (origin != null) event.getAffectedBlocks().removeIf(pos -> PortSitesPlaza.contains(origin, pos));
        }
    }

    private static boolean locked(ServerLevel world, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        if (world.dimension() != Level.OVERWORLD || player != null && player.hasPermissions(4)) return false;
        var data = PortSitesSavedData.get(world.getServer());
        if (data.origin == null || !PortSitesPlaza.contains(data.origin, pos)) return false;
        int booth = PortSitesPlaza.stallInterior(data.origin, pos);
        return player == null || booth == 0 || !player.getUUID().equals(data.booths.get(booth));
    }
}
