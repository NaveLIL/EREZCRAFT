package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import pro.erez.interstice.vehicle.*;
import java.util.*;

/** Static plating is chunk-baked; animated parts share cached material models. */
public final class HummerRenderer implements BlockEntityRenderer<HummerController> {
    private record Hinge(String name,double[] pivot,float angle,boolean vertical){}
    private static final Map<String,Hinge> HINGES=new HashMap<>();
    private record Motion(String driver,float min,float max,org.joml.Matrix4f[] frames){}
    private static final Map<String,Motion> MOTIONS=new HashMap<>();
    private static final List<String> BONES=new ArrayList<>();
    private static final RandomSource RANDOM=RandomSource.create(0);
    static {for(var v:HummerData.metadata("groups")){var g=v.getAsJsonObject();String name=g.get("id").getAsString();HINGES.put(name,new Hinge(name,HummerData.vector(g.getAsJsonArray("pivot")),g.get("angle_deg").getAsFloat(),g.get("axis").getAsString().equals("Y")));}for(var v:HummerData.metadata("bones"))BONES.add(v.getAsJsonObject().get("name").getAsString());var motion=HummerData.metadata("kinematics");if(motion!=null)for(var v:motion){var j=v.getAsJsonObject();var a=j.getAsJsonArray("matrices");var frames=new org.joml.Matrix4f[a.size()];for(int i=0;i<a.size();i++){float[] matrix=new float[16];for(int k=0;k<16;k++)matrix[k]=a.get(i).getAsJsonArray().get(k).getAsFloat();frames[i]=new org.joml.Matrix4f().set(matrix);}MOTIONS.put(j.get("name").getAsString(),new Motion(j.get("driver").getAsString(),j.get("min").getAsFloat(),j.get("max").getAsFloat(),frames));}}
    public HummerRenderer(BlockEntityRendererProvider.Context context){}
    private static void hinge(PoseStack s,HummerController c,String name,float partial){var h=HINGES.get(name);int i=HummerData.CHANNELS.indexOf(name);float amount=c.previous[i]+(c.progress[i]-c.previous[i])*partial;s.translate(h.pivot[0],h.pivot[1],h.pivot[2]);s.mulPose((h.vertical?Axis.YP:Axis.XP).rotationDegrees(h.angle*amount));s.translate(-h.pivot[0],-h.pivot[1],-h.pivot[2]);}
    @Override public void render(HummerController c,float partial,PoseStack s,MultiBufferSource buffers,int light,int overlay){HummerEffects.observe(c);s.pushPose();s.translate(-HummerData.CONTROL.getX(),-HummerData.CONTROL.getY(),-HummerData.CONTROL.getZ());
        boolean lit=c.powered()&&c.lights;
        for(String name:BONES){if(name.equals("SOFT_TOP_INSTALLED"))continue;s.pushPose();
            if(HINGES.containsKey(name))hinge(s,c,name,partial);
            else if(name.startsWith("WINDOW_"))hinge(s,c,"DOOR_"+name.substring(7),partial);
            else if(MOTIONS.containsKey(name)){var m=MOTIONS.get(name);float value;if(m.driver.startsWith("suspension_")){String tag=m.driver.substring(11);var mount=HummerData.MOUNTS.stream().filter(w->w.bone().endsWith(tag)).findFirst().orElseThrow();var w=c.wheel(mount.slot());double dy=w==null?0:c.suspensionAnchor-w.getLerpedExtension(partial)-HummerDynamics.RADIUS;value=(float)Math.asin(Math.clamp(dy/.24,-.173648,.173648));}else {int i=m.driver.equals("hood")?4:5;float fraction=c.previous[i]+(c.progress[i]-c.previous[i])*partial;value=m.max*fraction;}float frame=Math.clamp((value-m.min)/(m.max-m.min),0,1)*(m.frames.length-1);int index=Math.min(m.frames.length-2,(int)frame);s.mulPose(new org.joml.Matrix4f(m.frames[index]).lerp(m.frames[index+1],frame-index));}
            else if(name.startsWith("POD_")||name.startsWith("STEER_")){String tag=name.substring(name.indexOf('_')+1);var m=HummerData.MOUNTS.stream().filter(w->w.bone().endsWith(tag)).findFirst().orElseThrow();var w=c.wheel(m.slot());if(w!=null){double dy=c.suspensionAnchor-w.getLerpedExtension(partial)-HummerDynamics.RADIUS;s.translate(0,dy,0);if(name.startsWith("STEER_")){s.translate(m.side()*.72,HummerDynamics.RADIUS,m.hub()[2]);s.mulPose(Axis.YP.rotation((float)w.yaw(partial)));s.translate(-m.side()*.72,-HummerDynamics.RADIUS,-m.hub()[2]);}}}
            else if(name.startsWith("WHEEL_")){var m=HummerData.MOUNTS.stream().filter(v->v.bone().equals(name)).findFirst().orElseThrow();var w=c.wheel(m.slot());if(w!=null){var h=m.hub();double dy=c.suspensionAnchor-w.getLerpedExtension(partial)-HummerDynamics.RADIUS;s.translate(h[0],h[1]+dy,h[2]);s.mulPose(Axis.YP.rotation((float)w.yaw(partial)));s.mulPose(Axis.XP.rotation(w.getLerpedAngle(partial)));s.translate(-h[0],-h[1],-h[2]);}}
            else if(name.equals("STEERING_WHEEL")){var p=HummerData.STEERING_PIVOT;s.translate(p[0],p[1],p[2]);var a=HummerData.STEERING_AXIS;s.mulPose(new org.joml.Quaternionf().rotationAxis((float)Math.toRadians(c.steer*130),new org.joml.Vector3f((float)a[0],(float)a[1],(float)a[2]).normalize()));s.translate(-p[0],-p[1],-p[2]);}
            var model=HummerModels.bone(name,name.equals("BRAKE_LIGHTS")?c.stopLights():lit);
            for(var layer:new RenderType[]{RenderType.solid(),RenderType.translucent()}){var quads=model.getQuads(null,null,RANDOM,ModelData.EMPTY,layer);if(quads.isEmpty())continue;VehicleQuadBatch.draw(s.last(),quads,buffers.getBuffer(layer),light,overlay);}
            s.popPose();
        }
        display(c,s,buffers);s.popPose();
    }
    private static void text(String value,float x,float y,int colour,PoseStack s,MultiBufferSource b){Minecraft.getInstance().font.drawInBatch(value,x,y,colour,false,s.last().pose(),b,net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET,0,LightTexture.FULL_BRIGHT);}
    private static void display(HummerController c,PoseStack s,MultiBufferSource b){s.pushPose();s.translate(-.963,1.350,-.7805);float scale=.586f/270;s.scale(scale,-scale,scale);
        text("EREZ H01",4,0,0xffa9cfcc,s,b);text(c.powered()?"4WD  |  H":"SYSTEM OFF",163,0,0xffa9cfcc,s,b);
        s.pushPose();s.translate(4,16,0);s.scale(2.8f,2.8f,1);text(String.format(Locale.ROOT,"%04.1f",c.speed*3.6),0,0,0xffe5d098,s,b);s.popPose();
        text("km/h   "+(c.parking()?"P":c.driveEffort>.05?"D":c.driveEffort<-.05?"R":"N"),4,46,0xffbdd8d3,s,b);
        text("FUEL "+c.fuelTicks/1200+":"+String.format(Locale.ROOT,"%02d",c.fuelTicks/20%60),148,20,0xffbdd8d3,s,b);
        text("ENGINE "+(c.powered()?"ON":"OFF"),148,34,0xffbdd8d3,s,b);
        text("LIGHTS "+(c.lights?"ON":"OFF")+"  "+Integer.bitCount(c.occupiedMask)+"/4",148,48,0xffbdd8d3,s,b);
        text(c.brakeStatus().toUpperCase(Locale.ROOT).replace('_',' '),4,67,c.brake?0xffe5d098:0xff91c9a3,s,b);s.popPose();
    }
    @Override public boolean shouldRenderOffScreen(HummerController c){return true;}
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(HummerController c){return new net.minecraft.world.phys.AABB(c.origin()).inflate(4);}
    @Override public int getViewDistance(){return 96;}
}
