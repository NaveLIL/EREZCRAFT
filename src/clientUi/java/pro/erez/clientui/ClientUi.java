package pro.erez.clientui;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client presentation and local Discord activity. Vehicle actions keep the core's authorization. */
@Mod(value = ClientUi.ID, dist = Dist.CLIENT)
public final class ClientUi {
    public static final String ID = "erezcraft_ui";
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue COMPACT_TAB;
    public static final ModConfigSpec.BooleanValue BRANDED_MENU;
    public static final ModConfigSpec.BooleanValue BRANDED_LOADING;
    public static final ModConfigSpec.BooleanValue VEHICLE_UI;
    public static final ModConfigSpec.BooleanValue DISCORD_PRESENCE;
    public static final ModConfigSpec.BooleanValue DISCORD_DETAILS;
    public static final ModConfigSpec.BooleanValue VEHICLE_SOUNDS,VEHICLE_RADIO;
    public static final ModConfigSpec.DoubleValue VEHICLE_SOUND_VOLUME,RADIO_VOLUME;
    static {
        var builder = new ModConfigSpec.Builder();
        COMPACT_TAB = builder.comment("Use the compact EREZCRAFT player list. Disable to restore vanilla Tab.",
                "Servers using a player-list scoreboard objective always keep the vanilla scoreboard display.")
                .translation("config.erezcraft_ui.compactPlayerList")
                .define("compactPlayerList", true);
        BRANDED_MENU=builder.comment("Use the EREZCRAFT title screen.").define("brandedMenu",true);
        BRANDED_LOADING=builder.comment("Use the EREZCRAFT resource-loading screen.").define("brandedLoading",true);
        VEHICLE_UI=builder.comment("Use the approved vehicle panels and compact HUD.").translation("config.erezcraft_ui.vehicleUi").define("vehicleUi",true);
        DISCORD_PRESENCE=builder.comment("Show EREZCRAFT in the running Discord desktop client's activity.").translation("config.erezcraft_ui.discordPresence").define("discordPresence",true);
        DISCORD_DETAILS=builder.comment("Include current activity, dimension and official-server online count. No coordinates, player names or private server addresses are shared.").translation("config.erezcraft_ui.discordDetails").define("discordDetails",true);
        VEHICLE_SOUNDS=builder.comment("Spatial engine, tyre and mechanism sounds.").translation("config.erezcraft_ui.vehicleSounds").define("vehicleSounds",true);
        VEHICLE_SOUND_VOLUME=builder.translation("config.erezcraft_ui.vehicleSoundVolume").defineInRange("vehicleSoundVolume",.65,0.,1.);
        VEHICLE_RADIO=builder.comment("Allow vehicle radio. The shared Voice Chat relay is used when supported by the server; direct reception is the compatibility fallback. Off by default on each vehicle.").translation("config.erezcraft_ui.vehicleRadio").define("vehicleRadio",true);
        RADIO_VOLUME=builder.translation("config.erezcraft_ui.radioVolume").defineInRange("radioVolume",.45,0.,1.);
        SPEC = builder.build();
    }
    public ClientUi(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
    public static boolean menuEnabled(){return !Boolean.getBoolean("erezcraft.ui.vanilla")&&(!SPEC.isLoaded()||BRANDED_MENU.get());}
    public static boolean loadingEnabled(){return !Boolean.getBoolean("erezcraft.ui.vanilla")&&(!SPEC.isLoaded()||BRANDED_LOADING.get());}
    public static boolean vehicleEnabled(){return !Boolean.getBoolean("erezcraft.ui.vanilla")&&(!SPEC.isLoaded()||VEHICLE_UI.get())&&net.neoforged.fml.ModList.get()!=null&&net.neoforged.fml.ModList.get().isLoaded("interstice");}
}
