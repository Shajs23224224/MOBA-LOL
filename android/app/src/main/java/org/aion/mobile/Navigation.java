package org.aion.mobile;
import java.util.List;
import static org.aion.mobile.MatchPolicy.*;

final class Navigation {
    private int[] previous;
    private int stuck, detour, side=1;
    private float lastX,lastY,blockedX,blockedY;
    private boolean moved;
    private float lastHeadingX,lastHeadingY;
    private boolean haveHeading;
    private Control previousMap;
    void completed(Move m){
        moved=(m.dx()!=0 || m.dy()!=0) && (m.control().label().equals("JOYSTICK") || m.control().label().equals("MOVIMIENTO") || m.control().label().equals("MOVEMENT JOYSTICK"));
        if(moved){lastX=m.dx();lastY=m.dy();}
    }
    OnlinePolicy.Choice steer(OnlinePolicy.Choice choice,List<Control> controls,OnlinePolicy.State state){
        if(!inMatch(state.stage())){previous=null;previousMap=null;moved=false;stuck=detour=0;haveHeading=false;return choice;}
        int[] samples=new int[24];int n=0;
        for(Control c:controls)if(c.label().equals("SCENE") && n<24)samples[n++]=c.barWidth();
        Control map=get(controls,"MAP_SELF");
        if(map!=null&&previousMap!=null&&moved){
            stuck=Math.hypot(map.x()-previousMap.x(),map.y()-previousMap.y())<10?stuck+1:0;
            if(stuck>=3&&detour==0){detour=4;side=-side;blockedX=lastX;blockedY=lastY;stuck=0;}
        }else if(n==24 && moved && previous!=null){
            int still=0;
            for(int i=0;i<n;i++)if(Math.abs(samples[i]-previous[i])<7)still++;
            stuck=still>=19?stuck+1:0;
            if(stuck>=2 && detour==0){detour=3;side=-side;blockedX=lastX;blockedY=lastY;stuck=0;}
        }
        previous=n==24?samples:null;previousMap=map;moved=false;
        if(choice==null)return null;
        Move m=choice.move();
        boolean joystick=m.control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");
        if(!joystick)return choice;
        double best=-Double.MAX_VALUE;Control selected=null;
        boolean avoiding=detour>0;
        for(Control c:controls)if(c.label().startsWith("PATH/")){
            double x=c.x()/1000.,y=c.y()/1000.;
            double heading=x*m.dx()+y*m.dy();
            if(!avoiding&&heading<-.15)continue;
            double score=Math.max(-40,Math.min(40,c.barWidth()))+heading*((choice.arm().equals("explore")||choice.arm().equals("hunt"))?100:65);
            if(haveHeading && !avoiding)score+=24*(x*lastHeadingX+y*lastHeadingY);
            if(avoiding)score+=75*side*(blockedX*y-blockedY*x)-50*(blockedX*x+blockedY*y);
            if(score>best){best=score;selected=c;}
        }
        if(selected==null)return choice;
        if(avoiding)detour--;
        lastHeadingX=selected.x()/1000f;lastHeadingY=selected.y()/1000f;haveHeading=true;
        Move step=new Move(avoiding?"Rodear obstáculo":m.name(),m.control(),selected.x()/1000f,selected.y()/1000f,m.duration());
        return new OnlinePolicy.Choice(step,choice.arm(),state);
    }
}
