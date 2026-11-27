package pro.erez.social.check;

import com.google.gson.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.jar.JarFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.*;

/** Compare actual baked vertex bits against the immutable published core, using the same live atlas. */
final class ModelParity {
    static final String PACKAGE="pro.erez.interstice.client.";
    static final Set<String> NAMES=Set.of("HummerModels","Rd01Models","SkatModels","EitanVehicleModels","EitanModels");
    static class Original extends URLClassLoader {
        Original(Path jar)throws Exception{super(new URL[]{jar.toUri().toURL()},Minecraft.class.getClassLoader());}
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
            String simple=name.startsWith(PACKAGE)?name.substring(PACKAGE.length()).split("\\$")[0]:"";
            if(!NAMES.contains(simple))return super.loadClass(name,resolve);
            var loaded=findLoadedClass(name);if(loaded==null)loaded=findClass(name);if(resolve)resolveClass(loaded);return loaded;
        }
    }
    static Object instance(Class<?> type,Class<?>[] signature,Object...args)throws Exception{var c=type.getDeclaredConstructor(signature);c.setAccessible(true);return c.newInstance(args);}
    @SuppressWarnings({"rawtypes","unchecked"}) static JsonObject run()throws Exception{
        Path base=Minecraft.getInstance().gameDirectory.toPath().resolve("parity/base-core154.jar");long models=0,quads=0;
        var compact=Class.forName(PACKAGE+"VehicleMeshData");var read=compact.getDeclaredMethod("read",JsonArray.class);read.setAccessible(true);
        Function<Material,TextureAtlasSprite> sprites=m->Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(m.texture());
        try(var original=new Original(base);var jar=new JarFile(base.toFile())){
            var entries=jar.entries();while(entries.hasMoreElements()){
                var entry=entries.nextElement();String path=entry.getName();if(!path.startsWith("assets/interstice/models/block/")||!path.endsWith(".json"))continue;
                String name=path.contains("/hummer_vehicle/")?"HummerModels":path.contains("/rd01_vehicle/")?"Rd01Models":path.contains("/eitan_vehicle/")?"EitanVehicleModels":path.contains("/skat/")?"SkatModels":null;
                if(name==null)continue;
                JsonObject json;try(var reader=new java.io.InputStreamReader(jar.getInputStream(entry),java.nio.charset.StandardCharsets.UTF_8)){json=JsonParser.parseReader(reader).getAsJsonObject();}
                if(!json.has("quads"))continue;
                var textures=json.getAsJsonObject("textures");
                IGeometryBakingContext context=(IGeometryBakingContext)java.lang.reflect.Proxy.newProxyInstance(IGeometryBakingContext.class.getClassLoader(),new Class<?>[]{IGeometryBakingContext.class},(proxy,method,args)->switch(method.getName()){
                    case "getTransforms"->ItemTransforms.NO_TRANSFORMS;
                    case "getMaterial"->{String key=(String)args[0];String value=textures.get(key).getAsString();for(int i=0;value.startsWith("#")&&i<20;i++)value=textures.get(value.substring(1)).getAsString();yield new Material(TextureAtlas.LOCATION_BLOCKS,ResourceLocation.parse(value));}
                    default->throw new UnsupportedOperationException(method.getName());
                });
                var oldType=original.loadClass(PACKAGE+name+"$Mesh");var newType=Class.forName(PACKAGE+name+"$Mesh");var faces=json.getAsJsonArray("quads");var data=read.invoke(null,faces);
                var oldGeometry=(IUnbakedGeometry)instance(oldType,new Class<?>[]{name.equals("SkatModels")?JsonArray.class:JsonObject.class},name.equals("SkatModels")?faces:json);
                var newGeometry=(IUnbakedGeometry)(name.equals("HummerModels")||name.equals("Rd01Models")?instance(newType,new Class<?>[]{boolean.class,data.getClass()},json.get("lit").getAsBoolean(),data):instance(newType,new Class<?>[]{data.getClass()},data));
                var oldModel=oldGeometry.bake(context,null,sprites,BlockModelRotation.X0_Y0,ItemOverrides.EMPTY);var newModel=newGeometry.bake(context,null,sprites,BlockModelRotation.X0_Y0,ItemOverrides.EMPTY);
                var lamp=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("interstice:skat_lamp")).defaultBlockState();
                for(var layer:new RenderType[]{null,RenderType.solid(),RenderType.translucent()})for(boolean lit:new boolean[]{false,true}){
                    var state=name.equals("SkatModels")?lamp.setValue(pro.erez.interstice.ship.SkatLampBlock.LIT,lit):null;
                    var left=oldModel.getQuads(state,null,RandomSource.create(1),ModelData.EMPTY,layer);var right=newModel.getQuads(state,null,RandomSource.create(1),ModelData.EMPTY,layer);
                    if(left.size()!=right.size())throw new IllegalStateException("Quad count changed: "+path);
                    for(int i=0;i<left.size();i++){
                        var a=left.get(i);var b=right.get(i);
                        if(!Arrays.equals(a.getVertices(),b.getVertices())||a.getDirection()!=b.getDirection()||a.getTintIndex()!=b.getTintIndex()||a.isShade()!=b.isShade()||!a.getSprite().contents().name().equals(b.getSprite().contents().name()))throw new IllegalStateException("Baked vertex/material bits changed: "+path+" face "+i);
                    }
                    quads+=left.size();
                }
                models++;
            }
        }
        if(models<2000||quads<100000)throw new IllegalStateException("Incomplete published geometry comparison");
        var result=new JsonObject();result.addProperty("models",models);result.addProperty("quad_comparisons",quads);result.addProperty("vertex_bits_identical",true);result.addProperty("live_atlas_used",true);return result;
    }
}
