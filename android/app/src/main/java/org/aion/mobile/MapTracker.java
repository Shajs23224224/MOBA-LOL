package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Temporal minimap fusion. Confirmed observations and navigation-only hints are
 * kept distinct, including when the self portrait or an enemy is occluded. */
final class MapTracker {
    private record Hero(Control position,float vx,float vy,long seen,int hits){}
    private Control last,candidate;private long seen;private int consistent;
    private float vx,vy;
    private List<Hero> heroes=List.of();
    void reset(){last=candidate=null;seen=0;consistent=0;vx=vy=0;heroes=List.of();}
    private static double d(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    private static int bounded(float x){return Math.max(0,Math.min(1000,Math.round(x)));}
    private Control uniqueSelf(List<Control> controls,long now){
        List<Control> options=new ArrayList<>();
        for(Control c:controls)if(c.label().equals("MAP_SELF")||c.label().equals("MAP_SELF_CANDIDATE"))options.add(c);
        if(options.size()==1)return options.get(0).label().equals("MAP_SELF")?options.get(0):null;
        if(options.isEmpty()||last==null||now-seen>1500)return null;
        float dt=(now-seen)/1000f;double best=Double.MAX_VALUE,second=Double.MAX_VALUE;Control chosen=null;
        for(Control c:options){double err=Math.hypot(c.x()-last.x()-vx*dt,c.y()-last.y()-vy*dt);if(err<best){second=best;best=err;chosen=c;}else second=Math.min(second,err);}
        return best<95&&second-best>45?chosen:null;
    }
    void stabilize(List<Control> controls,long now){
        if(!inMatch(stage(controls))){reset();return;}
        Control self=uniqueSelf(controls,now);
        controls.removeIf(c->c.label().equals("MAP_SELF")||c.label().equals("MAP_SELF_CANDIDATE")||c.label().equals("MAP_SELF_HINT")||c.label().equals("MAP_ENEMY_HERO_HINT"));
        if(self!=null){
            boolean jump=last!=null&&now-seen<2400&&d(self,last)>155;
            if(jump){
                if(candidate!=null&&d(candidate,self)<70)consistent++;else{candidate=self;consistent=1;}
                if(consistent<2)self=null;
            }
            if(self!=null){
                if(last!=null&&!jump&&now>seen&&now-seen<1500){
                    float dt=(now-seen)/1000f;vx=.55f*vx+.45f*Math.max(-220,Math.min(220,(self.x()-last.x())/dt));
                    vy=.55f*vy+.45f*Math.max(-220,Math.min(220,(self.y()-last.y())/dt));
                }else vx=vy=0;
                last=new Control("MAP_SELF",self.x(),self.y(),self.barWidth());controls.add(last);
                seen=now;candidate=null;consistent=0;
            }
        }
        if(self==null&&last!=null&&now-seen<=1400){
            float t=Math.min(.5f,(now-seen)/1000f);
            controls.add(new Control("MAP_SELF_HINT",bounded(last.x()+vx*t),bounded(last.y()+vy*t),last.barWidth()));
        }
        List<Control> found=new ArrayList<>();
        for(Control c:controls)if(c.label().equals("MAP_ENEMY_HERO")&&found.stream().noneMatch(a->d(a,c)<35)&&found.size()<10)found.add(c);
        controls.removeIf(c->c.label().equals("MAP_ENEMY_HERO"));controls.addAll(found);
        List<Hero> updated=new ArrayList<>();Set<Hero> used=new HashSet<>();
        for(Control c:found){
            Hero best=null;double error=90,second=90;
            for(Hero h:heroes)if(now>h.seen&&now-h.seen<=1200&&!used.contains(h)){
                float t=(now-h.seen)/1000f;double v=Math.hypot(c.x()-h.position.x()-h.vx*t,c.y()-h.position.y()-h.vy*t);
                if(v<error){second=error;error=v;best=h;}else second=Math.min(second,v);
            }
            if(best!=null&&second-error>25){
                int rivals=0;for(Control x:found)if(x!=c&&d(x,best.position)<90)rivals++;
                if(rivals==0){used.add(best);float dt=(now-best.seen)/1000f;
                    updated.add(new Hero(c,.5f*best.vx+.5f*Math.max(-240,Math.min(240,(c.x()-best.position.x())/dt)),.5f*best.vy+.5f*Math.max(-240,Math.min(240,(c.y()-best.position.y())/dt)),now,best.hits+1));continue;}
            }
            updated.add(new Hero(c,0,0,now,1));
        }
        for(Hero h:heroes)if(!used.contains(h)&&h.hits>=2&&now-h.seen<=1200&&found.stream().noneMatch(c->d(c,h.position)<100)){
            float t=Math.min(.6f,(now-h.seen)/1000f);
            controls.add(new Control("MAP_ENEMY_HERO_HINT",bounded(h.position.x()+h.vx*t),bounded(h.position.y()+h.vy*t),Math.max(10,70-(int)(now-h.seen)/20)));
            if(updated.size()<12)updated.add(h);
        }
        heroes=updated;
    }
}
