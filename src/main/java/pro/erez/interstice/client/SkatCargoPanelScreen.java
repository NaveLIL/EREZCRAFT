package pro.erez.interstice.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import pro.erez.interstice.ship.*;

/** A loading port selects existing holds; it never owns copies of their items. */
public final class SkatCargoPanelScreen extends Screen {
    private final BlockPos origin;private final String accessId;
    public SkatCargoPanelScreen(BlockPos origin,String id){super(Component.translatable("interstice.skat.cargo_port"));this.origin=origin;accessId=id;}
    @Override protected void init(){var a=SkatUsabilityData.byId(accessId);if(a==null)return;
        for(int i=0;i<6;i++){int button=i,index=SkatUsabilityData.cargoIndex(a.bay(),i);var text=index==0?Component.translatable("interstice.skat.fuel_intake"):Component.translatable("interstice.skat.crate_number",index+1);
            addRenderableWidget(Button.builder(text,b->PacketDistributor.sendToServer(new SkatNetwork.CargoSelect(origin,accessId,button))).bounds(width/2-126+(i%2)*130,height/2-33+(i/2)*28,122,22).build());}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){renderBackground(g,mx,my,dt);int x=width/2-140,y=height/2-78;
        g.fill(x-2,y-2,x+282,y+156,0xff101b21);g.fill(x,y,x+280,y+154,0xff1c2a30);g.fill(x,y,x+280,y+1,0xff75c6c2);g.fill(x,y+153,x+280,y+154,0xff8c7959);
        g.drawString(font,title,x+14,y+12,0xffb8d9d6,false);g.drawString(font,Component.translatable("interstice.skat.loading_hint"),x+14,y+28,0xffc8b58b,false);
        for(var widget:renderables)widget.render(g,mx,my,dt);
        g.drawString(font,Component.translatable("interstice.skat.stairs_hint"),x+14,y+130,0xffb8d9d6,false);
    }
}
