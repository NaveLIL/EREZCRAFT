package pro.erez.darktest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.linceros.couplesmod.attachment.RelationshipData;
import com.linceros.couplesmod.client.JournalScreen;
import com.linceros.couplesmod.client.RelationshipDataCache;
import com.linceros.couplesmod.client.RelationshipScreen;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pro.erez.clientui.DarkTheme;

@Mod("erez_dark_probe")
@EventBusSubscriber(modid = "erez_dark_probe", value = Dist.CLIENT)
public final class NativeCheck {
    private static int stage, ticks;
    private static boolean done;
    private static final JsonArray captures = new JsonArray();
    private static final JsonObject proof = new JsonObject();
    private static void need(boolean ok, String message) { if (!ok) throw new IllegalStateException(message); }
    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        captures.add(name);
    }
    private static void press(Minecraft mc, String key) {
        String label = I18n.get(key);
        for (var child : mc.screen.children()) if (child instanceof Button b && b.active && b.visible && b.getMessage().getString().equals(label)) { b.onPress(); return; }
        throw new IllegalStateException("Missing button: " + label);
    }
    private static void readBook(Minecraft mc) {
        var page = Component.literal("Дневник Междуморья\n\n").withStyle(ChatFormatting.DARK_BLUE)
            .append(Component.literal("Тёмная страница. Кириллица, числа 12345 и обычный текст.").withStyle(ChatFormatting.BLACK));
        mc.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(List.of(page,
            Component.literal("Вторая страница\n\nЛистание работает. EREZ Dev")))));
    }
    private static void journal(Minecraft mc) {
        RelationshipDataCache.status = RelationshipData.Status.MARRIED;
        RelationshipDataCache.partnerUuid = mc.player.getUUID();
        RelationshipDataCache.level = 10;
        RelationshipDataCache.xp = 123;
        RelationshipDataCache.startDate = System.currentTimeMillis() - 365L * 86400000;
        RelationshipDataCache.kisses = 42;
        RelationshipDataCache.gifts = 17;
        RelationshipDataCache.sharedBeds = 9;
        mc.setScreen(new JournalScreen(new RelationshipData(RelationshipData.Status.MARRIED,
            java.util.Optional.of(mc.player.getUUID()), 10, 123, 0, 0,
            RelationshipDataCache.startDate, 42, 17, 9)));
    }
    private static void editBook(Minecraft mc) {
        ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
        book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.of(Filterable.passThrough("Наш общий дом.\n\nЗапись в книге на русском."))));
        mc.player.setItemInHand(InteractionHand.MAIN_HAND, book);
        mc.setScreen(new BookEditScreen(mc.player, book, InteractionHand.MAIN_HAND));
        mc.screen.charTyped('Я', 0);
    }
    private static void selectText(Minecraft mc) throws Exception {
        var field = BookEditScreen.class.getDeclaredField("pageEdit"); field.setAccessible(true);
        var edit = (net.minecraft.client.gui.font.TextFieldHelper) field.get(mc.screen);
        edit.setSelectionRange(0, 9);
        var clear = BookEditScreen.class.getDeclaredMethod("clearDisplayCache"); clear.setAccessible(true); clear.invoke(mc.screen);
    }
    private static void shaders(boolean enabled) throws Exception {
        var iris = Class.forName("net.irisshaders.iris.Iris");
        var cfg = iris.getMethod("getIrisConfig").invoke(null);
        cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, enabled);
        cfg.getClass().getMethod("save").invoke(cfg);
        iris.getMethod("reload").invoke(null);
        var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
        need((boolean) api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)) == enabled, "Actual shader state");
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || ++ticks < 50) return;
        try {
            need(mc.gameDirectory.getName().startsWith("dark-theme-native-"), "Isolated profile required");
            mc.mouseHandler.releaseMouse();
            if (Files.exists(mc.gameDirectory.toPath().resolve("cold-optout"))) {
                switch (stage) {
                    case 0 -> {
                        if (!(mc.screen instanceof TitleScreen)) return;
                        need(!DarkTheme.active(), "User opt-out survived restart");
                        capture(mc, "cold-light-menu");
                        proof.addProperty("cold_optout_preserved", true);
                        mc.getResourcePackRepository().addPack(DarkTheme.PACK_ID);
                        mc.options.updateResourcePacks(mc.getResourcePackRepository());
                    }
                    case 1 -> { need(DarkTheme.active(), "Manual re-enable"); mc.createWorldOpenFlows().openWorld("dark-owned", () -> { throw new IllegalStateException("Owned world failed to open"); }); }
                    case 2 -> {
                        if (mc.player == null) {
                            if (mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen) {
                                press(mc, "selectWorld.backupJoinSkipButton");
                            }
                            return;
                        }
                        editBook(mc);
                    }
                    case 3 -> selectText(mc);
                    case 4 -> {
                        capture(mc, "dark-book-selection-verified");
                        proof.addProperty("passed", true);
                        proof.addProperty("selection_display_cache_invalidated", true);
                        proof.addProperty("manual_reenable", true);
                        Files.writeString(mc.gameDirectory.toPath().resolve("dark-theme-cold.json"), proof.toString());
                        done = true; mc.stop();
                    }
                }
                stage++; ticks = 0; return;
            }
            if (stage == 0) {
                if (!(mc.screen instanceof TitleScreen)) return;
                need(DarkTheme.active(), "Theme selected automatically");
                need(Files.exists(mc.gameDirectory.toPath().resolve("config/erezcraft-dark-theme.initialized")), "One-time marker");
                need(ModList.get().isLoaded("distanthorizons"), "Full pack with DH");
                capture(mc, "dark-title");
                mc.setScreen(new OptionsScreen(mc.screen, mc.options));
            } else if (stage == 1) {
                capture(mc, "dark-options");
                var rules = new GameRules(); rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, null);
                mc.createWorldOpenFlows().createFreshLevel("dark-owned",
                    new LevelSettings("Dark theme acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261118, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            } else {
                if (mc.player == null) return;
                switch (stage) {
                    case 2 -> mc.setScreen(new InventoryScreen(mc.player));
                    case 3 -> { capture(mc, "dark-inventory"); mc.setScreen(new ContainerScreen(ChestMenu.threeRows(1, mc.player.getInventory(), new SimpleContainer(27)), mc.player.getInventory(), Component.literal("Хранилище"))); }
                    case 4 -> { capture(mc, "dark-chest"); readBook(mc); }
                    case 5 -> { capture(mc, "dark-book-read"); need(((BookViewScreen) mc.screen).setPage(1), "Book page turn"); }
                    case 6 -> {
                        capture(mc, "dark-book-page2");
                        editBook(mc);
                    }
                    case 7 -> {
                        capture(mc, "dark-book-edit");
                        selectText(mc);
                    }
                    case 8 -> { capture(mc, "dark-book-selection"); press(mc, "book.signButton"); for (char c : "Междуморье".toCharArray()) mc.screen.charTyped(c, 0); }
                    case 9 -> { capture(mc, "dark-book-sign"); journal(mc); }
                    case 10 -> { capture(mc, "dark-couples-journal"); mc.setScreen(new RelationshipScreen(false)); }
                    case 11 -> { capture(mc, "dark-couples-menu"); readBook(mc); shaders(true); }
                    case 12 -> { capture(mc, "dark-book-shaders"); journal(mc); }
                    case 13 -> { capture(mc, "dark-journal-shaders"); mc.reloadResourcePacks(); }
                    case 14 -> { need(DarkTheme.active(), "Theme survived reload"); capture(mc, "dark-journal-reload"); shaders(false); mc.getResourcePackRepository().removePack(DarkTheme.PACK_ID); mc.options.updateResourcePacks(mc.getResourcePackRepository()); readBook(mc); }
                    case 15 -> { need(!DarkTheme.active(), "Theme disabled"); capture(mc, "light-book-optout"); journal(mc); }
                    case 16 -> { capture(mc, "light-journal-optout"); mc.reloadResourcePacks(); }
                    case 17 -> {
                        need(!DarkTheme.active(), "Opt-out survived reload");
                        proof.addProperty("passed", true); proof.addProperty("auto_enabled", true); proof.addProperty("reload", true);
                        proof.addProperty("shader_on_off", true); proof.addProperty("optout", true); proof.addProperty("full_pack_dh", true);
                        proof.add("screenshots", captures);
                        Files.writeString(mc.gameDirectory.toPath().resolve("dark-theme-validation.json"), proof.toString());
                        Files.writeString(mc.gameDirectory.toPath().resolve("cold-optout"), "restart check");
                        done = true; mc.stop();
                    }
                }
            }
            stage++; ticks = 0;
        } catch (Throwable failure) { done = true; failure.printStackTrace(); mc.stop(); }
    }
}
