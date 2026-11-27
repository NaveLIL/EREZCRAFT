package pro.erez.portmarket;

import io.github.lightman314.lightmanscurrency.common.blockentity.trader.ItemTraderBlockEntity;
import io.github.lightman314.lightmanscurrency.common.menus.validation.types.BlockEntityValidator;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

final class PortMarketMerchants {
    private static final String MERCHANT_BOOTH = "erez_port_market_merchant";

    private enum Merchant {
        PROVISIONS(1, "Шира", "Провизия", VillagerProfession.FARMER),
        SUPPLIES(2, "Даниэль", "Снабжение", VillagerProfession.TOOLSMITH);

        final int booth;
        final String name;
        final String shop;
        final VillagerProfession profession;

        Merchant(int booth, String name, String shop, VillagerProfession profession) {
            this.booth = booth;
            this.name = name;
            this.shop = shop;
            this.profession = profession;
        }

        UUID uuid(BlockPos counter) {
            return UUID.nameUUIDFromBytes((MERCHANT_BOOTH + ":" + booth + ":" + counter.asLong())
                    .getBytes(StandardCharsets.UTF_8));
        }
    }

    private PortMarketMerchants() {}

    static String defaultShopName(int booth) {
        return booth == Merchant.PROVISIONS.booth ? Merchant.PROVISIONS.shop : Merchant.SUPPLIES.shop;
    }

