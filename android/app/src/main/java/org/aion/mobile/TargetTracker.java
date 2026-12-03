package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Bounded predictive multi-object tracking. Association requires mutual unique evidence;
 * predictions and occlusions are advisory, never attackable or training truth. */
final class TargetTracker {
    private record Track(int id,float x,float y,float vx,float vy,int hp,int hits,int streak,long seen){}
    private record Observation(Control bar,float x,float y){}
    private List<Track> tracks=List.of();
    private long time,dashUntil;
    private int next=1,visible,uncertain,occluded,focusId=-1;
    void completed(OnlinePolicy.Choice c,long now){if(c.arm().equals("skill2"))dashUntil=now+850;}
    void reset(){tracks=List.of();time=dashUntil=0;visible=uncertain=occluded=0;focusId=-1;}
    String status(){return visible+" visibles · "+uncertain+" ambiguos · "+occluded+" ocultos";}
    private static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}
    private static double cost(Track t,Observation o,long now,int w,boolean dash){
        double dt=(now-t.seen)/1000.;
        if(dt<=0||dt>1.05)return Double.POSITIVE_INFINITY;
        double px=t.x+t.vx*dt,py=t.y+t.vy*dt;
        double diff=Math.hypot(o.x-px,o.y-py),raw=Math.hypot(o.x-t.x,o.y-t.y);
        double limit=w*(.033+Math.min(.025,dt*.025));
        // During a confirmed dash, allow a single isolated target to approach significantly.
        if(dash&&Math.hypot(o.x,o.y)<Math.hypot(t.x,t.y)&&raw<w*.13&&Math.abs(o.bar.barWidth()-t.hp)<=Math.max(4,t.hp*.30))return raw*.40;
        if(diff>limit||raw>w*.22)return Double.POSITIVE_INFINITY;
        double hp=Math.abs(o.bar.barWidth()-t.hp);
        return diff+Math.min(w*.010,hp*w*.00045);
    }
    OnlinePolicy.State track(List<Control> controls,OnlinePolicy.State s,long now){return track(controls,s,now,false,false);}
    OnlinePolicy.State track(List<Control> controls,OnlinePolicy.State s,long now,boolean focus,boolean lock){
        if(!inMatch(s.stage())||s.player()==null){reset();return s.tracked(-1);}
        if(now<=time||now-time>1400)tracks=List.of();
        int w=s.screenWidth();List<Observation> obs=new ArrayList<>();
        for(Control c:controls)if(c.barWidth()>0&&c.label().matches("ENEMY|ENEMIGO|ENEMY HERO|HEROE ENEMIGO|HÉROE ENEMIGO")&&TargetSafety.visibleHostile(c,controls,w)&&obs.size()<24){
            Control geometry=null;double best=w*.018;
            for(Control g:controls)if(g.label().equals("VISION/BAR_CENTER")){double d=Math.hypot(g.x()-c.x(),g.y()-c.y());if(d<best){best=d;geometry=g;}}
            float x=(geometry==null?c.x():geometry.x())-s.player().x(),y=c.y()-s.player().y();
            obs.add(new Observation(c,x,y));
        }
        int n=obs.size(),m=tracks.size();
        double[][] costs=new double[n][m]; boolean dash=now<=dashUntil&&n==1&&m==1;
        for(int i=0;i<n;i++)for(int j=0;j<m;j++)costs[i][j]=cost(tracks.get(j),obs.get(i),now,w,dash);
        int[] match=new int[n];Arrays.fill(match,-1);boolean[] ambiguous=new boolean[n],used=new boolean[m];
        for(int i=0;i<n;i++){
            int best=-1;double v=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
            for(int j=0;j<m;j++){double q=costs[i][j];if(q<v){second=v;v=q;best=j;}else if(q<second)second=q;}
            for(int k=0;k<n;k++)if(k!=i&&Math.hypot(obs.get(k).x-obs.get(i).x,obs.get(k).y-obs.get(i).y)<w*.025)ambiguous[i]=true;
            if(best<0)continue;
            if(second-v<w*.010)ambiguous[i]=true;
            for(int k=0;k<n;k++)if(k!=i&&costs[k][best]<=v+w*.010)ambiguous[i]=true;
            if(!ambiguous[i])match[i]=best;
        }
        ArrayList<Track> current=new ArrayList<>();int selected=-1;visible=uncertain=occluded=0;
        float selectedVx=0,selectedVy=0;int confidence=0;Control selectedBar=s.enemy();double bestFocus=-Double.MAX_VALUE;
        for(int i=0;i<n;i++){
            var o=obs.get(i);int j=match[i];Track t=null;
            if(j>=0&&!used[j]&&!ambiguous[i]){
                Track old=tracks.get(j);used[j]=true;
                double dt=(now-old.seen)/1000.;
                // A gap cannot be used to infer damage or velocity continuity.
                boolean continuous=old.seen==time&&dt<=.85;int streak=continuous?old.streak+1:1;
                float vx=continuous?clamp((float)((o.x-old.x)/dt),-w*.35f,w*.35f):0;
                float vy=continuous?clamp((float)((o.y-old.y)/dt),-w*.35f,w*.35f):0;
                if(continuous&&old.hits>=2){vx=.45f*old.vx+.55f*vx;vy=.45f*old.vy+.55f*vy;}
                t=new Track(continuous?old.id:next++,o.x,o.y,vx,vy,o.bar.barWidth(),old.hits+1,streak,now);
            }else if(!ambiguous[i])t=new Track(next++,o.x,o.y,0,0,o.bar.barWidth(),1,1,now);
            if(t!=null){current.add(t);visible++;
                double priority=focus?priority(o.bar,t,s,controls,lock):0;
                if(focus?priority>bestFocus:o.bar.equals(s.enemy())){bestFocus=priority;selected=t.id;selectedBar=o.bar;selectedVx=t.vx;selectedVy=t.vy;confidence=Math.min(95,40+t.streak*15);}
            }
            else uncertain++;
        }
        for(int j=0;j<m;j++)if(!used[j]){
            Track t=tracks.get(j);
            // Discard tracks in an ambiguous cluster, retain only isolated occlusions for short-term context.
            boolean contested=false;for(int i=0;i<n;i++)if(Double.isFinite(costs[i][j]))contested=true;
            if(!contested&&now-t.seen<=950&&current.size()<24){current.add(t);occluded++;}
        }
        tracks=current;time=now;
        if(selected>0&&confidence>=70)controls.add(new Control("TRACK/VELOCITY",Math.round(selectedVx*1000/w),Math.round(selectedVy*1000/w),confidence));
        if(focus&&selected>0){focusId=selected;return new OnlinePolicy.State(s.stage(),s.player(),selectedBar,s.objective(),s.screenWidth(),s.map(),selected,s.kills(),s.structure());}
        if(focus)focusId=-1;return s.tracked(selected);
    }
    private double priority(Control bar,Track t,OnlinePolicy.State s,List<Control> controls,boolean lock){
        double d=Math.hypot(t.x,t.y)/s.screenWidth();double v=2.2-7*d+(t.streak>=2?.25:0)+(t.id==focusId?(lock?5:.75):0);
        Control geometry=null;double nearest=s.screenWidth()*.025;
        for(Control c:controls)if(c.label().equals("VISION/BAR_CENTER")){double gap=Math.hypot(c.x()-bar.x(),c.y()-bar.y());if(gap<nearest){nearest=gap;geometry=c;}}
        if(geometry!=null)v+=(1-CombatPredictor.bound(geometry.barWidth()/100.,0,1))*.85;
        for(Control c:controls)if(TargetSafety.hostileStructure(c,controls,s.screenWidth())&&Math.hypot(c.x()-bar.x(),c.y()-bar.y())<s.screenWidth()*.13)v-=.85;
        if(d>.23)v-=2.0;return v;
    }
}

