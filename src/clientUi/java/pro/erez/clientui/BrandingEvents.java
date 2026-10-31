package pro.erez.clientui;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
@EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT)
public final class BrandingEvents{
    private static boolean serverChecked;
    @SubscribeEvent public static void open(ScreenEvent.Opening e){if(e.getNewScreen()!=null&&e.getNewScreen().getClass()==TitleScreen.class&&ClientUi.menuEnabled()&&!Minecraft.getInstance().isDemo())e.setNewScreen(new ErezTitleScreen());}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){var mc=Minecraft.getInstance();if(!serverChecked&&mc.screen!=null&&mc.getOverlay()==null){serverChecked=true;try{OfficialServer.ensure(mc.gameDirectory.toPath());BrandAssets.readVersion();}catch(Exception ex){LogUtils.getLogger().warn("Official server entry was preserved without modification",ex);}}}
}
