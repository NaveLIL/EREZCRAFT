package pro.erez.localetest;

import com.mojang.blaze3d.platform.InputConstants;
import com.tom.cpm.shared.MinecraftClientAccess;
import com.wildfire.gui.screen.WardrobeBrowserScreen;
import com.wildfire.gui.screen.WildfireBreastCustomizationScreen;
import com.wildfire.main.Gender;
import com.wildfire.main.WildfireEventHandler;
import com.wildfire.main.WildfireGender;
import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import org.lwjgl.glfw.GLFW;

@Mod("erez_wildfire_check")
@EventBusSubscriber(modid = "erez_wildfire_check", value = Dist.CLIENT)
public final class WildfireCheck {
    private static int phase;
    private static int ticks;
    private static boolean done;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || mc.getOverlay() != null || ++ticks < 35) return;
        try {
            switch (phase) {
                case 0 -> {
                    if (!(mc.screen instanceof TitleScreen)) return;
                    check(mc.gameDirectory.getName().equals("ntm-native-wildfire"), "Owned fixture");
                    var key = WildfireEventHandler.toggleEditGUI;
                    check(key.getDefaultKey().getValue() == GLFW.GLFW_KEY_F8 && key.isDefault(), "F8 binding");
                    check(Arrays.stream(mc.options.keyMappings).filter(candidate -> candidate.same(key)).count() == 1,
                            "F8 has no competing binding");
                    check(I18n.get(key.getName()).equals("Открыть меню внешности"), "Built-in Russian translation");
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, null);
                    mc.createWorldOpenFlows().createFreshLevel("wildfire-owned",
                            new LevelSettings("Wildfire fixture", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                                    true, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(22, false, false),
                            registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                }
                case 1 -> {
                    if (mc.player == null) return;
                    mc.mouseHandler.releaseMouse();
                    mc.setScreen(null);
                    var key = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F8);
                    KeyMapping.set(key, true);
                    KeyMapping.set(key, false);
                    check(mc.screen instanceof WardrobeBrowserScreen, "F8 opens the actual menu");
                    var settings = WildfireGender.getOrAddPlayerById(mc.player.getUUID());
                    settings.updateGender(Gender.FEMALE);
                    settings.updateBustSize(0.6f);
                }
                case 2 -> {
                    capture(mc, "wildfire-wardrobe");
                    mc.setScreen(new WildfireBreastCustomizationScreen(mc.screen, mc.player.getUUID()));
                    check(mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .anyMatch(button -> button.getMessage().getString().equals("Пресеты")), "Translated tabs");
                }
                case 3 -> {
                    capture(mc, "wildfire-customization");
                    mc.player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                    var box = WildfireGender.getOrAddPlayerById(mc.player.getUUID());
                    box.updateShowBreastsInArmor(false);
                }
                case 4 -> {
                    capture(mc, "wildfire-armored");
                    var loader = MinecraftClientAccess.get().getDefinitionLoader();
                    try (var data = WildfireCheck.class.getResourceAsStream("/avatars/kizya_PK03.cpmdata")) {
                        check(data != null, "Bundled CPM test model");
                        loader.setModel(mc.player.getGameProfile(), data.readAllBytes(), true);
                    }
                }
                case 5 -> {
                    var loaded = MinecraftClientAccess.get().getDefinitionLoader().getLoadedPlayer(mc.player.getGameProfile());
                    if (loaded == null || loaded.getModelDefinition() == null) return;
                    capture(mc, "wildfire-cpm");
                    Files.writeString(mc.gameDirectory.toPath().resolve("wildfire-validation.json"),
                            "{\"passed\":true,\"f8\":true,\"ru\":true,\"armored_preview\":true,\"cpm_model_loaded\":true}");
                    done = true;
                    mc.stop();
                }
                default -> throw new IllegalStateException("Unexpected test phase");
            }
            phase++;
            ticks = 0;
        } catch (Throwable failure) {
            done = true;
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> {});
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new IllegalStateException(what);
    }
}
