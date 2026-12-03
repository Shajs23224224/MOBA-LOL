package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Conservative tower-zone estimator. Screen and minimap coordinates remain separate.
 * A minimap marker is a navigation objective, never an attack authorization. */
final class TowerTactics {
    private final OnlinePolicy.Memory memory;
    private record Zone(double dx,double dy,double distance,double radius,boolean map){}
    private record Seen(Control c,long time){}
    private final List<Seen> remembered=new ArrayList<>();
    private Zone danger;
    private Control visible,player;
    private boolean cover,underFire;private int weakCoverFrames;
    private int hp=-1,previousHp=-1;
    private long pressureUntil,lastBasic=-10000;
    TowerTactics(OnlinePolicy.Memory memory){this.memory=memory;}
    private static double distance(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    private static double ratio(Zone z){return z.distance/z.radius;}
    private static Zone nearest(Zone a,Zone b){return a==null||ratio(b)<ratio(a)?b:a;}
    private static Zone zone(Control self,Control tower,double scale,double radius,boolean map){
        double x=(tower.x()-self.x())/scale,y=(tower.y()-self.y())/scale,d=Math.hypot(x,y);
        return new Zone(d<1e-6?0:x/d,d<1e-6?0:y/d,d,radius,map);
    }
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        danger=null;visible=null;player=s.player();cover=false;boolean weak=false;
        if(!inMatch(s.stage())){remembered.clear();hp=previousHp=-1;pressureUntil=0;underFire=false;weakCoverFrames=0;lastBasic=-10000;return;}
        Control health=get(controls,"HUD/HP_PERCENT");hp=health==null?-1:health.barWidth();
        Control self=get(controls,"MAP_SELF","MAP_SELF_HINT");
        remembered.removeIf(v->now-v.time>6500);
        for(Control c:controls)if(TargetSafety.mapStructure(c)){
            // A newly appearing glyph inside the self portrait is not independent
            // tower evidence. Previously verified map towers are retained.
            if(c.label().equals("MAP_ENEMY_STRUCTURE")&&self!=null&&self.label().equals("MAP_SELF")&&distance(c,self)<42)continue;
            remembered.removeIf(v->distance(v.c,c)<38);remembered.add(new Seen(c,now));
        }
        // Only preserve an occluded marker near our position, where the self portrait can hide it.
        if(self!=null){
            double radius=115+Math.max(0,Math.min(35,memory.read("tower/risk/map").value()*35));
            for(Seen v:remembered)if(v.time==now||distance(v.c,self)<160)
                danger=nearest(danger,zone(self,v.c,1,radius,true));
        }
        if(player!=null)for(Control c:controls)if(TargetSafety.hostileStructure(c,controls,s.screenWidth())){
            if(visible==null||distance(c,player)<distance(visible,player))visible=c;
        }
        if(visible!=null){
            danger=nearest(danger,zone(player,visible,s.screenWidth(),.17,false));
            // Require real allied minions near the enemy tower, preferably ahead of our hero.
            int smallAllies=0;
            for(Control c:controls)if(c.label().matches("ALLY MINION|SUBDITO ALIADO|MINION ALIADO|ALLY CANNON MINION")
                &&distance(c,visible)<s.screenWidth()*.14&&distance(c,visible)<distance(player,visible)+s.screenWidth()*.018)cover=true;
            else if(c.label().equals("ALLY")&&c.barWidth()>=4&&c.barWidth()<=12&&distance(c,visible)<s.screenWidth()*.12
              &&distance(c,visible)<distance(player,visible)-s.screenWidth()*.025)smallAllies++;
            if(smallAllies>=2)weak=true;
        }else if(danger!=null&&danger.map&&ratio(danger)<1.5&&self!=null&&player!=null){
            // Weak cover before a tower has been visually identified: map wave AND on-screen minion-sized
            // allied health bars in front. A map marker alone never authorizes a tower attack.
            boolean wave=false;int count=0;
            for(Control c:controls)if(c.label().equals("MAP_ALLY_WAVE")&&distance(c,self)<155&&
                (c.x()-self.x())*danger.dx+(c.y()-self.y())*danger.dy>18)wave=true;
            for(Control c:controls)if(c.label().equals("ALLY")&&c.barWidth()>=4&&c.barWidth()<=12&&distance(c,player)<s.screenWidth()*.18&&
                ((c.x()-player.x())*danger.dx+(c.y()-player.y())*danger.dy)>s.screenWidth()*.025)count++;
            weak=wave&&count>=2;
        }
        weakCoverFrames=weak?Math.min(4,weakCoverFrames+1):0;if(weakCoverFrames>=2)cover=true;
        boolean near=danger!=null&&ratio(danger)<1.25;
        if(near&&previousHp>=0&&hp>=0&&previousHp-hp>=6){
            pressureUntil=now+2200;
            if(danger.map&&s.enemy()==null){
                var e=memory.read("tower/risk/map");memory.update("tower/risk/map",new OnlinePolicy.Estimate(e.visits()+1,Math.min(1,e.value()+.12f)));
            }
        }
        previousHp=hp;underFire=near&&now<pressureUntil;
    }
    boolean safeDirection(double x,double y,boolean dash){
        if(danger==null)return true;
        double d=ratio(danger),dot=x*danger.dx+y*danger.dy;
        if(d<.92&&!safeCover()||underFire)return dot<-.15;
        return safeCover()||dot<=.15||d-(dash?.85:.28)*dot>=1.12;
    }
    double stagingDistance(){return 1.43*(115+Math.max(0,Math.min(35,memory.read("tower/risk/map").value()*35)));}
    boolean nearPerimeter(){return danger!=null&&ratio(danger)<1.65;}
    boolean dangerous(){return danger!=null&&ratio(danger)<1.30;}
    boolean safeCover(){return cover&&hp>=45&&!underFire;}
    String status(){return danger==null?"Sin torre detectada":underFire?"Daño cerca de torre · retirada":safeCover()?"Asedio con súbditos":"Perímetro de torre · vigilar";}
    private OnlinePolicy.Choice move(List<Control> c,OnlinePolicy.State s,double x,double y,String name,String arm,int ms){
        Control stick=get(c,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        double n=Math.hypot(x,y);if(stick==null||n<.001)return null;
        return new OnlinePolicy.Choice(new Move(name,stick,(float)(x/n),(float)(y/n),ms),arm,s);
    }
    private static boolean joystick(OnlinePolicy.Choice c){return c!=null&&c.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");}
    private static boolean dash(OnlinePolicy.Choice c){return c!=null&&c.arm().startsWith("skill2");}
    OnlinePolicy.Choice guard(OnlinePolicy.Choice choice,List<Control> controls,OnlinePolicy.State s,long now){
        if(danger==null||!inMatch(s.stage()))return choice;
        double d=ratio(danger);boolean protectedLane=safeCover();
        if((d<.92&&!protectedLane)||underFire||d<1.15&&hp>=0&&hp<30){
            if(choice!=null&&(choice.arm().startsWith("dodge/")||choice.arm().equals("skill2dodge")||choice.arm().equals("tower/retreat"))&&safeDirection(choice.move().dx(),choice.move().dy(),dash(choice)))return choice;
            double x=-danger.dx,y=-danger.dy;
            // Coincident map points: use the nearest allied structure as a fallback exit.
            if(Math.hypot(x,y)<.01){Control self=get(controls,"MAP_SELF","MAP_SELF_HINT"),ally=null;
                if(self!=null)for(Control c:controls)if(c.label().equals("MAP_ALLY_STRUCTURE")&&(ally==null||distance(self,c)<distance(self,ally)))ally=c;
                if(ally!=null){x=ally.x()-self.x();y=ally.y()-self.y();}
            }
            return move(controls,s,x,y,"Salir del alcance de la torre","tower/retreat",470);
        }
        if(!protectedLane&&(joystick(choice)||dash(choice))){
            double dot=choice.move().dx()*danger.dx+choice.move().dy()*danger.dy;
            // A dash crosses substantially more terrain than a short walking command.
            double horizon=dash(choice)?.85:.28;
            if(dot>.15&&d-horizon*dot<1.12){
                // Retain dash and choose a walking flank instead of repeatedly proposing the rejected dash.
                double sign=1;
                Control foe=s.enemy();
                if(foe!=null&&player!=null&&(-danger.dy*(foe.x()-player.x())+danger.dx*(foe.y()-player.y()))<0)sign=-1;
                return move(controls,s,-danger.dy*sign-danger.dx*.18,danger.dx*sign-danger.dy*.18,"Flanquear fuera del alcance de torre","tower/flank",320);
            }
        }
        if(s.enemy()==null&&visible!=null&&protectedLane&&distance(visible,player)<s.screenWidth()*.125&&now-lastBasic>=550){
            Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
            if(attack!=null)return new OnlinePolicy.Choice(new Move("Asediar torre con cobertura",attack,0,0,80),"tower/attack",s);
        }
        if(choice!=null&&s.enemy()==null&&TargetSafety.offensive(choice)&&!protectedLane){
            boolean farm=choice.arm().equals("siege/farm")&&d>=1.20;
            if(!farm)return null;
        }
        // No ability aimed at a tower without a verified combatant.
        if(choice!=null&&s.enemy()==null&&TargetSafety.skill(choice))return null;
        return choice;
    }
    void completed(OnlinePolicy.Choice c,long now){if(c.arm().equals("tower/attack"))lastBasic=now;}
}
