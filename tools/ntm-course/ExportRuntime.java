package pro.erez.ntmcourse;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.inventory.recipes.loader.RecipeConditions;
import com.hbm.inventory.recipes.loader.SerializableRecipe;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Reads the exact effective registries from an owned, empty dedicated profile. */
@Mod(ExportRuntime.MOD_ID)
@EventBusSubscriber(modid = ExportRuntime.MOD_ID)
public final class ExportRuntime {
    public static final String MOD_ID = "erez_ntm_recipe_export";
    private static final Path OUTPUT = Path.of("ntm-live-recipes.json");
    private static boolean exported;

    @SubscribeEvent
    public static void export(ServerTickEvent.Post event) {
        if (exported || event.getServer().getTickCount() < 25) return;
        exported = true;
        var server = event.getServer();
        var proof = new JsonObject();
        proof.addProperty("schemaVersion", 1);
        try {
            if (!Files.isRegularFile(Path.of(".owned-ntm-course-export"))) {
                throw new IllegalStateException("Disposable fixture marker is required");
            }
            if (Files.exists(OUTPUT) || !server.getPlayerList().getPlayers().isEmpty()) {
                throw new IllegalStateException("Expected a fresh profile without players");
            }
            inspect(server, proof);
            proof.addProperty("passed", true);
            write(proof);
        } catch (Exception failure) {
            failure.printStackTrace();
            proof.addProperty("passed", false);
            proof.addProperty("error", failure.toString());
            try {
                write(proof);
            } catch (IOException io) {
                io.printStackTrace();
            }
        } finally {
            if (Files.isRegularFile(Path.of(".owned-ntm-course-export"))) server.halt(false);
        }
    }

    private static void inspect(MinecraftServer server, JsonObject proof) throws IOException {
        var versions = new JsonObject();
        ModList.get().getMods().forEach(mod -> versions.addProperty(mod.getModId(), mod.getVersion().toString()));
        proof.add("modVersions", versions);
        JsonArray loadedPacks = new JsonArray();
        server.getPackRepository().getSelectedIds().forEach(loadedPacks::add);
        proof.add("loadedPacks", loadedPacks);
        JsonArray recipes = new JsonArray();
        JsonArray unavailable = new JsonArray();
        var all = server.getRecipeManager().getRecipes();
        for (RecipeHolder<?> holder : all.stream().sorted(Comparator.comparing(RecipeHolder::id)).toList()) {
            var row = recipe(server, holder);
            if (row != null) {
                recipes.add(row);
                if (!row.has("data")) unavailable.add(holder.id().toString());
            }
        }
        if (recipes.isEmpty()) throw new IllegalStateException("No NTM recipes loaded");
        proof.addProperty("recipeManagerCount", all.size());
        proof.add("recipes", recipes);
        proof.add("unserializedRecipes", unavailable);

        var flags = new JsonObject();
        RecipeConditions.names().stream().sorted().forEach(flag -> flags.addProperty(flag, RecipeConditions.test(flag)));
        proof.add("recipeFlags", flags);

        var tables = new JsonObject();
        for (SerializableRecipe handler : SerializableRecipe.recipeHandlers) {
            if (handler instanceof GenericRecipes<?, ?> table) {
                tables.add(table.datapackTypeId().toString(),
                    strings(table.recipes().stream().map(recipe -> recipe.recipeId().location().toString()).sorted().toList()));
            }
        }
        proof.add("machineTables", tables);

        var pools = new JsonObject();
        GenericRecipes.pools().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry ->
            pools.add(entry.getKey(), strings(entry.getValue().stream().sorted().toList())));
        proof.add("blueprintPools", pools);

        var auxiliary = new JsonObject();
        for (String folder : List.of("hbm", "fluid_property", "qmaw")) {
            var resources = server.getResourceManager().listResources(folder,
                key -> key.getNamespace().equals("hbm") && key.getPath().endsWith(".json"));
            for (var entry : resources.entrySet()) {
                var record = new JsonObject();
                record.addProperty("resourcePack", entry.getValue().sourcePackId());
                record.add("data", read(entry.getValue()));
                auxiliary.add(entry.getKey().toString(), record);
            }
        }
        proof.add("auxiliaryResources", auxiliary);
        proof.add("items", strings(BuiltInRegistries.ITEM.keySet().stream().filter(ExportRuntime::ntm)
            .map(ResourceLocation::toString).sorted().toList()));
    }

    private static JsonObject recipe(MinecraftServer server, RecipeHolder<?> holder) throws IOException {
        var id = holder.id();
        var recipe = holder.value();
        var type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        var serializer = BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer());
        var key = id.withPath(path -> "recipe/" + path + ".json");
        var resource = server.getResourceManager().getResource(key).orElse(null);
        JsonElement data = resource == null ? null : read(resource);
        var resourcePack = resource == null ? null : resource.sourcePackId();
        if (!(ntm(id) || ntm(type) || ntm(serializer) || ntmReference(data)
            || resourcePack != null && resourcePack.equals("mod/hbm"))) return null;

        var row = new JsonObject();
        row.addProperty("id", id.toString());
        row.addProperty("type", type == null ? recipe.getType().toString() : type.toString());
        row.addProperty("serializer", serializer == null ? recipe.getSerializer().getClass().getName() : serializer.toString());
        if (resourcePack != null) row.addProperty("resourcePack", resourcePack);
        if (recipe instanceof GenericRecipe generic) {
            row.addProperty("machineName", generic.getInternalName());
            String[] pools = generic.getPools();
            if (pools != null) row.add("pools", strings(Arrays.asList(pools)));
        }
        if (data == null) {
            var encoded = Recipe.CODEC.encodeStart(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), recipe);
            data = encoded.result().orElse(null);
            row.addProperty("generated", true);
        }
        if (data != null) row.add("data", data);

        TreeSet<String> ingredients = new TreeSet<>();
        try {
            for (var ingredient : recipe.getIngredients()) {
                for (ItemStack stack : ingredient.getItems()) {
                    if (!stack.isEmpty()) ingredients.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                }
            }
        } catch (UnsupportedOperationException unsupported) {
            row.addProperty("ingredientReaderUnsupported", true);
        }
        row.add("ingredients", strings(ingredients));
        try {
            ItemStack result = recipe.getResultItem(server.registryAccess());
            if (!result.isEmpty()) {
                var output = new JsonObject();
                output.addProperty("id", BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
                output.addProperty("count", result.getCount());
                row.add("result", output);
            }
        } catch (UnsupportedOperationException unsupported) {
            row.addProperty("resultReaderUnsupported", true);
        }
        return row;
    }

    private static boolean ntm(ResourceLocation id) {
        return id != null && id.getNamespace().equals("hbm");
    }

    private static boolean ntmReference(JsonElement value) {
        if (value == null) return false;
        if (value.isJsonObject()) return value.getAsJsonObject().entrySet().stream().anyMatch(entry -> ntmReference(entry.getValue()));
        if (value.isJsonArray()) {
            for (JsonElement part : value.getAsJsonArray()) if (ntmReference(part)) return true;
            return false;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return false;
        String candidate = value.getAsString();
        return candidate.startsWith("hbm:") || candidate.startsWith("#hbm:");
    }

    private static JsonElement read(Resource resource) throws IOException {
        try (var reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader);
        }
    }

    private static JsonArray strings(Iterable<String> values) {
        var array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private static void write(JsonObject proof) throws IOException {
        Files.writeString(OUTPUT, new GsonBuilder().disableHtmlEscaping().create().toJson(proof) + "\n");
    }
}
