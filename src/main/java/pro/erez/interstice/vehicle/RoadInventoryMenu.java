package pro.erez.interstice.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.*;

public final class RoadInventoryMenu extends AbstractContainerMenu {
    public final BlockPos controllerPos;private final Rd01Controller controller;
    public RoadInventoryMenu(int id,Inventory player,RegistryFriendlyByteBuf data){this(id,player,data.readBlockPos(),null);}
    public RoadInventoryMenu(int id,Inventory player,BlockPos pos,Rd01Controller vehicle){
        super(Rd01Vehicles.INVENTORY_MENU.get(),id);controllerPos=pos;controller=vehicle;
        var handler=vehicle==null?new ItemStackHandler(54):vehicle.inventory;
        for(int row=0;row<6;row++)for(int col=0;col<9;col++)addSlot(new SlotItemHandler(handler,row*9+col,102+col*18,18+row*18));
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)addSlot(new Slot(player,col+row*9+9,102+col*18,140+row*18));
        for(int col=0;col<9;col++)addSlot(new Slot(player,col,102+col*18,198));
    }
    @Override public boolean stillValid(Player p){return controller==null||!controller.isRemoved()&&VehicleAccess.reach(p,controller)&&controller.security.allowed(p)&&!controller.working;}
    @Override public ItemStack quickMoveStack(Player p,int index){
        if(index<0||index>=slots.size()||!stillValid(p))return ItemStack.EMPTY;var slot=slots.get(index);if(!slot.hasItem())return ItemStack.EMPTY;var s=slot.getItem();var copy=s.copy();
        if(index<54){if(!moveItemStackTo(s,54,90,true))return ItemStack.EMPTY;}
        else {boolean moved=false;for(int row=0;row<5;row++)if(RoadInventory.accepts(row,s)){moved=moveItemStackTo(s,row*9,(row+1)*9,false);break;}if(!moved)return ItemStack.EMPTY;}
        if(s.isEmpty())slot.setByPlayer(ItemStack.EMPTY);else slot.setChanged();return copy;
    }
}
