package pro.erez.clientui.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import pro.erez.interstice.client.SkatClient;
import pro.erez.interstice.ship.*;

/** Packet-derived ship state; no world scan or additional packets. */
public final class VehicleTelemetry {
    private static SkatNetwork.Status skat;
    private static long seen;
    private static net.minecraft.client.multiplayer.ClientLevel source;
    public static void reset(){skat=null;source=null;seen=0;}
    public static void accept(SkatNetwork.Status state){skat=state;source=Minecraft.getInstance().level;seen=source==null?0:source.getGameTime();}
    public static SkatNetwork.Status skat(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.level!=source||mc.player==null||skat==null||!skat.active()||mc.level.getGameTime()-seen>40)return null;
        if(!(mc.player.getVehicle() instanceof SkatSeatEntity seat)||!(mc.level.getBlockEntity(skat.helm()) instanceof SkatHelmEntity helm)||!seat.controls(helm))return null;return skat;
    }
    public static int shipFuel(BlockPos helm,boolean port){
        var mc=Minecraft.getInstance();if(mc.level==null)return -1;
        if(mc.level.getBlockEntity(helm) instanceof SkatHelmEntity h&&mc.level.getBlockEntity(h.origin().offset(port?-3:3,6,9)) instanceof SkatEngineEntity engine)return engine.fuelTicks();
        var state=skat();return state!=null&&state.helm().equals(helm)?port?state.leftFuel():state.rightFuel():-1;
    }
    public static String duration(int ticks){if(ticks<0)return "—";long seconds=ticks/20L;return seconds>=3600?String.format(java.util.Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):String.format(java.util.Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);}
    private VehicleTelemetry(){}
}
