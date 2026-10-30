import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;
/** Authored, opaque monochrome finishes; the accepted exterior image is untouched. */
public class GenerateEitanInterior {
 static String sha(Path p)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
 public static void main(String[] args)throws Exception{
  Path project=Path.of(args[0]),target=Path.of("src/main/resources/assets/interstice/textures/block/eitan");var rows=new ArrayList<String>();
  for(int i=1;i<args.length;i++){
   var item=args[i].split(":");String name=item[0];int base=Integer.parseInt(item[1],16);boolean lamp=name.equals("ramp_lamp");int n=lamp?16:64;var image=new BufferedImage(n,n,BufferedImage.TYPE_INT_ARGB);var random=new Random(31010L+name.hashCode());
   for(int y=0;y<n;y++)for(int x=0;x<n;x++){
    int delta=lamp?0:random.nextInt(5)-2;
    if(name.equals("seat_pad")||name.equals("strap"))delta+=((x+2*y)%5==0?2:0);
    int color=0xff000000;for(int shift:new int[]{16,8,0})color|=Math.clamp(((base>>shift)&255)+delta,0,255)<<shift;image.setRGB(x,y,color);
   }
   var file=target.resolve(name+".png");ImageIO.write(image,"PNG",file.toFile());Files.copy(file,project.resolve("textures/"+name+".png"),StandardCopyOption.REPLACE_EXISTING);
   rows.add("{\"material\":\""+name+"\",\"width\":"+n+",\"height\":"+n+",\"sha256\":\""+sha(file)+"\"}");
  }
  var report=Path.of("src/main/resources/assets/interstice/provenance/eitan-materials-r10.json");Files.writeString(report,"{\"revision\":\"E01-R10\",\"authority\":\"Owner inspection: interior lacks textures, 2026-10-30\",\"method\":\"Original deterministic low-contrast matte and cloth finishes; no exterior repaint, no copied source pixels\",\"outputs\":["+String.join(",",rows)+"]}\n");Files.copy(report,project.resolve("materials/interior_r10.json"),StandardCopyOption.REPLACE_EXISTING);System.out.println("EITAN_INTERIOR_R10 "+rows.size());
 }
}
