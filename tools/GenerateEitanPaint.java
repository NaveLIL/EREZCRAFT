import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;
/** R9 original generated camouflage + authored solid paint colors. No checker tiling. */
public class GenerateEitanPaint {
 static String sha(Path p)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
 public static void main(String[] args)throws Exception{
  Path project=Path.of(args[0]),original=Path.of(args[1]),target=Path.of("src/main/resources/assets/interstice/textures/block/eitan");Files.createDirectories(target);Files.createDirectories(project.resolve("textures"));
  var rows=new ArrayList<String>();
  for(int i=2;i<args.length;i++){
   String[] item=args[i].split(":");String name=item[0];BufferedImage img;
   if(name.equals("exterior_camo")){
    var raw=ImageIO.read(original.toFile());if(raw==null)throw new IllegalArgumentException("No original paint image");
    for(int y=0;y<raw.getHeight();y++)for(int x=0;x<raw.getWidth();x++)if((raw.getRGB(x,y)>>>24)!=255)throw new IllegalStateException("Paint must remain opaque");
    img=new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);var g=img.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(raw,0,0,512,512,null);g.dispose();
   }else{img=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);int rgba=0xff000000|Integer.parseInt(item[1],16);for(int y=0;y<16;y++)for(int x=0;x<16;x++)img.setRGB(x,y,rgba);}
   Path file=target.resolve(name+".png");ImageIO.write(img,"PNG",file.toFile());Files.copy(file,project.resolve("textures/"+name+".png"),StandardCopyOption.REPLACE_EXISTING);
   if(img.getWidth()%16!=0||img.getHeight()%16!=0)throw new IllegalStateException("Mipmap-compatible sprite required");
   var test=ImageIO.read(file.toFile());for(int y=0;y<img.getHeight();y++)for(int x=0;x<img.getWidth();x++)if(test.getRGB(x,y)!=img.getRGB(x,y))throw new IllegalStateException("PNG round trip differs");
   rows.add("{\"material\":\""+name+"\",\"width\":"+img.getWidth()+",\"height\":"+img.getHeight()+",\"output_sha256\":\""+sha(file)+"\",\"operation\":\""+(name.equals("exterior_camo")?"Bilinear normalization of original image_gen paint to 512px; no repainting":"Authored solid opaque color, no source pattern")+"\"}");
  }
  Path report=Path.of("src/main/resources/assets/interstice/provenance/eitan-materials-r9.json");Files.writeString(report,"{\"revision\":\"E01-R9\",\"authorization\":\"Owner explicitly requested spotted exterior and plain interior on 2026-10-30\",\"generation_tool\":\"OpenAI built-in image_gen\",\"original_sha256\":\""+sha(original)+"\",\"generator\":\"tools/GenerateEitanPaint.java\",\"supersedes\":\"eitan-materials-r8.json\",\"outputs\":["+String.join(",",rows)+"]}\n");
  Files.copy(report,project.resolve("materials/paint_r9.json"),StandardCopyOption.REPLACE_EXISTING);System.out.println("EITAN_R9_PAINT_PASS "+rows.size());
 }
}
