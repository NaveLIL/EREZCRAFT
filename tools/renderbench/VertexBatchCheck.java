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

/** Compare every output byte to the pinned encoder, with actual atlas UVs and both light states. */
public final class VertexBatchCheck {
    static final class Capture implements VertexConsumer,VertexBufferWriter {
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        @Override public boolean canUseIntrinsics(){return true;}
        @Override public boolean canUseIntrinsics(VertexFormat format){return format==EntityVertex.FORMAT;}
        @Override public void push(MemoryStack stack,long pointer,int count,VertexFormat format){if(format!=EntityVertex.FORMAT)throw new IllegalStateException("Unexpected format");var view=MemoryUtil.memByteBuffer(pointer,count*36);byte[] b=new byte[view.remaining()];view.get(b);bytes.writeBytes(b);}
        public VertexConsumer addVertex(float x,float y,float z){throw new UnsupportedOperationException("Expected original Sodium encoder");}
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
                        var old=new Capture();for(var q:quads)BakedModelEncoder.writeQuadVertices(old,s.last(),(ModelQuadView)(Object)q,1,1,1,1,new float[]{1,1,1,1},true,new int[]{light,light,light,light},overlay);
                        var batched=new Capture();if(!SodiumVehicleQuadBatch.draw(s.last(),quads,batched,light,overlay))throw new IllegalStateException("Pinned fast path not active");
                        byte[] a=old.bytes.toByteArray(),b=batched.bytes.toByteArray();if(!Arrays.equals(a,b)){int mismatch=Arrays.mismatch(a,b);throw new IllegalStateException("Vertex mismatch "+rd+" "+name+" lit="+lit+" pose="+pose+" offset="+mismatch+" old="+(a[mismatch]&255)+" new="+(b[mismatch]&255));}
                        vertices+=quads.size()*4;bytes+=a.length;
                    }models++;
                }
            }
        }
        result.addProperty("passed",true);result.addProperty("model_layers",models);result.addProperty("vertices",vertices);result.addProperty("bytes_compared",bytes);return result;
    }
}
