package pro.erez.interstice.client;

import com.google.gson.JsonParseException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Vector3f;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.SkatLampBlock;

/** Exact saved Blender polygons, tiled UVs and authored textures baked once into ordinary quads. */
public final class SkatModels {
    public static ModelResourceLocation id(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "block/skat/" + name));
    }

    public static void geometry(ModelEvent.RegisterGeometryLoaders event) {
        event.register(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "skat"),
                (IGeometryLoader<Mesh>) (json, context) -> new Mesh(VehicleMeshData.read(json.getAsJsonArray("quads"))));
    }

    public static void additional(ModelEvent.RegisterAdditional event) {
        for (String name : List.of("rotor", "door_port", "door_starboard", "hatch")) event.register(id(name));
    }

    private record Mesh(VehicleMeshData.Face[] faces) implements IUnbakedGeometry<Mesh> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites,
                ModelState state, ItemOverrides overrides) {
            var particle = sprites.apply(context.getMaterial("particle"));
            var solid = builder(context, overrides, particle);
            boolean emissive = Arrays.stream(faces).anyMatch(face -> face.light() && !face.material().equals("glass"));
            var dark = emissive ? builder(context, overrides, particle) : null;
            SimpleBakedModel.Builder glass = null;
            var materialSprites = new HashMap<String, TextureAtlasSprite>();
            for (int i = 0; i < faces.length; i++) {
                var face = faces[i];
                var normal = SkatMesh.normal(face);
                if (!normal.isFinite()) throw new JsonParseException("Invalid Skat face");
                if (i + 1 < faces.length) {
                    var joined = SkatMesh.join(face, faces[i + 1], normal);
                    if (joined != null) {
                        face = joined;
                        i++;
                    }
                }
                var sprite = materialSprites.computeIfAbsent(face.material(), name -> sprites.apply(context.getMaterial(name)));
                var lit = quad(face, sprite, normal, face.light());
                if (face.material().equals("glass")) {
                    if (glass == null) glass = builder(context, overrides, particle);
                    glass.addUnculledFace(lit);
                } else {
                    solid.addUnculledFace(lit);
                    if (dark != null) dark.addUnculledFace(face.light() ? quad(face, sprite, normal, false) : lit);
                }
            }
            BakedModel lit = solid.build();
            return new Switchable(lit, dark == null ? lit : dark.build(), glass == null ? null : glass.build());
        }
    }

    private static SimpleBakedModel.Builder builder(IGeometryBakingContext context, ItemOverrides overrides, TextureAtlasSprite particle) {
        return new SimpleBakedModel.Builder(false, true, false, context.getTransforms(), overrides).particle(particle);
    }

    private static BakedQuad quad(VehicleMeshData.Face face, TextureAtlasSprite sprite, Vector3f normal, boolean emits) {
        var quad = new QuadBakingVertexConsumer();
        quad.setSprite(sprite);
        quad.setTintIndex(-1);
        quad.setShade(!emits);
        quad.setHasAmbientOcclusion(false);
        quad.setDirection(Direction.getNearest(normal.x, normal.y, normal.z));
        float[] positions = face.vertices();
        float[] uv = face.uv();
        int light = emits ? 240 : 0;
        for (int i = 0; i < 4; i++) {
            quad.addVertex(positions[3 * i], positions[3 * i + 1], positions[3 * i + 2]).setColor(255, 255, 255, 255)
                    .setUv(sprite.getU(uv[2 * i]), sprite.getV(uv[2 * i + 1])).setUv2(light, light)
                    .setNormal(normal.x, normal.y, normal.z);
        }
        return quad.bakeQuad();
    }

    public static boolean hasGlass(BakedModel model) {
        return model instanceof Switchable s && s.glass != null;
    }

    private static final class Switchable extends BakedModelWrapper<BakedModel> {
        private static final ChunkRenderTypeSet SOLID = ChunkRenderTypeSet.of(RenderType.solid());
        private static final ChunkRenderTypeSet GLAZED = ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent());
        private final BakedModel dark;
        private final BakedModel glass;

        Switchable(BakedModel lit, BakedModel dark, BakedModel glass) {
            super(lit);
            this.dark = dark;
            this.glass = glass;
        }

        private BakedModel selected(BlockState state) {
            return state != null && state.hasProperty(SkatLampBlock.LIT) && !state.getValue(SkatLampBlock.LIT) ? dark : originalModel;
        }

        @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
            return glass == null ? SOLID : GLAZED;
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
            return selected(state).getQuads(state, side, random);
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
            return type == RenderType.translucent() ? (glass == null ? List.of() : glass.getQuads(state, side, random))
                    : selected(state).getQuads(state, side, random);
        }
    }

    private SkatModels() {}
}
