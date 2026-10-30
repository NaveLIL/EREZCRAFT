package pro.erez.interstice.client;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import pro.erez.interstice.Interstice;
import org.joml.*;
import java.nio.file.*;
/** Per-frame evidence, enabled only in disposable native verification runs. */
@EventBusSubscriber(modid=Interstice.ID,value=Dist.CLIENT)
public final class VehicleMotionTrace {
 static final StringBuilder csv=new StringBuilder("frame,ns,vehicle,partial,bodyX,bodyY,bodyZ,cameraLocalX,cameraLocalY,cameraLocalZ,localPitch,localYaw,localRoll,fps,walkDist,bob,projectionX,projectionY,projectedX,projectedY\n");
 static float projectionX,projectionY,projectedX,projectedY;
 @SubscribeEvent public static void stage(net.neoforged.neoforge.client.event.RenderLevelStageEvent e){
  if(e.getStage()!=net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||EitanCameras.CAPTURING)return;
  var mc=Minecraft.getInstance();var c=EitanClient.vehicle();if(c==null||!(c.body() instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel body))return;
  projectionX=e.getProjectionMatrix().m00();projectionY=e.getProjectionMatrix().m11();var o=c.origin();
  var world=body.renderPose(e.getPartialTick().getGameTimeDeltaPartialTick(true)).transformPosition(new Vector3d(o.getX(),o.getY()+1.1,o.getZ()-2.8));var camera=e.getCamera().getPosition();
  var v=new Vector3f((float)(world.x-camera.x),(float)(world.y-camera.y),(float)(world.z-camera.z));new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).transformProject(v);projectedX=v.x;projectedY=v.y;
 }
 static int frame; static long start,lastVideo;static Process video;static java.util.concurrent.BlockingQueue<byte[]> frames;static Thread writer;static boolean videoClosed;
 static void record(Minecraft mc){if(videoClosed)return;
  String ffmpeg=System.getenv("EREZCRAFT_MOTION_FFMPEG");if(ffmpeg==null)return;
  try{
   if(video==null){int w=mc.getMainRenderTarget().width,h=mc.getMainRenderTarget().height;frames=new java.util.concurrent.ArrayBlockingQueue<>(3);
    video=new ProcessBuilder(ffmpeg,"-y","-use_wallclock_as_timestamps","1","-f","rawvideo","-pixel_format","rgba","-video_size",w+"x"+h,"-framerate","30","-i","pipe:0","-vf","vflip,scale=1280:-2","-fps_mode","vfr","-c:v","libx264","-preset","veryfast","-threads","2","-crf","19","-pix_fmt","yuv420p",mc.gameDirectory.toPath().resolve("driver-motion.mp4").toAbsolutePath().toString()).redirectError(mc.gameDirectory.toPath().resolve("video.log").toFile()).start();
    var queue=frames;writer=new Thread(()->{try(var out=video.getOutputStream()){while(true){var pixels=queue.take();if(pixels.length==0)break;out.write(pixels);}}catch(Exception e){e.printStackTrace();}try{video.waitFor();}catch(Exception e){e.printStackTrace();}},"native-video-writer");writer.start();
   }
   if(System.nanoTime()-lastVideo<33_333_333L||frames.remainingCapacity()==0)return;lastVideo=System.nanoTime();
   var target=mc.getMainRenderTarget();var bytes=org.lwjgl.system.MemoryUtil.memAlloc(target.width*target.height*4);
   try{target.bindRead();org.lwjgl.opengl.GL11.glReadPixels(0,0,target.width,target.height,org.lwjgl.opengl.GL11.GL_RGBA,org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,bytes);var pixels=new byte[bytes.remaining()];bytes.get(pixels);frames.offer(pixels);}finally{target.unbindRead();org.lwjgl.system.MemoryUtil.memFree(bytes);}
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 public static void closeVideo(){if(video==null)return;videoClosed=true;if(frames!=null){try{frames.put(new byte[0]);}catch(Exception e){throw new IllegalStateException(e);}frames=null;}}

 @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
  var mc=Minecraft.getInstance();if(mc.player==null||!mc.player.isPassenger()){closeVideo();return;}if(!mc.gameDirectory.toPath().toAbsolutePath().toString().contains(".verification")||mc.player==null||mc.level==null||mc.player.getVehicle()==null||EitanCameras.CAPTURING)return;
  dev.ryanhcode.sable.sublevel.SubLevel b=null;String name;
  if(mc.player.getVehicle() instanceof pro.erez.interstice.vehicle.EitanSeatEntity seat&&seat.controller()!=null){b=seat.controller().body();name="eitan";}
  else if(mc.player.getVehicle() instanceof pro.erez.interstice.ship.SkatSeatEntity seat){b=seat.ship();name="skat";}else return;
  if(!(b instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel body))return;
  record(mc);if(start==0)start=System.nanoTime();float partial=event.getPartialTick().getGameTimeDeltaPartialTick(true);var pose=body.renderPose(partial);
  var camera=mc.gameRenderer.getMainCamera();var c=camera.getPosition();var local=pose.transformPositionInverse(new Vector3d(c.x,c.y,c.z));local.sub(body.getPlot().getCenterBlock().getX(),body.getPlot().getCenterBlock().getY(),body.getPlot().getCenterBlock().getZ());
  var angles=new Quaterniond(pose.orientation()).invert().mul(new Quaterniond(camera.rotation())).getEulerAnglesYXZ(new Vector3d());
  var p=pose.position();csv.append(++frame).append(',').append(System.nanoTime()-start).append(',').append(name).append(',').append(partial).append(',').append(p.x()).append(',').append(p.y()).append(',').append(p.z()).append(',').append(local.x).append(',').append(local.y).append(',').append(local.z).append(',').append(angles.x).append(',').append(angles.y).append(',').append(angles.z).append(',').append(mc.getFps()).append(',').append(mc.player.walkDist).append(',').append(mc.player.bob).append(',').append(projectionX).append(',').append(projectionY).append(',').append(projectedX).append(',').append(projectedY).append('\n');
  if(frame==1||frame%60==0)try{Files.writeString(mc.gameDirectory.toPath().resolve("vehicle-motion.csv"),csv);}catch(Exception e){throw new IllegalStateException(e);}
 }
}
