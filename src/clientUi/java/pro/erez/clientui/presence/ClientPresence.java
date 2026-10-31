package pro.erez.clientui.presence;

import java.time.Instant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.resources.language.I18n;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pro.erez.clientui.*;
import pro.erez.clientui.vehicle.VehicleTelemetry;
import pro.erez.interstice.client.EitanClient;
import pro.erez.interstice.ship.SkatSeatEntity;

/** Gather an immutable public summary on the game thread; IPC never runs here. */
@EventBusSubscriber(modid=ClientUi.ID,value=Dist.CLIENT)
public final class ClientPresence {
    private static PresenceWorker worker;
    private static int ticks;
    private static final long STARTED=Instant.now().getEpochSecond();
    private static PresenceActivity.State current;
    public static PresenceWorker worker(){return worker;}
    public static PresenceActivity.State current(){return current;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(++ticks%20!=0)return;
        boolean enabled=ClientUi.SPEC.isLoaded()&&ClientUi.DISCORD_PRESENCE.get()&&!Boolean.getBoolean("erezcraft.presence.disabled");
        if(!enabled){if(worker!=null)worker.offer(null);return;}
        if(worker==null){worker=new PresenceWorker();worker.start();Runtime.getRuntime().addShutdownHook(new Thread(()->worker.close(),"EREZCRAFT presence shutdown"));}
        current=capture();worker.offer(PresenceActivity.encode(current,ClientUi.DISCORD_DETAILS.get(),STARTED));
    }
    private static PresenceActivity.State capture(){
        var mc=Minecraft.getInstance();boolean ru=mc.options.languageCode.startsWith("ru");
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null){String key=mc.getOverlay()!=null?"loading":mc.screen instanceof ConnectScreen?"connecting":"menu";return new PresenceActivity.State(tr(key),tr("tagline"),0,ru);}
        String id=mc.level.dimension().location().toString();
        String realm=tr(id.startsWith("interstice:")?"realm":id.equals("minecraft:overworld")?"overworld":id.equals("minecraft:the_nether")?"nether":id.equals("minecraft:the_end")?"end":"other_realm");
        String detail=tr("exploring");
        if(ModList.get().isLoaded("interstice")){
            var eitan=EitanClient.vehicle();
            if(eitan!=null)detail=tr(eitan.pilot(mc.player)?"eitan_driver":"eitan_crew");
            else if(mc.player.getVehicle() instanceof SkatSeatEntity)detail=tr(VehicleTelemetry.skat()!=null?"skat_driver":"skat_crew");
            else if(mc.screen!=null&&mc.screen.getClass().getName().equals("pro.erez.interstice.client.EngineerScreen"))detail=tr("engineer");
        }
        if(mc.isPaused())detail=tr("paused");
        int online=mc.getCurrentServer()!=null&&OfficialServer.matches(mc.getCurrentServer().ip)&&mc.getConnection()!=null?mc.getConnection().getOnlinePlayers().size():0;
        return new PresenceActivity.State(detail,realm,online,ru);
    }
    private static String tr(String key){String resource="presence.erezcraft_ui."+key;return I18n.exists(resource)?I18n.get(resource):key.equals("tagline")?"EREZCRAFT":"Loading EREZCRAFT";}
    private ClientPresence(){}
}
