import pro.erez.interstice.vehicle.VehicleImpactMath;
public final class VehicleImpactMathCheck {
    static int checks;
    static void need(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    public static void main(String[] args){
        var axes=new double[][]{{1,0,0},{0,1,0},{0,0,1}};var half=new double[]{.3,.9,.3};var solid=new double[]{1,.5,.1};
        need(VehicleImpactMath.sweep(new double[]{0,0,2},half,solid,axes,new double[]{0,0,0})==null,"Separated boxes");
        var h=VehicleImpactMath.sweep(new double[]{0,0,0},half,solid,axes,new double[]{0,0,-1});need(h!=null&&h.nz()>.99&&h.time()>.5&&h.time()<.7,"Front swept contact");
        h=VehicleImpactMath.sweep(new double[]{0,0,-.8},half,solid,axes,new double[]{0,0,-2});need(h!=null&&h.nz()>.99,"Thin wall tunnelling");
        h=VehicleImpactMath.sweep(new double[]{0,0,.2},half,solid,axes,new double[]{0,0,0});need(h!=null&&h.nz()>.99&&h.correction()>.2,"Static penetration");
        h=VehicleImpactMath.sweep(new double[]{0,0,-.2},half,solid,axes,new double[]{0,0,0});need(h!=null&&h.nz()<-.99,"Reverse separation");
        double a=Math.PI/4;var rotated=new double[][]{{Math.cos(a),0,-Math.sin(a)},{0,1,0},{Math.sin(a),0,Math.cos(a)}};
        need(VehicleImpactMath.sweep(new double[]{.9,0,.9},new double[]{.05,.05,.05},new double[]{1,.5,.1},rotated,new double[]{0,0,0})==null,"Rotated box does not fill enclosing AABB corners");
        for(int i=0;i<10000;i++){
            double speed=i/100.;float d=VehicleImpactMath.damage(speed,speed);need(Float.isFinite(d)&&d>=0&&d<=24,"Finite bounded damage");
            need(VehicleImpactMath.damage(speed,0)==0,"Parked body cannot damage");if(speed<2.5)need(d==0,"Crawl no damage");
        }
        need(VehicleImpactMath.damage(Double.NaN,8)==0,"Invalid contact rejected");
        System.out.println("VEHICLE_CONTACT_MATH_PASS checks="+checks);
    }
}
