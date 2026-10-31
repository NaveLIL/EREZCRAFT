package pro.erez.clientui;
import java.util.*;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.neoforge.client.gui.ModListScreen;

public final class ErezTitleScreen extends TitleScreen{
    public final Map<String,BrandButton> actions=new LinkedHashMap<>();private int left,dockY,dockH;
    public ErezTitleScreen(){super(false);}
    @Override protected void init(){
        BrandAssets.readVersion();actions.clear();left=Math.max(8,width*37/1000);int gap=4,inside=6,available=width-2*left-2*inside;boolean narrow=width<420;int bh=Math.max(18,Math.min(32,height*65/1000));dockH=narrow?bh*2+34:bh+32;dockY=height-dockH-18;
        int primary=narrow?(available-gap)/2:available*36/100,other=narrow?primary:(available-primary-3*gap)/3;
        add("server",tr("server"),left+inside,dockY+inside,primary,bh,true,b->ConnectScreen.startConnecting(this,minecraft,ServerAddress.parseString(OfficialServer.ADDRESS),new ServerData("EREZCRAFT",OfficialServer.ADDRESS,ServerData.Type.OTHER),false,null)).active=minecraft.allowsMultiplayer();
        add("singleplayer",I18n.get("menu.singleplayer"),left+inside+primary+gap,dockY+inside,other,bh,false,b->minecraft.setScreen(new SelectWorldScreen(this)));
        int y=narrow?dockY+inside+bh+gap:dockY+inside,x=narrow?left+inside:left+inside+primary+other+2*gap;
        add("multiplayer",tr("multiplayer"),x,y,other,bh,false,b->minecraft.setScreen(minecraft.options.skipMultiplayerWarning?new JoinMultiplayerScreen(this):new net.minecraft.client.gui.screens.multiplayer.SafetyScreen(this))).active=minecraft.allowsMultiplayer();
        add("options",I18n.get("menu.options"),x+other+gap,y,other,bh,false,b->minecraft.setScreen(new OptionsScreen(this,minecraft.options)));
        int row=dockY+dockH-18,toolWidth=Math.max(32,(available-(narrow?0:100))/4),start=left+inside+available-4*toolWidth;
        add("mods",tr("mods"),start,row,toolWidth-3,14,false,b->minecraft.setScreen(new ModListScreen(this)));
        add("language",I18n.get("options.language"),start+toolWidth,row,toolWidth-3,14,false,b->minecraft.setScreen(new LanguageSelectScreen(this,minecraft.options,minecraft.getLanguageManager())));
        add("accessibility",tr("accessibility"),start+2*toolWidth,row,toolWidth-3,14,false,b->minecraft.setScreen(new AccessibilityOptionsScreen(this,minecraft.options)));
        add("quit",I18n.get("menu.quit"),start+3*toolWidth,row,toolWidth-3,14,false,b->minecraft.stop());
    }
    private BrandButton add(String id,String label,int x,int y,int w,int h,boolean primary,net.minecraft.client.gui.components.Button.OnPress press){var b=addRenderableWidget(new BrandButton(id,label,x,y,w,h,primary,press));actions.put(id,b);return b;}
    @Override public void render(GuiGraphics g,int mx,int my,float p){
        g.fill(0,0,width,height,BrandAssets.BG);BrandAssets.photo(g,false,width,height,1);int size=Math.max(22,Math.min(44,height*84/1000)),top=Math.max(8,height*55/1000),word=Math.min(width/5,190);BrandAssets.emblem(g,left,top,size,1);BrandAssets.wordmark(g,left+size+8,top+2,word,1);
        if(width>=420)BrandAssets.fitted(g,tr("tagline"),left+size+8,top+word*110/980+8,word+30,BrandAssets.ACCENT);
        String dev="EREZ Dev";int dx=width-left-font.width(dev);BrandAssets.text(g,dev,dx,top+5,1,BrandAssets.ACCENT);
        g.fill(left,top+size+8,width-left,top+size+9,BrandAssets.EDGE);
        if(height>=235){BrandAssets.text(g,tr("realm"),left,top+size+26,1.8f,BrandAssets.SAND);BrandAssets.fitted(g,tr("subtitle"),left,top+size+48,width/2,BrandAssets.MUTED);}
        g.fill(left,dockY,width-left,dockY+dockH,BrandAssets.PANEL);g.renderOutline(left,dockY,width-2*left,dockH,BrandAssets.EDGE);if(width>=420)BrandAssets.fitted(g,"mc.erezcraft.com",left+7,dockY+dockH-14,100,BrandAssets.ACCENT);
        for(var b:actions.values())b.render(g,mx,my,p);
        BrandAssets.fitted(g,tr("build")+" "+BrandAssets.version+" · Minecraft 1.21.1",left,height-10,Math.max(60,width-2*left-120),BrandAssets.MUTED);
        BrandAssets.fitted(g,"Minecraft © Mojang AB",Math.max(left,width-left-115),height-10,115,BrandAssets.MUTED);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float p){}
    @Override public void tick(){}
    private static String tr(String key){return I18n.get("menu.erezcraft_ui."+key);}
}
