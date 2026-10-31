package pro.erez.clientui.presence;

import com.google.gson.*;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.IntByReference;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Bounded, non-blocking local IPC. No OAuth, HTTP client, or Discord account storage. */
public final class DiscordIpc implements AutoCloseable {
    public static final String APPLICATION_ID="1510954514772131940";
    public static final int MAX_FRAME=65536;
    public interface Transport extends AutoCloseable {
        int read(byte[] destination)throws IOException;
        void write(byte[] bytes)throws IOException;
        void close()throws IOException;
    }
    public record Frame(int opcode,byte[] payload){}
    public static final class Decoder {
        private final ByteBuffer bytes=ByteBuffer.allocate(MAX_FRAME+8).order(ByteOrder.LITTLE_ENDIAN);
        public void append(byte[] input,int length)throws IOException {
            if(length<0||length>input.length||length>bytes.remaining())throw new IOException("IPC buffer bound");
            bytes.put(input,0,length);
        }
        public Frame next()throws IOException {
            if(bytes.position()<8)return null;
            int opcode=bytes.getInt(0),length=bytes.getInt(4);
            if(opcode<0||opcode>4||length<0||length>MAX_FRAME)throw new IOException("IPC frame bound");
            if(bytes.position()<8+length)return null;
            bytes.flip();bytes.position(8);byte[] payload=new byte[length];bytes.get(payload);bytes.compact();
            return new Frame(opcode,payload);
        }
        int remaining(){return bytes.remaining();}
    }
    private final Transport transport;
    private final Decoder decoder=new Decoder();
    private final byte[] readBuffer=new byte[8192];
    private boolean closed;
    public DiscordIpc(Transport transport){this.transport=transport;}
    public static byte[] frame(int opcode,byte[] payload)throws IOException {
        if(opcode<0||opcode>4||payload.length>MAX_FRAME)throw new IOException("IPC output bound");
        return ByteBuffer.allocate(payload.length+8).order(ByteOrder.LITTLE_ENDIAN).putInt(opcode).putInt(payload.length).put(payload).array();
    }
    public void send(int opcode,JsonObject payload)throws IOException {send(opcode,payload.toString().getBytes(StandardCharsets.UTF_8));}
    public synchronized void send(int opcode,byte[] payload)throws IOException {
        if(closed)throw new IOException("IPC closed");transport.write(frame(opcode,payload));
    }
    public Frame poll()throws IOException {
        Frame result=decoder.next();if(result!=null)return result;
        int amount=transport.read(readBuffer);
        if(amount<0)throw new EOFException("Discord IPC disconnected");
        if(amount>0)decoder.append(readBuffer,amount);
        return decoder.next();
    }
    public void handshake()throws IOException {
        JsonObject handshake=new JsonObject();handshake.addProperty("v",1);handshake.addProperty("client_id",APPLICATION_ID);send(0,handshake);
    }
    public void activity(JsonObject activity,String nonce,long pid)throws IOException {
        JsonObject args=new JsonObject();args.addProperty("pid",pid);args.add("activity",activity==null?JsonNull.INSTANCE:activity);
        JsonObject payload=new JsonObject();payload.addProperty("cmd","SET_ACTIVITY");payload.add("args",args);payload.addProperty("nonce",nonce);send(1,payload);
    }
    @Override public synchronized void close()throws IOException {if(!closed){closed=true;transport.close();}}
    public static DiscordIpc connect()throws IOException {
        if(Platform.isWindows()){
            for(int i=0;i<10;i++){Transport p=WindowsPipe.open(i);if(p!=null)return new DiscordIpc(p);}
        }else{
            Set<Path> roots=new LinkedHashSet<>();
            for(String key:List.of("XDG_RUNTIME_DIR","TMPDIR","TMP","TEMP")){
                String value=System.getenv(key);if(value!=null&&value.length()<1024){Path path=Path.of(value);if(path.isAbsolute())roots.add(path);}
            }
            roots.add(Path.of("/tmp"));
            for(Path root:roots)for(int i=0;i<10;i++){
                Path path=root.resolve("discord-ipc-"+i);if(!Files.exists(path))continue;
                SocketChannel channel=null;
                try{channel=SocketChannel.open(StandardProtocolFamily.UNIX);channel.configureBlocking(false);channel.connect(UnixDomainSocketAddress.of(path));
                    if(!channel.finishConnect()){channel.close();continue;}return new DiscordIpc(new UnixPipe(channel));
                }catch(IOException|UnsupportedOperationException ex){if(channel!=null)channel.close();}
            }
        }
        throw new IOException("Desktop Discord IPC unavailable");
    }
    private static final class WindowsPipe implements Transport {
        private final WinNT.HANDLE handle;
        private boolean closed;
        private WindowsPipe(WinNT.HANDLE handle){this.handle=handle;}
        static Transport open(int index){
            WinNT.HANDLE h=Kernel32.INSTANCE.CreateFile("\\\\?\\pipe\\discord-ipc-"+index,0xc0000000,0,null,3,0,null);
            if(WinBase.INVALID_HANDLE_VALUE.equals(h))return null;
            // Both reads and small writes must remain non-blocking even during shutdown.
            if(!Kernel32.INSTANCE.SetNamedPipeHandleState(h,new IntByReference(1),null,null)){Kernel32.INSTANCE.CloseHandle(h);return null;}
            return new WindowsPipe(h);
        }
        public synchronized int read(byte[] out)throws IOException {
            if(closed)throw new EOFException("Discord pipe closed");
            IntByReference available=new IntByReference();
            if(!Kernel32.INSTANCE.PeekNamedPipe(handle,null,0,null,available,null))throw new EOFException("Discord pipe closed");
            if(available.getValue()==0)return 0;
            IntByReference count=new IntByReference();
            if(!Kernel32.INSTANCE.ReadFile(handle,out,Math.min(out.length,available.getValue()),count,null))throw new IOException("Discord pipe read");
            return count.getValue();
        }
        public synchronized void write(byte[] bytes)throws IOException {
            if(closed)throw new EOFException("Discord pipe closed");
            IntByReference count=new IntByReference();
            if(!Kernel32.INSTANCE.WriteFile(handle,bytes,bytes.length,count,null)||count.getValue()!=bytes.length)throw new IOException("Discord pipe write");
        }
        public synchronized void close(){if(!closed){closed=true;Kernel32.INSTANCE.CloseHandle(handle);}}
    }
    private record UnixPipe(SocketChannel channel) implements Transport {
        public int read(byte[] out)throws IOException {return channel.read(ByteBuffer.wrap(out));}
        public void write(byte[] bytes)throws IOException {
            ByteBuffer data=ByteBuffer.wrap(bytes);long deadline=System.nanoTime()+100_000_000L;
            while(data.hasRemaining()){
                if(channel.write(data)==0){if(System.nanoTime()>deadline)throw new IOException("Discord socket write timeout");java.util.concurrent.locks.LockSupport.parkNanos(2_000_000L);}
            }
        }
        public void close()throws IOException {channel.close();}
    }
}
