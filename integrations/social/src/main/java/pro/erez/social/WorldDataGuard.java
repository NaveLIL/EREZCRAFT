package pro.erez.social;

import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Verify before SavedData's default error recovery can replace a corrupt file with an empty one. */
public final class WorldDataGuard {
    public static void check(MinecraftServer server){
        Path data=server.getWorldPath(LevelResource.ROOT).resolve("data");
        bankFile(data.resolve("lightmanscurrency_bank_data.dat"));
        Path family=data.resolve("erez_social_families.dat");
        if(Files.exists(family)){
            var tag=read(family);if(tag.getInt("Version")!=1)throw new IllegalStateException("Unsupported family data version");
            var json=tag.getString("Registry");if(json.length()>4_000_000)throw new IllegalStateException("Family data too large");
            FamilyRegistry.restore(FamilyStore.JSON.fromJson(json,FamilyRegistry.Snapshot.class),System.currentTimeMillis());
        }
    }
    public static void bankFile(Path file){
        if(!Files.exists(file))return;
        var tag=read(file);
        if(!tag.contains("PlayerBankData",Tag.TAG_LIST))throw new IllegalStateException("Invalid existing bank data");
        if(tag.contains(MarketBank.DATA_KEY)&&!tag.contains(MarketBank.DATA_KEY,Tag.TAG_COMPOUND))throw new IllegalStateException("Invalid market ledger");
        if(tag.contains("EREZShekelTransfers")){
            String json=tag.getString("EREZShekelTransfers");if(json.length()>24_000_000)throw new IllegalStateException("Transfer journal too large");
            var rows=FamilyStore.JSON.fromJson(json,TransferJournal.Transfer[].class);
            if(rows==null)throw new IllegalStateException("Invalid transfer journal");TransferJournal.restore(Arrays.asList(rows));
        }
    }
    private static CompoundTag read(Path file){
        try {
            if(Files.size(file)>64_000_000)throw new IllegalStateException("Saved bank or family data too large");
            var root=NbtIo.readCompressed(file,NbtAccounter.create(64_000_000));
            if(!root.contains("data",Tag.TAG_COMPOUND))throw new IllegalStateException("Invalid existing social data");
            return root.getCompound("data");
        }catch(Exception error){throw new IllegalStateException("Cannot validate existing social data; refusing an empty replacement",error);}
    }
    private WorldDataGuard(){}
}
