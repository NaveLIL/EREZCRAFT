package pro.erez.portmarket;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

final class PortMarketCatalogMerchants {
    private static final String VENDOR_TAG = "erez_port_market_catalog_vendor";
    private static final String SIGN_HINT = "ПКМ по торговцу";

    private record Vendor(String id, String name, String signLabel, VillagerProfession profession, int x, int z) {
        BlockPos post(BlockPos origin) {
            return origin.offset(x, 0, z);
        }

        float yaw() {
            return x < 0 ? -90 : 90;
        }

        UUID uuid(BlockPos post) {
            return UUID.nameUUIDFromBytes((VENDOR_TAG + ":" + id + ":" + post.asLong())
                    .getBytes(StandardCharsets.UTF_8));
        }

        BlockPos sign(BlockPos post) {
            return post.offset(x < 0 ? -1 : 1, 0, -1);
        }
    }

    private static final List<Vendor> VENDORS = List.of(
            new Vendor("provisions", "Ноа", "Ферма", VillagerProfession.FARMER, -13, -9),
            new Vendor("architecture", "Яэль", "Отделка", VillagerProfession.MASON, -13, -1),
            new Vendor("mechanisms", "Итай", "Механизмы", VillagerProfession.TOOLSMITH, -13, 2),
            new Vendor("storage", "Эйтан", "МЭ и склады", VillagerProfession.CARTOGRAPHER, -13, 9),
            new Vendor("factory", "Лиор", "Завод", VillagerProfession.ARMORER, 13, -9),
            new Vendor("engineering", "Амир", "Инженерия", VillagerProfession.WEAPONSMITH, 13, -1),
            new Vendor("arcana", "Тамар", "Аркана", VillagerProfession.CLERIC, 13, 2),
            new Vendor("expedition", "Михаль", "Экспедиции", VillagerProfession.FISHERMAN, 13, 9));

    private record Installation(Vendor vendor, BlockPos post, Villager villager, boolean fresh) {}

    private PortMarketCatalogMerchants() {}

    static int install(CommandSourceStack source) {
        var server = source.getServer();
        var origin = origin(server);
        if (origin == null) return fail(source, "Сначала открой портовый рынок.");
        var world = server.overworld();
        List<Installation> stations = new ArrayList<>();
        for (var vendor : VENDORS) {
            var post = vendor.post(origin);
            if (!world.hasChunkAt(post) || !world.areEntitiesLoaded(ChunkPos.asLong(post))) {
                return fail(source, "Подойди к торговому двору, чтобы загрузить места для торговцев.");
            }
            var existing = world.getEntity(vendor.uuid(post));
            if (existing != null && (!(existing instanceof Villager villager) || !claimedBy(villager, vendor, post))) {
                return fail(source, "Место торговца уже занято другой сущностью.");
            }
            if (!world.isEmptyBlock(post) || !world.isEmptyBlock(post.above())
                    || !world.getBlockState(post.below()).isFaceSturdy(world, post.below(), Direction.UP)
                    || !world.getEntities(existing, new AABB(post).expandTowards(0, 1, 0),
                            entity -> entity.isAlive() && !entity.isSpectator()).isEmpty()) {
                return fail(source, "Освободи место у прилавка «" + vendor.signLabel() + "» на " + post.toShortString() + ".");
            }
            var villager = existing instanceof Villager present ? present : EntityType.VILLAGER.create(world);
            if (villager == null) return fail(source, "Не удалось подготовить торговца.");
            stations.add(new Installation(vendor, post, villager, existing == null));
        }

        List<Villager> spawned = new ArrayList<>();
        for (var station : stations) {
            if (!station.fresh()) continue;
            var villager = station.villager();
            villager.setUUID(station.vendor().uuid(station.post()));
            villager.getPersistentData().putString(VENDOR_TAG, station.vendor().id());
            prepare(station);
            if (!world.addFreshEntity(villager)) {
                spawned.forEach(Villager::discard);
                return fail(source, "Не удалось поставить торговцев. Проверь места в торговом дворе.");
            }
            spawned.add(villager);
        }
        stations.stream().filter(station -> !station.fresh()).forEach(PortMarketCatalogMerchants::prepare);
        for (var station : stations) addSign(world, station.vendor(), station.post());
        source.sendSuccess(() -> Component.literal("Торговцы портового каталога расставлены. ПКМ открывает ассортимент."), false);
        return stations.size();
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
        return 0;
    }

