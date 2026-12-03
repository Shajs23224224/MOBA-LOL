package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Predict short-horizon closest approach of tracked effects, rank 80 escape headings
 * by clearance, walkability, tower safety, and observed outcomes. */
final class DodgeTactics {
    static final int HEADINGS=80;
    private record Track(String type,double x,double y,double vx,double vy,double radius,int frames,long time){}
    private record Risk(Track t,double time,double clearance){}
    private record Trial(String key,int hp,long time){}
    private final OnlinePolicy.Memory memory;
    private List<Track> tracks=new ArrayList<>();
    private List<Risk> risks=new ArrayList<>();
    private Trial pending;private int hp=-1,attempts,observed;
    private long lastDodge=-10000,lastThreat=-10000,commitUntil;
    private int clearFrames,steps,failedProgress;
    private double committedX,committedY,lastClearance=Double.NaN;
    private String committedKind="";private Control beforeMap;
    private boolean moved;private List<Risk> lastRisks=new ArrayList<>();
    private String status="Sin amenaza confirmada";private double urgency=10,latency=.11;
    DodgeTactics(OnlinePolicy.Memory memory){this.memory=memory;}
    boolean urgent(){return !risks.isEmpty()||commitUntil>0&&commitUntil>lastThreat&&clearFrames<2;}
    String status(){return status+" · evasiones "+attempts+"/"+observed;}
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        risks.clear();urgency=10;Control ping=get(controls,"HUD/PING_MS");if(ping!=null&&ping.barWidth()>0)latency=Math.max(.055,Math.min(.28,.055+ping.barWidth()/2000.));
        if(!inMatch(s.stage())||s.player()==null){tracks.clear();lastRisks.clear();pending=null;hp=-1;lastDodge=lastThreat=-10000;commitUntil=0;clearFrames=steps=failedProgress=0;beforeMap=null;moved=false;return;}
        Control health=get(controls,"HUD/HP_PERCENT"),origin=get(controls,"THREAT/ORIGIN");if(origin==null)origin=s.player();
        int oldHp=hp;hp=health==null?-1:health.barWidth();double w=s.screenWidth();
        Control map=get(controls,"MAP_SELF");
        if(moved&&beforeMap!=null&&map!=null){
            double delta=Math.hypot(map.x()-beforeMap.x(),map.y()-beforeMap.y());
            failedProgress=delta<5?failedProgress+1:0;
        }
        beforeMap=map;moved=false;
        List<Track> next=new ArrayList<>();Set<Track> used=new HashSet<>();
        for(Control c:controls)if(c.label().matches("THREAT/(AREA|LINE|PROJECTILE)")){
            double x=(c.x()-origin.x())/w,y=(c.y()-origin.y())/w,r=Math.max(.006,c.barWidth()/w);
            Track old=null;double best=.12;
            for(Track tr:tracks)if(!used.contains(tr)&&tr.type.equals(c.label())&&now-tr.time>=45&&now-tr.time<=850){
                double d=Math.hypot(x-tr.x,y-tr.y);if(d<best){best=d;old=tr;}}
            double vx=0,vy=0;int frames=1;
            if(old!=null){used.add(old);double dt=(now-old.time)/1000.;vx=(x-old.x)/dt;vy=(y-old.y)/dt;frames=old.frames+1;}
            Track tr=new Track(c.label(),x,y,vx,vy,r,frames,now);next.add(tr);
            if(frames<2)continue; // isolated red scenery cannot trigger a dodge
            double d=Math.hypot(x,y),time=0,clearance=d-r;
            if(c.label().endsWith("PROJECTILE")){
                double v2=vx*vx+vy*vy;if(v2<.0016||x*vx+y*vy>=0)continue;
                time=-(x*vx+y*vy)/v2;if(time<0||time>.85)continue;
                clearance=Math.hypot(x+vx*time,y+vy*time)-r;
                if(clearance>.027)continue;
            }else if(d>r+.045||r>.15||s.enemy()==null&&!(oldHp>=0&&hp>=0&&oldHp-hp>=4)&&!(old!=null&&r>old.radius+.004)&&!(old!=null&&lastRisks.stream().anyMatch(v->v.t.type.equals(c.label())&&Math.hypot(v.t.x-x,v.t.y-y)<.10)))continue;
            risks.add(new Risk(tr,time,clearance));urgency=Math.min(urgency,time);
        }
        tracks=next;
        risks.sort(Comparator.comparingDouble(Risk::time).thenComparingDouble(Risk::clearance));
        if(risks.size()>6)risks=new ArrayList<>(risks.subList(0,6));
        if(!risks.isEmpty()){
            lastThreat=now;lastRisks=new ArrayList<>(risks);clearFrames=0;
            double clearance=risks.stream().mapToDouble(Risk::clearance).min().orElse(-1);
            if(Double.isFinite(lastClearance)&&clearance<lastClearance+.003&&now-lastDodge<900)failedProgress++;
            lastClearance=clearance;
        }else{
            clearFrames++;
            // A single missed frame is not an all-clear. Carry the last observed threat briefly.
            if(now-lastThreat<650&&now<commitUntil&&clearFrames<2){risks.addAll(lastRisks);urgency=.20;}
            else if(clearFrames>=2||now-lastThreat>=750){commitUntil=0;steps=0;failedProgress=0;lastClearance=Double.NaN;lastRisks.clear();}
        }
        if(pending!=null&&now-pending.time>=650&&(!urgent()||now-pending.time>=2700)){
            if(hp>=0&&pending.hp>=0){
                var e=memory.read(pending.key);float reward=hp<pending.hp-2?Math.max(-1,-(pending.hp-hp)/12f):urgent()?-.25f:.5f;
                memory.update(pending.key,new OnlinePolicy.Estimate(e.visits()+1,e.value()+.22f*(reward-e.value())));observed++;
            }pending=null;
        }
        status=urgent()?String.format(Locale.ROOT,"Amenaza estimada %.0f ms · salida %d",urgency*1000,steps):"Sin amenaza confirmada";
    }
    private double score(double x,double y,double travel,boolean dash,TowerTactics tower,List<Control> controls){
        double min=1,sum=0;
        for(Risk risk:risks){
            Track t=risk.t;boolean projectile=t.type.endsWith("PROJECTILE");
            double horizon=projectile?Math.max(.40,Math.min(.95,risk.time+.22)):.85;
            var prediction=EvasionForecast.robust(t.x,t.y,projectile?t.vx:0,projectile?t.vy:0,t.radius,x,y,dash,projectile,latency,horizon);
            double d=prediction.clearance()-.055*prediction.exposure();
            if(!projectile)d-=.035*prediction.exitTime();
            else {double speed=Math.hypot(t.vx,t.vy);if(speed>.001)d+=.025*Math.abs(x*t.vy-y*t.vx)/speed;}
            min=Math.min(min,d);sum+=d;
        }
        double heading=0;Control closest=null;double align=-2;
        for(Control p:controls)if(p.label().startsWith("PATH/")){double a=(p.x()*x+p.y()*y)/1000.;if(a>align){align=a;closest=p;}}
        if(closest!=null){if(closest.barWidth()<-25)return -100;heading=closest.barWidth()/450.;}
        if(!tower.safeDirection(x,y,dash))return -100;
        return (min*.85+.15*sum/Math.max(1,risks.size()))*10+heading;
    }
    OnlinePolicy.Choice choose(List<Control> controls,OnlinePolicy.State s,long now,DyrrothTactics dyrroth,TowerTactics tower){
        if(risks.isEmpty()||now-lastDodge<100||s.player()==null)return null;
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        Risk nearest=risks.stream().min(Comparator.comparingDouble(Risk::time)).orElseThrow();
        String kind=nearest.t.type.substring(7).toLowerCase(Locale.ROOT);
        double best=-100,bx=0,by=0,walkBest=-100,wx=0,wy=0;boolean useDash=false;
        for(int i=0;i<HEADINGS;i++){
            double x=Math.cos(i*2*Math.PI/HEADINGS),y=Math.sin(i*2*Math.PI/HEADINGS);
            for(int m=0;m<2;m++){
                boolean dash=m==1;if(dash&&(!dyrroth.mobilityReady(now)||urgency>.65)||!dash&&stick==null)continue;
                double impact=nearest.t.type.endsWith("PROJECTILE")?Math.max(.12,Math.min(.65,nearest.time)):.65;
                double travel=dash?.13:Math.min(.085,.14*impact);
                // Long horizon: estimate two consecutive walking segments, but prefer a real escape direction over zig-zag.
                double continuity=steps>0&&failedProgress<2?.22*(x*committedX+y*committedY):0;
                double value=score(x,y,travel,dash,tower,controls);
                if(value<=-90)continue;
                var e=memory.read("dodge/"+kind+"/"+(dash?"dash":"walk"));
                value+=.25*e.value()-(dash?.40:0)+continuity;
                if(failedProgress>=2&&x*committedX+y*committedY>.7)value-=.85;
                if(!dash&&value>walkBest){walkBest=value;wx=x;wy=y;}
                if(value>best){best=value;bx=x;by=y;useDash=dash;}
            }
        }
        if(best<=-90&&stick!=null){
            // All terrain samples may look obstructed. Try the safest tower-compatible local heading
            // instead of freezing; the next observation can reject it if it makes no progress.
            for(int i=0;i<HEADINGS;i++){double x=Math.cos(i*2*Math.PI/HEADINGS),y=Math.sin(i*2*Math.PI/HEADINGS);
                if(!tower.safeDirection(x,y,false))continue;
                double value=1;for(Risk r:risks)value=Math.min(value,Math.hypot(r.t.x-x*.04,r.t.y-y*.04)-r.t.radius);
                if(value>best){best=value;bx=x;by=y;useDash=false;}
            }
        }
        if(best<=-90)return null;
        // A sufficiently clear walk wins even if a dash could produce more clearance.
        if(useDash&&walkBest>=.25){useDash=false;bx=wx;by=wy;}
        committedX=bx;committedY=by;committedKind=kind;
        // Maintain the escape over several reobservations. Each motor segment is short but the intent persists.
        commitUntil=now+Math.max(450,Math.min(1100,Math.round(urgency*1000)+500));
        status="Evadir "+kind+" · "+(useDash?"S2":"joystick")+" · mantener hasta salir";
        if(useDash)return dyrroth.mobility(s,now,(float)bx,(float)by,"skill2dodge","Dyrroth · esquiva con dash");
        return new OnlinePolicy.Choice(new Move("Esquiva predictiva",stick,(float)bx,(float)by,(int)Math.max(300,Math.min(510,Math.round((urgency+latency+.18)*1000)))),"dodge/"+kind,s);
    }
    void completed(OnlinePolicy.Choice c,long now){
        boolean dash=c.arm().equals("skill2dodge");if(!dash&&!c.arm().startsWith("dodge/"))return;
        String k=dash?"dodge/"+(risks.isEmpty()?"unknown":risks.get(0).t.type.substring(7).toLowerCase(Locale.ROOT))+"/dash":c.arm()+"/walk";
        if(pending==null)pending=new Trial(k,hp,now);attempts++;lastDodge=now;steps++;moved=!dash;
    }
}
