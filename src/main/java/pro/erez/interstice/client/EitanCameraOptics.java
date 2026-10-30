package pro.erez.interstice.client;

/** Three contiguous perspective sectors from a single bounded world render. */
public final class EitanCameraOptics {
    public static final int STRIPS=32;
    public static final float HORIZONTAL_FOV=150,VERTICAL_FOV=100,DISPLAY_ASPECT=.42f/.28f;
    public static final int SENSOR_WIDTH=1920,SENSOR_HEIGHT=480;
    public static final float TAN_HALF_HORIZONTAL=(float)Math.tan(Math.toRadians(HORIZONTAL_FOV/2));
    public static final float TAN_HALF_VERTICAL=(float)Math.tan(Math.toRadians(VERTICAL_FOV/2));
    public static final float ASPECT=TAN_HALF_HORIZONTAL/TAN_HALF_VERTICAL;
    public record Sample(float u,float bottom,float top){}
    public static final Sample[][] SAMPLES=new Sample[3][STRIPS+1];
    static {for(int sector=0;sector<3;sector++)for(int i=0;i<=STRIPS;i++){
        double centre=Math.toRadians((sector-1)*HORIZONTAL_FOV/3),halfWidth=Math.tan(Math.toRadians(HORIZONTAL_FOV/6));
        double k=(i*2./STRIPS-1)*halfWidth;
        double z=Math.cos(centre)-Math.sin(centre)*k,x=Math.sin(centre)+Math.cos(centre)*k;
        double half=halfWidth/(DISPLAY_ASPECT*2*z*TAN_HALF_VERTICAL);
        SAMPLES[sector][i]=new Sample((float)(.5+x/(2*z*TAN_HALF_HORIZONTAL)),(float)(.5-half),(float)(.5+half));
    }}
    private EitanCameraOptics(){}
}
