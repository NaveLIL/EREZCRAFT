package pro.erez.social;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.ServerChatEvent;
import org.slf4j.LoggerFactory;

/** Messages remain queued until Discord delivery has a durable receipt. */
@EventBusSubscriber(modid=Social.ID)
public final class ChatStore extends SavedData {
    public record Message(UUID id,UUID player,String name,String text,long createdAt){
        public Message {
            Objects.requireNonNull(id);Objects.requireNonNull(player);
            if(name==null||!name.matches("[A-Za-z0-9_]{3,16}")||text==null||text.isBlank()||text.length()>512||createdAt<0)throw new IllegalArgumentException("invalid_chat_message");
        }
    }
    private final Map<UUID,Message> queue=new LinkedHashMap<>();
    public static ChatStore get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(ChatStore::new,ChatStore::load,null),"erez_social_chat");}
    private static ChatStore load(CompoundTag tag,HolderLookup.Provider lookup){
        if(tag.getInt("Version")!=1)throw new IllegalStateException("Unsupported chat queue version");
        String json=tag.getString("Messages");if(json.length()>2_000_000)throw new IllegalStateException("Chat queue too large");
        var rows=FamilyStore.JSON.fromJson(json,Message[].class);if(rows==null||rows.length>1000)throw new IllegalStateException("Chat queue too large");
        var store=new ChatStore();for(var row:rows)if(row==null||store.queue.putIfAbsent(row.id(),row)!=null)throw new IllegalStateException("Invalid chat queue");return store;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){tag.putInt("Version",1);tag.putString("Messages",FamilyStore.JSON.toJson(queue.values()));return tag;}
    @Override public void save(File file,HolderLookup.Provider lookup){
        if(!isDirty())return;
        try{AtomicBank.write(this,file.toPath(),lookup);setDirty(false);}
        catch(Exception error){setDirty();LoggerFactory.getLogger("EREZ Social").error("Chat queue save failed; delivery remains pending",error);}
    }
    private void flush(MinecraftServer server){
        save(server.getWorldPath(LevelResource.ROOT).resolve("data/erez_social_chat.dat").toFile(),server.registryAccess());
        if(isDirty())throw new IllegalStateException("chat_storage_unavailable");
    }
    public List<Message> poll(MinecraftServer server){
        flush(server);var rows=new ArrayList<Message>();int bytes=40;
        for(var row:queue.values()){
            int length=FamilyStore.JSON.toJson(row).getBytes(StandardCharsets.UTF_8).length+1;
            if(rows.size()>=16||bytes+length>3500)break;rows.add(row);bytes+=length;
        }
        return rows;
    }
    public void acknowledge(MinecraftServer server,UUID id){
        var previous=queue.remove(id);if(previous==null)return;setDirty();
        try{flush(server);}catch(RuntimeException error){queue.put(id,previous);setDirty();throw error;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void capture(ServerChatEvent event){
        if(!Social.config.chatBridge()||event.isCanceled())return;
        var p=event.getPlayer();var store=get(p.server);
        if(store.queue.size()>=1000){LoggerFactory.getLogger("EREZ Social").warn("Discord chat queue is full; ordinary Minecraft chat remains available");return;}
        String text=event.getMessage().getString();if(text.isBlank())return;if(text.length()>512)text=text.substring(0,512);
        var row=new Message(UUID.randomUUID(),p.getUUID(),event.getUsername(),text,System.currentTimeMillis());
        store.queue.put(row.id(),row);store.setDirty();
    }
}
