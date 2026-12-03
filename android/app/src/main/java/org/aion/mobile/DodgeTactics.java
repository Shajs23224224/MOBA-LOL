package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Predict short-horizon closest approach of tracked effects, rank 16 escape headings
 * by clearance, walkability, tower safety, and observed outcomes. */
final class DodgeTactics {
    private record Track(String type,double x,double y,double vx,double vy,double radius,int frames,long time){}
    private record Risk(Track t,double time,double clearance){}
    private record Trial(String key,int hp,long time){}
    private final OnlinePolicy.Memory memory;
    private List<Track> tracks=new ArrayList<>();
    private List<Risk> risks=new ArrayList<>();
    private Trial pending;private int hp=-1,attempts,observed;
    private long lastDodge=-10000;
    private String status="Sin amenaza confirmada";private double urgency=10;
    DodgeTactics(OnlinePolicy.Memory memory){this.memory=memory;}
    boolean urgent(){return !risks.isEmpty();}
    String status(){return status+" · evasiones "+attempts+"/"+observed;}
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        risks.clear();urgency=10;
        if(!inMatch(s.stage())||s.player()==null){tracks.clear();pending=null;hp=-1;lastDodge=-10000;return;}
        Control health=get(controls,"HUD/HP_PERCENT"),origin=get(controls,"THREAT/ORIGIN");if(origin==null)origin=s.player();
        int oldHp=hp;hp=health==null?-1:health.barWidth();double w=s.screenWidth();
        if(pending!=null&&now-pending.time>=650){
            if(hp>=0&&pending.hp>=0&&now-pending.time<1800){
                var e=memory.read(pending.key);float reward=hp>=pending.hp-2?.5f:Math.max(-1,-(pending.hp-hp)/12f);
                memory.update(pending.key,new OnlinePolicy.Estimate(e.visits()+1,e.value()+.22f*(reward-e.value())));observed++;
            }pending=null;
        }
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
            }else if(d>r+.045||r>.15||s.enemy()==null&&!(oldHp>=0&&hp>=0&&oldHp-hp>=4)&&!(old!=null&&r>old.radius+.004))continue;
            risks.add(new Risk(tr,time,clearance));urgency=Math.min(urgency,time);
        }
        tracks=next;status=urgent()?String.format(Locale.ROOT,"Amenaza estimada %.0f ms",urgency*1000):"Sin amenaza confirmada";
    }
    private double score(double x,double y,double travel,boolean dash,TowerTactics tower,List<Control> controls){
        double min=1;
        for(Risk risk:risks){
            Track t=risk.t;double at=Math.max(.18,Math.min(.65,risk.time));double px=t.x+t.vx*at,py=t.y+t.vy*at;
            if(!t.type.endsWith("PROJECTILE")){px=t.x;py=t.y;}
            double d=Math.hypot(px-x*travel,py-y*travel)-t.radius;
            if(t.type.endsWith("PROJECTILE")){
                // Cross the incoming path, not the projectile's direction of travel.
                double speed=Math.hypot(t.vx,t.vy);if(speed>.001){
                    double side=Math.abs(x*t.vy-y*t.vx)/speed;
                    d=Math.min(d,travel*side-t.radius*.65);
                }
            }min=Math.min(min,d);
        }
        double heading=0;Control closest=null;double align=-2;
        for(Control p:controls)if(p.label().startsWith("PATH/")){double a=(p.x()*x+p.y()*y)/1000.;if(a>align){align=a;closest=p;}}
        if(closest!=null){if(closest.barWidth()<-25)return -100;heading=closest.barWidth()/450.;}
        if(!tower.safeDirection(x,y,dash))return -100;
        return min*10+heading;
    }
    OnlinePolicy.Choice choose(List<Control> controls,OnlinePolicy.State s,long now,DyrrothTactics dyrroth,TowerTactics tower){
        if(!urgent()||now-lastDodge<140||s.player()==null)return null;
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        Risk nearest=risks.stream().min(Comparator.comparingDouble(Risk::time)).orElseThrow();
        String kind=nearest.t.type.substring(7).toLowerCase(Locale.ROOT);
        double best=-100,bx=0,by=0,walkBest=-100,wx=0,wy=0;boolean useDash=false;
        for(int i=0;i<16;i++){
            double x=Math.cos(i*Math.PI/8),y=Math.sin(i*Math.PI/8);
            for(int m=0;m<2;m++){
                boolean dash=m==1;if(dash&&(!dyrroth.mobilityReady(now)||urgency>.38)||!dash&&stick==null)continue;
                double travel=dash?.145:.063;
                double value=score(x,y,travel,dash,tower,controls);
                if(value<=-90)continue;
                var e=memory.read("dodge/"+kind+"/"+(dash?"dash":"walk"));
                value+=.25*e.value()-(dash?.40:0);
                if(!dash&&value>walkBest){walkBest=value;wx=x;wy=y;}
                if(value>best){best=value;bx=x;by=y;useDash=dash;}
            }
        }
        if(best<=-90)return null;
        // A sufficiently clear walk wins even if a dash could produce more clearance.
        if(useDash&&walkBest>=.25){useDash=false;bx=wx;by=wy;}
        status="Evadir "+kind+" · "+(useDash?"S2":"joystick");
        if(useDash)return dyrroth.mobility(s,now,(float)bx,(float)by,"skill2dodge","Dyrroth · esquiva con dash");
        return new OnlinePolicy.Choice(new Move("Esquiva predictiva",stick,(float)bx,(float)by,200),"dodge/"+kind,s);
    }
    void completed(OnlinePolicy.Choice c,long now){
        boolean dash=c.arm().equals("skill2dodge");if(!dash&&!c.arm().startsWith("dodge/"))return;
        String k=dash?"dodge/"+(risks.isEmpty()?"unknown":risks.get(0).t.type.substring(7).toLowerCase(Locale.ROOT))+"/dash":c.arm()+"/walk";
        if(pending==null)pending=new Trial(k,hp,now);attempts++;lastDodge=now;
    }
}
