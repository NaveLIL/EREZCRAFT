package pro.erez.interstice.vehicle;

/** One compact seated pose, shared by rider optics and the client model. */
public final class EitanSeatedPose {
    private EitanSeatedPose() {}
    public static final float FOOT_DROP = .54f;
    public static final float PLAYER_SCALE = .9375f;
    public static final float HEAD_Y_PIXELS = 4.2f;
    public static final float HEAD_DROP = HEAD_Y_PIXELS * PLAYER_SCALE / 16f;
    public static final float EYE_HEIGHT = 1.62f - HEAD_DROP;
    public static final float BODY_FORWARD_PIXELS = 4f;
    public static final float LEG_Z_PIXELS = 0f;
    public static final float LEG_PITCH = -.92f;
    public static final float LOW_CREW_LEG_PITCH = -1.0f;
    public static final float TROOP_LEG_PITCH = -1.4f;
    public static final float TROOP_LEG_Z = 1.37f;
    public static final float TROOP_LEG_Y = 11.8f;
    public static final float LEG_YAW = .06f;
    public static final float LEG_ROLL = .01f;
    /** Undo only our last offset; retain a pose supplied by another renderer. */
    public static float restoreBodyZ(float current, float previousBase, float previousApplied) {
        return Math.abs(current - previousApplied) < 1e-5f ? previousBase : current;
    }
}
