package pro.erez.avatar;

import java.util.*;
import java.io.IOException;
import com.tom.cpm.shared.config.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Migrates the original server-locked PK03 model to a player-selectable model. */
@Mod("erez_cpm_guard")
public final class AvatarCompatibility {
    public static final UUID KIZYA=UUID.fromString("f644c73e-3c3f-4bbd-83e5-074e8c552b31");
    public static final byte[] MODEL=read();
    public static boolean assignmentChanged;
    public AvatarCompatibility(){NeoForge.EVENT_BUS.addListener(AvatarCompatibility::started);}
    private static byte[] read(){try(var in=AvatarCompatibility.class.getResourceAsStream("/avatars/kizya_PK03.cpmdata")){
        var bytes=Objects.requireNonNull(in,"Personal model resource").readAllBytes();if(bytes.length==0||bytes.length>30*1024)throw new IllegalStateException("Personal CPM payload size");return bytes;
    }catch(IOException e){throw new ExceptionInInitializerError(e);}}
    public static void started(ServerStartedEvent event){
        if (!event.getServer().isDedicatedServer()) return;
        var config = ModConfig.getWorldConfig();
        assignmentChanged = unlockPk03(config);
        if (assignmentChanged) {
            config.save();
        }
    }

    static boolean unlockPk03(com.tom.cpl.config.ModConfigFile config) {
        var skins = config.getEntry(ConfigKeys.SERVER_SKINS);
        if (!skins.hasEntry(KIZYA.toString())) return false;
        var model = skins.getEntry(KIZYA.toString());
        String original = Base64.getEncoder().encodeToString(MODEL);
        if (!original.equals(model.getString(ConfigKeys.MODEL, null)) || !model.getBoolean(ConfigKeys.FORCED, false)) {
            return false;
        }
        model.setBoolean(ConfigKeys.FORCED, false);
        return true;
    }
}
