package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.*;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.FastColor;
import org.joml.Vector3f;

/** Unit-tint vanilla emission without a new stack buffer/vectors for every quad.
 * All vertices still pass through BufferBuilder, so Iris fills its own attributes.
 */
public final class VehicleShaderQuads {
    public static boolean draw(PoseStack.Pose pose,List<BakedQuad> quads,VertexConsumer consumer,int light,int overlay){
        for(var q:quads)if(q.getVertices().length!=32)return false;
        var position=new Vector3f();var normal=new Vector3f();var packedNormal=new Vector3f();
        int lastNormal=0;boolean known=false;
        for(var q:quads){var data=q.getVertices();boolean normalSet=false;
            for(int i=0;i<4;i++){int at=i*8,rawNormal=data[at+7]&0xffffff;
                if(rawNormal!=0){if(!known||rawNormal!=lastNormal){lastNormal=rawNormal;known=true;packedNormal.set((byte)rawNormal/127f,(byte)(rawNormal>>>8)/127f,(byte)(rawNormal>>>16)/127f).mul(pose.normal());}normal.set(packedNormal);normalSet=true;}
                else if(!normalSet){var d=q.getDirection().getNormal();pose.transformNormal(d.getX(),d.getY(),d.getZ(),normal);normalSet=true;}
                pose.pose().transformPosition(Float.intBitsToFloat(data[at]),Float.intBitsToFloat(data[at+1]),Float.intBitsToFloat(data[at+2]),position);
                int colour=data[at+3];int alpha=(int)((colour>>>24)/255f*255f);int argb=FastColor.ARGB32.color(alpha,colour&255,(colour>>>8)&255,(colour>>>16)&255);
                int baked=data[at+6];int merged=Math.max(light&65535,baked&65535)|(Math.max((light>>>16)&65535,(baked>>>16)&65535)<<16);
                consumer.addVertex(position.x,position.y,position.z,argb,Float.intBitsToFloat(data[at+4]),Float.intBitsToFloat(data[at+5]),overlay,merged,normal.x,normal.y,normal.z);
            }
        }
        return true;
    }
    private VehicleShaderQuads(){}
}
