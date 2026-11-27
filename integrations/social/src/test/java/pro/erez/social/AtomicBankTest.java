package pro.erez.social;

import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;

/** Standalone file I/O test. No game, world, renderer or server is started. */
public final class AtomicBankTest {
    private static final class Bank extends SavedData {
        int money=100;String receipt="reserved";boolean fail;
        public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){
            if(fail)throw new IllegalStateException("injected serialization failure");
            tag.putInt("money",money);tag.putString("receipt",receipt);return tag;
        }
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Path folder=Path.of(args[0]);Files.createDirectories(folder);Path file=folder.resolve("bank.dat");
        var bank=new Bank();AtomicBank.write(bank,file,null);byte[] before=Files.readAllBytes(file);
        var root=NbtIo.readCompressed(file,NbtAccounter.create(4_000_000));
        if(root.getCompound("data").getInt("money")!=100||!root.getCompound("data").getString("receipt").equals("reserved")||!root.contains("DataVersion"))throw new AssertionError();
        bank.money=130;bank.receipt="applied";bank.fail=true;
        try{AtomicBank.write(bank,file,null);throw new AssertionError();}catch(IllegalStateException expected){}
        if(!Arrays.equals(before,Files.readAllBytes(file)))throw new AssertionError("Old committed bank was modified on failure");
        bank.fail=false;AtomicBank.write(bank,file,null);root=NbtIo.readCompressed(file,NbtAccounter.create(4_000_000));
        if(root.getCompound("data").getInt("money")!=130||!root.getCompound("data").getString("receipt").equals("applied"))throw new AssertionError("Receipt and balance not in one commit");
        try(var paths=Files.list(folder)){if(paths.anyMatch(p->p.getFileName().toString().endsWith(".pending")))throw new AssertionError("Temporary bank left behind");}
        Path guarded=folder.resolve("guarded.dat");var valid=new CompoundTag();var data=new CompoundTag();data.put("PlayerBankData",new ListTag());data.putString("EREZShekelTransfers","[]");valid.put("data",data);
        NbtIo.writeCompressed(valid,guarded);WorldDataGuard.bankFile(guarded);
        data.putString("EREZShekelTransfers","null");NbtIo.writeCompressed(valid,guarded);
        try{WorldDataGuard.bankFile(guarded);throw new AssertionError("Corrupt receipt accepted");}catch(IllegalStateException expected){}
        Files.write(guarded,new byte[]{1,2,3});
        try{WorldDataGuard.bankFile(guarded);throw new AssertionError("Corrupt bank accepted");}catch(IllegalStateException expected){}
        if(!Arrays.equals(Files.readAllBytes(guarded),new byte[]{1,2,3}))throw new AssertionError("Corrupt input overwritten");
        System.out.println("{\"passed\":true,\"checks\":9,\"scope\":\"real NBT atomic replacement, rollback and corrupt bank refusal without overwriting\"}");
    }
}
