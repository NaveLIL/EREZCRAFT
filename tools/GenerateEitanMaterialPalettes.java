import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;

/** Existing CC0 surface pixels; palette substitution only. No new texture drawing. */
public final class GenerateEitanMaterialPalettes {
    static final Path ROOT=Path.of(".");
    static String sha(Path p)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
    static double light(int c){return ((c>>>16)&255)*.2126+((c>>>8)&255)*.7152+(c&255)*.0722;}
    static int shade(int color,int delta){int r=Math.clamp(((color>>16)&255)+delta,0,255),g=Math.clamp(((color>>8)&255)+delta,0,255),b=Math.clamp((color&255)+delta,0,255);return (r<<16)|(g<<8)|b;}
    public static void main(String[] args)throws Exception{
        Path project=Path.of(args[0]),target=ROOT.resolve("src/main/resources/assets/interstice/textures/block/eitan");Files.createDirectories(target);Files.createDirectories(project.resolve("textures"));
        var rows=new ArrayList<String>();
        for(int n=1;n<args.length;n++){
            var v=args[n].split(":");String name=v[0],kind=v[2];int color=Integer.parseInt(v[1],16);BufferedImage output;String sourceHash="",sourceName="authored existing flat palette";int classes=1;
            if(kind.equals("flat")){output=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);output.setRGB(0,0,0xff000000|color);}
            else{
                sourceName=kind.equals("cloth")?"linen_pattern.png":"steel_block.png";Path input=ROOT.resolve("art/sources/cc0/gui-materials/"+sourceName);sourceHash=sha(input);
                String expected=kind.equals("cloth")?"0be27d43f3a41aa9fed0e909affe1167ca7c746c270b757b23d6ec90826e161f":"a6eada1cd49f59309f3edb55e725eb896d4c8e4a6f97c00c68e84ac7d945288c";
                if(!sourceHash.equals(expected))throw new IllegalStateException("Ready source changed: "+input);
                var original=ImageIO.read(input.toFile());if(original.getWidth()!=16||original.getHeight()!=16)throw new IllegalStateException("Whole 16px source required");
                var sorted=new TreeSet<Integer>(Comparator.comparingDouble((Integer c)->light(c)).thenComparingInt(c->c));for(int y=0;y<16;y++)for(int x=0;x<16;x++)sorted.add(original.getRGB(x,y));classes=sorted.size();if(classes!=(kind.equals("cloth")?2:7))throw new IllegalStateException("Unexpected palette");
                int spread=name.equals("steel")?22:name.equals("floor")?16:name.equals("seat_pad")?8:12;
                var map=new HashMap<Integer,Integer>();var reverse=new HashMap<Integer,Integer>();int i=0;
                for(int src:sorted){int delta=(int)Math.round(-spread+2.*spread*i++/(classes-1));int dst=(src&0xff000000)|shade(color,delta);if(reverse.put(dst,src)!=null)throw new IllegalStateException("Palette lost a class");map.put(src,dst);}
                output=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);for(int y=0;y<16;y++)for(int x=0;x<16;x++)output.setRGB(x,y,map.get(original.getRGB(x,y)));
                for(int y=0;y<16;y++)for(int x=0;x<16;x++){int src=original.getRGB(x,y),dst=output.getRGB(x,y);if((src>>>24)!=(dst>>>24)||reverse.get(dst)!=src)throw new IllegalStateException("Layout/alpha changed");}
            }
            Path file=target.resolve(name+".png");ImageIO.write(output,"PNG",file.toFile());Files.copy(file,project.resolve("textures/"+name+".png"),StandardCopyOption.REPLACE_EXISTING);
            var stored=ImageIO.read(file.toFile());if(stored.getWidth()!=output.getWidth()||stored.getHeight()!=output.getHeight())throw new IllegalStateException("PNG dimensions changed");for(int y=0;y<output.getHeight();y++)for(int x=0;x<output.getWidth();x++)if(stored.getRGB(x,y)!=output.getRGB(x,y))throw new IllegalStateException("PNG roundtrip changed");
            rows.add("{\"material\":\""+name+"\",\"kind\":\""+kind+"\",\"source\":\""+sourceName+"\",\"source_sha256\":\""+sourceHash+"\",\"palette_target\":\"#"+v[1]+"\",\"output_sha256\":\""+sha(file)+"\",\"width\":"+output.getWidth()+",\"height\":"+output.getHeight()+",\"classes\":"+classes+"}");
        }
        Files.writeString(ROOT.resolve("src/main/resources/assets/interstice/provenance/eitan-materials-r8.json"),"{\"revision\":\"E01-R8\",\"license_ready_patterns\":\"CC0-1.0\",\"source_manifest\":\"art/sources/cc0/gui-materials/sources.json\",\"generator\":\"tools/GenerateEitanMaterialPalettes.java\",\"pattern_and_alpha_verified\":true,\"operation\":\"Bijective palette substitution of whole source PNGs; authored flat colors retained for trim/rubber/emissives\",\"outputs\":["+String.join(",",rows)+"]}\n");
        System.out.println("EITAN_R8_MATERIALS_PASS "+rows.size());
    }
}
