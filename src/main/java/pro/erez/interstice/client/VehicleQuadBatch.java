package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.block.model.BakedQuad;

/** Same vertex data and layers; optional pinned Sodium acceleration, fail-open otherwise. */
public final class VehicleQuadBatch {
    private static final boolean SODIUM=net.neoforged.fml.ModList.get().getModContainerById("sodium")
            .map(c->c.getModInfo().getVersion().toString().startsWith("0.8.13")).orElse(false);
    private static final BooleanSupplier SHADERS=shaderCheck();
    public static boolean enabled=!Boolean.getBoolean("interstice.disableVehicleQuadBatch");
    public static long fastDraws,fallbackDraws,shaderDraws;
    public static String firstFallback;
    public static void draw(PoseStack.Pose pose,List<BakedQuad> quads,VertexConsumer consumer,int light,int overlay){
        if(quads.isEmpty())return;
        if(enabled&&SODIUM&&consumer instanceof BufferBuilder){
            if(SHADERS.getAsBoolean()){if(VehicleShaderQuads.draw(pose,quads,consumer,light,overlay)){shaderDraws++;return;}}
            else if(SodiumVehicleQuadBatch.draw(pose,quads,consumer,light,overlay)){fastDraws++;return;}
        }
        if(firstFallback==null)firstFallback="enabled="+enabled+", sodium="+SODIUM+", shaders="+SHADERS.getAsBoolean()+", consumer="+consumer.getClass().getName();
        fallbackDraws++;for(var q:quads)consumer.putBulkData(pose,q,1,1,1,1,light,overlay,true);
    }
    private static BooleanSupplier shaderCheck(){
        try{var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");var instance=api.getMethod("getInstance").invoke(null);var handle=java.lang.invoke.MethodHandles.publicLookup().unreflect(api.getMethod("isShaderPackInUse")).bindTo(instance);
            return ()->{try{return (boolean)handle.invokeExact();}catch(Throwable unavailable){return true;}};
        }catch(ClassNotFoundException absent){return ()->false;}
        catch(ReflectiveOperationException|LinkageError unavailable){return ()->true;}
    }
    private VehicleQuadBatch(){}
}
