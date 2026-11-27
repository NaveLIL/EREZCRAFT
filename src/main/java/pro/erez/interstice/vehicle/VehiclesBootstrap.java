package pro.erez.interstice.vehicle;
import net.neoforged.bus.api.IEventBus;
/** Also serves as the narrowly patched registration hook in the published base. */
public final class VehiclesBootstrap {
    public static void register(IEventBus bus){pro.erez.interstice.ship.SkatShips.register(bus);if(net.neoforged.fml.ModList.get().isLoaded("offroad")){EitanVehicles.register(bus);HummerVehicles.register(bus);Rd01Vehicles.register(bus);}bus.addListener(VehicleNetwork::register);net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW,VehicleContacts::tick);}
    private VehiclesBootstrap(){}
}