    static int install(CommandSourceStack source) {
        var server = source.getServer();
        var level = server.overworld();
        Map<Merchant, BlockPos> counters = new LinkedHashMap<>();
        Map<Merchant, Villager> villagers = new LinkedHashMap<>();
        for (var role : Merchant.values()) {
            BlockPos counter = PortSites.booth(server, role.booth).orElse(null);
            if (counter == null) return fail(source, "Сначала открой портовый рынок.");
            BlockPos post = counter.north();
            if (!level.hasChunkAt(post) || !level.areEntitiesLoaded(ChunkPos.asLong(post))) {
                return fail(source, "Подойди к лавкам, чтобы загрузить рынок.");
            }
            UUID id = role.uuid(counter);
            Entity existing = level.getEntity(id);
            if (existing != null && (!(existing instanceof Villager villager) || merchant(villager) != role)) {
                return fail(source, "Место торговца уже занято другой сущностью.");
            }
            if (!level.isEmptyBlock(post) || !level.isEmptyBlock(post.above())
                    || !level.getBlockState(post.below()).isFaceSturdy(level, post.below(), Direction.UP)) {
                return fail(source, "Освободи место за прилавком №" + role.booth + ".");
            }
            var space = new AABB(post).expandTowards(0, 1, 0);
            if (!level.getEntities(existing, space, entity -> entity.isAlive() && !entity.isSpectator()).isEmpty()) {
                return fail(source, "Освободи проход за прилавком №" + role.booth + ".");
            }
            Villager villager = existing instanceof Villager present ? present : EntityType.VILLAGER.create(level);
            if (villager == null) return fail(source, "Не удалось подготовить торговца.");
            counters.put(role, counter);
            villagers.put(role, villager);
        }

        List<Villager> added = new ArrayList<>();
        for (var entry : villagers.entrySet()) {
            Merchant role = entry.getKey();
            Villager villager = entry.getValue();
            BlockPos counter = counters.get(role);
            UUID id = role.uuid(counter);
            if (level.getEntity(id) != null) continue;
            villager.setUUID(id);
            villager.getPersistentData().putInt(MERCHANT_BOOTH, role.booth);
            prepare(villager, role, counter.north());
            if (!level.addFreshEntity(villager)) {
                added.forEach(Villager::discard);
                return fail(source, "Не удалось поставить торговцев. Проверь места у прилавков.");
            }
            added.add(villager);
        }
        for (var entry : villagers.entrySet()) {
            Merchant role = entry.getKey();
            BlockPos counter = counters.get(role);
            prepare(entry.getValue(), role, counter.north());
            boothSign(level, counter.offset(-3, 0, 2), role);
            updateLegacyShopName(level, counter, role);
        }
        entranceSign(level, counters.get(Merchant.PROVISIONS).offset(-5, 0, 9));
        source.sendSuccess(() -> Component.literal(Merchant.PROVISIONS.name + " и " + Merchant.SUPPLIES.name
                + " у прилавков. ПКМ открывает торговлю Lightman."), false);
        return villagers.size();
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static void prepare(Villager villager, Merchant role, BlockPos post) {
        prepareVillager(villager, role.profession, Component.literal(role.shop + " · " + role.name), post, 0);
    }

    static void prepareVillager(Villager villager, VillagerProfession profession, Component title, BlockPos post, float yaw) {
        villager.setVillagerData(villager.getVillagerData().setProfession(profession));
        villager.setCustomName(title);
        villager.setCustomNameVisible(true);
        villager.setPersistenceRequired();
        villager.setNoAi(true);
        villager.setNoGravity(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        anchor(villager, Vec3.atBottomCenterOf(post), yaw);
    }

    static void anchor(Villager villager, Vec3 position, float yaw) {
        villager.setDeltaMovement(Vec3.ZERO);
        villager.moveTo(position.x, position.y, position.z, yaw, 0);
        villager.setYBodyRot(yaw);
        villager.setYHeadRot(yaw);
    }

    private static void boothSign(ServerLevel level, BlockPos pos, Merchant role) {
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign && sign.isWaxed()) {
            signText(level, sign, role.shop, role.name, "ПКМ по торговцу", "Товары Lightman");
        }
    }

    private static void updateLegacyShopName(ServerLevel level, BlockPos counter, Merchant role) {
        if (!(level.getBlockEntity(counter) instanceof ItemTraderBlockEntity shelf)) return;
        var data = shelf.getTraderData();
        var oldDefault = role == Merchant.PROVISIONS ? Merchant.SUPPLIES.shop : Merchant.PROVISIONS.shop;
        if (data != null && oldDefault.equals(data.getCustomName())) {
            data.setCustomName(role.shop);
            shelf.setChanged();
        }
    }

    private static void entranceSign(ServerLevel level, BlockPos pos) {
        if (!level.isEmptyBlock(pos)
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return;
        level.setBlock(pos, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 4), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            signText(level, sign, "Рынок", "Провизия", "Снабжение", "ПКМ по торговцу");
        }
    }

    static void signText(ServerLevel level, SignBlockEntity sign, String... lines) {
        SignText text = sign.getFrontText();
        for (int line = 0; line < lines.length; line++) text = text.setMessage(line, Component.literal(lines[line]));
        sign.setText(text, true);
        sign.setText(text, false);
        sign.setWaxed(true);
        sign.setChanged();
        level.sendBlockUpdated(sign.getBlockPos(), sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
    }

    private static Merchant merchant(Villager villager) {
        return switch (villager.getPersistentData().getInt(MERCHANT_BOOTH)) {
            case 1 -> Merchant.PROVISIONS;
            case 2 -> Merchant.SUPPLIES;
            default -> null;
        };
    }

    private static BlockPos counter(ServerLevel level, Villager villager, Merchant role) {
        if (role == null || level != level.getServer().overworld()) return null;
        return PortSites.booth(level.getServer(), role.booth)
                .filter(pos -> role.uuid(pos).equals(villager.getUUID())).orElse(null);
    }

    static void keepAtCounter(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Villager villager && villager.level() instanceof ServerLevel level) {
            BlockPos counter = counter(level, villager, merchant(villager));
            if (counter == null) {
                PortMarketCatalogMerchants.keepAtPost(villager, level);
                return;
            }
            Vec3 position = Vec3.atBottomCenterOf(counter.north());
            if (villager.position().distanceToSqr(position) > 0.0001 || villager.getYRot() != 0) anchor(villager, position, 0);
        }
    }

    static void trade(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof Villager villager)) return;
        var level = player.serverLevel();
        BlockPos counter = counter(level, villager, merchant(villager));
        if (counter == null) {
            PortMarketCatalogMerchants.trade(event, player, villager);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND || player.isSpectator() || villager.level() != level
                || !villager.isAlive() || !player.canInteractWithEntity(villager, 0) || !player.hasLineOfSight(villager)) return;

        if (!PortSites.canUseMarket(player)) {
            player.displayClientMessage(Component.literal(PortSites.MARKET_CLOSED), true);
            return;
        }
        if (!level.hasChunkAt(counter) || !(level.getBlockEntity(counter) instanceof ItemTraderBlockEntity shelf)
                || shelf.getTraderData() == null || !shelf.getTraderData().allowAccess()) {
            player.displayClientMessage(Component.literal("Лавка пока закрыта."), true);
            return;
        }
        var validator = BlockEntityValidator.of(shelf);
        if (validator.stillValid(player)) shelf.getTraderData().openTraderMenu(player, validator);
    }
}
