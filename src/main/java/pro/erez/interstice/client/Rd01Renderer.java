package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import pro.erez.interstice.vehicle.*;
import java.util.*;

/** Static body is chunk-baked; evaluated Blender tracks animate the mechanisms. */
public final class Rd01Renderer implements BlockEntityRenderer<Rd01Controller> {
    private record Motion(int channel,Matrix4f[] frames,String spin,double[] pivot){}
    private static final Map<String,Motion> MOTIONS=new HashMap<>();
    private static final Map<String,Rd01Data.Mount> WHEELS=new HashMap<>();
    private static final List<String> BONES=new ArrayList<>();
    private static final RandomSource RANDOM=RandomSource.create(0);
    static {
        for(var m:Rd01Data.MOUNTS)WHEELS.put(m.bone(),m);
        for(var v:Rd01Data.metadata("bones"))BONES.add(v.getAsJsonObject().get("name").getAsString());
        for(var v:Rd01Data.metadata("kinematics")){var j=v.getAsJsonObject();var a=j.getAsJsonArray("matrices");var frames=new Matrix4f[a.size()];for(int i=0;i<a.size();i++){float[] m=new float[16];for(int k=0;k<16;k++)m[k]=a.get(i).getAsJsonArray().get(k).getAsFloat();frames[i]=new Matrix4f().set(m);}MOTIONS.put(j.get("name").getAsString(),new Motion(j.get("channel").getAsInt(),frames,j.get("spin").getAsString(),Rd01Data.vector(j.getAsJsonArray("pivot"))));}
    }
    public Rd01Renderer(BlockEntityRendererProvider.Context context){}
    @Override public void render(Rd01Controller c,float partial,PoseStack s,MultiBufferSource buffers,int light,int overlay){
        Rd01Effects.observe(c);s.pushPose();s.translate(-Rd01Data.CONTROL.getX(),-Rd01Data.CONTROL.getY(),-Rd01Data.CONTROL.getZ());
        boolean lit=c.powered()&&c.lights;float time=c.getLevel().getGameTime()+partial;
        for(String name:BONES){s.pushPose();
            var motion=MOTIONS.get(name);
            if(motion!=null){float amount=c.previous[motion.channel]+(c.progress[motion.channel]-c.previous[motion.channel])*partial;float frame=amount*(motion.frames.length-1);int i=Math.min(motion.frames.length-2,(int)frame);s.mulPose(new Matrix4f(motion.frames[i]).lerp(motion.frames[i+1],frame-i));
                boolean spreading=c.working&&c.speed>.05&&c.stock[RoadInventory.SURFACE]>0;
                if(spreading&&!motion.spin.isEmpty()){
                    var p=motion.pivot;s.translate(p[0],p[1],p[2]);
                    if(motion.spin.equals("BELT"))s.translate(0,0,(time*.025)% .13);
                    else s.mulPose(Axis.XP.rotation(time*(motion.spin.equals("ROLLER")?c.speed/.36f/20:.25f)));
                    s.translate(-p[0],-p[1],-p[2]);
                }
            }else if(WHEELS.containsKey(name)){
                var m=WHEELS.get(name);var w=c.wheel(m.slot());if(w!=null){var h=m.hub();double dy=c.suspensionAnchor-w.getLerpedExtension(partial)-Rd01Dynamics.RADIUS;s.translate(h[0],h[1]+dy,h[2]);s.mulPose(Axis.YP.rotation((float)w.yaw(partial)));s.mulPose(Axis.XP.rotation(w.getLerpedAngle(partial)));s.translate(-h[0],-h[1],-h[2]);}
            }else if(name.equals("STEERING")){
                var p=Rd01Data.STEERING_PIVOT;s.translate(p[0],p[1],p[2]);var a=Rd01Data.STEERING_AXIS;s.mulPose(new Quaternionf().rotationAxis((float)Math.toRadians(c.steer*130),new Vector3f((float)a[0],(float)a[1],(float)a[2]).normalize()));s.translate(-p[0],-p[1],-p[2]);
            }
            var model=Rd01Models.bone(name,lit);
            for(var layer:new RenderType[]{RenderType.solid(),RenderType.translucent()}){var quads=model.getQuads(null,null,RANDOM,ModelData.EMPTY,layer);if(quads.isEmpty())continue;VehicleQuadBatch.draw(s.last(),quads,buffers.getBuffer(layer),light,overlay);}
            s.popPose();
        }
        displays(c,s,buffers);s.popPose();
    }
    private static void text(String value,float x,float y,int colour,PoseStack s,MultiBufferSource b){Minecraft.getInstance().font.drawInBatch(value,x,y,colour,false,s.last().pose(),b,net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET,0,LightTexture.FULL_BRIGHT);}
    private static String status(Rd01Controller c){return net.minecraft.network.chat.Component.translatable("interstice.rd01.status."+c.status).getString();}
    private static void displays(Rd01Controller c,PoseStack s,MultiBufferSource b){
        s.pushPose();s.translate(-.065,2.797,-2.786);float scale=.65f/220;s.scale(scale,-scale,scale);
        text("EREZ RD-01  |  "+(c.automatic?"AUTO":"MANUAL"),3,2,0xffb9d4df,s,b);
        text("Дорога: "+c.finished+" / "+c.routeLength+" м",3,18,0xffe0e7e5,s,b);
        text("Проверено: "+c.surveyed+" / "+(c.routeLength+12)+" м",3,31,0xffb9d4df,s,b);
        text("Щебень "+c.stock[1]+"   Смесь "+c.stock[2],3,46,0xffe0e7e5,s,b);
        String label=Minecraft.getInstance().font.plainSubstrByWidth(status(c),210);text(label,3,63,0xffe8c38a,s,b);
        text("ПКМ / V — управление",3,82,0xff9db9c7,s,b);s.popPose();
        s.pushPose();s.translate(-1.176,3.027,-2.786);scale=.274f/110;s.scale(scale,-scale,scale);
        text("RD-01",5,5,0xffb9d4df,s,b);s.pushPose();s.translate(5,26,0);s.scale(2.2f,2.2f,1);text(String.format(Locale.ROOT,"%.1f",c.speed*3.6),0,0,0xffe8c38a,s,b);s.popPose();
        text("км/ч",5,50,0xffb9d4df,s,b);text("ТОПЛИВО",5,78,0xffb9d4df,s,b);text(c.fuelTicks/1200+":"+String.format(Locale.ROOT,"%02d",c.fuelTicks/20%60),5,92,0xffe0e7e5,s,b);
        text(c.parking()?"РУЧНИК":"ХОД",5,122,0xffe8c38a,s,b);text(c.powered()?"ДВИГ. ВКЛ":"ДВИГ. ВЫКЛ",5,139,0xffb9d4df,s,b);text("EREZ Dev",5,165,0xff9db9c7,s,b);s.popPose();
    }
    @Override public boolean shouldRenderOffScreen(Rd01Controller c){return false;}
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(Rd01Controller c){return new net.minecraft.world.phys.AABB(c.origin()).inflate(12);}
    @Override public int getViewDistance(){return 96;}
}
