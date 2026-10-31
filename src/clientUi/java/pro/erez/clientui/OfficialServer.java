package pro.erez.clientui;

import java.nio.file.*;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.nbt.*;

/** Add/unhide one official entry without replacing the player's other NBT. */
public final class OfficialServer {
    public static final String ADDRESS="mc.erezcraft.com:25565";
    public static boolean matches(String address){String a=address.strip().toLowerCase(Locale.ROOT);return a.equals("mc.erezcraft.com")||a.equals(ADDRESS)||a.equals("mc.erezcraft.com.:25565")||a.equals("mc.erezcraft.com.");}
    public static boolean ensure(Path directory)throws IOException{
        Path file=directory.resolve("servers.dat");
        if(Files.isSymbolicLink(file)||Files.isSymbolicLink(directory))throw new IOException("Refusing a linked server list");
        if(Files.exists(file)&&Files.size(file)>4*1024*1024)throw new IOException("Server list exceeds bounded read");
        byte[] before=Files.exists(file)?Files.readAllBytes(file):null;
        CompoundTag root;
        if(before==null)root=new CompoundTag();
        else try(var input=new DataInputStream(new ByteArrayInputStream(before))){root=NbtIo.read(input,NbtAccounter.create(16*1024*1024));}
        if(root==null||before!=null&&!root.contains("servers",Tag.TAG_LIST))throw new IOException("Invalid existing server list; preserved");
        ListTag rows=before==null?new ListTag():(ListTag)root.get("servers");if(!rows.isEmpty()&&rows.getElementType()!=Tag.TAG_COMPOUND)throw new IOException("Invalid server list element type; preserved");CompoundTag hidden=null;
        for(Tag row:rows){if(!(row instanceof CompoundTag entry))throw new IOException("Invalid server entry; preserved");if(matches(entry.getString("ip"))){if(!entry.getBoolean("hidden"))return false;if(hidden==null)hidden=entry;}}
        if(hidden!=null)hidden.putBoolean("hidden",false);
        else{CompoundTag own=new CompoundTag();own.putString("name","EREZCRAFT");own.putString("ip",ADDRESS);own.putBoolean("hidden",false);rows.add(0,own);}
        root.put("servers",rows);Path temporary=Files.createTempFile(directory,".erez-server-",".pending");
        try{
            NbtIo.write(root,temporary);
            if(!Arrays.equals(before,Files.exists(file)?Files.readAllBytes(file):null))throw new IOException("Server list changed concurrently; preserved");
            try{Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temporary);}
        return true;
    }
    private OfficialServer(){}
}
