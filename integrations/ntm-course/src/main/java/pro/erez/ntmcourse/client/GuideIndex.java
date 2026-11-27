package pro.erez.ntmcourse.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;

final class GuideIndex {
    record Special(String kind, String title, String explanation) {}
    record Portion(String id, Integer count, String unit, int weight, Double chance, int pressure,
                   Integer containerMb, String exclude, boolean state) {}
    record Recipe(String id, String group, String type, String status, String origin, List<String> inputs,
                  List<String> outputs, JsonElement data, Special special,
                  List<List<Portion>> inputSlots, List<List<Portion>> outputSlots) {
        String station(Dataset dataset) {
            String key = switch (type) {
                case "minecraft:smelting" -> "smelting";
                case "minecraft:blasting" -> "blasting";
                default -> group;
            };
            return dataset.groups().getOrDefault(key, key);
        }
    }
    record Question(String chapter, String lesson, String question, String answer, String image) {}
    record ArmoryItem(String id, String group, String english, int recipeCount) {}
    record Dataset(String version, Map<String, String> groups, Map<String, String> names, List<Recipe> recipes,
                   List<Question> questions, List<ArmoryItem> armory) {}

    private static final String DATA = "/assets/erez_ntm/course/guide.json.gz";
    private static CompletableFuture<Dataset> loaded;

    private GuideIndex() {}

    static CompletableFuture<Dataset> dataset() {
        if (loaded == null) {
            loaded = CompletableFuture.supplyAsync(GuideIndex::read, net.minecraft.Util.backgroundExecutor());
        }
        return loaded;
    }

    private static Dataset read() {
        try (var source = GuideIndex.class.getResourceAsStream(DATA)) {
            if (source == null) throw new IOException("Missing course index");
            try (var reader = new InputStreamReader(new GZIPInputStream(source), StandardCharsets.UTF_8)) {
                var dataset = new Gson().fromJson(reader, Dataset.class);
                if (dataset.version() == null || dataset.groups() == null || dataset.names() == null
                    || dataset.recipes() == null || dataset.recipes().isEmpty() || dataset.questions() == null
                    || dataset.armory() == null || dataset.armory().isEmpty()) {
                    throw new IOException("Missing course index sections");
                }
                return dataset;
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not open the bundled NTM course index", exception);
        }
    }

    static String key(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }
}
