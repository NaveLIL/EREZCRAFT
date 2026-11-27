package pro.erez.portmarket.check;

import com.google.gson.Gson;
import com.mojang.authlib.GameProfile;
import io.github.lightman314.lightmanscurrency.api.money.bank.BankAPI;
import io.github.lightman314.lightmanscurrency.api.money.bank.reference.builtin.PlayerBankReference;
import io.github.lightman314.lightmanscurrency.api.traders.TradeContext;
import io.github.lightman314.lightmanscurrency.common.blockentity.trader.ItemTraderBlockEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import pro.erez.portmarket.PortOrders;
import pro.erez.portmarket.PortOrdersStalls;
import pro.erez.portmarket.PortSites;
import pro.erez.social.AtomicBank;
import pro.erez.social.MarketBank;

@Mod("erez_market_orders_check")
public final class MarketOrdersCheck {
    private static final UUID BUYER = UUID.fromString("bb541292-9074-4e7d-a9ac-a66ef860a101");
    private static final UUID SELLER = UUID.fromString("bb541292-9074-4e7d-a9ac-a66ef860a102");
    private static final UUID GUEST = UUID.fromString("bb541292-9074-4e7d-a9ac-a66ef860a103");
    private static final UUID MERCHANT = UUID.fromString("bb541292-9074-4e7d-a9ac-a66ef860a104");
    private static final UUID PORT_SUPPLIER = UUID.fromString("bb541292-9074-4e7d-a9ac-a66ef860a106");
    private boolean ran;
    private boolean building;
    private int tradeTick;
    private ServerPlayer shopper;

    public MarketOrdersCheck() {
        NeoForge.EVENT_BUS.addListener(this::afterTick);
    }

