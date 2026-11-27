package pro.erez.localetest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.linceros.couplesmod.attachment.RelationshipData;
import com.linceros.couplesmod.client.ClientSetup;
import com.linceros.couplesmod.client.JournalScreen;
import com.linceros.couplesmod.client.RelationshipDataCache;
import com.linceros.couplesmod.client.RelationshipScreen;
import java.nio.file.Files;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.lwjgl.glfw.GLFW;
import xaero.pac.client.gui.ConfigMenu;
import xaero.pac.client.gui.MainMenu;

@Mod("erez_locale_probe")
@EventBusSubscriber(modid = "erez_locale_probe", value = Dist.CLIENT)
public final class ClaimsCouplesCheck {
    private static final JsonArray captures = new JsonArray();
    private static int stage;
    private static int ticks;
    private static boolean done;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || ++ticks < 35) return;
        try {
            if (stage == 0) {
                if (!(mc.screen instanceof TitleScreen)) return;
                if (!mc.gameDirectory.getName().equals("ntm-native-localization49")) {
                    throw new IllegalStateException("Expected isolated profile");
                }
                if (!I18n.get("item.couplesmod.anniversary_journal").equals("Дневник годовщин")
                        || !I18n.get("gui.xaero_pac_ui_subclaim_config_button").equals("Настройки привата")) {
                    throw new IllegalStateException("Bundled Russian language failed to load");
                }
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, null);
                mc.createWorldOpenFlows().createFreshLevel("locale-owned",
                        new LevelSettings("Localization fixture", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261114, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            } else {
                if (mc.player == null) return;
                mc.mouseHandler.releaseMouse();
                switch (stage) {
                    case 1 -> mc.setScreen(new MainMenu(null, null));
                    case 2 -> {
                        capture(mc, "privates");
                        mc.setScreen(new ConfigMenu(mc.screen, null));
                    }
                    case 3 -> {
                        capture(mc, "private-settings");
                        press(mc, "Мои настройки");
                    }
                    case 4 -> {
                        capture(mc, "private-options");
                        press(mc, "Группы игроков");
                    }
                    case 5 -> {
                        capture(mc, "private-groups");
                        RelationshipDataCache.status = RelationshipData.Status.NONE;
                        openRelationshipMenu(mc);
                    }
                    case 6 -> {
                        capture(mc, "relationships-single");
                        RelationshipDataCache.status = RelationshipData.Status.MARRIED;
                        RelationshipDataCache.partnerUuid = mc.player.getUUID();
                        RelationshipDataCache.level = 12;
                        RelationshipDataCache.xp = 1159;
                        mc.setScreen(new RelationshipScreen(true));
                    }
                    case 7 -> {
                        capture(mc, "relationships-gift");
                        RelationshipDataCache.startDate = System.currentTimeMillis() - 86400000L * 365;
                        RelationshipDataCache.kisses = 1234;
                        RelationshipDataCache.gifts = 2345;
                        RelationshipDataCache.sharedBeds = 3456;
                        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("couplesmod:anniversary_journal"));
                        mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                        mc.setScreen(null);
                        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(mc.player, InteractionHand.MAIN_HAND));
                        if (!(mc.screen instanceof JournalScreen)) throw new IllegalStateException("Journal item did not open");
                    }
                    case 8 -> capture(mc, "anniversary-journal");
                    case 9 -> {
                        var proof = new JsonObject();
                        proof.addProperty("passed", true);
                        proof.add("screenshots", captures);
                        Files.writeString(mc.gameDirectory.toPath().resolve("ntm-native-validation.json"), proof.toString());
                        done = true;
                        mc.stop();
                    }
                }
            }
            stage++;
            ticks = 0;
        } catch (Throwable failure) {
            done = true;
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static void press(Minecraft mc, String name) {
        for (var child : mc.screen.children()) {
            if (child instanceof Button button && button.active && button.getMessage().getString().equals(name)) {
                button.onPress();
                return;
            }
        }
        throw new IllegalStateException("Missing active button: " + name);
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> {});
        captures.add(name);
    }

    private static void openRelationshipMenu(Minecraft mc) {
        mc.setScreen(null);
        KeyMapping.click(ClientSetup.OPEN_RELATIONSHIP_GUI.getKey());
        NeoForge.EVENT_BUS.post(new InputEvent.Key(GLFW.GLFW_KEY_G, 0, GLFW.GLFW_PRESS, 0));
        if (!(mc.screen instanceof RelationshipScreen)) throw new IllegalStateException("G did not open the relationships menu");
    }
}
