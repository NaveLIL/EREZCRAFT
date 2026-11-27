import com.google.gson.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.*;

/** Check normalized instructions, not shifted line numbers or constant-pool indices. */
public final class CoreMethodDiff {
    static Map<String,String> methods(byte[] bytes){
        var node=new ClassNode();new ClassReader(bytes).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);var out=new TreeMap<String,String>();
        for(var method:node.methods){var text=new Textifier();method.accept(new TraceMethodVisitor(text));var s=new StringWriter();text.print(new PrintWriter(s));out.put(method.name+method.desc,s.toString());}return out;
    }
    public static void main(String[] args)throws Exception{
        var proof=new JsonObject();var changes=new JsonObject();
        var allowed=Set.of("<init>","collisionStates","publishCollisionStates","mechanism","tick","loadAdditional");
        try(var old=new ZipFile(args[0]);var candidate=new ZipFile(args[1])){
            for(String name:List.of("EitanController","HummerController")){
                String path="pro/erez/interstice/vehicle/"+name+".class";
                var a=methods(old.getInputStream(old.getEntry(path)).readAllBytes());var b=methods(candidate.getInputStream(candidate.getEntry(path)).readAllBytes());var rows=new JsonArray();
                var names=new TreeSet<>(a.keySet());names.addAll(b.keySet());
                for(var method:names)if(!Objects.equals(a.get(method),b.get(method))){String simple=method.substring(0,method.indexOf('('));if(!allowed.contains(simple))throw new AssertionError("Unexpected method change "+name+"."+method);rows.add(method);}
                changes.add(name,rows);
            }
        }
        proof.addProperty("passed",true);proof.add("changed_methods",changes);Files.writeString(Path.of(args[2]),new GsonBuilder().setPrettyPrinting().create().toJson(proof));System.out.println(proof);
    }
}
