package pro.erez.interstice.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import pro.erez.interstice.Interstice;
/** Use a uniform pane tint in the atlas, including the mipmaps read by shader packs. */
@EventBusSubscriber(modid=Interstice.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class SkatGlassSprite {
    public static final int OPACITY = 90;
    public static long uploads, pixels;
    public static int levels;

    @SubscribeEvent
    public static void stitched(TextureAtlasStitchedEvent event) {
        var atlas = event.getAtlas();
        if (!atlas.location().equals(TextureAtlas.LOCATION_BLOCKS)) return;
        var id = ResourceLocation.fromNamespaceAndPath(Interstice.ID, "block/skat/glass");
        var sprite = atlas.getSprite(id);
        if (!sprite.contents().name().equals(id)) return;
        var mips = sprite.contents().byMipLevel;
        int tint = averageTint(mips[0]);
        int count = 0;
        for (var image : mips) {
            if (image == null) continue;
            count++;
            flatten(image, tint);
        }
        int previous = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        try {
            RenderSystem.bindTexture(atlas.getId());
            sprite.contents().uploadFirstFrame(sprite.getX(), sprite.getY());
            uploads++;
            levels = count;
        } finally {
            RenderSystem.bindTexture(previous);
        }
    }

    /** The original palette provides the tint. The repeated steel texture's edges and flecks drop out. */
    static int averageTint(NativeImage image) {
        long red = 0, green = 0, blue = 0, weight = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixelRGBA(x, y);
                int alpha = pixel >>> 24;
                red += (pixel & 255) * alpha;
                green += (pixel >>> 8 & 255) * alpha;
                blue += (pixel >>> 16 & 255) * alpha;
                weight += alpha;
            }
        }
        if (weight == 0) return 0;
        return (int)((red + weight / 2) / weight) | (int)((green + weight / 2) / weight) << 8
            | (int)((blue + weight / 2) / weight) << 16;
    }

    static void flatten(NativeImage image, int tint) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getPixelRGBA(x, y) >>> 24;
                image.setPixelRGBA(x, y, tint | Math.min(alpha, OPACITY) << 24);
                pixels++;
            }
        }
    }

    private SkatGlassSprite() {}
}
