package pro.erez.shelving.validation;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@Mod("erez_shelving_acceptance")
public final class ShelvingAcceptance {
    private record Shelf(String id, ItemStack stack, boolean singleItem) {}

    public ShelvingAcceptance() {
        NeoForge.EVENT_BUS.addListener(this::check);
    }

    private void check(ServerStartedEvent event) {
        var server = event.getServer();
        ServerLevel level = server.overworld();
        boolean cold = Files.exists(Path.of("shelving-warm.json"));
        var report = new JsonObject();
        report.addProperty("cold", cold);
        var checked = new JsonArray();
        report.add("blocks", checked);
        try {
            var examples = List.of(
                    new Shelf("bibliocraft:oak_bookcase", new ItemStack(Items.WRITABLE_BOOK), false),
                    new Shelf("bibliocraft:oak_potion_shelf", PotionContents.createItemStack(Items.POTION, Potions.WATER), false),
                    new Shelf("bibliocraft:oak_tool_rack", new ItemStack(Items.IRON_PICKAXE), false),
                    new Shelf("bibliocraft:oak_shelf", new ItemStack(Items.COPPER_INGOT, 8), false),
                    new Shelf("aestheticshelving:standing_shelf_oak", new ItemStack(Items.REDSTONE, 8), true),
                    new Shelf("aestheticshelving:ladder_shelf_oak", new ItemStack(Items.AMETHYST_SHARD, 8), true),
                    new Shelf("aestheticshelving:tower_shelf_oak", new ItemStack(Items.DIAMOND, 8), true),
                    new Shelf("aestheticshelving:corner_shelf_oak", new ItemStack(Items.QUARTZ, 8), true));
            var player = FakePlayerFactory.getMinecraft(level);
            int x = 2;
            for (Shelf example : examples) {
                var id = ResourceLocation.parse(example.id());
                var position = new BlockPos(x, 80, 2);
                x += 3;
                level.getChunkAt(position);
                var block = BuiltInRegistries.BLOCK.get(id);
                require(block != Blocks.AIR, "Missing registry block " + id);
                var recipe = id.getNamespace().equals("bibliocraft")
                        ? id.withPath("wood/oak/" + id.getPath().substring("oak_".length())) : id;
                require(server.getRecipeManager().byKey(recipe).isPresent(), "Missing crafting recipe " + recipe);
                if (!cold) {
                    level.setBlockAndUpdate(position.below(), Blocks.STONE.defaultBlockState());
                    require(level.setBlockAndUpdate(position, block.defaultBlockState()), "Could not place " + id);
                }
                require(level.getBlockState(position).is(block), "Wrong saved block at " + position);
                var blockEntity = level.getBlockEntity(position);
                require(blockEntity instanceof Container && blockEntity instanceof MenuProvider, "Missing storage menu for " + id);
                var storage = (Container) blockEntity;
                player.moveTo(position.getX() + 0.5, position.getY(), position.getZ() + 1.5);
                var menu = ((MenuProvider) blockEntity).createMenu(1, player.getInventory(), player);
                require(menu != null, "Could not open shelf menu " + id);
                Slot slot = menu.slots.stream().filter(entry -> entry.container == storage).findFirst().orElseThrow();
                require(slot.mayPlace(example.stack()), "The real shelf menu rejected a supported item in " + id);
                if (!cold) slot.safeInsert(example.stack().copy());
                ItemStack actual = slot.getItem();
                int count = example.singleItem() ? 1 : Math.min(slot.getMaxStackSize(example.stack()), example.stack().getCount());
                require(ItemStack.isSameItemSameComponents(actual, example.stack()) && actual.getCount() == count, "Stored item or count differs in " + id);
                require(blockEntity.getUpdateTag(level.registryAccess()) != null, "Missing item synchronization tag for " + id);
                if (cold) {
                    ItemStack beforeRemoval = actual.copy();
                    ItemStack removed = slot.remove(count);
                    require(ItemStack.matches(removed, beforeRemoval) && slot.getItem().isEmpty(),
                            "Removal did not empty the slot in " + id);
                }
                var row = new JsonObject();
                row.addProperty("id", example.id());
                row.addProperty("menu", menu.getClass().getSimpleName());
                row.addProperty("count", count);
                checked.add(row);
            }
            require(server.getRecipeManager().byKey(ResourceLocation.parse("aestheticshelving:tower_shelf_scots_pine")).isEmpty(),
                    "Recipe enabled without its optional wood mod");
            report.addProperty("passed", true);
        } catch (Throwable failure) {
            report.addProperty("passed", false);
            report.addProperty("error", failure.toString());
            failure.printStackTrace();
        } finally {
            try {
                Files.writeString(Path.of(cold ? "shelving-cold.json" : "shelving-warm.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report) + "\n");
            } catch (Exception failure) {
                failure.printStackTrace();
            }
            server.halt(false);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
