package pro.erez.portmarket;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

final class PortMarketCatalogData {
    static final int LEVELS = 7;
    static final int STEPS = 5;
    static final int GRAND = LEVELS + 1;
    static final int EXPERT = GRAND + 1;
    static final int MAIN_ORDERS = LEVELS * STEPS;
    static final int TOTAL_ORDERS = MAIN_ORDERS + STEPS;
    static final List<String> VENDOR_IDS = List.of("provisions", "architecture", "mechanisms", "storage",
        "factory", "engineering", "arcana", "expedition");

    record Lot(String item, int count) {
        Item resolved() {
            return BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
        }
    }

    record Offer(String item, int count, long price, int tier, long buyback, int buybackLimit,
                 int stock, int portBuybackLimit) {
        Lot lot() { return new Lot(item, count); }
    }

    record Vendor(String id, String name, List<Offer> offers) {
        Offer offer(String id) {
            return offers.stream().filter(entry -> entry.item.equals(id)).findFirst().orElse(null);
        }
    }

    record Requirement(String item, int count, String hint) {
        Lot lot() { return new Lot(item, count); }
    }

    record Stage(String name, List<Requirement> requirements, List<Lot> reward) {}

    record Campaign(List<Stage> levels, List<Lot> grandPrize, Stage expert) {
        Requirement requirement(int step) {
            var stage = step >= MAIN_ORDERS ? expert : levels.get(step / STEPS);
            return stage.requirements.get(step % STEPS);
        }

        List<Lot> reward(int level) {
            return switch (level) {
                case GRAND -> grandPrize;
                case EXPERT -> expert.reward;
                default -> levels.get(level - 1).reward;
            };
        }
    }

    record Tier(String id, String name, long price, int minLevel, int days, List<Lot> daily, List<Lot> weekly) {}
    record Kits(List<Lot> freeDaily, List<Tier> tiers) {
        Tier tier(String id) {
            return tiers.stream().filter(tier -> tier.id.equals(id)).findFirst().orElse(null);
        }

        int rank(Tier tier) { return tiers.indexOf(tier); }
    }

    private record Catalog(List<Vendor> vendors) {}

    private static final class Holder {
        static final Catalog CATALOG = readCatalog();
        static final Campaign CAMPAIGN = readCampaign();
        static final Kits KITS = readKits();
    }

    private PortMarketCatalogData() {}

    static List<Vendor> vendors() { return Holder.CATALOG.vendors; }

    static Vendor vendor(String id) {
        return vendors().stream().filter(vendor -> vendor.id.equals(id)).findFirst().orElse(null);
    }

    static Campaign campaign() { return Holder.CAMPAIGN; }
    static Kits kits() { return Holder.KITS; }

    private static Catalog readCatalog() {
        var catalog = read("catalog", Catalog.class);
        require(catalog.vendors.stream().map(Vendor::id).toList().equals(VENDOR_IDS), "catalogue vendor names");
        Set<String> items = new HashSet<>();
        for (var vendor : catalog.vendors) {
            require(!vendor.name.isBlank() && !vendor.offers.isEmpty() && vendor.offers.size() < 128, vendor.id);
            for (var offer : vendor.offers) {
                lot(offer.lot());
                require(items.add(offer.item), "duplicate offer " + offer.item);
                require(offer.price > 0 && offer.price <= PortOrdersLedger.MAX_PRICE && offer.tier >= 0 && offer.tier <= LEVELS,
                    "price or tier " + offer.item);
                require(offer.buyback >= 0 && offer.buyback < offer.price && offer.buybackLimit >= 0
                    && offer.buybackLimit <= offer.portBuybackLimit && offer.portBuybackLimit <= 64
                    && (offer.buyback == 0) == (offer.buybackLimit == 0)
                    && (offer.buyback == 0) == (offer.portBuybackLimit == 0), "buyback " + offer.item);
                require(offer.stock > 0 && offer.stock <= 64, "stock " + offer.item);
            }
        }
        return catalog;
    }

    private static Campaign readCampaign() {
        var campaign = read("campaign", Campaign.class);
        require(campaign.levels.size() == LEVELS, "level count");
        Set<String> unique = new HashSet<>();
        for (var stage : campaign.levels) stage(stage, unique);
        stage(campaign.expert, unique);
        bundle(campaign.grandPrize);
        return campaign;
    }

    private static void stage(Stage stage, Set<String> unique) {
        require(!stage.name.isBlank() && stage.requirements.size() == STEPS, "level shape");
        for (var requirement : stage.requirements) {
            lot(requirement.lot());
            require(unique.add(requirement.item) && !requirement.hint.isBlank(), "requirement " + requirement.item);
        }
        bundle(stage.reward);
    }

    private static Kits readKits() {
        var kits = read("kits", Kits.class);
        bundle(kits.freeDaily);
        require(kits.tiers.stream().map(Tier::id).toList().equals(List.of("haver", "sayar", "bone")), "kit tiers");
        long previousPrice = 0;
        int previousLevel = 0;
        for (var tier : kits.tiers) {
            require(!tier.name.isBlank() && tier.price > previousPrice && tier.price <= PortOrdersLedger.MAX_PRICE
                && tier.minLevel > previousLevel && tier.minLevel <= LEVELS && tier.days > 0 && tier.days <= 90, tier.id);
            bundle(tier.daily);
            bundle(tier.weekly);
            previousPrice = tier.price;
            previousLevel = tier.minLevel;
        }
        return kits;
    }

    static boolean available(Lot lot) {
        return lot.resolved() != Items.AIR;
    }

    private static void bundle(List<Lot> lots) {
        require(!lots.isEmpty() && lots.size() <= 8, "reward bundle size");
        Set<String> unique = new HashSet<>();
        for (var lot : lots) {
            lot(lot);
            require(unique.add(lot.item), "duplicate item in reward " + lot.item);
        }
    }

    private static void lot(Lot lot) {
        var id = ResourceLocation.tryParse(lot.item);
        require(id != null && id.toString().equals(lot.item) && !id.getPath().equals("air")
            && lot.count > 0 && lot.count <= PortOrdersLedger.MAX_COUNT, "item lot " + lot.item);
    }

    private static <T> T read(String name, Class<T> type) {
        String path = "/data/erez_port_market/market/" + name + ".json";
        try (var stream = PortMarketCatalogData.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing " + path);
            return new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), type);
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read " + path, error);
        }
    }

    private static void require(boolean valid, String description) {
        if (!valid) throw new IllegalStateException("Invalid bundled port market data: " + description);
    }
}
