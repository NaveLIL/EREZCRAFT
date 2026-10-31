package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import pro.erez.interstice.ship.*;

/** Short action prompts replace guessing at hidden wall-sized click regions. */
public final class SkatInteractionHints {
    public static void render(RenderGuiEvent.Post e){var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.screen!=null||mc.options.hideGui||!(mc.hitResult instanceof BlockHitResult hit))return;
        var target=SkatInteractions.target(mc.level,mc.level.getBlockState(hit.getBlockPos()),hit.getBlockPos(),hit);if(target==null)return;
        var text=Component.translatable("interstice.skat.action",Component.translatable("interstice.skat."+target.label()));
        if(target.kind().equals("doors")||target.kind().equals("hatch"))text=Component.translatable(SkatOpeningBlock.isOpen(mc.level,target.origin(),target.kind())?"interstice.skat.close_action":"interstice.skat.open_action",Component.translatable("interstice.skat."+target.label()));
        var g=e.getGuiGraphics();int w=mc.font.width(text),x=(g.guiWidth()-w)/2,y=g.guiHeight()-65;g.fill(x-7,y-5,x+w+7,y+14,0xe51c2a30);g.fill(x-7,y-5,x+w+7,y-4,0xff8c7959);g.drawString(mc.font,text,x,y,0xffd8e5df,false);
    }
    public static void labels(SkatHelmEntity helm,float dt,PoseStack stack,MultiBufferSource buffers,int light){var mc=Minecraft.getInstance();if(mc.player==null)return;
        var centre=helm.getBlockPos().getCenter();var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(helm);if(body!=null)centre=body.logicalPose().transformPosition(centre);if(mc.player.distanceToSqr(centre)>256)return;
        stack.pushPose();stack.translate(0,-4,6);
        for(var label:SkatUsabilityData.LABELS){var text=Component.translatable("interstice.skat.sign_"+label.key());int width=mc.font.width(text);float scale=(float)Math.min(.009,label.width()/Math.max(1,width));
            stack.pushPose();stack.translate(label.x(),label.y(),label.z());stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(label.yaw()));stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(label.pitch()));stack.scale(scale,-scale,scale);mc.font.drawInBatch(text,-width/2f,0,0xffe3d9af,false,stack.last().pose(),buffers,Font.DisplayMode.NORMAL,0,light);stack.popPose();
        }stack.popPose();
    }
    private SkatInteractionHints(){}
}
