import pro.erez.interstice.vehicle.RoadMath;
public final class RoadMathCheck {
    public static void main(String[] args){int checks=0;
        if(!RoadMath.LENGTHS.contains(100)||!RoadMath.LENGTHS.contains(96))throw new AssertionError("selectable 100 m and prior length");
        for(int length=16;length<=RoadMath.MAX_LENGTH;length++)for(int rise=-2;rise<=2;rise++){
            if(RoadMath.profile(0,length,rise)!=0)throw new AssertionError("start");
            int previous=0;for(int d=1;d<=length;d++){int h=RoadMath.profile(d,length,rise);if(Math.abs(h-previous)>Math.abs(rise)||rise>0&&h<previous||rise<0&&h>previous)throw new AssertionError("profile continuity");previous=h;checks++;}
            if(RoadMath.profile(length+12,length,rise)!=previous)throw new AssertionError("runout");
        }
        for(double radius:new double[]{.4699,.72,.79})for(double slope:new double[]{-.125,-.0625,0,.0625,.125}){
            double actual=RoadMath.support(0,slope,-radius,radius,radius),expected=radius*(Math.sqrt(1+slope*slope)-1);
            if(Math.abs(actual-expected)>1e-10)throw new AssertionError("circle/plane");checks++;
        }
        if(!(RoadMath.cruise(true,false)>6))throw new AssertionError("work target");
        for(double lead=0;lead<=30;lead+=.125){double speed=RoadMath.workSpeed(6.667,lead);if(speed<0||speed>6.667||speed*1.3+4.5>lead+1e-8&&speed>0)throw new AssertionError("prepared runway speed");checks++;}
        System.out.println("ROAD_MATH_PASS "+checks);
    }
}
