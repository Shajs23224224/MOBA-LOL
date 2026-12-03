package org.aion.mobile;
import java.util.List;
import static org.aion.mobile.MatchPolicy.*;

final class Navigation {
    private int[] previous;
    private int stuck, detour, side=1;
    private float lastX,lastY,blockedX,blockedY;
    private boolean moved;
    private float lastHeadingX,lastHeadingY;
    private int detourFailures;
    private boolean haveHeading;
    private Control previousMap;
    private final OnlinePolicy.Memory memory;
    SpatialWorld world;
    Navigation(){this(null);}
    Navigation(OnlinePolicy.Memory memory){this.memory=memory;}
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
            double mx=map.x()-previousMap.x(),my=map.y()-previousMap.y(),travel=Math.hypot(mx,my);
            if(memory!=null&&travel<130){
                String key=MapOrientation.terrainKey(previousMap,MapOrientation.heading(lastX,lastY));var old=memory.read(key);
                float reward=(float)Math.max(-1,Math.min(1,(mx*lastX+my*lastY)/22.0));
                if(travel<7)reward=-.8f;
                memory.update(key,new OnlinePolicy.Estimate(old.visits()+1,old.value()+.22f*(reward-old.value())));
            }
            stuck=Math.hypot(map.x()-previousMap.x(),map.y()-previousMap.y())<7?stuck+1:0;
            if(stuck>=3&&detour==0){detour=5;side=-side;blockedX=lastX;blockedY=lastY;stuck=0;detourFailures++;}
        }else if(n==24 && moved && previous!=null){
            int still=0;
            for(int i=0;i<n;i++)if(Math.abs(samples[i]-previous[i])<7)still++;
            stuck=still>=19?stuck+1:0;
            if(stuck>=2 && detour==0){detour=5;side=-side;blockedX=lastX;blockedY=lastY;stuck=0;detourFailures++;}
        }
        previous=n==24?samples:null;previousMap=map;moved=false;
        if(choice==null)return null;
        Move m=choice.move();
        boolean joystick=m.control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");
        if(!joystick)return choice;
        double best=-Double.MAX_VALUE;Control selected=null;
        boolean avoiding=detour>0;boolean strategic=choice.arm().equals("siege/route");
        for(Control c:controls)if(c.label().startsWith("PATH/")){
            double x=c.x()/1000.,y=c.y()/1000.;
            double heading=x*m.dx()+y*m.dy();
            if(!avoiding&&heading<-.15&&(strategic||c.barWidth()<10))continue;
            double score=Math.max(-90,Math.min(50,c.barWidth()))*1.6+heading*(strategic?165:state.enemy()!=null?100:65);
            if(c.barWidth()<-25)score-=100;
            if(memory!=null&&map!=null){var e=memory.read(MapOrientation.terrainKey(map,MapOrientation.heading((float)x,(float)y)));if(e.visits()>0)score+=50*e.value()*Math.min(1,e.visits()/3.0);}
            if(world!=null&&map!=null&&!choice.arm().startsWith("dodge/")&&!choice.arm().equals("tower/retreat"))score-=12*world.edgePenalty(map,MapOrientation.heading((float)x,(float)y));
            if(map!=null&&state.enemy()==null){
                if(map.x()<150)score+=70*x;else if(map.x()>850)score-=70*x;
                if(map.y()<150)score+=70*y;else if(map.y()>850)score-=70*y;
            }
            if(haveHeading && !avoiding)score+=(strategic?12:24)*(x*lastHeadingX+y*lastHeadingY);
            if(avoiding)score+=65*side*(blockedX*y-blockedY*x)-(detourFailures%3==0?100:65)*(blockedX*x+blockedY*y);
            if(score>best){best=score;selected=c;}
        }
        if(selected==null)return choice;
        if(avoiding)detour--;
        lastHeadingX=selected.x()/1000f;lastHeadingY=selected.y()/1000f;haveHeading=true;
        Move step=new Move(avoiding?"Rodear obstáculo":m.name(),m.control(),selected.x()/1000f,selected.y()/1000f,m.duration());
        return new OnlinePolicy.Choice(step,choice.arm(),state);
    }
}
