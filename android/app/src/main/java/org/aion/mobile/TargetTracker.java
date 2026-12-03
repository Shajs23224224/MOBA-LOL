package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
/** Conservative identity association; never invents a kill from an occluded bar. */
final class TargetTracker {
    private record Track(Control bar,float x,float y,int id){}
    private List<Track> previous=List.of();
    private long time,dashUntil;private int next=1;
    void completed(OnlinePolicy.Choice c,long now){if(c.arm().equals("skill2"))dashUntil=now+850;}
    void reset(){previous=List.of();time=dashUntil=0;}
    OnlinePolicy.State track(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())||s.player()==null){reset();return s.tracked(-1);}
        if(now-time>1400||now<time)previous=List.of();
        List<Track> current=new ArrayList<>();int selected=-1;
        List<Control> bars=new ArrayList<>();
        for(Control c:controls)if(c.barWidth()>0&&c.label().matches("ENEMY|ENEMIGO|ENEMY HERO|HEROE ENEMIGO|HÉROE ENEMIGO")&&TargetSafety.visibleHostile(c,controls,s.screenWidth()))bars.add(c);
        float limit=s.screenWidth()*.045f;
        for(Control c:bars){
            float x=c.x()-s.player().x(),y=c.y()-s.player().y();Track best=null;int matches=0;
            for(Track t:previous)if(Math.hypot(t.x-x,t.y-y)<limit){best=t;matches++;}
            if(matches==0&&now<=dashUntil&&bars.size()==1&&previous.size()==1){Track t=previous.get(0);if(t.id>0&&Math.hypot(x,y)<Math.hypot(t.x,t.y)&&Math.hypot(t.x-x,t.y-y)<s.screenWidth()*.13&&Math.abs(c.barWidth()-t.bar.barWidth())<=Math.max(4,t.bar.barWidth()*.30)){best=t;matches=1;}}
            int neighbors=0;for(Control b:bars)if(b!=c&&Math.hypot(b.x()-c.x(),b.y()-c.y())<limit*1.5)neighbors++;
            int id=neighbors>0||matches>1?-1:matches==1&&best.id>0?best.id:next++;
            current.add(new Track(c,x,y,id));if(c.equals(s.enemy()))selected=id;
        }
        previous=current;time=now;return s.tracked(selected);
    }
}
