package pro.erez.interstice.client;

import com.google.gson.*;
import java.util.*;
import org.joml.Vector3f;

/** Keep numeric geometry rather than retaining a complete Gson syntax tree for every model.
 * Conversion uses the same getAsFloat calls as the original bake path. Coordinates,
 * UVs, face order and material names are unchanged; atlas-dependent baking stays deferred.
 */
final class VehicleMeshData {
    record Face(String material,float[] vertices,float[] uv,boolean light) {
        Vector3f[] points(){var out=new Vector3f[4];for(int i=0;i<4;i++)out[i]=new Vector3f(vertices[i*3],vertices[i*3+1],vertices[i*3+2]);return out;}
    }
    static Face[] read(JsonArray array){
        var out=new Face[array.size()];var materials=new HashMap<String,String>();
        for(int n=0;n<out.length;n++){
            var f=array.get(n).getAsJsonObject();var points=f.getAsJsonArray("vertices");var uv=f.getAsJsonArray("uv");
            if(points.size()!=4||uv!=null&&uv.size()!=4)throw new JsonParseException("Vehicle face must have four vertices");
            var xyz=new float[12];var tex=new float[8];
            for(int i=0;i<4;i++){
                var p=points.get(i).getAsJsonArray();for(int a=0;a<3;a++)xyz[i*3+a]=p.get(a).getAsFloat();
                tex[i*2]=uv==null?.5f:uv.get(i).getAsJsonArray().get(0).getAsFloat();tex[i*2+1]=uv==null?.5f:uv.get(i).getAsJsonArray().get(1).getAsFloat();
            }
            String material=f.get("material").getAsString();material=materials.computeIfAbsent(material,v->v);
            out[n]=new Face(material,xyz,tex,f.has("light_channel"));
        }
        return out;
    }
    private VehicleMeshData(){}
}
