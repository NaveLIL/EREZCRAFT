package pro.erez.clientui.vehicle;
import net.minecraft.network.chat.Component;
public final class VehicleFeedback {
    private static Component text=Component.empty();private static long until;
    public static void accept(Component value){text=value.copy();until=System.nanoTime()+5_000_000_000L;}
    public static String current(){return System.nanoTime()<until?text.getString():null;}
    public static void reset(){text=Component.empty();until=0;}
    private VehicleFeedback(){}
}