    private void afterTick(ServerTickEvent.Post event) {
        if (ran || event.getServer().getTickCount() < 30) return;
        var server = event.getServer();
        var marker = Path.of("market-order-fixture-pending.json");
        var report = new LinkedHashMap<String, Object>();
        try {
            String phase = System.getProperty("erez.market.orders.phase", "warm");
            report.put("phase", phase);
            if (phase.equals("warm")) {
                if (!building) {
                    warm(server, marker, report);
                    buildPlaza(server);
                    building = true;
                    return;
                }
                if (PortSites.plaza(server).isEmpty()) return;
                if (tradeTick == 0) {
                    shopper = buyFromStall(server);
                    tradeTick = server.getTickCount();
                    return;
                }
                if (server.getTickCount() <= tradeTick + 1) return;
                var advancement = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("erez_port_market", "market_purchase"));
                need(advancement != null && shopper.getAdvancements().getOrStartProgress(advancement).isDone(), "purchase awarded by Lightman event");
                shopper.getAdvancements().save();
                report.put("conservation_and_repeat", true);
                report.put("two_durable_restart_boundaries_staged", true);
                report.put("native_lightman_bank_sale_at_stall", true);
                report.put("native_atm_withdraw_then_coin_checkout", true);
                report.put("first_funded_port_order_once", true);
            }
            else if (phase.equals("cold")) cold(server, marker, report);
            else if (phase.equals("catalog")) verifyAfterCold(server, marker, report);
            else throw new IllegalStateException("unknown phase");
            report.put("passed", true);
            Files.writeString(Path.of("market-order-fixture-" + phase + ".json"), new Gson().toJson(report));
        } catch (Exception | AssertionError error) {
            error.printStackTrace();
        }
        ran = true;
        server.halt(false);
    }

    private static void warm(MinecraftServer server, Path marker, Map<String, Object> results) throws Exception {
        var buyer = actor(server, BUYER, "ContractBuyer");
        var seller = actor(server, SELLER, "ContractSeller");
        var guest = actor(server, GUEST, "ContractGuest");
        need(PortOrders.balance(buyer) == 0 && PortOrders.balance(seller) == 0, "new accounts");
        reason(PortOrders.place(buyer, Items.COAL, 12, 30), false, "insufficient_funds");
        MarketBank.commit(server, MarketBank.snapshot(server), BUYER, 120);
        reason(PortOrders.place(buyer, Items.COAL, 12, 30), true, "placed");
        UUID first = open(buyer, 30);
        need(PortOrders.balance(buyer) == 90, "creation reserved 30");
        reason(PortOrders.deliver(buyer, first), false, "own_order");
        reason(PortOrders.cancel(guest, first), false, "order_unavailable");
        reason(PortOrders.deliver(seller, first), false, "not_enough_items");
        seller.getInventory().setItem(0, new ItemStack(Items.COAL, 8));
        seller.getInventory().setItem(2, new ItemStack(Items.COAL, 10));
        var decorated = new ItemStack(Items.COAL, 16);
        decorated.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Test named stock"));
        seller.getInventory().setItem(1, decorated);
        reason(PortOrders.deliver(seller, first), true, "delivered");
        need(PortOrders.balance(seller) == 30 && seller.getInventory().getItem(0).isEmpty()
            && seller.getInventory().getItem(1).getCount() == 16 && seller.getInventory().getItem(2).getCount() == 6,
            "removed exact commodities and paid once");
        reason(PortOrders.deliver(seller, first), false, "order_unavailable");
        reason(PortOrders.collect(guest, first), false, "order_unavailable");
        for (int slot = 0; slot < buyer.getInventory().items.size(); slot++) {
            buyer.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        reason(PortOrders.collect(buyer, first), false, "inventory_full");
        buyer.getInventory().setItem(3, ItemStack.EMPTY);
        reason(PortOrders.collect(buyer, first), true, "collected");
        reason(PortOrders.collect(buyer, first), false, "order_unavailable");
        need(buyer.getInventory().getItem(3).is(Items.COAL) && buyer.getInventory().getItem(3).getCount() == 12,
            "collection moved exactly one parcel");
        reason(PortOrders.place(buyer, Items.COAL, 6, 20), true, "placed");
        UUID cancelled = open(buyer, 20);
        reason(PortOrders.cancel(buyer, cancelled), true, "cancelled");
        reason(PortOrders.cancel(buyer, cancelled), false, "order_unavailable");
        need(PortOrders.balance(buyer) == 90, "refund credited once");
        results.put("conservation_and_repeat", true);

        reason(PortOrders.place(buyer, Items.COAL, 6, 25), true, "placed");
        reason(PortOrders.place(buyer, Items.COAL, 4, 10), true, "placed");
        UUID deliveredPending = open(buyer, 25);
        UUID unappliedPending = open(buyer, 10);
        var ledger = MarketBank.snapshot(server);
        var sellerToken = UUID.randomUUID();
        var guestToken = UUID.randomUUID();
        prepare(ledger, deliveredPending, sellerToken, SELLER);
        prepare(ledger, unappliedPending, guestToken, GUEST);
        MarketBank.commit(server, ledger, null, 0);
        seller.getInventory().setItem(2, ItemStack.EMPTY);
        inventorySave(server, seller, sellerToken);
        guest.getInventory().setItem(0, new ItemStack(Items.COAL, 4));
        inventorySave(server, guest, null);
        Files.writeString(marker, new Gson().toJson(new String[] {first.toString(), deliveredPending.toString(), unappliedPending.toString()}));
        results.put("two_durable_restart_boundaries_staged", true);
    }

    private static void cold(MinecraftServer server, Path marker, Map<String, Object> results) throws Exception {
        var ids = new Gson().fromJson(Files.readString(marker), String[].class);
        UUID first = UUID.fromString(ids[0]);
        UUID deliveredPending = UUID.fromString(ids[1]);
        UUID unappliedPending = UUID.fromString(ids[2]);
        var buyer = actor(server, BUYER, "ContractBuyer");
        var seller = actor(server, SELLER, "ContractSeller");
        var guest = actor(server, GUEST, "ContractGuest");
        need(PortOrders.balance(buyer) == 55 && PortOrders.balance(seller) == 30, "reserves survived restart");
        need(seller.getInventory().getItem(2).isEmpty() && guest.getInventory().getItem(0).getCount() == 4,
            "pre/post player file contents");
        PortOrders.onLogin(seller);
        PortOrders.onLogin(seller);
        PortOrders.onLogin(guest);
        need(PortOrders.balance(seller) == 55 && PortOrders.balance(guest) == 0,
            "recorded delivery was paid once and the other never paid");
        need(open(buyer, 10).equals(unappliedPending), "unapplied delivery returned to open");
        reason(PortOrders.collect(buyer, first), false, "order_unavailable");
        buyer.getInventory().clearContent();
        reason(PortOrders.collect(buyer, deliveredPending), true, "collected");
        need(buyer.getInventory().getItem(0).getCount() == 6, "arrived from durable receipt");
        reason(PortOrders.collect(buyer, deliveredPending), false, "order_unavailable");
        reason(PortOrders.deliver(guest, unappliedPending), true, "delivered");
        need(PortOrders.balance(buyer) + PortOrders.balance(seller) + PortOrders.balance(guest) == 120,
            "settled bank balances add back to original funding");
        results.put("delivery_restart_before_receipt", true);
        results.put("delivery_restart_after_receipt", true);
        results.put("buyer_later_collection", true);
        verifyCatalog(server, guest, results);
        var supplier = actor(server, PORT_SUPPLIER, "ContractSupplier");
        need(PortOrders.hasPortDelivery(supplier) && PortOrders.balance(supplier) == 2, "first port order progress and residual funds survived restart");
        var purchase = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("erez_port_market", "market_purchase"));
        need(purchase != null && supplier.getAdvancements().getOrStartProgress(purchase).isDone(), "purchase progress survived restart");
    }

    private static void verifyAfterCold(MinecraftServer server, Path marker, Map<String, Object> results) throws Exception {
        var ids = new Gson().fromJson(Files.readString(marker), String[].class);
        var buyer = actor(server, BUYER, "ContractBuyer");
        var seller = actor(server, SELLER, "ContractSeller");
        var guest = actor(server, GUEST, "ContractGuest");
        var supplier = actor(server, PORT_SUPPLIER, "ContractSupplier");
        PortOrders.onLogin(seller);
        PortOrders.onLogin(guest);
        need(PortOrders.balance(buyer) == 55 && PortOrders.balance(seller) == 55 && PortOrders.balance(guest) == 10,
            "post-recovery reconciled twice with unchanged balances");
        need(buyer.getInventory().countItem(Items.COAL) == 6 && guest.getInventory().countItem(Items.COAL) == 0,
            "both physical inventories and after-restart collection survived the next restart");
        need(PortOrders.offers(buyer).stream().anyMatch(offer -> offer.id().toString().equals(ids[1]) && offer.state().equals("collected")),
            "previous real collection remained terminal");
        need(PortOrders.hasPortDelivery(supplier) && PortOrders.balance(supplier) == 2, "first port commission persisted");
        var purchase = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("erez_port_market", "market_purchase"));
        need(purchase != null && supplier.getAdvancements().getOrStartProgress(purchase).isDone(), "purchase progress persisted");
        results.put("previous_recovery_and_collection_persisted", true);
        results.put("purchase_and_first_delivery_persisted", true);
        verifyCatalog(server, guest, results);
    }

    private static void verifyCatalog(MinecraftServer server, ServerPlayer guest, Map<String, Object> results) {
        var booth = PortSites.booth(server, 1).orElseThrow();
        need(!server.overworld().hasChunkAt(booth), "dedicated cold unloaded stall");
        verifyListing(PortOrdersStalls.summaries(guest, booth));
        verifyListing(PortOrdersStalls.summariesNear(booth.south(), "ContractMerchant"));
        need(PortOrdersStalls.summariesNear(booth.south(), "UnrelatedOwner").isEmpty(), "private trader data stays out of another owner's catalog");
        need(!server.overworld().hasChunkAt(booth), "publishing stock doesn't load a chunk");
        results.put("cold_remote_stock_without_chunk_load", true);
    }

    private static void verifyListing(java.util.List<Component> lines) {
        need(!lines.isEmpty() && lines.getFirst().getContents() instanceof TranslatableContents, "public sale is listed");
        var args = ((TranslatableContents) lines.getFirst().getContents()).getArgs();
        need(((Number) args[0]).intValue() == 3 && ((Number) args[2]).longValue() == 5 && ((Number) args[3]).intValue() == 2,
            "exact quote includes three units for 5 shekels and two lots left");
    }

    private static void buildPlaza(MinecraftServer server) throws Exception {
        var world = server.overworld();
        for (int x = 31; x <= 32; x++) {
            for (int z = 31; z <= 32; z++) {
                world.getChunk(x, z);
                world.setChunkForced(x, z, true);
            }
        }
        var origin = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(512, 0, 512));
        int result = server.getCommands().getDispatcher().execute("portmarketadmin plaza build",
            server.createCommandSourceStack().withPosition(Vec3.atBottomCenterOf(origin)));
        need(result == 1, "physical market construction accepted");
    }

    private static ServerPlayer buyFromStall(MinecraftServer server) throws Exception {
        var merchant = actor(server, MERCHANT, "ContractMerchant");
        server.getPlayerList().op(merchant.getGameProfile());
        var customer = actor(server, PORT_SUPPLIER, "ContractSupplier");
        need(!PortOrders.hasPortDelivery(customer), "fresh port supplier");
        reason(PortOrders.placePort(customer, Items.COAL, 2, 5), false, "not_allowed");
        reason(PortOrders.placePort(merchant, Items.COAL, 2, 7), false, "insufficient_funds");
        MarketBank.commit(server, MarketBank.snapshot(server), MERCHANT, 12);
        reason(PortOrders.placePort(merchant, Items.COAL, 2, 7), true, "placed");
        reason(PortOrders.placePort(merchant, Items.COAL, 2, 5), true, "placed");
        customer.getInventory().setItem(0, new ItemStack(Items.COAL, 4));
        reason(PortOrders.deliver(customer, open(merchant, 7)), true, "delivered");
        reason(PortOrders.deliver(customer, open(merchant, 5)), false, "port_already_completed");
        reason(PortOrders.cancel(merchant, open(merchant, 5)), true, "cancelled");
        need(PortOrders.hasPortDelivery(customer) && PortOrders.balance(customer) == 7 && PortOrders.balance(merchant) == 5,
            "port order spent actual sponsor funds once");
        var world = server.overworld();
        BlockPos booth = PortSites.booth(server, 1).orElseThrow();
        merchant.setPos(booth.getX() + .5, booth.getY(), booth.getZ() + 1.5);
        customer.setPos(booth.getX() + .5, booth.getY(), booth.getZ() + 1.5);
        reason(PortOrdersStalls.install(customer, 1, Items.BREAD, 3, 5), false, "not_allowed");
        merchant.getInventory().setItem(Inventory.SLOT_OFFHAND,
            new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("lightmanscurrency:shelf_spruce"))));
        reason(PortOrdersStalls.install(merchant, 1, Items.BREAD, 3, 5), true, "stall_installed");
        need(merchant.getOffhandItem().isEmpty(), "shelf was consumed by placement");
        merchant.getInventory().setItem(Inventory.SLOT_OFFHAND,
            new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("lightmanscurrency:shelf_dark_oak"))));
        BlockPos otherBooth = PortSites.booth(server, 2).orElseThrow();
        merchant.setPos(otherBooth.getX() + .5, otherBooth.getY(), otherBooth.getZ() + 1.5);
        reason(PortOrdersStalls.install(merchant, 2, Items.TORCH, 8, 6), true, "stall_installed");
        var trader = ((ItemTraderBlockEntity) world.getBlockEntity(booth)).getTraderData();
        need(trader.getOwner().isAdmin(merchant) && !trader.getOwner().isMember(customer), "stall belongs to installer");
        need(trader.getStorage().addItem(new ItemStack(Items.BREAD, 9)), "merchant has real stock");
        trader.markStorageDirty();
        need(trader.getTradeStock(0) == 3 && PortOrdersStalls.summaries(customer, booth).size() == 1, "real inventory gives three lots");
        var paymentSlots = new SimpleContainer(6);
        var context = TradeContext.create(trader, customer, false).withItemHandler(new InvWrapper(customer.getInventory()))
            .withCoinSlots(paymentSlots).build();
        need(!trader.TryExecuteTrade(context, 0).isSuccess() && PortOrders.balance(customer) == 7,
            "an ordinary stall without coins must not spend the unrelated account balance");
        BankAPI.getApi().BankWithdraw(customer, paymentSlots, PlayerBankReference.of(customer), trader.getTrade(0).getCost());
        need(!paymentSlots.isEmpty() && PortOrders.balance(customer) == 2, "native ATM withdrawal delivered five earned shekels as coins");
        var sale = trader.TryExecuteTrade(context, 0);
        need(sale.isSuccess(), "LC sale succeeded: " + sale);
        need(PortOrders.balance(customer) == 2 && customer.getInventory().countItem(Items.BREAD) == 3
            && trader.getTradeStock(0) == 2 && paymentSlots.isEmpty(), "paid shekels moved real stock");
        need(trader.getInternalStoredMoney().valueOf(trader.getTrade(0).getCost().getUniqueName()).getCoreValue() == 5,
            "five shekels are waiting for merchant");
        for (int x = 31; x <= 32; x++) {
            for (int z = 31; z <= 32; z++) world.setChunkForced(x, z, false);
        }
        return customer;
    }

    private static ServerPlayer actor(MinecraftServer server, UUID id, String name) throws Exception {
        var profile = new GameProfile(id, name);
        // Keep the fixture's dummy connection, with real advancements for the synthetic customer.
        var player = id.equals(PORT_SUPPLIER) ? new FakePlayer(server.overworld(), profile) {
            @Override public boolean isFakePlayer() { return false; }
        } : new FakePlayer(server.overworld(), profile);
        var file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
        if (Files.exists(file)) player.load(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
        return player;
    }

    private static UUID open(ServerPlayer buyer, long price) {
        return PortOrders.offers(buyer).stream().filter(offer -> offer.state().equals("open") && offer.price() == price)
            .findFirst().orElseThrow().id();
    }

    private static void prepare(CompoundTag ledger, UUID order, UUID token, UUID seller) {
        for (var row : ledger.getList("Orders", 10)) {
            var tag = (CompoundTag) row;
            if (!tag.getUUID("Id").equals(order)) continue;
            tag.putString("State", "DELIVERING");
            tag.putUUID("Seller", seller);
            tag.putUUID("Token", token);
            return;
        }
        throw new IllegalStateException("fixture order absent");
    }

    private static void inventorySave(MinecraftServer server, ServerPlayer player, UUID token) throws Exception {
        if (token != null) player.getPersistentData().putUUID("EREZMarketInventoryReceipt", token);
        var file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat");
        AtomicBank.writeDocument(player.saveWithoutId(new CompoundTag()), file);
    }

    private static void reason(PortOrders.Action outcome, boolean success, String reason) {
        need(outcome.success() == success && outcome.reason().equals(reason), reason + " returned " + outcome);
    }

    private static void need(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
