package pro.erez.interstice.ship;

import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.level.Level;
import pro.erez.interstice.vehicle.VehicleAccess;

/** Vanilla crafting/repair recipes, with moving-ship reach and effect positions. */
public final class SkatWorkshops {
    public static boolean valid(Player p,Level world,BlockPos station,int cell){
        if(p.level()!=world||!world.hasChunkAt(station))return false;var state=world.getBlockState(station);
        if(!state.hasProperty(SkatData.CELL)||state.getValue(SkatData.CELL)!=cell||!VehicleAccess.allowed(p,VehicleAccess.anchor(world,station)))return false;
        var at=station.getCenter();var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(world,station);if(body!=null)at=body.logicalPose().transformPosition(at);
        return p.distanceToSqr(at)<=64;
    }
    public static ContainerLevelAccess effects(Level world,BlockPos station){return new ContainerLevelAccess(){
        @Override public <T> Optional<T> evaluate(BiFunction<Level,BlockPos,T> action){var at=station.getCenter();var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(world,station);if(body!=null)at=body.logicalPose().transformPosition(at);return Optional.ofNullable(action.apply(world,BlockPos.containing(at)));}
    };}
    public static void open(ServerPlayer p,BlockPos origin,String kind){
        for(var u:SkatUsabilityData.UTILITIES)if(u.kind().equals(kind)){
            var station=origin.offset(u.anchor());if(!valid(p,p.level(),station,u.cell()))return;
            p.openMenu(new SimpleMenuProvider((id,inv,player)->switch(kind){
                case "workbench"->new SkatWorkshopMenus.Crafting(id,inv,p.level(),station,u.cell());
                case "grindstone"->new SkatWorkshopMenus.Grind(id,inv,p.level(),station,u.cell());
                default->new SkatWorkshopMenus.Stone(id,inv,p.level(),station,u.cell());
            },Component.translatable("interstice.skat."+kind)));return;
        }
    }
    private SkatWorkshops(){}
}
