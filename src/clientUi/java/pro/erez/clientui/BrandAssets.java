package pro.erez.clientui;

import java.util.*;
import java.io.*;
import java.nio.file.*;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Classpath-backed textures also work before the first resource reload completes. */
public final class BrandAssets {
    public static final int BG=0xFF10151A,PANEL=0xF2181C22,EDGE=0xFF45515D,ACCENT=0xFF9CBFCA,TEXT=0xFFE8EDF1,MUTED=0xFFADB9C3,SAND=0xFFEEE4C8;
    private static final Map<String,ResourceLocation> TEXTURES=new HashMap<>();
    private record Label(ResourceLocation id,int width,int height){}
    private static final Map<String,Label> LABELS=new HashMap<>();private static java.awt.Font typeface;
    public static boolean failed;public static String failure="";public static int loadingFrames;public static String version="EREZCRAFT";
    public static void readVersion(){try{Path p=Minecraft.getInstance().gameDirectory.toPath().resolve("config/erezcraft-pack.json");if(Files.size(p)<16384){var d=JsonParser.parseString(Files.readString(p)).getAsJsonObject();String v=d.get("packVersion").getAsString();if(v.matches("[0-9A-Za-z.+_-]{1,64}"))version=v;}}catch(Exception ignored){}}
    private static ResourceLocation texture(String name){return TEXTURES.computeIfAbsent(name,n->{try(var in=BrandAssets.class.getResourceAsStream("/assets/erezcraft_ui/brand/"+n+".png")){var image=NativeImage.read(Objects.requireNonNull(in));var id=ResourceLocation.fromNamespaceAndPath(ClientUi.ID,"brand_dynamic/"+n);Minecraft.getInstance().getTextureManager().register(id,new DynamicTexture(image));return id;}catch(Exception e){failed=true;failure=e.toString();throw new IllegalStateException("Brand texture "+n,e);}});}
    public static int alpha(int color,float opacity){return color&0xffffff|Math.round((color>>>24)*Math.clamp(opacity,0,1))<<24;}
    public static void image(GuiGraphics g,String name,int x,int y,int w,int h,int sx,int sy,int sw,int sh,int tw,int th,float a){if(w<=0||h<=0||a<=0)return;RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();g.setColor(1,1,1,a);g.blit(texture(name),x,y,w,h,(float)sx,(float)sy,sw,sh,tw,th);g.setColor(1,1,1,1);}
    public static void emblem(GuiGraphics g,int x,int y,int size,float a){image(g,"emblem",x,y,size,size,0,0,640,640,640,640,a);}
    public static void wordmark(GuiGraphics g,int x,int y,int w,float a){image(g,"logo",x,y,w,Math.max(1,w*110/980),10,710,980,110,1000,840,a);}
    public static void photo(GuiGraphics g,boolean close,int w,int h,float a){int pw=w,ph=w*1600/3840;if(ph>h*.81){ph=(int)(h*.81);pw=ph*3840/1600;}int y=(h-ph)/2;image(g,close?"friends":"group",(w-pw)/2,y,pw,ph,0,0,3840,1600,3840,1600,a);for(int i=0;i<20;i++){float fade=(20-i)/20f;g.fill(0,y+i*h/400,w,y+(i+1)*h/400+1,alpha(BG,a*fade));g.fill(0,y+ph-(i+1)*h/400,w,y+ph-i*h/400+1,alpha(BG,a*fade));}}
    public static void text(GuiGraphics g,String s,int x,int y,float scale,int color){g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);g.drawString(Minecraft.getInstance().font,s,0,0,color,false);g.pose().popPose();}
    public static void fitted(GuiGraphics g,String s,int x,int y,int maxWidth,int color){float scale=Math.min(1,maxWidth/(float)Math.max(1,Minecraft.getInstance().font.width(s)));text(g,s,x,y,scale,color);}
    // Cold-loading text cannot depend on Minecraft's fonts finishing their reload.
    private static Label label(String s){return LABELS.computeIfAbsent(s,text->{try{
        if(typeface==null)try(var in=BrandAssets.class.getResourceAsStream("/assets/erezcraft_ui/brand/Tiny5-Regular.ttf")){typeface=java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT,Objects.requireNonNull(in)).deriveFont(32f);}
        var metricsImage=new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);var probe=metricsImage.createGraphics();probe.setFont(typeface);var fm=probe.getFontMetrics();int w=Math.max(1,fm.stringWidth(text)+4),h=fm.getHeight()+4,ascent=fm.getAscent();probe.dispose();
        var pixels=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);var pen=pixels.createGraphics();pen.setFont(typeface);pen.setColor(java.awt.Color.WHITE);pen.drawString(text,2,ascent+2);pen.dispose();var image=new NativeImage(w,h,true);for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=pixels.getRGB(x,y);image.setPixelRGBA(x,y,c&0xff00ff00|(c>>>16&255)|(c&255)<<16);}
        var id=ResourceLocation.fromNamespaceAndPath(ClientUi.ID,"brand_label/"+LABELS.size());Minecraft.getInstance().getTextureManager().register(id,new DynamicTexture(image));return new Label(id,w,h);
    }catch(Exception e){throw new IllegalStateException("Brand label",e);}});}
    public static void label(GuiGraphics g,String text,int x,int y,int maxW,int h,int color,boolean centered){Label l=label(text);int w=l.width*h/l.height;if(w>maxW){h=Math.max(1,h*maxW/w);w=maxW;}if(centered)x-=w/2;RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();g.setColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,(color>>>24)/255f);g.blit(l.id,x,y,w,h,0f,0f,l.width,l.height,l.width,l.height);g.setColor(1,1,1,1);}
    public static void bitmap(GuiGraphics g,String text,int cx,int y,int color){String[] glyphs={"00000/00000/00000/00000/00000/00000/00000","11111/10000/10000/11110/10000/10000/11111","11110/10001/10001/11110/10100/10010/10001","11111/00001/00010/00100/01000/10000/11111","11110/10001/10001/10001/10001/10001/11110","00000/00000/01110/10001/11111/10000/01110","00000/00000/10001/10001/10001/01010/00100","01110/10001/10011/10101/11001/10001/01110","00100/01100/00100/00100/00100/00100/01110","01110/10001/00001/00010/00100/01000/11111","11110/00001/00001/01110/00001/00001/11110","00010/00110/01010/10010/11111/00010/00010","11111/10000/10000/11110/00001/00001/11110","01110/10000/10000/11110/10001/10001/01110","11111/00001/00010/00100/01000/01000/01000","01110/10001/10001/01110/10001/10001/01110","01110/10001/10001/01111/00001/00001/01110","11001/11010/00100/01000/10011/00011/00000"};String keys=" ERZDev0123456789%";int x=cx-(text.length()*6-1)/2;for(char c:text.toCharArray()){int n=keys.indexOf(c);if(n>=0){String[] rows=glyphs[n].split("/");for(int j=0;j<7;j++)for(int i=0;i<5;i++)if(rows[j].charAt(i)=='1')g.fill(x+i,y+j,x+i+1,y+j+1,color);}x+=6;}}
    public static void loading(GuiGraphics g,float progress,float a){int w=g.guiWidth(),h=g.guiHeight();if(loadingFrames++==0)readVersion();g.fill(0,0,w,h,alpha(BG,a));photo(g,true,w,h,a*.78f);int logoW=Math.min(w/3,240),size=Math.max(24,h/8);emblem(g,(w-size)/2,h/7,size,a);wordmark(g,(w-logoW)/2,h/7+size+8,logoW,a);int y=(int)(h*.86),left=w*15/100,right=w-left;g.fill(left,y,right,y+7,alpha(EDGE,a));g.fill(left+1,y+1,right-1,y+6,alpha(PANEL,a));int end=left+2+Math.round((right-left-4)*Math.clamp(progress,0,1));g.fill(left+2,y+2,end,y+5,alpha(ACCENT,a));g.fill(Math.max(left+2,end-2),y+2,end,y+5,alpha(SAND,a));bitmap(g,Math.round(progress*100)+"%",right-10,y-12,alpha(TEXT,a));boolean ru=Minecraft.getInstance().options.languageCode.startsWith("ru");label(g,ru?"Подготовка ресурсов":"Loading resources",left,y-15,right-left-40,12,alpha(TEXT,a),false);label(g,"EREZ Dev",w/2,(int)(h*.915),w/3,15,alpha(ACCENT,a),true);label(g,version,w-8-110,8,110,8,alpha(MUTED,a),false);g.setColor(1,1,1,1);}
    private BrandAssets(){}
}
