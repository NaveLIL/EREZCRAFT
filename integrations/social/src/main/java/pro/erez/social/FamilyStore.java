package pro.erez.social;

import com.google.gson.Gson;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.io.File;
import net.minecraft.world.level.storage.LevelResource;

public final class FamilyStore extends SavedData {
    public static final Gson JSON=new Gson();
    public FamilyRegistry registry=new FamilyRegistry();
    public static FamilyStore get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(FamilyStore::new,FamilyStore::load,null),"erez_social_families");}
    private static FamilyStore load(CompoundTag tag,HolderLookup.Provider lookup){
        if(tag.getInt("Version")!=1)throw new IllegalStateException("Unsupported family data version");
        String json=tag.getString("Registry");if(json.length()>4_000_000)throw new IllegalStateException("Family data too large");
        var s=new FamilyStore();s.registry=FamilyRegistry.restore(JSON.fromJson(json,FamilyRegistry.Snapshot.class),System.currentTimeMillis());return s;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){tag.putInt("Version",1);tag.putString("Registry",JSON.toJson(registry.snapshot(System.currentTimeMillis())));return tag;}
    @Override public void save(File file,HolderLookup.Provider lookup){
        if(!isDirty())return;
        try{AtomicBank.write(this,file.toPath(),lookup);setDirty(false);}
        catch(Exception error){setDirty();org.slf4j.LoggerFactory.getLogger("EREZ Social").error("Family save failed; last committed registry remains intact",error);}
    }
    public void flush(MinecraftServer server){
        setDirty();save(server.getWorldPath(LevelResource.ROOT).resolve("data/erez_social_families.dat").toFile(),server.registryAccess());
        if(isDirty())throw new IllegalStateException("family_storage_unavailable");
    }
}
