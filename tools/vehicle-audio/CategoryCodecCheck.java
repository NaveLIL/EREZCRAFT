package pro.erez.clientui.audio;
import de.maxhenkel.voicechat.plugins.impl.VolumeCategoryImpl;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
public final class CategoryCodecCheck {
    public static void main(String[] args){
        var category=(VolumeCategoryImpl)new VolumeCategoryImpl.BuilderImpl().setId("erez_radio_test").setName("EREZ Radio").setDescription("Owned test").build();
        var wire=new FriendlyByteBuf(Unpooled.buffer());try{category.toBytes(wire);var decoded=VolumeCategoryImpl.fromBytes(wire);if(!category.equals(decoded)||wire.isReadable())throw new AssertionError("SVC category codec roundtrip");}finally{wire.release();}
        var bad=(VolumeCategoryImpl)new VolumeCategoryImpl.BuilderImpl().setId("erez_radio_test").setName("EREZ radio comparison").build();
        wire=new FriendlyByteBuf(Unpooled.buffer());try{boolean rejected=false;try{bad.toBytes(wire);}catch(io.netty.handler.codec.EncoderException expected){rejected=true;}if(!rejected)throw new AssertionError("Original disconnect not reproduced");}finally{wire.release();}
        System.out.println("SVC_CATEGORY_CODEC_ROUNDTRIP_PASS; ORIGINAL_OVERLONG_NAME_REPRODUCED");
    }
}
