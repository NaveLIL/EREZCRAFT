package pro.erez.interstice.ship;

/** Local Skat tuning; shared Aeronautics and other ships keep their settings. */
public final class SkatPropulsion {
    public static final double FORWARD_LIMIT_MPS=50.0/3.6;
    public static final double REVERSE_LIMIT_MPS=20.0/3.6;
    public static final double THRUST_MULTIPLIER=10.0;
    public static final double MIN_AIRFLOW_PER_RPM=.50;

    /** Reduce only thrust aiding motion near the limit. Opposing thrust can brake. */
    public static double governor(double speedAlongThrust,boolean reverse){
        if(!Double.isFinite(speedAlongThrust))return 0;
        double limit=reverse?REVERSE_LIMIT_MPS:FORWARD_LIMIT_MPS;
        double band=reverse?.5:.35;
        return Math.clamp((limit-speedAlongThrust)/band,0,1);
    }
    /** Preserve low-speed maneuvering; reduce the differential at cruising speed. */
    public static float turningRpm(double horizontalSpeed){
        if(!Double.isFinite(horizontalSpeed))return (float)(18/THRUST_MULTIPLIER);
        return (float)((64-46*Math.clamp((horizontalSpeed-3)/(FORWARD_LIMIT_MPS-3),0,1))/THRUST_MULTIPLIER);
    }
    /** Native point impulses share the remaining velocity budget by actual RPM.
     * This preserves differential steering instead of capping both sides equally. */
    public static double maximumImpulse(double along,double mass,double rpm,boolean reverse){
        if(!Double.isFinite(along)||!Double.isFinite(mass)||!Double.isFinite(rpm)||mass<=0)return 0;
        double limit=reverse?REVERSE_LIMIT_MPS:FORWARD_LIMIT_MPS;
        return mass*Math.max(0,limit-along)*Math.clamp(Math.abs(rpm)/192.0,0,2.0/3);
    }
    /** A bounded yaw impulse in the hull frame, scaled by its actual inertia.
     * Two powered propellers each contribute half; the speed governor cannot
     * cancel steering and trim/centre-of-mass shifts cannot reverse its sign. */
    public static double rudderImpulse(double inertia,double dt,double turn,double yawRate,double speed){
        if(!Double.isFinite(inertia)||!Double.isFinite(dt)||!Double.isFinite(turn)||!Double.isFinite(yawRate)||!Double.isFinite(speed)||inertia<=0||dt<=0||Math.abs(turn)<.01)return 0;
        double authority=Math.clamp(speed/2,0,1),target=-turn*(.22-.08*Math.clamp(speed/FORWARD_LIMIT_MPS,0,1));
        // Cruising hull drag overwhelmed the former 2/s response. Keep the
        // bounded angular impulse, but close the yaw-rate error promptly.
        return inertia*.5*Math.clamp(dt*8,0,.15)*Math.clamp(target-yawRate,-.25,.25)*authority;
    }
    private SkatPropulsion(){}
}
