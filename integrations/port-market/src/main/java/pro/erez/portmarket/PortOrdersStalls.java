package pro.erez.portmarket;

import io.github.lightman314.lightmanscurrency.api.events.TradeEvent;
import io.github.lightman314.lightmanscurrency.api.money.coins.CoinAPI;
import io.github.lightman314.lightmanscurrency.api.money.value.builtin.CoinValue;
import io.github.lightman314.lightmanscurrency.api.traders.TraderAPI;
import io.github.lightman314.lightmanscurrency.api.traders.trade.TradeDirection;
import io.github.lightman314.lightmanscurrency.common.blockentity.trader.ItemTraderBlockEntity;
import io.github.lightman314.lightmanscurrency.common.traders.item.ItemTraderData;
import io.github.lightman314.lightmanscurrency.common.traders.item.tradedata.ItemTradeData;
import io.github.lightman314.lightmanscurrency.common.traders.rules.TradeRule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class PortOrdersStalls {
    public static PortOrders.Action install(ServerPlayer owner, int number, Item item, int count, long price) {
        if (!PortOrdersInventory.available(owner)) return denied("not_allowed");
        var pos = PortSites.booth(owner.server, number).orElse(null);
        var world = owner.server.overworld();
        if (pos == null) return denied("plaza_missing");
        var assignee = PortSitesSavedData.get(owner.server).booths.get(number);
        if (assignee == null ? !owner.hasPermissions(2) : !assignee.equals(owner.getUUID())) return denied("not_allowed");
        if (owner.serverLevel() != world || !pos.closerToCenterThan(owner.position(), 12)) return denied("visit_market");
        if (!world.hasChunkAt(pos) || !world.isEmptyBlock(pos)) return denied("stall_occupied");
        if (item == Items.AIR || count < 1 || count > item.getDefaultMaxStackSize() || price < 1 || price > PortOrdersLedger.MAX_PRICE) {
            return denied("invalid_amount");
        }
        var cost = CoinValue.fromNumber(CoinAPI.MAIN_CHAIN, price);
        if (cost.isInvalid() || cost.isEmpty() || cost.getCoreValue() != price) return denied("currency_not_ready");
        String variant = number == 1 ? "shelf_spruce" : "shelf_dark_oak";
        Block shelf = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("lightmanscurrency", variant));
        if (shelf == Blocks.AIR) return denied("stall_unavailable");
        ItemStack stand = new ItemStack(shelf);
        var held = owner.getOffhandItem();
        if (!owner.isCreative() && !ItemStack.isSameItemSameComponents(held, stand)) {
            return denied(number == 1 ? "stall_spruce_required" : "stall_dark_oak_required");
        }
        var state = shelf.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        if (!world.setBlock(pos, state, Block.UPDATE_ALL)) return denied("stall_unavailable");
        if (!(world.getBlockEntity(pos) instanceof ItemTraderBlockEntity trader)) {
            world.removeBlock(pos, false);
            return denied("stall_unavailable");
        }
        trader.initialize(owner, stand);
        var data = trader.getTraderData();
        if (data == null) {
            world.removeBlock(pos, false);
            return denied("stall_unavailable");
        }
        data.setCustomName(PortMarketMerchants.defaultShopName(number));
        var trade = data.getTrade(0);
        trade.setTradeDirection(TradeDirection.SALE);
        trade.setItem(new ItemStack(item, count), 0);
        trade.setCost(cost);
        data.markTradesDirty();
        trader.setChanged();
        if (!owner.isCreative()) held.shrink(1);
        return new PortOrders.Action(true, "stall_installed");
    }

    public static List<Component> summaries(ServerPlayer player, BlockPos booth) {
        var world = player.server.overworld();
        ItemTraderData data;
        var chunk = world.getChunkSource().getChunkNow(booth.getX() >> 4, booth.getZ() >> 4);
        if (chunk != null) {
            data = chunk.getBlockEntity(booth) instanceof ItemTraderBlockEntity trader ? trader.getTraderData() : null;
        } else {
            // Lightman's server registry keeps physical trader records when their chunks unload.
            data = TraderAPI.getApi().GetAllTraders(false).stream().filter(ItemTraderData.class::isInstance)
                .map(ItemTraderData.class::cast).filter(trader -> Level.OVERWORLD.equals(trader.getWorldPosition().getDimension())
                    && booth.equals(trader.getWorldPosition().getPos())).findFirst().orElse(null);
        }
        return data == null ? List.of() : stockLines(data, false);
    }

    public static List<Component> summariesNear(BlockPos entrance, String ownerName) {
        return TraderAPI.getApi().GetAllTraders(false).stream().filter(ItemTraderData.class::isInstance).map(ItemTraderData.class::cast)
            .filter(trader -> trader.allowAccess() && !trader.isCreative() && trader.getRules().stream().noneMatch(TradeRule::isActive)
                && trader.getOwner().hasOwner() && ownsNamedShop(trader, ownerName)
                && Level.OVERWORLD.equals(trader.getWorldPosition().getDimension())
                && trader.getWorldPosition().getPos().distSqr(entrance) <= 64)
            .sorted(Comparator.comparingDouble(trader -> trader.getWorldPosition().getPos().distSqr(entrance)))
            .flatMap(trader -> stockLines(trader, true).stream()).limit(4).toList();
    }

    private static boolean ownsNamedShop(ItemTraderData trader, String ownerName) {
        var registeredOwner = trader.getOwner().getPlayerForContext();
        return registeredOwner != null && ownerName.equalsIgnoreCase(registeredOwner.getName(false));
    }

    private static List<Component> stockLines(ItemTraderData data, boolean publicOnly) {
        var lines = new ArrayList<Component>();
        for (int index = 0; index < data.getTradeCount() && lines.size() < 4; index++) {
            ItemTradeData sale = data.getTrade(index);
            if (!sale.isSale() || !sale.isValid() || (publicOnly && sale.getRules().stream().anyMatch(TradeRule::isActive))
                || !(sale.getCostWithTaxes(data) instanceof CoinValue cost)) continue;
            for (int product = 0; product < 2; product++) {
                ItemStack stack = sale.getSellItem(product);
                if (stack.isEmpty()) continue;
                lines.add(PortMarket.label("shop.stock", stack.getCount(), stack.getHoverName(), cost.getCoreValue(),
                    data.getTradeStock(index)));
            }
        }
        return List.copyOf(lines);
    }

    public static void onTrade(TradeEvent.PostTradeEvent event) {
        if (!(event.getContext().getPlayer() instanceof ServerPlayer player)
            || !(event.getTrade() instanceof ItemTradeData sale) || !sale.isSale()
            || !(event.getTrader() instanceof ItemTraderData trader) || trader.isCreative()
            || !(event.getPricePaid() instanceof CoinValue value) || value.isFree() || value.isInvalid() || value.getCoreValue() <= 0
            || player.isCreative() || player.isSpectator() || trader.getOwner().isMember(player)
            || trader.getOwner().isAdmin(player)) return;
        var position = trader.getWorldPosition();
        if (position.isVoid() || !position.getDimension().equals(Level.OVERWORLD)) return;
        for (int number = 1; number <= 2; number++) {
            if (PortSites.booth(player.server, number).filter(position.getPos()::equals).isPresent()) {
                // The persisted progress update must run after the LC trade returns from its event.
                player.server.tell(new net.minecraft.server.TickTask(player.server.getTickCount(),
                    () -> PortProgress.completed(player, "market_purchase")));
                return;
            }
        }
    }

    private static PortOrders.Action denied(String reason) {
        return new PortOrders.Action(false, reason);
    }

    private PortOrdersStalls() {}
}
