package pro.erez.ntmprobe;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Disposable dedicated fixture. Never ship this JAR in a player profile. */
@Mod("erez_ntm_probe")
@EventBusSubscriber(modid="erez_ntm_probe")
public final class SmokeCheck {
    static int ticks;
    static boolean done, cold;
    static final JsonObject report = new JsonObject();
    static final Path FILE = Path.of("ntm-smoke.json");
    static final BlockPos CHEST = new BlockPos(0, 110, 0);
    static void need(boolean value, String why) {
        if (!value) throw new IllegalStateException(why);
    }
    static void write() throws Exception {
        Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(report));
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (done) return;
        var server = event.getServer();
        try {
            if (ticks++ == 0) {
                need(Files.isRegularFile(Path.of(".owned-ntm-probe")), "Disposable fixture marker");
                cold = Files.exists(FILE);
                report.addProperty("cold", cold);
                server.overworld().setChunkForced(0, 0, true);
            }
            if (ticks == 40) {
                var versions = new JsonObject();
                for (String id : List.of("hbm", "chipped", "create", "sable", "distanthorizons", "mekanism", "tfmg", "openpartiesandclaims")) {
                    need(ModList.get().isLoaded(id), "Loaded " + id);
                    versions.addProperty(id, ModList.get().getModContainerById(id).orElseThrow().getModInfo().getVersion().toString());
                }
                report.add("versions", versions);
                long recipes = server.getRecipeManager().getRecipes().stream().filter(r -> r.id().getNamespace().equals("hbm")).count();
                need(recipes > 0, "NTM recipes loaded");
                report.addProperty("hbm_recipes", recipes);
                report.addProperty("hbm_items", BuiltInRegistries.ITEM.keySet().stream().filter(k -> k.getNamespace().equals("hbm")).count());
                need(server.getRecipeManager().getRecipes().stream().filter(r -> r.id().toString().startsWith("interstice:industrial/")).count() == 9, "Existing industrial recipes preserved");
                var level = server.overworld();
                if (!cold) {
                    level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
                    var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
                    int slot = 0;
                    for (String ns : List.of("hbm", "interstice", "chipped", "tfmg")) {
                        var item = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR && BuiltInRegistries.ITEM.getKey(i).getNamespace().equals(ns)).findFirst().orElseThrow();
                        chest.setItem(slot++, new ItemStack(item, 7));
                    }
                    report.addProperty("inventory", chest.saveWithoutMetadata(level.registryAccess()).getList("Items", 10).toString());
                } else {
                    var old = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
                    need(old.get("passed").getAsBoolean() && !old.get("cold").getAsBoolean(), "Accepted warm fixture");
                    var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
                    need(chest != null && chest.saveWithoutMetadata(level.registryAccess()).getList("Items", 10).toString().equals(old.get("inventory").getAsString()), "Cold item persistence");
                    report.addProperty("item_persistence", true);
                }
            }
            if (ticks < 160) return;
            report.addProperty("passed", true);
            write();
            done = true;
            server.saveEverything(false, true, true);
            server.halt(false);
        } catch (Throwable failure) {
            failure.printStackTrace();
            report.addProperty("passed", false);
            report.addProperty("error", failure.toString());
            try { write(); } catch (Exception ignored) {}
            done = true;
            server.halt(false);
        }
    }
}
