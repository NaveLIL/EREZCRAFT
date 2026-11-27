package pro.erez.launcher.ocean;

import com.mojang.blaze3d.vertex.*;
import com.google.gson.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import org.lwjgl.system.*;
import pro.erez.interstice.client.*;
import pro.erez.interstice.vehicle.*;

/** Exact generic vertex-call parity, before Iris extends attributes. */
public final class ShaderVertexCheck {
    static final class Capture implements VertexConsumer {
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream();final DataOutputStream out=new DataOutputStream(bytes);
        @Override public void addVertex(float x,float y,float z,int colour,float u,float v,int overlay,int light,float nx,float ny,float nz){try{out.writeFloat(x);out.writeFloat(y);out.writeFloat(z);out.writeInt(colour);out.writeFloat(u);out.writeFloat(v);out.writeInt(overlay);out.writeInt(light);out.writeFloat(nx);out.writeFloat(ny);out.writeFloat(nz);}catch(IOException e){throw new RuntimeException(e);}}
        public VertexConsumer addVertex(float x,float y,float z){throw new UnsupportedOperationException();}
        public VertexConsumer setColor(int r,int g,int b,int a){throw new UnsupportedOperationException();}
        public VertexConsumer setUv(float u,float v){throw new UnsupportedOperationException();}
        public VertexConsumer setUv1(int u,int v){throw new UnsupportedOperationException();}
        public VertexConsumer setUv2(int u,int v){throw new UnsupportedOperationException();}
        public VertexConsumer setNormal(float x,float y,float z){throw new UnsupportedOperationException();}
    }
    public static JsonObject run(){var result=new JsonObject();long vertices=0,bytes=0;int models=0;
        for(boolean rd:List.of(false,true))for(var bone:rd?Rd01Data.metadata("bones"):HummerData.metadata("bones")){
            String name=bone.getAsJsonObject().get("name").getAsString();
            for(boolean lit:List.of(false,true)){var model=rd?Rd01Models.bone(name,lit):HummerModels.bone(name,lit);
                for(var layer:List.of(RenderType.solid(),RenderType.translucent())){var all=model.getQuads(null,null,RandomSource.create(0),ModelData.EMPTY,layer);if(all.isEmpty())continue;
                    var quads=new ArrayList<BakedQuad>();int step=Math.max(1,all.size()/256);for(int i=0;i<all.size();i+=step)quads.add(all.get(i));quads.add(all.getLast());
                    for(int pose=0;pose<4;pose++){var s=new PoseStack();if(pose>0){s.translate(193.125,-30.875,504.25);s.mulPose(com.mojang.math.Axis.YP.rotation(.73f));s.mulPose(com.mojang.math.Axis.XP.rotation(.21f));}if(pose==2)s.scale(.7f,1.3f,1.1f);if(pose==3)s.scale(-1,1,1);
                        int light=pose==0?0:pose==1?LightTexture.FULL_BRIGHT:0x00a000b0,overlay=pose==3?0x000a0001:0;
                        // Exact target of Sodium's BufferBuilder-only putBulkData wrapper.
                        var old=new Capture();for(var q:quads)old.putBulkData(s.last(),q,1,1,1,1,light,overlay,true);
                        var batched=new Capture();if(!VehicleShaderQuads.draw(s.last(),quads,batched,light,overlay))throw new IllegalStateException("Generic shader path not active");
                        byte[] a=old.bytes.toByteArray(),b=batched.bytes.toByteArray();if(!Arrays.equals(a,b)){int mismatch=Arrays.mismatch(a,b);throw new IllegalStateException("Vertex mismatch "+rd+" "+name+" lit="+lit+" pose="+pose+" offset="+mismatch+" old="+(a[mismatch]&255)+" new="+(b[mismatch]&255));}
                        vertices+=quads.size()*4;bytes+=a.length;
                    }models++;
                }
            }
        }
        result.addProperty("passed",true);result.addProperty("model_layers",models);result.addProperty("vertices",vertices);result.addProperty("bytes_compared",bytes);return result;
    }
}
