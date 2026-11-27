package pro.erez.interstice.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.interstice.vehicle.VehicleAccess;

/** Visible controls and crate faces share one resolver on the client and server. */
public final class SkatInteractions {
    public record Target(BlockPos origin,String kind,String id,String label,int value){}
    public static Target target(Level world,BlockState state,BlockPos pos,BlockHitResult hit){
        if(!state.hasProperty(SkatData.CELL))return null;
        var origin=pos.subtract(SkatData.cell(state.getValue(SkatData.CELL)).pos());
        var point=hit.getLocation().subtract(origin.getX(),origin.getY(),origin.getZ());
        // Sable's interaction packets use plot coordinates; a main-view ray can
        // still carry a world-space location. Resolve both without changing it.
        if(Math.abs(point.x)>32||Math.abs(point.y)>24||Math.abs(point.z)>32){var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(world,pos);if(body!=null)point=body.logicalPose().transformPositionInverse(hit.getLocation()).subtract(origin.getX(),origin.getY(),origin.getZ());}
        for(var a:SkatUsabilityData.ACCESS)if(a.bounds().contains(point)){
            if(a.cell()>=0){var s=world.getBlockState(origin.offset(SkatData.cell(a.cell()).pos()));if(!s.hasProperty(SkatData.CELL)||s.getValue(SkatData.CELL)!=a.cell())continue;}
            return new Target(origin,a.kind(),a.id(),a.label(),a.bay());
        }
        var cargo=SkatData.cargoAt(point.x,point.y,point.z);
        if(cargo!=null)return new Target(origin,"crate","",cargo.index()==0?"fuel_intake":"cargo_crate",cargo.index());
        var c=SkatData.cell(state.getValue(SkatData.CELL));
        if(!c.opening().isEmpty())for(var b:c.closed())if(new AABB(b[0],b[1],b[2],b[3],b[4],b[5]).move(c.pos()).inflate(.06).contains(point))return new Target(origin,c.opening(),"",c.opening().equals("doors")?"cabin_doors":"hold_hatch",-1);
        return null;
    }
    public static InteractionResult use(Level world,Player player,Target target){
        if(target==null)return InteractionResult.PASS;
        if(!(player instanceof ServerPlayer p))return InteractionResult.sidedSuccess(world.isClientSide);
        if(!(world.getBlockEntity(target.origin().offset(0,4,-6)) instanceof SkatHelmEntity helm)||!VehicleAccess.require(p,helm))return InteractionResult.CONSUME;
        return switch(target.kind()){
            case "crate"->{openCargo(p,target.origin(),target.value());yield InteractionResult.CONSUME;}
            case "fuel"->{openCargo(p,target.origin(),0);yield InteractionResult.CONSUME;}
            case "cargo"->{PacketDistributor.sendToPlayer(p,new SkatNetwork.CargoPanel(target.origin(),target.id()));yield InteractionResult.CONSUME;}
            case "doors","hatch"->SkatOpeningBlock.toggle(world,target.origin(),target.kind(),p);
            case "horn"->{helm.soundEffects.horn(p,helm);yield InteractionResult.CONSUME;}
            case "workbench","grindstone","stonecutter"->{SkatWorkshops.open(p,target.origin(),target.kind());yield InteractionResult.CONSUME;}
            default->InteractionResult.PASS;
        };
    }
    public static void select(ServerPlayer player,BlockPos origin,String id,int button){
        var world=player.serverLevel();if(!world.hasChunkAt(origin.offset(0,4,-6)))return;
        var a=SkatUsabilityData.byId(id);if(a==null||!a.kind().equals("cargo"))return;
        if(!(world.getBlockEntity(origin.offset(0,4,-6)) instanceof SkatHelmEntity helm)||!helm.origin().equals(origin)||!VehicleAccess.require(player,helm))return;
        var centre=a.bounds().getCenter().add(origin.getX(),origin.getY(),origin.getZ());var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(helm);if(body!=null)centre=body.logicalPose().transformPosition(centre);
        if(player.distanceToSqr(centre)>64)return;
        int index=SkatUsabilityData.cargoIndex(a.bay(),button);if(index>=0)openCargo(player,origin,index);
    }
    private static void openCargo(ServerPlayer player,BlockPos origin,int index){
        if(index<0||index>=SkatData.CARGO.size())return;var pos=origin.offset(SkatData.CARGO.get(index).anchor());
        if(player.level().hasChunkAt(pos)&&player.level().getBlockEntity(pos) instanceof SkatCargoEntity cargo&&cargo.stillValid(player))player.openMenu(cargo);
        else player.displayClientMessage(Component.translatable("interstice.skat.access_unavailable"),true);
    }
    private SkatInteractions(){}
}