    private static void prepare(Installation station) {
        var vendor = station.vendor();
        PortMarketMerchants.prepareVillager(station.villager(), vendor.profession(),
                Component.literal(displayName(vendor.id())), station.post(), vendor.yaw());
    }

    private static void addSign(ServerLevel level, Vendor vendor, BlockPos post) {
        var pos = vendor.sign(post);
        if (level.isEmptyBlock(pos)) {
            if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return;
            level.setBlock(pos, Blocks.SPRUCE_SIGN.defaultBlockState()
                    .setValue(StandingSignBlock.ROTATION, vendor.x() < 0 ? 12 : 4), Block.UPDATE_ALL);
        } else if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign) || !sign.isWaxed()
                || !SIGN_HINT.equals(sign.getFrontText().getMessage(2, false).getString())) {
            return;
        }
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            PortMarketMerchants.signText(level, sign, vendor.name(), vendor.signLabel(), SIGN_HINT, "");
        }
    }

    private static BlockPos origin(MinecraftServer server) {
        var market = PortSitesSavedData.get(server);
        return market.built ? market.origin : null;
    }

    private static Vendor vendor(String id) {
        for (var vendor : VENDORS) {
            if (vendor.id().equals(id)) return vendor;
        }
        return null;
    }

    static String displayName(String id) {
        return vendor(id).name() + " · " + PortMarketCatalogData.vendor(id).name();
    }

    private static boolean claimedBy(Villager villager, Vendor vendor, BlockPos post) {
        return vendor.id().equals(villager.getPersistentData().getString(VENDOR_TAG))
                && vendor.uuid(post).equals(villager.getUUID());
    }

    private static boolean canReach(ServerPlayer player, Villager villager) {
        return !player.isSpectator() && villager.isAlive() && villager.level() == player.serverLevel()
                && player.canInteractWithEntity(villager, 0) && player.hasLineOfSight(villager);
    }

    static BlockPos position(MinecraftServer server, String vendorId) {
        var vendor = vendor(vendorId);
        var origin = origin(server);
        return vendor == null || origin == null ? null : vendor.post(origin);
    }

    static boolean nearby(ServerPlayer player, String vendorId) {
        var level = player.serverLevel();
        if (level != player.server.overworld() || !PortSites.canUseMarket(player)) return false;
        var vendor = vendor(vendorId);
        var origin = origin(player.server);
        if (vendor == null || origin == null) return false;
        var post = vendor.post(origin);
        return level.hasChunkAt(post) && level.getEntity(vendor.uuid(post)) instanceof Villager villager
                && villager.blockPosition().equals(post) && claimedBy(villager, vendor, post) && canReach(player, villager);
    }

    static void keepAtPost(Villager villager, ServerLevel level) {
        var vendor = vendor(villager.getPersistentData().getString(VENDOR_TAG));
        if (vendor == null || level != level.getServer().overworld()) return;
        var origin = origin(level.getServer());
        if (origin == null) return;
        var post = vendor.post(origin);
        var position = Vec3.atBottomCenterOf(post);
        if ((villager.position().distanceToSqr(position) > 0.0001 || villager.getYRot() != vendor.yaw())
                && claimedBy(villager, vendor, post)) {
            PortMarketMerchants.anchor(villager, position, vendor.yaw());
        }
    }

    static void trade(PlayerInteractEvent.EntityInteract event, ServerPlayer player, Villager villager) {
        var vendor = vendor(villager.getPersistentData().getString(VENDOR_TAG));
        if (vendor == null || player.serverLevel() != player.server.overworld()) return;
        var origin = origin(player.server);
        if (origin == null) return;
        var post = vendor.post(origin);
        if (!claimedBy(villager, vendor, post)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() == InteractionHand.MAIN_HAND && villager.blockPosition().equals(post) && canReach(player, villager)) {
            PortMarketCatalog.show(player, vendor.id());
        }
    }
}
