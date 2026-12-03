package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Intrinsic reward based on actual map progress and first visits, with persistent direction commitments. */
final class CuriousExplorer {
    private final OnlinePolicy.Memory memory;
    private final SessionMemory log;
    private Control target,before;
    private final Map<String,Long> blockedUntil=new HashMap<>();
    private long lastPlan;
    private MapOrientation.Axis orientation;private long orientationAt;
    private int[] previousScene;
    private float dx,dy,actualX,actualY;private long committedUntil;
    private int blocked,steps,mode;
    private boolean pending,committedHunt,creditGoal;
    float reward;
    CuriousExplorer(OnlinePolicy.Memory memory,SessionMemory log){this.memory=memory;this.log=log;}
    private static String cell(Control c){return "curiosity/cell/"+Math.min(9,c.x()/100)+"/"+Math.min(9,c.y()/100);}
    private static double distance(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    private static boolean joystick(Control c){return c!=null&&c.label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");}
    private int[] scene(List<Control> controls){int[] x=new int[24];int n=0;for(Control c:controls)if(c.label().equals("SCENE")&&n<24)x[n++]=c.barWidth();return n==24?x:null;}
    private void update(String key,float r){
        var old=memory.read(key);memory.update(key,new OnlinePolicy.Estimate(Math.min(1000000,old.visits()+1),old.value()+.16f*(r-old.value())));
    }
    void observe(List<Control> controls,OnlinePolicy.State state,long now){
        if(!inMatch(state.stage())){target=null;before=null;pending=false;blocked=steps=0;committedUntil=0;orientation=null;orientationAt=0;return;}
        Control self=get(controls,"MAP_SELF");int[] current=scene(controls);
        var axis=MapOrientation.infer(controls);if(axis!=null&&(orientation==null||orientation.x()*axis.x()+orientation.y()*axis.y()>.55)){orientation=axis;orientationAt=now;}else if(now-orientationAt>4500)orientation=null;
        if(pending){
            double progress=0;boolean moved=false;
            if(self!=null&&before!=null){
                moved=distance(before,self)>=12;
                if(creditGoal&&target!=null)progress=(distance(before,target)-distance(self,target))/100.;
                if(moved){
                    var v=memory.read(cell(self));float novelty=(float)(1/Math.sqrt(1+v.visits()));
                    reward=(float)Math.max(-1,Math.min(1,.45*novelty+.55*progress));
                    update(cell(self),reward);
                }else reward=-.25f;
            }else if(current!=null&&previousScene!=null){
                int changed=0;for(int i=0;i<24;i++)if(Math.abs(current[i]-previousScene[i])>=9)changed++;
                moved=changed>=5;reward=moved?.10f:-.25f;
            }else { reward=0;pending=false;return; }
            if(state.enemy()!=null){
                reward=Math.min(1,reward+.65f);
                if(self!=null)update("encounter/"+cell(self),1);
                if(creditGoal&&target!=null)update("encounter/"+cell(target),1);
            }else if(moved&&self!=null)update("encounter/"+cell(self),-.12f);
            blocked=moved?0:blocked+1;
            int heading=Math.floorMod((int)Math.round(Math.atan2(actualY,actualX)*8/Math.PI),16);
            update("curiosity/heading/"+heading,reward);
            log.add(SessionMemory.Kind.TACTIC,"curiosity",reward,moved?1:0,heading,(float)progress);
            // After repeated no-progress observations, choose a new direction rather than oscillate.
            if(blocked>=3){if(creditGoal&&target!=null)blockedUntil.put(cell(target),now+9000);committedUntil=0;target=null;blocked=0;mode++;}
            pending=false;
        }
        before=self;previousScene=current;
        if(target!=null&&self!=null&&distance(target,self)<36){target=null;committedUntil=0;}
    }
    private Control pickTarget(List<Control> controls,Control self,boolean hunt,long now){
        Control best=null;double score=-Double.MAX_VALUE;
        for(Control c:controls)if(hunt&&(c.label().equals("MAP_ENEMY_HERO")||c.label().equals("MAP_ENEMY_HERO_HINT")||c.label().equals("MAP_ENEMY_STRUCTURE"))){
            double d=distance(c,self);if(d<35&&c.label().startsWith("MAP_ENEMY_HERO")||blockedUntil.getOrDefault(cell(c),0L)>now)continue;
            double q=(c.label().equals("MAP_ENEMY_HERO")?4.0:c.label().equals("MAP_ENEMY_HERO_HINT")?1.5:1.)-d/1200.-.10*Math.log1p(memory.read(cell(c)).visits())+.5*memory.read("encounter/"+cell(c)).value();
            if(q>score){score=q;best=c;}
        }
        if(best!=null&&best.label().startsWith("MAP_ENEMY_HERO"))return best;
        if(best!=null){
            if(best.label().equals("MAP_ENEMY_STRUCTURE")){
                double d=distance(best,self);
                if(d>145){
                    int x=(int)Math.round(best.x()+135*(self.x()-best.x())/d),y=(int)Math.round(best.y()+135*(self.y()-best.y())/d);
                    return new Control("MAP_ENEMY_STRUCTURE",x,y);
                }
                // Search the perimeter rather than walking into the turret or abandoning the lane.
                double angle=Math.atan2(self.y()-best.y(),self.x()-best.x())+((mode%2==0)?1:-1)*.75;
                int x=(int)Math.round(best.x()+145*Math.cos(angle)),y=(int)Math.round(best.y()+145*Math.sin(angle));
                return new Control("MAP_ENEMY_STRUCTURE",Math.max(110,Math.min(890,x)),Math.max(110,Math.min(890,y)));
            }
            return best;
        }
        if(hunt&&orientation!=null){Control frontier=MapOrientation.frontier(orientation,self);if(frontier!=null&&distance(frontier,self)>100&&orientation.progress(self)<orientation.length()*.60&&blockedUntil.getOrDefault(cell(frontier),0L)<=now)return frontier;}
        // Explore unvisited sectors when no enemy markers remain; these are navigation goals, not entities.
        for(int y=200;y<=800;y+=200)for(int x=200;x<=800;x+=200){
            Control candidate=new Control("MAP_EXPLORE",x,y);
            double d=distance(candidate,self);if(d<100||d>600||blockedUntil.getOrDefault(cell(candidate),0L)>now)continue;
            var v=memory.read(cell(candidate));double q=1/Math.sqrt(1+v.visits())-.001*d+.70*memory.read("encounter/"+cell(candidate)).value();
            if(q>score){score=q;best=candidate;}
        }return best;
    }
    OnlinePolicy.Choice plan(List<Control> controls,OnlinePolicy.State state,long now){return plan(controls,state,now,true);}
    OnlinePolicy.Choice plan(List<Control> controls,OnlinePolicy.State state,long now,boolean hunt){
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        if(!inMatch(state.stage())||!joystick(stick))return null;
        if(state.enemy()!=null){target=null;committedUntil=0;return null;}
        Control self=get(controls,"MAP_SELF","MAP_SELF_HINT");
        if(self==null){
            // Do not retain a map waypoint without a known position, nor follow
            // an old local heading whose freshly sampled corridor has closed.
            if(target!=null){target=null;committedUntil=0;}
            double alignment=-1;int ground=-100;
            for(Control c:controls)if(c.label().startsWith("PATH/")){
                double a=(c.x()*dx+c.y()*dy)/1000.;
                if(a>alignment){alignment=a;ground=c.barWidth();}
            }
            if(alignment<.80||ground<-15)committedUntil=0;
        }
        boolean edge=self!=null&&(self.x()<140||self.x()>860||self.y()<140||self.y()>860);
        if(edge&&target!=null&&(target.x()<140||target.x()>860||target.y()<140||target.y()>860)){target=null;committedUntil=0;}
        boolean track=target!=null&&target.label().startsWith("MAP_ENEMY_HERO");
        if(track&&self!=null){
            Control refreshed=null;double nearest=180;
            for(Control c:controls)if(c.label().equals("MAP_ENEMY_HERO")&&distance(c,target)<nearest){nearest=distance(c,target);refreshed=c;}
            if(refreshed==null)for(Control c:controls)if(c.label().equals("MAP_ENEMY_HERO_HINT")&&distance(c,target)<nearest){nearest=distance(c,target);refreshed=c;}
            if(refreshed!=null)target=refreshed;else if(target.label().endsWith("_HINT")){target=null;committedUntil=0;}
            else if(now-lastPlan>1600)committedUntil=0;
        }
        if(now>=committedUntil||steps==0||hunt&&!edge&&!committedHunt&&get(controls,"MAP_ENEMY_HERO")!=null){
            target=self==null?null:edge?new Control("MAP_EXPLORE",Math.max(240,Math.min(760,self.x())),Math.max(240,Math.min(760,self.y()))):pickTarget(controls,self,hunt,now);
            if(edge&&orientation!=null&&orientation.progress(self)<orientation.length()*.45){Control front=MapOrientation.frontier(orientation,self);if(front!=null&&distance(front,self)>80)target=front;}
            committedHunt=target!=null&&(target.label().startsWith("MAP_ENEMY_HERO")||target.label().equals("MAP_ENEMY_STRUCTURE")||target.label().equals("MAP_FRONTIER"));
            if(target!=null){
                double d=distance(self,target);if(d<1)return null;
                dx=(float)((target.x()-self.x())/d);dy=(float)((target.y()-self.y())/d);
            }else{
                Control selected=null;double best=-Double.MAX_VALUE;
                for(Control c:controls)if(c.label().startsWith("PATH/")&&c.barWidth()>=0){
                    int i;try{i=Integer.parseInt(c.label().substring(5));}catch(NumberFormatException e){continue;}
                    var v=memory.read("curiosity/heading/"+i);
                    double q=c.barWidth()+12/Math.sqrt(1+v.visits())+12*v.value();
                    if(orientation!=null)q+=42*(orientation.x()*c.x()+orientation.y()*c.y())/1000.;
                    if(steps>0)q-=18*Math.max(0,(c.x()*dx+c.y()*dy)/1000.);
                    q+=((i+mode)%16)*.02;
                    if(q>best){best=q;selected=c;}
                }
                if(selected==null)return null;
                dx=selected.x()/1000f;dy=selected.y()/1000f;
            }
            committedUntil=now+2500;lastPlan=now;steps++;
        }else if(self!=null&&target!=null){
            double d=distance(self,target);
            if(d>35){float tx=(float)((target.x()-self.x())/d),ty=(float)((target.y()-self.y())/d);
                if(track){dx=tx;dy=ty;}else if(tx*dx+ty*dy>.2f){dx=.7f*dx+.3f*tx;dy=.7f*dy+.3f*ty;}}
        }
        String name=target==null?"Patrullar buscando rivales":target.label().startsWith("MAP_ENEMY_HERO")?"Buscar rival en minimapa":(target.label().equals("MAP_ENEMY_STRUCTURE")||target.label().equals("MAP_FRONTIER"))?"Avanzar a territorio enemigo":"Buscar contacto en sector";
        return new OnlinePolicy.Choice(new Move(name,stick,dx,dy,560),committedHunt?"hunt":"explore",state);
    }
    void completed(OnlinePolicy.Choice c){
        creditGoal=c.arm().equals("explore")||c.arm().equals("hunt");
        // The siege scheduler often executes the actual search movement. Curiosity must
        // learn from it too, without falsely assigning credit to an unexecuted scout goal.
        pending=(creditGoal||c.arm().equals("siege/route")||c.arm().equals("nav/recover")||c.arm().equals("siege/farmApproach"))&&joystick(c.move().control());
        if(pending){actualX=c.move().dx();actualY=c.move().dy();}
    }
}
