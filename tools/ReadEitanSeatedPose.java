import pro.erez.interstice.vehicle.EitanSeatedPose;
public class ReadEitanSeatedPose {
 private static int checks;
 private static void expect(float current,float base,float applied,float expected) {
  checks++;if(Math.abs(EitanSeatedPose.restoreBodyZ(current,base,applied)-expected)>1e-5f)throw new AssertionError("Pose restoration");
 }
 public static void main(String[] args) {
  expect(-4,0,-4,0);expect(0,0,-4,0);expect(3,0,-4,3);expect(-2,2,-2,2);
  for(int i=0;i<1000;i++){float base=i%7-3;expect(base-4,base,base-4,base);}

  System.out.printf(java.util.Locale.ROOT,"{\"_restore_checks\":%d,\"feet_drop_m\":%.9f,\"head_y_pixels\":%.9f,\"head_drop_m\":%.9f,\"eye_height_m\":%.9f,\"body_forward_pixels\":%.9f,\"leg_z_pixels\":%.9f,\"leg_pitch_rad\":%.9f,\"low_crew_leg_pitch_rad\":%.9f,\"troop_leg_pitch_rad\":%.9f,\"troop_leg_y_pixels\":%.9f,\"troop_leg_z_pixels\":%.9f,\"leg_yaw_rad\":%.9f,\"leg_roll_rad\":%.9f}%n",checks,EitanSeatedPose.FOOT_DROP,EitanSeatedPose.HEAD_Y_PIXELS,EitanSeatedPose.HEAD_DROP,EitanSeatedPose.EYE_HEIGHT,EitanSeatedPose.BODY_FORWARD_PIXELS,EitanSeatedPose.LEG_Z_PIXELS,EitanSeatedPose.LEG_PITCH,EitanSeatedPose.LOW_CREW_LEG_PITCH,EitanSeatedPose.TROOP_LEG_PITCH,EitanSeatedPose.TROOP_LEG_Y,EitanSeatedPose.TROOP_LEG_Z,EitanSeatedPose.LEG_YAW,EitanSeatedPose.LEG_ROLL);
 }
}
