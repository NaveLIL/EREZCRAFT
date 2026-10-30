package pro.erez.interstice.vehicle;

/** Placement geometry in ordinary world axes. Candidates are outside the 5 x 11 site. */
public final class EitanSpawnSite {
    private EitanSpawnSite() {}
    public static double[][] exits(double x,double y,double z){return new double[][]{{x+3.6,y+.01,z+.5},{x-2.6,y+.01,z+.5},{x+.5,y+.01,z+6.6},{x+.5,y+.01,z-5.6}};}
}
