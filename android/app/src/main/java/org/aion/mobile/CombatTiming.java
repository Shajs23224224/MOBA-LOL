package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Online timing calibration, using only completed gestures and comparable subsequent screen observations. */
final class CombatTiming {
    private static final int[] CADENCE={320,500,750};
    private final OnlinePolicy.Memory memory;
    private final Map<String,Long> last=new HashMap<>();
    private final Map<String,Cast> cooldown=new HashMap<>();
    private record Cast(int x,int y,int brightness,long at,boolean dark){}
    private record Shot(OnlinePolicy.Choice choice,long at,int bucket){}
    private Shot pending;
    private OnlinePolicy.State previousState;
    private long lastBasic=-10000,lastOffense=-10000,lastSeen=-1;
    private Control previousEnemy,previousPlayer;
    private double closing,velocityX,velocityY;
    private int cadence=0,observed,success;
    CombatTiming(OnlinePolicy.Memory memory){this.memory=memory;cadence=chooseCadence();}
    private static String key(String arm){
        if(arm.startsWith("aim/")||arm.startsWith("cast/")){
            String[] parts=arm.substring(arm.indexOf('/')+1).split("/");
            if(parts.length>=3)return "icon/"+parts[1]+"/"+parts[2];
        }return arm;
    }
    private static String iconKey(Control c){String[] p=c.label().split("/");return p.length>=3?"icon/"+p[1]+"/"+p[2]:"";}
    private static boolean attack(String a){return a.equals("attack")||a.equals("siege/farm");}
    private static boolean skill(String a){return a.startsWith("skill")||a.startsWith("aim/")||a.startsWith("cast/")||a.equals("probe");}
    private static boolean nearby(Control a,Control b,int w){return a!=null&&b!=null&&Math.hypot(a.x()-b.x(),a.y()-b.y())<w*.075;}
    private void learn(String k,float v){var e=memory.read(k);memory.update(k,new OnlinePolicy.Estimate(Math.min(1000000,e.visits()+1),e.value()+Math.max(.12f,1f/(e.visits()+1))*(v-e.value())));}
    private int chooseCadence(){
        // Explore the actual alternatives; then favor damage per unit of time, not merely number of taps.
        int best=0;double score=-Double.MAX_VALUE;int total=0;
        for(int i=0;i<3;i++)total+=memory.read("timing/cadence/"+i).visits();
        for(int i=0;i<3;i++){
            var e=memory.read("timing/cadence/"+i);
            double q=e.value()+.35*Math.sqrt(Math.log(total+2)/(1.+e.visits()));
            if(e.visits()==0)q+=.65;
            if(q>score){score=q;best=i;}
        }return best;
    }
    boolean ready(String arm,long now){
        if(attack(arm))return now-lastBasic>=CADENCE[cadence]&&(pending==null||now-pending.at>=550);
        String k=key(arm);Cast c=cooldown.get(k);
        if(c!=null)return false; // Wait for actual bright recovery or bounded expiry; never tap a known dark icon.
        var estimate=memory.read("timing/cooldown/"+k);
        long delay=estimate.visits()>=2?Math.max(850,Math.min(30000,Math.round(estimate.value())-150)):900;
        return now-last.getOrDefault(k,-60000L)>=delay;
    }
    boolean canProbe(Control icon,long now){return !cooldown.containsKey(iconKey(icon))&&now-last.getOrDefault(iconKey(icon),-60000L)>=900;}
    boolean urgent(long now){return now-lastOffense>=1050;}
    double bonus(OnlinePolicy.Choice c,long now){
        if(c.before().enemy()==null)return 0;
        if(attack(c.arm()))return urgent(now)?.65:.22;
        if(skill(c.arm()))return .30+(closing>0.008?.15:0);
        return c.arm().startsWith("move")&&closing<-.025?.22:0;
    }
    /** Predict a short relative-motion lead; no extrapolation across missing or switched targets. */
    OnlinePolicy.Choice aim(OnlinePolicy.Choice c){
        if(c==null||!c.arm().startsWith("aim/")||c.before().enemy()==null||c.before().player()==null)return c;
        var m=c.move();var s=c.before();float x=(float)(s.enemy().x()-s.player().x()+velocityX*.20*s.screenWidth());
        float y=(float)(s.enemy().y()-s.player().y()+velocityY*.20*s.screenWidth());float len=(float)Math.hypot(x,y);
        return len<1?c:new OnlinePolicy.Choice(new Move(m.name(),m.control(),x/len,y/len,m.duration()),c.arm(),s);
    }
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())){last.clear();cooldown.clear();pending=null;previousEnemy=previousPlayer=null;lastSeen=-1;lastBasic=lastOffense=-10000;return;}
        if(s.enemy()!=null&&s.player()!=null&&previousEnemy!=null&&previousPlayer!=null&&now>lastSeen&&now-lastSeen<=1300
            &&previousState!=null&&OnlinePolicy.sameTarget(previousState,s)&&nearby(previousPlayer,s.player(),s.screenWidth())){
            double dt=(now-lastSeen)/1000.,w=s.screenWidth();
            velocityX=Math.max(-.25,Math.min(.25,((s.enemy().x()-s.player().x())-(previousEnemy.x()-previousPlayer.x()))/w/dt));
            velocityY=Math.max(-.25,Math.min(.25,((s.enemy().y()-s.player().y())-(previousEnemy.y()-previousPlayer.y()))/w/dt));
            closing=(Math.hypot(previousEnemy.x()-previousPlayer.x(),previousEnemy.y()-previousPlayer.y())/w-s.distance())/dt;
        }else{velocityX=velocityY=closing=0;}
        Control v=get(controls,"TRACK/VELOCITY");if(v!=null&&v.barWidth()>=70&&s.targetId()>0){velocityX=Math.max(-.25,Math.min(.25,v.x()/1000.));velocityY=Math.max(-.25,Math.min(.25,v.y()/1000.));}
        previousEnemy=s.enemy();previousPlayer=s.player();lastSeen=now;previousState=s;
        for(var it=cooldown.entrySet().iterator();it.hasNext();){
            var entry=it.next();Cast c=entry.getValue();long age=now-c.at;
            Control nearest=null;double best=s.screenWidth()*.015;
            for(Control k:controls)if(k.label().startsWith("ICON/")){
                double d=Math.hypot(k.x()-c.x,k.y()-c.y);if(d<best){best=d;nearest=k;}}
            if(nearest!=null&&age<=2500&&nearest.barWidth()<c.brightness*.73&&!c.dark){c=new Cast(c.x,c.y,c.brightness,c.at,true);entry.setValue(c);}
            if(c.dark&&nearest!=null&&age>=700&&nearest.barWidth()>=c.brightness*.92){
                learn("timing/cooldown/"+entry.getKey(),age);it.remove();
            }else if(age>(c.dark?30000:1500))it.remove();
        }
        if(pending!=null){
            Shot p=pending;long age=now-p.at;var b=p.choice.before();
            if(age>1300){pending=null;}
            else if(age>=180&&OnlinePolicy.sameTarget(b,s)&&nearby(b.player(),s.player(),s.screenWidth())&&b.enemy().barWidth()>0&&s.enemy().barWidth()>0){
                int damage=b.enemy().barWidth()-s.enemy().barWidth();
                int loss=b.player().barWidth()>0&&s.player().barWidth()>0?Math.max(0,b.player().barWidth()-s.player().barWidth()):0;
                if(damage>=2||age>=300){
                    float reward=Math.max(-1,Math.min(1,(damage-loss*.5f)/8f));
                    if(attack(p.choice.arm())&&p.bucket>=0){learn("timing/cadence/"+p.bucket,reward*320f/CADENCE[p.bucket]);cadence=chooseCadence();}
                    observed++;if(damage>=2)success++;pending=null;
                }
            }
        }
    }
    void completed(OnlinePolicy.Choice c,long now){
        String arm=c.arm();if(!attack(arm)&&!skill(arm))return;
        int bucket=-1;
        if(attack(arm)){
            long gap=now-lastBasic;
            if(gap<1500){bucket=0;for(int i=1;i<CADENCE.length;i++)if(Math.abs(gap-CADENCE[i])<Math.abs(gap-CADENCE[bucket]))bucket=i;}
            lastBasic=now;
        }else{
            String k=arm.equals("probe")?iconKey(c.move().control()):key(arm);last.put(k,now);
            Control icon=c.move().control();if(icon.label().startsWith("ICON/")&&icon.barWidth()>38)
                cooldown.put(k,new Cast(icon.x(),icon.y(),icon.barWidth(),now,false));
        }
        lastOffense=now;
        if(c.before().enemy()!=null)pending=new Shot(c,now,bucket);
    }
    String status(){return "timing "+CADENCE[cadence]+" ms · efectos "+success+"/"+observed;}
}
