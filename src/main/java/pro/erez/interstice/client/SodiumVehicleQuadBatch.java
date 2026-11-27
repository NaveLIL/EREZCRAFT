package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.*;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.api.util.*;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import org.lwjgl.system.MemoryStack;

/** Specialisation of the pinned encoder for unit tint/brightness, batching at most 64 quads. */
public final class SodiumVehicleQuadBatch {
    private static final java.lang.invoke.MethodHandle TRUSTED_NORMALS=trustedGetter();
    private static java.lang.invoke.MethodHandle trustedGetter(){try{return java.lang.invoke.MethodHandles.publicLookup().unreflectGetter(PoseStack.Pose.class.getField("trustedNormals"));}catch(ReflectiveOperationException|LinkageError unavailable){return null;}}
    public static boolean draw(PoseStack.Pose pose,List<BakedQuad> quads,VertexConsumer consumer,int light,int overlay){
        if(TRUSTED_NORMALS==null)return false;boolean trusted;try{trusted=(boolean)TRUSTED_NORMALS.invokeExact(pose);}catch(Throwable unavailable){return false;}
        // The original Sodium encoder also submits EntityVertex to BLOCK buffers.
        // The format-specific tryOf rejects that supported serializer conversion.
        var writer=VertexBufferWriter.tryOf(consumer);if(writer==null)return false;
        // Check before emitting anything: an unexpected model must fall back as a whole.
        for(var q:quads)if(!((Object)q instanceof ModelQuadView))return false;
        var position=pose.pose();var normals=pose.normal();
        boolean multiplyAlpha=BakedModelEncoder.shouldMultiplyAlpha();
        try(var stack=MemoryStack.stackPush()){
            long start=stack.nmalloc(16,64*4*36);
            int lastNormal=0,transformedNormal=0,lastColor=0,color=0;boolean normalKnown=false,colorKnown=false;
            net.minecraft.client.renderer.texture.TextureAtlasSprite lastSprite=null;
            for(int base=0;base<quads.size();base+=64){int count=Math.min(64,quads.size()-base);long ptr=start;
                for(int q=base;q<base+count;q++){var quad=(ModelQuadView)(Object)quads.get(q);
                    var sprite=quad.getSprite();if(sprite!=null&&sprite!=lastSprite){SpriteUtil.INSTANCE.markSpriteActive(sprite);lastSprite=sprite;}
                    for(int v=0;v<4;v++){
                        float x=quad.getX(v),y=quad.getY(v),z=quad.getZ(v);int n=quad.getAccurateNormal(v),c=quad.getColor(v);
                        if(!normalKnown||n!=lastNormal){lastNormal=n;normalKnown=true;transformedNormal=MatrixHelper.transformNormal(normals,trusted,n);}
                        if(!colorKnown||c!=lastColor){lastColor=c;colorKnown=true;color=ColorABGR.pack(ColorU8.byteToNormalizedFloat(ColorABGR.unpackRed(c)),ColorU8.byteToNormalizedFloat(ColorABGR.unpackGreen(c)),ColorU8.byteToNormalizedFloat(ColorABGR.unpackBlue(c)),multiplyAlpha?ColorU8.byteToNormalizedFloat(ColorABGR.unpackAlpha(c)):1);}
                        EntityVertex.write(ptr,MatrixHelper.transformPositionX(position,x,y,z),MatrixHelper.transformPositionY(position,x,y,z),MatrixHelper.transformPositionZ(position,x,y,z),color,quad.getTexU(v),quad.getTexV(v),overlay,light,transformedNormal);ptr+=36;
                    }
                }
                writer.push(stack,start,count*4,EntityVertex.FORMAT);
            }
        }
        return true;
    }
    private SodiumVehicleQuadBatch(){}
}
