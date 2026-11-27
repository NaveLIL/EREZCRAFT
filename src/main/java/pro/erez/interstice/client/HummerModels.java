package pro.erez.interstice.client;

import com.google.gson.*;
import java.util.*;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.*;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Vector3f;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.vehicle.HummerData;

/** Ordinary atlas sprites and vanilla render layers, including real glass alpha. */
public final class HummerModels {
    private static final Map<String,ModelResourceLocation[]> BONES=new HashMap<>();
    public static void geometry(ModelEvent.RegisterGeometryLoaders e){e.register(ResourceLocation.fromNamespaceAndPath(Interstice.ID,"hummer_vehicle"),(IGeometryLoader<Mesh>)(j,c)->new Mesh(j.get("lit").getAsBoolean(),VehicleMeshData.read(j.getAsJsonArray("quads"))));}
    public static void additional(ModelEvent.RegisterAdditional e){for(var v:HummerData.metadata("bones")){var b=v.getAsJsonObject();var pair=new ModelResourceLocation[2];for(int i=0;i<2;i++){pair[i]=ModelResourceLocation.standalone(ResourceLocation.parse(b.get("model").getAsString()+"_"+i));e.register(pair[i]);}BONES.put(b.get("name").getAsString(),pair);}}
    public static BakedModel bone(String name,boolean lit){return Minecraft.getInstance().getModelManager().getModel(BONES.get(name)[lit?1:0]);}
    private record Mesh(boolean lit,VehicleMeshData.Face[] faces) implements IUnbakedGeometry<Mesh>{
        public BakedModel bake(IGeometryBakingContext c,ModelBaker baker,Function<Material,TextureAtlasSprite> sprites,ModelState state,ItemOverrides overrides){
            var solid=new ArrayList<BakedQuad>();var glass=new ArrayList<BakedQuad>();
            for(var f:faces){
                String mat=f.material();var sprite=sprites.apply(c.getMaterial(mat));var uv=f.uv();var p=f.points();
                var normal=new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));if(normal.lengthSquared()<1e-16f)continue;normal.normalize();
                boolean emits=lit&&(mat.equals("headlamp")||mat.equals("red")||mat.equals("amber"));boolean transparent=mat.equals("glass");
                var q=new QuadBakingVertexConsumer();q.setSprite(sprite);q.setTintIndex(-1);q.setShade(!emits);q.setHasAmbientOcclusion(false);q.setDirection(Direction.getNearest(normal.x,normal.y,normal.z));
                for(int i=0;i<4;i++){q.addVertex(p[i].x,p[i].y,p[i].z).setColor(255,255,255,transparent?36:255).setUv(sprite.getU(uv[i*2]),sprite.getV(uv[i*2+1])).setUv2(emits?240:0,emits?240:0).setNormal(normal.x,normal.y,normal.z);}
                (transparent?glass:solid).add(q.bakeQuad());
            }
            return new Model(new SimpleBakedModel.Builder(false,true,false,c.getTransforms(),overrides).particle(sprites.apply(c.getMaterial("particle"))).build(),List.copyOf(solid),List.copyOf(glass));
        }
    }
    private static final class Model extends BakedModelWrapper<BakedModel>{
        private final List<BakedQuad> solid,glass,all;
        Model(BakedModel base,List<BakedQuad> s,List<BakedQuad> g){super(base);solid=s;glass=g;var a=new ArrayList<>(s);a.addAll(g);all=List.copyOf(a);}
        @Override public ChunkRenderTypeSet getRenderTypes(BlockState s,RandomSource r,ModelData d){return glass.isEmpty()?ChunkRenderTypeSet.of(RenderType.solid()):ChunkRenderTypeSet.of(RenderType.solid(),RenderType.translucent());}
        @Override public List<BakedQuad> getQuads(BlockState s,Direction side,RandomSource r,ModelData d,RenderType type){return side!=null?List.of():type==RenderType.translucent()?glass:type==RenderType.solid()?solid:all;}
        @Override public List<BakedQuad> getQuads(BlockState s,Direction side,RandomSource r){return side==null?all:List.of();}
    }
    private HummerModels(){}
}
