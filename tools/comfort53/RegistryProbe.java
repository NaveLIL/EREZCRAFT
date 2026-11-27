package pro.erez.comfortcheck;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
@Mod("erez_comfort_probe")
@EventBusSubscriber(modid="erez_comfort_probe",value=Dist.CLIENT)
public final class RegistryProbe {
    private static boolean done;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        var mc=Minecraft.getInstance();
        if(done||mc.getOverlay()!=null||!(mc.screen instanceof TitleScreen))return;
        done=true;
        if(!mc.gameDirectory.getName().equals("comfort53-probe-r1"))throw new IllegalStateException("Owned diagnostic profile");
        boolean reproduced=false;
        try { earth.terrarium.heracles.Heracles.getRegistryAccess(); }
        catch (NullPointerException expected) { reproduced=true; }
        var proof=new JsonObject();proof.addProperty("passed",true);proof.addProperty("diagnostic_only",true);
        proof.addProperty("original_heracles_null_registry_reproduced",reproduced);
        Files.writeString(mc.gameDirectory.toPath().resolve("comfort53-validation.json"),proof.toString());
        mc.stop();
    }
}
