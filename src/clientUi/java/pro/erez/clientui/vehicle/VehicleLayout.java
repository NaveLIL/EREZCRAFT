package pro.erez.clientui.vehicle;

import java.util.*;

/** Logical GUI pixels. Narrow panels keep every action reachable without changing GUI scale. */
public final class VehicleLayout {
    public record Rect(int x,int y,int width,int height){public int right(){return x+width;}public int bottom(){return y+height;}}
    public record Dashboard(boolean wide,Rect left,Rect right,Rect camera,Rect status,Rect metrics,List<Rect> views,List<Rect> controls,Rect close){}
    public static Dashboard dashboard(int width,int height){
        int m=8,top=29,bottom=height-17;boolean wide=width>=520&&height>=290;
        int rightWidth=wide?132:0,leftWidth=width-2*m-(wide?rightWidth+m:0);
        Rect left=new Rect(m,top,leftWidth,bottom-top),right=wide?new Rect(m+leftWidth+m,top,rightWidth,bottom-top):null;
        List<Rect> views=new ArrayList<>(),controls=new ArrayList<>();
        int viewWidth=(leftWidth-12-4*3)/5;
        for(int i=0;i<5;i++)views.add(new Rect(m+6+i*(viewWidth+3),top+6,viewWidth,17));
        int metricsY;
        if(wide){
            int x=right.x()+6,y=top+6,bw=(rightWidth-15)/2;
            for(int i=0;i<6;i++)controls.add(new Rect(x+(i%2)*(bw+3),y+(i/2)*42,bw,39));
            controls.add(new Rect(x,y+132,rightWidth-12,22));controls.add(new Rect(x,y+160,rightWidth-12,22));controls.add(new Rect(x,y+188,rightWidth-12,22));
            metricsY=bottom-47;
        }else{
            int bw=(leftWidth-12-6)/3,y=bottom-65;
            for(int i=0;i<9;i++)controls.add(new Rect(m+6+(i%3)*(bw+3),y+(i/3)*21,bw,18));
            metricsY=y-34;
        }
        Rect metrics=new Rect(m+6,metricsY,leftWidth-12,28),status=new Rect(m+6,metricsY-17,leftWidth-12,14);
        Rect camera=new Rect(m+6,top+28,leftWidth-12,Math.max(12,status.y()-top-33));
        return new Dashboard(wide,left,right,camera,status,metrics,List.copyOf(views),List.copyOf(controls),new Rect(width-28,6,20,17));
    }
    private VehicleLayout(){}
}
