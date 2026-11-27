package pro.erez.interstice.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pro.erez.interstice.vehicle.*;
import java.util.*;

/** Enlarged physical monitor. Same server state; no client-side world edits. */
public final class Rd01Screen extends Screen {
    private final Rd01Controller vehicle;private int tab,left,top,panelWidth;
    private final Set<Integer> held=new HashSet<>();private Button start,chain;
    private static final String[] TABS={"work","route","stock","road","machine"};
    public Rd01Screen(Rd01Controller c){super(Component.literal("EREZ RD-01"));vehicle=c;}
    private static Component label(String key){return Component.translatable("interstice.rd01."+key);}
    private final class Key extends Button {
        Key(Component text,int x,int y,int w,OnPress press){super(x,y,w,21,text,press,DEFAULT_NARRATION);}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){int border=active&&isHoveredOrFocused()?0xffb1d2df:0xff536977;g.fill(getX(),getY(),getX()+width,getY()+height,border);g.fill(getX()+1,getY()+1,getX()+width-1,getY()+height-1,active&&isHoveredOrFocused()?0xff456173:0xff22323e);g.drawCenteredString(font,font.plainSubstrByWidth(getMessage().getString(),width-6),getX()+width/2,getY()+6,active?0xffdfebef:0xff7f939d);}
    }
    private Button button(String key,int x,int y,int w,Runnable action){return addRenderableWidget(new Key(label(key),x,y,w,b->action.run()));}
    private void action(int code,int index){Rd01Client.action(vehicle,code,index);}
    @Override protected void init(){
        panelWidth=Math.min(560,width-16);left=(width-panelWidth)/2;top=Math.max(1,(height-238)/2);int gap=4,tabWidth=(panelWidth-16-gap*4)/5;
        for(int i=0;i<5;i++){final int selected=i;button("tab."+TABS[i],left+8+i*(tabWidth+gap),top+30,tabWidth,()->{tab=selected;rebuildWidgets();});}
        int x=left+10,y=top+80,w=panelWidth-20,half=(w-6)/2,third=(w-12)/3;start=chain=null;
        if(tab==0){
            button("survey",x,y,third,()->action(5,0));start=button("start",x+third+6,y,third,()->{action(6,0);if(!vehicle.automatic)onClose();});button("pause",x+2*(third+6),y,third,()->action(7,0));
            button("auto_toggle",x,y+27,w,()->action(10,0));
            button("cancel_project",x,y+53,half,()->action(12,0));chain=button(vehicle.continuous?"chain_on":"chain_off",x+half+6,y+53,half,()->action(13,0));
        }else if(tab==1){
            int cw=(w-4*(RoadMath.LENGTHS.size()-1))/RoadMath.LENGTHS.size();for(int i=0;i<RoadMath.LENGTHS.size();i++){final int n=RoadMath.LENGTHS.get(i);addRenderableWidget(new Key(Component.literal(n+" м"),x+i*(cw+4),y,cw,b->action(8,n)));}
            String[] grades={"down8","down16","flat","up16","up8"};int gw=(w-16)/5;for(int i=0;i<5;i++){final int grade=i;button("grade."+grades[i],x+i*(gw+4),y+27,gw,()->action(9,grade));}
            button("survey",x,y+54,w,()->action(5,0));
        }else if(tab==2){button("inventory",x,y,w,()->action(11,0));}
        else if(tab==4){
            button("engine",x,y,half,()->action(0,0));button("parking",x+half+6,y,half,()->action(4,0));
            button("lights",x,y+27,half,()->action(1,0));button("door",x+half+6,y+27,half,()->action(2,0));
            button("tools",x,y+54,half,()->action(2,1));button("service",x+half+6,y+54,half,()->action(2,3));
            button("access",x,y+81,half,()->net.neoforged.neoforge.network.PacketDistributor.sendToServer(new VehicleNetwork.Request(vehicle.getBlockPos(),0,"")));
            button("exit",x+half+6,y+81,half,()->{action(3,0);onClose();});
        }
    }
    private void line(GuiGraphics g,String text,int y,int colour){g.drawString(font,font.plainSubstrByWidth(text,panelWidth-24),left+12,top+y,colour,false);}
    private String translated(String key,Object... args){return Component.translatable("interstice.rd01."+key,args).getString();}
    @Override public void tick(){if(vehicle.isRemoved()||Minecraft.getInstance().player==null){onClose();return;}if(start!=null)start.active=vehicle.powered()&&!vehicle.working&&!vehicle.status.equals("complete");if(chain!=null){chain.active=vehicle.automatic;chain.setMessage(label(vehicle.continuous?"chain_on":"chain_off"));}}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        super.renderBackground(g,mx,my,partial);
        g.fill(left-1,top-1,left+panelWidth+1,top+239,0xff526c7d);g.fill(left,top,left+panelWidth,top+238,0xff101a22);
        line(g,"EREZ RD-01 · EREZ Dev",10,0xffbfdbe5);
        line(g,translated("status."+vehicle.status),60,0xffe7c28a);
        if(tab==0){
            line(g,translated(vehicle.automatic?"auto_on":"auto_off"),159,0xffb9cdd6);
            line(g,vehicle.continuous||vehicle.completedMetres>0?translated("chain_progress",vehicle.completedMetres+vehicle.finished,vehicle.finished,vehicle.routeLength):translated("progress",vehicle.finished,vehicle.routeLength,vehicle.prepared),175,0xffe0e8eb);
            profile(g,top+191,28);
        }else if(tab==1){
            line(g,translated("route_summary",vehicle.routeLength,vehicle.routeLength+12),169,0xffb9cdd6);
            line(g,translated("estimate",vehicle.estimateBase,vehicle.estimateMix,vehicle.estimateBridge),185,0xffb9cdd6);
            line(g,translated("straight_route"),204,0xffb9cdd6);
        }else if(tab==2){
            String[] names={"fill","base","surface","bridge","fuel","output"};for(int i=0;i<6;i++)line(g,translated("stock."+names[i])+": "+vehicle.stock[i],115+i*17,0xffb9cdd6);
        }else if(tab==3){
            line(g,translated("road_width"),86,0xffe0e8eb);line(g,translated("road_profile"),104,0xffb9cdd6);
            line(g,translated("road_layers"),122,0xffb9cdd6);line(g,translated("road_static"),140,0xffb9cdd6);
            profile(g,top+165,50);
        }else if(tab==4){line(g,translated("machine_state",vehicle.engine?"ON":"OFF",vehicle.parking()?"P":"N",vehicle.fuelTicks/20),201,0xffb9cdd6);}
        line(g,translated("controls"),225,0xff9eb9c7);super.render(g,mx,my,partial);
    }
    // Screen.render invokes this after our content; blur only the world beforehand.
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void profile(GuiGraphics g,int y,int h){
        int x=left+12,w=panelWidth-24;g.fill(x,y,x+w,y+h,0xff172630);if(vehicle.terrain.length==0||vehicle.surveyed==0)return;
        int count=Math.min(vehicle.surveyed,vehicle.terrain.length),min=vehicle.roadTop16-16,max=vehicle.roadTop16+16;
        for(int i=0;i<count;i++){min=Math.min(min,vehicle.terrain[i]);max=Math.max(max,vehicle.terrain[i]);int planned=vehicle.roadTop16+RoadMath.profile(Math.min(i,vehicle.routeLength),vehicle.routeLength,vehicle.routeGrade);min=Math.min(min,planned);max=Math.max(max,planned);}
        max+=8;min-=8;int range=Math.max(16,max-min);
        for(int pixel=0;pixel<w;pixel++){int i=(int)(pixel/(double)w*vehicle.terrain.length);if(i>=count)continue;int ground=y+h-2-(vehicle.terrain[i]-min)*(h-4)/range;int height=vehicle.roadTop16+RoadMath.profile(Math.min(i,vehicle.routeLength),vehicle.routeLength,vehicle.routeGrade);int road=y+h-2-(height-min)*(h-4)/range;g.fill(x+pixel,ground,x+pixel+1,y+h,0xff56645b);g.fill(x+pixel,road,x+pixel+1,road+1,0xffb0d5e2);}
    }
    @Override public boolean keyPressed(int key,int scan,int mods){if(control(key,scan)){held.add(key);if(minecraft.options.keyJump.matches(key,scan))action(7,0);return true;}return super.keyPressed(key,scan,mods);}
    @Override public boolean keyReleased(int key,int scan,int mods){held.remove(key);return super.keyReleased(key,scan,mods);}
    private boolean control(int key,int scan){var o=minecraft.options;return o.keyUp.matches(key,scan)||o.keyDown.matches(key,scan)||o.keyLeft.matches(key,scan)||o.keyRight.matches(key,scan)||o.keyJump.matches(key,scan)||o.keySprint.matches(key,scan);}
    private boolean down(net.minecraft.client.KeyMapping key){return held.stream().anyMatch(k->key.matches(k,0));}
    public int forward(){return (down(minecraft.options.keyUp)?1:0)-(down(minecraft.options.keyDown)?1:0);}
    public int turn(){return (down(minecraft.options.keyLeft)?1:0)-(down(minecraft.options.keyRight)?1:0);}
    public boolean braking(){return down(minecraft.options.keyJump);}
    @Override public void removed(){held.clear();}
    @Override public boolean isPauseScreen(){return false;}
}
