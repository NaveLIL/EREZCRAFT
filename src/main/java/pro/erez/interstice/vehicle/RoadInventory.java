package pro.erez.interstice.vehicle;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.items.*;

/** Six labelled rows. Manual menus and automation share the same insert filter. */
public final class RoadInventory extends ItemStackHandler {
    public static final int FILL=0,BASE=1,SURFACE=2,BRIDGE=3,FUEL=4,OUTPUT=5;
    private final Runnable dirty;
    public RoadInventory(Runnable dirty){super(54);this.dirty=dirty;}
    public static boolean accepts(int row,ItemStack stack){return switch(row){
        case FILL->stack.is(Items.DIRT)||stack.is(Items.COBBLESTONE)||stack.is(Items.COBBLED_DEEPSLATE)||stack.is(Items.GRAVEL);
        case BASE->stack.is(Items.GRAVEL);
        case SURFACE->stack.is(Rd01Vehicles.MIX.get());
        case BRIDGE->stack.is(Rd01Vehicles.BRIDGE_MODULE.get());
        case FUEL->stack.getBurnTime(null)>0;
        default->false;
    };}
    @Override public boolean isItemValid(int slot,ItemStack stack){return !stack.isEmpty()&&accepts(slot/9,stack);}
    @Override protected void onContentsChanged(int slot){dirty.run();}
    public int count(int row){int count=0;for(int i=row*9;i<(row+1)*9;i++)if(accepts(row,stacks.get(i)))count+=stacks.get(i).getCount();return count;}
    public int refuel(int capacity){for(int i=36;i<45;i++){var s=stacks.get(i);int burn=s.getBurnTime(null);if(burn>0&&burn<=capacity){var remaining=s.copyWithCount(1).getCraftingRemainingItem();var returns=remaining.isEmpty()?List.<ItemStack>of():List.of(remaining);if(!canCollect(returns))continue;extractItem(i,1,false);collect(returns,false);return burn;}}return 0;}
    public record Taken(int slot,ItemStack stack){}
    public List<Taken> take(int[] requirements){
        for(int row=0;row<requirements.length;row++)if(count(row)<requirements[row])return null;
        var taken=new ArrayList<Taken>();for(int row=0;row<requirements.length;row++){
            int left=requirements[row];for(int i=row*9;i<(row+1)*9&&left>0;i++)if(accepts(row,stacks.get(i))){var part=extractItem(i,Math.min(left,stacks.get(i).getCount()),false);left-=part.getCount();taken.add(new Taken(i,part));}
        }return taken;
    }
    public void refund(List<Taken> taken){for(var t:taken){var remaining=insertItem(t.slot,t.stack.copy(),false);for(int i=t.slot/9*9;i<(t.slot/9+1)*9&&!remaining.isEmpty();i++)remaining=insertItem(i,remaining,false);if(!remaining.isEmpty())throw new IllegalStateException("RD01 reserved inventory space was changed");}}
    /** Stage cancellation in a private copy so a full inventory cannot lose items. */
    public boolean settle(List<Taken> returned,List<ItemStack> collected){
        var staged=new RoadInventory(()->{});for(int i=0;i<54;i++)staged.setStackInSlot(i,stacks.get(i).copy());
        try{staged.refund(returned);}catch(IllegalStateException full){return false;}
        if(!staged.collect(collected,false))return false;
        for(int i=0;i<54;i++)setStackInSlot(i,staged.getStackInSlot(i));return true;
    }
    /** Called on the server thread in the same operation as the actual insertion. */
    public boolean canCollect(List<ItemStack> items){return collect(items,true);}
    public boolean collect(List<ItemStack> items,boolean simulate){
        var target=new ItemStackHandler(9);for(int i=0;i<9;i++)target.setStackInSlot(i,stacks.get(45+i).copy());
        for(var item:items){var remaining=item.copy();for(int i=0;i<9&&!remaining.isEmpty();i++)remaining=target.insertItem(i,remaining,false);if(!remaining.isEmpty())return false;}
        if(!simulate)for(int i=0;i<9;i++)setStackInSlot(45+i,target.getStackInSlot(i));return true;
    }
    public IItemHandler automation(){return new IItemHandler(){
        public int getSlots(){return 54;}public ItemStack getStackInSlot(int slot){return RoadInventory.this.getStackInSlot(slot);}
        public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return RoadInventory.this.insertItem(slot,stack,simulate);}
        public ItemStack extractItem(int slot,int amount,boolean simulate){return slot>=45?RoadInventory.this.extractItem(slot,amount,simulate):ItemStack.EMPTY;}
        public int getSlotLimit(int slot){return 64;}public boolean isItemValid(int slot,ItemStack stack){return RoadInventory.this.isItemValid(slot,stack);}
    };}
    public static ListTag saveTaken(List<Taken> taken,HolderLookup.Provider provider){var list=new ListTag();for(var t:taken){var n=new CompoundTag();n.putInt("Slot",t.slot);n.put("Item",t.stack.save(provider));list.add(n);}return list;}
    public static List<Taken> readTaken(ListTag list,HolderLookup.Provider provider){var taken=new ArrayList<Taken>();for(var tag:list){var t=(CompoundTag)tag;int slot=t.getInt("Slot");if(slot<0||slot>=45)throw new IllegalArgumentException("RD01 reservation slot");taken.add(new Taken(slot,ItemStack.parseOptional(provider,t.getCompound("Item"))));}return taken;}
}
