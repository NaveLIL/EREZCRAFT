package pro.erez.interstice.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;

/** Native recipe book, repair and cutting controls with the common ship palette. */
public final class SkatWorkshopScreens {
    private static void trim(GuiGraphics g,AbstractContainerMenu menu,int x,int y,int h){
        g.fill(x,y,x+176,y+15,0xff1c2a30);g.fill(x-2,y-2,x+178,y,0xff75c6c2);g.fill(x-2,y,x,y+h,0xff1c2a30);g.fill(x+176,y,x+178,y+h,0xff1c2a30);g.fill(x-2,y+h,x+178,y+h+2,0xff8c7959);
        int inventoryTop=h-94;g.fill(x,y+inventoryTop,x+176,y+h,0xff1c2a30);
        for(int i=Math.max(0,menu.slots.size()-36);i<menu.slots.size();i++){var s=menu.slots.get(i);g.fill(x+s.x-1,y+s.y-1,x+s.x+17,y+s.y+17,0xff526060);g.fill(x+s.x,y+s.y,x+s.x+16,y+s.y+16,0xff111d24);}
    }
    public static final class Crafting extends CraftingScreen {
        public Crafting(CraftingMenu m,Inventory i,Component t){super(m,i,t);}
        @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){super.renderBg(g,dt,mx,my);trim(g,menu,leftPos,topPos,imageHeight);}
        @Override protected void renderLabels(GuiGraphics g,int x,int y){g.drawString(font,title,titleLabelX,titleLabelY,0xffb8d9d6,false);g.drawString(font,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xffc8b58b,false);}
    }
    public static final class Grind extends GrindstoneScreen {
        public Grind(GrindstoneMenu m,Inventory i,Component t){super(m,i,t);}
        @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){super.renderBg(g,dt,mx,my);trim(g,menu,leftPos,topPos,imageHeight);}
        @Override protected void renderLabels(GuiGraphics g,int x,int y){g.drawString(font,title,titleLabelX,titleLabelY,0xffb8d9d6,false);g.drawString(font,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xffc8b58b,false);}
    }
    public static final class Stone extends StonecutterScreen {
        public Stone(StonecutterMenu m,Inventory i,Component t){super(m,i,t);}
        @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){super.renderBg(g,dt,mx,my);trim(g,menu,leftPos,topPos,imageHeight);}
        @Override protected void renderLabels(GuiGraphics g,int x,int y){g.drawString(font,title,titleLabelX,titleLabelY,0xffb8d9d6,false);g.drawString(font,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xffc8b58b,false);}
    }
    private SkatWorkshopScreens(){}
}
