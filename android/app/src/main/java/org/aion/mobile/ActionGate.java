package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Last-mile action authorization: a candidate, its actual touch position and live
 * target evidence must agree. Learned appearance/map hints alone do not authorize a cast. */
final class ActionGate {
    private Control previous,current,previousSelf;
    private long seen;
    private int streak,walking;
    private long lastTravel=-60000;
    void completed(OnlinePolicy.Choice c,long now){
        if(c.arm().equals("skill2travel")){lastTravel=now;walking=0;}
        else if(c.arm().equals("hunt")||c.arm().equals("explore")||c.arm().equals("siege/route"))walking=Math.min(6,walking+1);
        else walking=0;
    }
    OnlinePolicy.Choice travel(OnlinePolicy.Choice c,List<Control> controls,OnlinePolicy.State s,long now,DyrrothTactics hero,TowerTactics tower,boolean danger){
        if(c==null||danger||s.enemy()!=null||s.player()==null||walking<3||now-lastTravel<16000||!hero.mobilityReady(now)
            ||!c.arm().matches("hunt|explore|siege/route")||!tower.safeDirection(c.move().dx(),c.move().dy(),true))return null;
        Control self=get(controls,"MAP_SELF"),hp=get(controls,"HUD/HP_PERCENT");
        if(self==null||hp==null||hp.barWidth()<70)return null;
        boolean map=false,clear=false;
        for(Control t:controls){
            if(t.label().equals("MAP_ENEMY_HERO")||TargetSafety.mapStructure(t)){
                map=true;if(Math.hypot(t.x()-self.x(),t.y()-self.y())<300)return null;
            }
            if(t.label().startsWith("PATH/")&&t.barWidth()>22&&(t.x()*c.move().dx()+t.y()*c.move().dy())/1000.>.92)clear=true;
        }
        return map&&clear?hero.mobility(s,now,c.move().dx(),c.move().dy(),"skill2travel","Dyrroth · dash de avance seguro"):null;
    }
    private int previousId;
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        Control e=s.enemy(),p=s.player();
        boolean valid=inMatch(s.stage())&&p!=null&&e!=null&&e.barWidth()>0
            &&TargetSafety.visibleHostile(e,controls,s.screenWidth())&&!TargetSafety.turret(e.label());
        if(valid)for(Control c:controls)if(c.label().equals("PLAYER")&&Math.hypot(c.x()-e.x(),c.y()-e.y())<s.screenWidth()*.027)valid=false;
        if(!valid){previous=current=previousSelf=null;streak=0;seen=now;if(!inMatch(s.stage())){walking=0;lastTravel=-60000;}return;}
        boolean same=(s.targetId()==0||s.targetId()>0&&s.targetId()==previousId)&&previous!=null&&previousSelf!=null&&now>=seen&&now-seen<=1600
            &&Math.hypot((e.x()-p.x())-(previous.x()-previousSelf.x()),(e.y()-p.y())-(previous.y()-previousSelf.y()))<s.screenWidth()*.09
            &&Math.abs(e.barWidth()-previous.barWidth())<Math.max(12,previous.barWidth()*.85);
        previousId=s.targetId();streak=same?Math.min(4,streak+1):1;previous=current=e;previousSelf=p;seen=now;
    }
    boolean targetConfirmed(OnlinePolicy.State s,long now){
        return s.targetId()>=0&&s.targetId()==previousId&&streak>=2&&current!=null&&s.enemy()!=null
            &&s.player()!=null&&now>=seen&&now-seen<=650&&s.enemy().equals(current);
    }
    private static boolean close(Control a,Control b,int w,double r){return a!=null&&b!=null&&Math.hypot(a.x()-b.x(),a.y()-b.y())<w*r;}
    private static int slot(Control c){
        if(c.label().matches("(SKILL|HABILIDAD) [123]"))return c.label().charAt(c.label().length()-1)-'0';
        return c.label().matches("ULTIMATE|ULTRA")?3:0;
    }
    boolean permit(OnlinePolicy.Choice c,List<Control> controls,OnlinePolicy.State s,long now,boolean dyrroth,boolean mobility){
        if(c==null)return false;
        Control tap=c.move().control();String a=c.arm();
        boolean skill=TargetSafety.skill(c),dash=a.equals("skill2dodge")||a.equals("skill2escape")||a.equals("skill2travel");
        int n=slot(tap);
        for(int i=1;i<=3;i++){
            Control disc=get(controls,"HUD/DYRROTH_SLOT/"+i);
            if(close(tap,disc,s.screenWidth(),.033)){
                if(!skill||n!=i)return false; // even an allegedly basic attack/upgrade may overlap an actual skill
            }
        }
        if(!skill){
            if(!TargetSafety.offensive(c))return true;
            if(s.enemy()!=null&&!a.startsWith("tower/")&&!a.startsWith("siege/")){
                // Basic attacks use the game's target selection; ambiguous identity
                // is not a reason for paralysis if a fresh hostile bar is in range.
                if(!a.equals("attack")||s.distance()<0||s.distance()>TargetSafety.basicReach(controls,s)
                    ||!controls.contains(s.enemy())||!TargetSafety.visibleHostile(s.enemy(),controls,s.screenWidth()))return false;
            }
            return TargetSafety.mayAttack(controls,s);
        }
        if(dash&&dyrroth&&mobility&&n==2){
            Control ready=get(controls,"HUD/DYRROTH_READY/2","SKILL 2","HABILIDAD 2");
            return close(tap,ready,s.screenWidth(),.022)&&Math.hypot(c.move().dx(),c.move().dy())>.65;
        }
        if(!targetConfirmed(s,now)||s.distance()<0||!controls.contains(s.enemy())
            ||!TargetSafety.visibleHostile(s.enemy(),controls,s.screenWidth()))return false;
        if(n==3&&s.distance()>.135||n==2&&s.distance()>.18||n==1&&s.distance()>.16||n==0&&s.distance()>.145)return false;
        if(dyrroth){
            if(n<1)return false;
            Control ready=get(controls,"HUD/DYRROTH_READY/"+n,"SKILL "+n,"HABILIDAD "+n);
            if(!close(tap,ready,s.screenWidth(),.022))return false;
        }
        return true;
    }
}
