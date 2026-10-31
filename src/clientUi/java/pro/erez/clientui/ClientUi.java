package pro.erez.clientui;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-only branding; no networking, player identity or world state. */
@Mod(value = ClientUi.ID, dist = Dist.CLIENT)
public final class ClientUi {
    public static final String ID = "erezcraft_ui";
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue COMPACT_TAB;
    public static final ModConfigSpec.BooleanValue BRANDED_MENU;
    public static final ModConfigSpec.BooleanValue BRANDED_LOADING;
    static {
        var builder = new ModConfigSpec.Builder();
        COMPACT_TAB = builder.comment("Use the compact EREZCRAFT player list. Disable to restore vanilla Tab.",
                "Servers using a player-list scoreboard objective always keep the vanilla scoreboard display.")
                .translation("config.erezcraft_ui.compactPlayerList")
                .define("compactPlayerList", true);
        BRANDED_MENU=builder.comment("Use the EREZCRAFT title screen.").define("brandedMenu",true);
        BRANDED_LOADING=builder.comment("Use the EREZCRAFT resource-loading screen.").define("brandedLoading",true);
        SPEC = builder.build();
    }
    public ClientUi(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
    public static boolean menuEnabled(){return !Boolean.getBoolean("erezcraft.ui.vanilla")&&(!SPEC.isLoaded()||BRANDED_MENU.get());}
    public static boolean loadingEnabled(){return !Boolean.getBoolean("erezcraft.ui.vanilla")&&(!SPEC.isLoaded()||BRANDED_LOADING.get());}
}
