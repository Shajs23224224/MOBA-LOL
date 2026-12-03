package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Strategic endpoint and receding route planning on minimap observations.
 * Minimap geometry is used only for movement, and not for attack taps. */
final class SiegePlanner {
    private final OnlinePolicy.Memory memory;
    private Control core,alliedCore,objective,waypoint;
    private long coreSeen,planAt;
    private int stalled,steps;private Control previousSelf;
    private boolean moved,previousCover;
    private String status="Buscando objetivo";
    SiegePlanner(OnlinePolicy.Memory memory){this.memory=memory;}
    String status(){return status;}
    private static double d(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())){core=alliedCore=objective=waypoint=previousSelf=null;coreSeen=planAt=0;stalled=steps=0;moved=false;return;}
        Control e=get(controls,"MAP_ENEMY_CORE"),a=get(controls,"MAP_ALLY_CORE"),self=get(controls,"MAP_SELF");
        if(e!=null){core=e;coreSeen=now;}
        if(a!=null)alliedCore=a;
        if(core!=null&&now-coreSeen>20000)core=null;
        if(moved&&self!=null&&previousSelf!=null){double delta=d(self,previousSelf);
            stalled=delta<7?stalled+1:0;
            if(delta<7&&waypoint!=null){String key=cellKey(waypoint);var old=memory.read(key);memory.update(key,new OnlinePolicy.Estimate(old.visits()+1,old.value()+.22f*(-1-old.value())));}
        }
        moved=false;previousSelf=self;
    }
    private static String cellKey(Control c){return "siege/cell/"+Math.min(17,c.x()*18/1000)+"/"+Math.min(17,c.y()*18/1000);}
    private Control chooseObjective(List<Control> controls,Control self){
        Control best=null;double top=-1e9;
        for(Control c:controls)if(c.label().equals("MAP_ENEMY_STRUCTURE")){
            // Choose the nearest reachable lane tower on the route toward the core, not a remote inner turret.
            double q=-d(self,c)*1.2-(core==null?0:d(c,core)*.35);
            for(Control wave:controls)if(wave.label().equals("MAP_ALLY_WAVE")&&d(wave,c)<230)q+=135;
            if(q>top){top=q;best=c;}
        }
        // Prioritize a nearby visible enemy marker only when it is not behind a tower's estimated range.
        for(Control c:controls)if(c.label().equals("MAP_ENEMY_HERO")&&d(self,c)<330){
            boolean shielded=false;for(Control t:controls)if(TargetSafety.mapStructure(t)&&d(t,c)<120)shielded=true;
            if(!shielded&&(best==null||d(self,c)<d(self,best)*.65))return c;
        }
        return best!=null?best:core;
    }
    private static int id(int x,int y){return Math.max(0,Math.min(17,y))*18+Math.max(0,Math.min(17,x));}
    private static Control point(int id){return new Control("MAP_ROUTE",(id%18*1000+500)/18,(id/18*1000+500)/18);}
    private Control route(List<Control> controls,Control start,Control end){
        int[] costs=new int[324];Arrays.fill(costs,45);int n=0;
        for(Control c:controls)if(c.label().equals("MAP_TERRAIN")){costs[id(c.x()*18/1000,c.y()*18/1000)]=c.barWidth();n++;}
        if(n<100)return end;
        ArrayList<Control> structures=new ArrayList<>();for(Control c:controls)if(TargetSafety.mapStructure(c))structures.add(c);
        double[] risk=new double[324],learned=new double[324];
        for(int i=0;i<324;i++){Control p=point(i);for(Control c:structures)if(d(p,c)<120)risk[i]+=7;learned[i]=Math.max(0,-memory.read(cellKey(p)).value())*5;}
        int from=id(start.x()*18/1000,start.y()*18/1000),to=id(end.x()*18/1000,end.y()*18/1000);
        double[] g=new double[324];Arrays.fill(g,Double.POSITIVE_INFINITY);int[] prev=new int[324];Arrays.fill(prev,-1);
        record Node(int i,double f){}
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingDouble(Node::f));g[from]=0;open.add(new Node(from,0));
        while(!open.isEmpty()){Node cur=open.poll();int u=cur.i;if(u==to)break;
            for(int yy=-1;yy<=1;yy++)for(int xx=-1;xx<=1;xx++){if(xx==0&&yy==0)continue;
                int x=u%18+xx,y=u/18+yy;if(x<1||x>16||y<1||y>16)continue;int v=id(x,y);
                Control p=point(v);double cost=Math.hypot(xx,yy)*(1+costs[v]*.055+risk[v]+learned[v]);
                if(costs[v]>=78&&v!=to)cost+=10;
                if(g[u]+cost<g[v]){g[v]=g[u]+cost;prev[v]=u;open.add(new Node(v,g[v]+d(p,end)/56));}
            }
        }
        if(prev[to]<0)return end;
        ArrayList<Integer> chain=new ArrayList<>();for(int u=to;u!=from&&u>=0;u=prev[u])chain.add(u);
        if(chain.isEmpty())return end;
        int index=chain.size()-1;
        // One or two tiles look-ahead, never skip a sharp turn.
        if(index>=1){Control a=point(chain.get(index)),b=point(chain.get(index-1));
            if((a.x()-start.x())*(b.x()-a.x())+(a.y()-start.y())*(b.y()-a.y())>0)index--;}
        return point(chain.get(index));
    }
    OnlinePolicy.Choice plan(List<Control> controls,OnlinePolicy.State s,TowerTactics tower,long now){
        Control self=get(controls,"MAP_SELF"),stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        if(!inMatch(s.stage())||self==null||stick==null||s.enemy()!=null)return null;
        if(objective==null||now-planAt>1800||stalled>=2||previousCover!=tower.safeCover()){objective=chooseObjective(controls,self);planAt=now;waypoint=null;stalled=0;}
        previousCover=tower.safeCover();if(objective==null)return null;
        double distance=d(self,objective);Control goal=objective;
        if(TargetSafety.mapStructure(objective)&&!tower.safeCover()){
            // Stage for a wave / farm and patrol the outer lane; don't aim into turret range.
            double dx=self.x()-objective.x(),dy=self.y()-objective.y(),n=Math.hypot(dx,dy);
            if(n<1&&alliedCore!=null){dx=alliedCore.x()-objective.x();dy=alliedCore.y()-objective.y();n=Math.hypot(dx,dy);}
            if(n<1)return null;
            if(distance<170){
                // Rally behind a nearby allied wave while retaining the safe perimeter.
                Control wave=null;for(Control c:controls)if(c.label().equals("MAP_ALLY_WAVE")&&d(c,objective)<230&&d(c,objective)>145&&(wave==null||d(c,self)<d(wave,self)))wave=c;
                if(wave!=null&&d(wave,self)>35){goal=wave;status="Acompañar oleada aliada";}
                else {
                double angle=Math.atan2(dy,dx)+(steps%8<4?.38:-.38);
                goal=new Control("MAP_STAGE",(int)(objective.x()+158*Math.cos(angle)),(int)(objective.y()+158*Math.sin(angle)));
                status="Esperar oleada · mantener perímetro";}
            }else{
                goal=new Control("MAP_STAGE",(int)(objective.x()+150*dx/n),(int)(objective.y()+150*dy/n));
                status="Avanzar por carril hacia torre";
            }
        }else status=objective.label().equals("MAP_ENEMY_CORE")?"Asedio del núcleo rojo":objective.label().equals("MAP_ENEMY_HERO")?"Intercepción en carril":"Asedio con cobertura";
        goal=new Control(goal.label(),Math.max(80,Math.min(920,goal.x())),Math.max(80,Math.min(920,goal.y())));
        if(waypoint==null||d(self,waypoint)<35)waypoint=route(controls,self,goal);
        double dx=waypoint.x()-self.x(),dy=waypoint.y()-self.y(),n=Math.hypot(dx,dy);
        if(n<15){waypoint=null;return null;}
        return new OnlinePolicy.Choice(new Move(status,stick,(float)(dx/n),(float)(dy/n),480),"siege/route",s);
    }
    OnlinePolicy.Choice farm(List<Control> controls,OnlinePolicy.State s,TowerTactics tower,long now){
        if(s.enemy()!=null||s.player()==null||tower.dangerous())return null;
        Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
        if(attack==null)return null;
        for(Control c:controls)if(c.label().matches("ENEMY MINION|MINION ENEMIGO|SUBDITO ENEMIGO|ENEMY CANNON MINION")
            &&TargetSafety.visibleHostile(c,controls,s.screenWidth())&&d(c,s.player())<s.screenWidth()*.10)
            return new OnlinePolicy.Choice(new Move("Limpiar oleada enemiga",attack,0,0,80),"siege/farm",s);
        return null;
    }
    void completed(OnlinePolicy.Choice c){if(c.arm().equals("siege/route")){moved=true;steps++;}}
}
