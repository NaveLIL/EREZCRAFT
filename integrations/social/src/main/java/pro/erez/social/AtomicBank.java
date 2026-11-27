package pro.erez.social;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import io.github.lightman314.lightmanscurrency.common.data.types.BankDataCache;
import pro.erez.social.mixin.CustomSaveDataAccess;

/** The single bank document contains both balances and transfer decisions. */
public final class AtomicBank {
    public static void write(SavedData data,Path file,HolderLookup.Provider lookup)throws IOException {
        var root=new CompoundTag();root.put("data",data.save(new CompoundTag(),lookup));NbtUtils.addCurrentDataVersion(root);
        writeDocument(root,file);
    }
    public static void writeDocument(CompoundTag root,Path file)throws IOException {
        Path absolute=file.toAbsolutePath();
        Path parent=absolute.getParent();Files.createDirectories(parent);
        Path pending=Files.createTempFile(parent,".erez-data-",".pending");
        boolean moved=false;
        try {
            NbtIo.writeCompressed(root,pending);
            try(var channel=FileChannel.open(pending,StandardOpenOption.WRITE)){channel.force(true);}
            // A non-atomic replacement is deliberately not a fallback for currency.
            Files.move(pending,absolute,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            moved=true;
            // Some platforms cannot fsync directories. Contents were forced before the rename.
            try(var channel=FileChannel.open(parent,StandardOpenOption.READ)){channel.force(true);}catch(IOException|UnsupportedOperationException|SecurityException ignored){}
        }finally{if(!moved)Files.deleteIfExists(pending);}
    }
    public static void flush(MinecraftServer server){
        var data=server.overworld().getDataStorage().computeIfAbsent(CustomSaveDataAccess.erez$factory(BankDataCache.TYPE),BankDataCache.TYPE.fileName);
        data.setDirty();Path file=server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(BankDataCache.TYPE.fileName+".dat");
        data.save(file.toFile(),server.registryAccess());
        if(data.isDirty())throw new IllegalStateException("bank_storage_unavailable");
    }
    private AtomicBank(){}
}
