package pro.erez.clientui.vehicle;

import net.minecraft.client.Minecraft;
import pro.erez.interstice.vehicle.EitanSeatEntity;
import pro.erez.interstice.ship.SkatSeatEntity;

/** Physical instruments are the primary interface while driving in first person. */
public final class CockpitView {
    public static boolean eitan(){var mc=Minecraft.getInstance();return mc.player!=null&&mc.options.getCameraType().isFirstPerson()&&mc.player.getVehicle() instanceof EitanSeatEntity seat&&seat.seatIndex()==0;}
    public static boolean pilot(){var mc=Minecraft.getInstance();return eitan()||mc.player!=null&&mc.options.getCameraType().isFirstPerson()&&mc.player.getVehicle() instanceof SkatSeatEntity&&VehicleTelemetry.skat()!=null;}
    private CockpitView(){}
}
