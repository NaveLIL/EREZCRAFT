package pro.erez.interstice.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.level.Level;

/** All slot, recipe-book, quick-move, XP and ingredient rules remain vanilla. */
public final class SkatWorkshopMenus {
    public static final class Crafting extends CraftingMenu {
        private final Level world;private final BlockPos pos;private final int cell;
        public Crafting(int id,Inventory inv){super(id,inv);world=null;pos=BlockPos.ZERO;cell=-1;}
        public Crafting(int id,Inventory inv,Level w,BlockPos p,int c){super(id,inv,SkatWorkshops.effects(w,p));world=w;pos=p;cell=c;}
        @Override public MenuType<?> getType(){return SkatShips.WORKBENCH_MENU.get();}
        @Override public boolean stillValid(Player p){return world==null||SkatWorkshops.valid(p,world,pos,cell);}
    }
    public static final class Grind extends GrindstoneMenu {
        private final Level world;private final BlockPos pos;private final int cell;
        public Grind(int id,Inventory inv){super(id,inv);world=null;pos=BlockPos.ZERO;cell=-1;}
        public Grind(int id,Inventory inv,Level w,BlockPos p,int c){super(id,inv,SkatWorkshops.effects(w,p));world=w;pos=p;cell=c;}
        @Override public MenuType<?> getType(){return SkatShips.GRINDSTONE_MENU.get();}
        @Override public boolean stillValid(Player p){return world==null||SkatWorkshops.valid(p,world,pos,cell);}
    }
    public static final class Stone extends StonecutterMenu {
        private final Level world;private final BlockPos pos;private final int cell;
        public Stone(int id,Inventory inv){super(id,inv);world=null;pos=BlockPos.ZERO;cell=-1;}
        public Stone(int id,Inventory inv,Level w,BlockPos p,int c){super(id,inv,SkatWorkshops.effects(w,p));world=w;pos=p;cell=c;}
        @Override public MenuType<?> getType(){return SkatShips.STONECUTTER_MENU.get();}
        @Override public boolean stillValid(Player p){return world==null||SkatWorkshops.valid(p,world,pos,cell);}
    }
    private SkatWorkshopMenus(){}
}
