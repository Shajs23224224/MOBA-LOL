package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Persistent lane progress + per-match objective inventory. Map hints are locomotion only,
 * while confirmed observations and executed movement supervise learning. */
final class SiegePlanner {
    private final OnlinePolicy.Memory memory;
    private final EncounterSearch encounters;
    SpatialWorld world;
    private record Known(Control marker,long seen,int observations){}
    private Float feedback;
    Float takeFeedback(){Float r=feedback;feedback=null;return r;}
    private record Trial(Control start,Control target,Control waypoint,int lane,int hp,long time,float dx,float dy){}
    private final List<Known> towers=new ArrayList<>();
    private final long[] blockedUntil=new long[3];
    private final Map<String,Long> failedContacts=new HashMap<>();
    private Control contactAnchor;private long contactSweepAt;private int contactSweep;
    private Control core,alliedCore,objective,waypoint,goal,confirmedSelf;
    private MapOrientation.Axis axis;
    private Trial trial;
    private long coreSeen,planAt,started,waitSince,lastPosition,axisSeen;
    private int stalled,steps,objectiveLane=1,recovery;
    private boolean previousCover,planConfirmed;
    private int hp=-1;
    private String status="Buscando objetivo";
    SiegePlanner(OnlinePolicy.Memory memory){this.memory=memory;encounters=new EncounterSearch(memory);}
    boolean urgentSearch(long now){return encounters.urgent(now);}
    String encounterStatus(long now){return encounters.status(now);}
    String status(){return status;}
    int knownTowers(){return towers.size();}
    private static double d(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    private static float clamp(double v){return (float)Math.max(-1,Math.min(1,v));}
    private static String laneKey(int lane){return "siege/v3/lane/"+lane;}
    private void update(String key,float r){var old=memory.read(key);memory.update(key,new OnlinePolicy.Estimate(Math.min(1000000,old.visits()+1),old.value()+.20f*(r-old.value())));}
    private static Control bounded(String name,double x,double y){return new Control(name,(int)Math.max(80,Math.min(920,Math.round(x))),(int)Math.max(80,Math.min(920,Math.round(y))));}
    private static String cellKey(Control c){return "siege/cell/"+Math.max(0,Math.min(17,c.x()*18/1000))+"/"+Math.max(0,Math.min(17,c.y()*18/1000));}
    private static String edgeKey(Control c,float dx,float dy){return "siege/v3/edge/"+cellKey(c)+"/"+MapOrientation.heading(dx,dy);}
    private double lateral(Control c){return axis==null?0:-(c.x()-axis.allyX())*axis.y()+(c.y()-axis.allyY())*axis.x();}
    private int lane(Control c){double v=lateral(c);return v<-185?0:v>185?2:1;}
    private void reset(){towers.clear();failedContacts.clear();contactAnchor=null;contactSweepAt=0;contactSweep=0;Arrays.fill(blockedUntil,0);core=alliedCore=objective=waypoint=goal=confirmedSelf=null;axis=null;trial=null;coreSeen=planAt=started=waitSince=lastPosition=axisSeen=0;stalled=steps=recovery=0;objectiveLane=1;previousCover=planConfirmed=false;hp=-1;status="Buscando objetivo";}
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        feedback=null;
        encounters.observe(controls,s,now);
        if(!inMatch(s.stage())){reset();return;}
        if(started==0)started=now;
        Control e=get(controls,"MAP_ENEMY_CORE"),a=get(controls,"MAP_ALLY_CORE"),self=get(controls,"MAP_SELF"),health=get(controls,"HUD/HP_PERCENT");
        int newHp=health==null?-1:health.barWidth();
        if(e!=null){core=e;coreSeen=now;}
        if(a!=null)alliedCore=a;
        var observedAxis=MapOrientation.infer(controls);
        if(core!=null&&alliedCore!=null&&d(core,alliedCore)>400){
            double n=d(core,alliedCore);
            axis=new MapOrientation.Axis((float)((core.x()-alliedCore.x())/n),(float)((core.y()-alliedCore.y())/n),alliedCore.x(),alliedCore.y(),core.x(),core.y());axisSeen=now;
        }else if(observedAxis!=null&&(axis==null||axis.x()*observedAxis.x()+axis.y()*observedAxis.y()>.55)){axis=observedAxis;axisSeen=now;}
        else if(now-axisSeen>15000)axis=null;
        int landmarks=0;for(Control c:controls)if(c.label().matches("MAP_(ALLY|ENEMY)_(CORE|STRUCTURE)"))landmarks++;
        for(Control c:controls)if(c.label().equals("MAP_ENEMY_STRUCTURE")){
            if(self!=null&&d(self,c)<42)continue;
            int i=-1;double nearest=45;for(int k=0;k<towers.size();k++){double v=d(c,towers.get(k).marker);if(v<nearest){i=k;nearest=v;}}
            if(i>=0){Known k=towers.get(i);towers.set(i,new Known(c,now,Math.min(1000,k.observations+1)));}
            else if(towers.size()<24)towers.add(new Known(c,now,1));
        }
        // A missing or covered icon is not evidence of destruction. Age it out of planning only
        // when the rest of the minimap remains readable; never persist an imaginary kill.
        if(landmarks>=3)towers.removeIf(k->now-k.seen>(self!=null&&d(k.marker,self)<95?10000:4200));
        if(self!=null){
            if(trial!=null&&now>=trial.time&&now-trial.time<=2200){
                double delta=d(trial.start,self);
                if(delta<180){ // don't learn from respawns, teleports or impossible marker jumps
                    double progress=d(trial.start,trial.target)-d(self,trial.target);
                    double local=d(trial.start,trial.waypoint)-d(self,trial.waypoint);
                    double damage=trial.hp>=0&&newHp>=0?Math.max(0,trial.hp-newHp):0;
                    float r=clamp(.035*local+.018*progress-.035*damage-(delta<6?.45:0));
                    feedback=r;
                    update(edgeKey(trial.start,trial.dx,trial.dy),r);
                    update(laneKey(trial.lane),r);
                    update(cellKey(trial.waypoint),r);
                    stalled=delta<6?stalled+1:0;
                    if(stalled>=3){
                        if(trial.target.label().startsWith("MAP_ENEMY_HERO")){failedContacts.put(cellKey(trial.target),now+3500);contactAnchor=null;contactSweep++;}
                        else blockedUntil[trial.lane]=now+3000;
                        objective=null;waypoint=null;goal=null;stalled=0;
                    }
                }
                trial=null;
            }
            confirmedSelf=self;lastPosition=now;recovery=0;
        }
        if(trial!=null&&now-trial.time>2200)trial=null;
        hp=newHp;
    }
    private boolean current(Control c,long now){
        if(c==null)return false;
        if(c.label().equals("MAP_ENEMY_CORE"))return core!=null;
        if(c.label().equals("MAP_ENEMY_STRUCTURE"))return towers.stream().anyMatch(k->d(c,k.marker)<50&&now-k.seen<=10000);
        return false;
    }
    private Control huntRival(List<Control> controls,Control self,long now){
        Control nearest=null;
        double bestCost=Double.POSITIVE_INFINITY;
        boolean hunting=objective!=null&&objective.label().startsWith("MAP_ENEMY_HERO");
        for(Control marker:controls){
            if(!marker.label().matches("MAP_ENEMY_HERO|MAP_ENEMY_HERO_HINT"))continue;
            if(failedContacts.getOrDefault(cellKey(marker),0L)>now)continue;
            double distance=d(self,marker);
            if(core!=null&&d(core,marker)<120)continue;
            // Retain the current trail when similarly distant rivals trade places.
            String encounter="encounter/curiosity/cell/"+Math.min(9,marker.x()/100)+"/"+Math.min(9,marker.y()/100);
            var experience=memory.read(encounter);
            double cost=distance+(marker.label().endsWith("_HINT")?180:0)-(hunting&&d(objective,marker)<85?70:0)
                -55*experience.value()*Math.min(1,experience.visits()/3.);
            if(cost>=bestCost)continue;
            boolean protectedByTower=towers.stream().anyMatch(t->now-t.seen<=10000&&d(t.marker,marker)<120);
            if(!protectedByTower){nearest=marker;bestCost=cost;}
        }
        return nearest;
    }
    private Control chooseObjective(List<Control> controls,Control self,long now){
        Control best=null;double top=-1e9;
        boolean centralStart=axis!=null&&axis.progress(self)<axis.length()*.52;
        for(Known k:towers){
            Control c=k.marker;if(now-k.seen>10000)continue;
            int l=lane(c);var learned=memory.read(laneKey(l));
            double confidence=learned.visits()/(learned.visits()+4.);
            double progress=axis==null?0:axis.progress(c)-axis.progress(self);
            // The central lane is a prior, not a fixed script. Progress, minion cover, observed
            // travel and past failures can outweigh it. Outer towers precede deeper towers.
            double q=-.75*d(self,c)-.22*Math.max(0,progress)-.50*Math.max(0,-progress)
                -(centralStart?Math.abs(lateral(c))*.50:0)+(centralStart&&l==1?180:0)
                +320*learned.value()*confidence+30/Math.sqrt(1+learned.visits())
                -(now<blockedUntil[l]?500:0)-Math.min(110,(now-k.seen)/50.);
            // A deeper turret on the same lane is not preferred while an outer one is in front.
            if(axis!=null)for(Known outer:towers)if(outer!=k&&now-outer.seen<6000&&lane(outer.marker)==l
                &&axis.progress(outer.marker)>axis.progress(self)-65&&axis.progress(outer.marker)<axis.progress(c)-105)q-=240;
            for(Control wave:controls)if(wave.label().equals("MAP_ALLY_WAVE")&&d(wave,c)<230)q+=135;
            if(world!=null)q-=world.objectivePenalty(self,c);
            if(q>top){top=q;best=c;}
        }
        if(best!=null)return best;
        // A cropped red portrait is only a navigation hint, never combat authorization.
        // Hero hints are handled by huntRival, with the same tower and stall checks.
        if(core!=null)return core;
        // If the core glyph is occluded, move toward progressively deeper reconnaissance points.
        if(axis!=null){double p=Math.max(axis.length()*.48,Math.min(axis.length()*.90,axis.progress(self)+210));
            return bounded("MAP_FRONTIER",axis.allyX()+axis.x()*p,axis.allyY()+axis.y()*p);}
        return null;
    }
    private static int id(int x,int y){return Math.max(0,Math.min(17,y))*18+Math.max(0,Math.min(17,x));}
    private static Control point(int id){return new Control("MAP_ROUTE",(id%18*1000+500)/18,(id/18*1000+500)/18);}
    private Control route(List<Control> controls,Control start,Control end,boolean cover){
        int[] costs=new int[324];Arrays.fill(costs,45);boolean[] observed=new boolean[324];int n=0;
        for(Control c:controls)if(c.label().equals("MAP_TERRAIN")){int k=id(c.x()*18/1000,c.y()*18/1000);costs[k]=c.barWidth();observed[k]=true;n++;}
        if(n<100&&(world==null||world.activeKnownCells()<100))return end;
        if(world!=null)for(int i=0;i<324;i++)costs[i]=world.terrainCost(i,costs[i],observed[i]);
        ArrayList<Control> structures=new ArrayList<>();for(Known k:towers)structures.add(k.marker);if(core!=null)structures.add(core);
        double[] risk=new double[324],learned=new double[324];
        for(int i=0;i<324;i++){Control p=point(i);for(Control c:structures)if(d(p,c)<120)risk[i]+=cover?1:9;learned[i]=Math.max(0,-memory.read(cellKey(p)).value())*5;}
        int from=id(start.x()*18/1000,start.y()*18/1000),to=id(end.x()*18/1000,end.y()*18/1000);
        if(from==to)return end;
        double[] g=new double[324];Arrays.fill(g,Double.POSITIVE_INFINITY);int[] prev=new int[324];Arrays.fill(prev,-1);
        record Node(int i,double f,double cost){}
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingDouble(Node::f));g[from]=0;open.add(new Node(from,0,0));
        int closest=from;double nearest=d(point(from),end);
        while(!open.isEmpty()){Node cur=open.poll();int u=cur.i;if(cur.cost>g[u]+1e-8)continue;
            double dist=d(point(u),end);if(dist<nearest){nearest=dist;closest=u;}if(u==to)break;
            for(int yy=-1;yy<=1;yy++)for(int xx=-1;xx<=1;xx++){if(xx==0&&yy==0)continue;
                int x=u%18+xx,y=u/18+yy;if(x<1||x>16||y<1||y>16)continue;int v=id(x,y);
                Control p=point(v);double norm=Math.hypot(xx,yy);
                var edge=memory.read(edgeKey(point(u),(float)(xx/norm),(float)(yy/norm)));
                double historical=Math.max(0,-edge.value())*6*edge.visits()/(edge.visits()+2.);
                double empirical=world==null?0:world.edgePenalty(point(u),MapOrientation.heading((float)(xx/norm),(float)(yy/norm)));
                double cost=norm*Math.max(.8,1+costs[v]*.055+risk[v]+learned[v]+historical+empirical);
                if(costs[v]>=78&&v!=to)cost+=12;
                if(g[u]+cost<g[v]){g[v]=g[u]+cost;prev[v]=u;open.add(new Node(v,g[v]+d(p,end)/56,g[v]));}
            }
        }
        if(prev[to]<0)to=closest;
        if(prev[to]<0)return end;
        ArrayList<Integer> chain=new ArrayList<>();for(int u=to;u!=from&&u>=0;u=prev[u])chain.add(u);
        if(chain.isEmpty())return end;
        int index=chain.size()-1;
        if(index>=1){Control a=point(chain.get(index)),b=point(chain.get(index-1));
            if(costs[chain.get(index)]<60&&costs[chain.get(index-1)]<60&&(a.x()-start.x())*(b.x()-a.x())+(a.y()-start.y())*(b.y()-a.y())>0)index--;}
        return point(chain.get(index));
    }
    private OnlinePolicy.Choice walk(Control stick,OnlinePolicy.State s,double dx,double dy,int duration){
        double n=Math.hypot(dx,dy);if(n<.01)return null;
        return new OnlinePolicy.Choice(new Move(status,stick,(float)(dx/n),(float)(dy/n),duration),"siege/route",s);
    }
    static boolean supersedes(OnlinePolicy.Choice choice){
        return choice==null||!TargetSafety.offensive(choice)&&!choice.move().name().matches("Compra recomendada|Regresar a base|Replegarse")&&!choice.arm().equals("tower/retreat");
    }
    OnlinePolicy.Choice plan(List<Control> controls,OnlinePolicy.State s,TowerTactics tower,long now){
        planConfirmed=get(controls,"MAP_SELF")!=null;
        Control self=get(controls,"MAP_SELF","MAP_SELF_HINT"),stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        if(!inMatch(s.stage())||stick==null||s.enemy()!=null)return null;
        // Brief blind recovery uses only the independently observed team axis, never fabricated map
        // position or fabricated experience. Actual local avoidance and tower safety still apply.
        if(self==null){
            if(axis==null||recovery>=3||tower.dangerous())return null;
            if(confirmedSelf!=null&&now-lastPosition<=4000)self=confirmedSelf;
            else {status="Recuperar minimapa · avanzar hacia zona roja";return walk(stick,s,axis.x(),axis.y(),320);}
        }
        boolean cover=tower.safeCover();
        Control rival=tower.dangerous()?null:huntRival(controls,self,now);
        Control reconnaissance=null;
        if(rival==null&&!tower.dangerous()&&encounters.urgent(now)){
            var hazards=new ArrayList<Control>();
            for(Known known:towers)if(now-known.seen<=10000)hazards.add(known.marker);
            if(core!=null)hazards.add(core);
            reconnaissance=encounters.choose(controls,self,axis,hazards,now);
        }
        if(rival!=null||reconnaissance!=null||objective!=null&&(objective.label().startsWith("MAP_ENEMY_HERO")||objective.label().equals("MAP_RECON"))||objective==null||!current(objective,now)&&now-planAt>900||previousCover!=cover||now-planAt>6500){
            Control next=rival!=null?rival:reconnaissance!=null?reconnaissance:chooseObjective(controls,self,now);
            if(next==null)return null;
            if(objective==null||d(next,objective)>55||!next.label().equals(objective.label())){waypoint=null;goal=null;waitSince=0;}
            objective=next;objectiveLane=lane(next);planAt=now;
        }
        previousCover=cover;
        double distance=d(self,objective);Control target=objective;
        if(TargetSafety.mapStructure(objective)&&!cover){
            double dx=self.x()-objective.x(),dy=self.y()-objective.y(),n=Math.hypot(dx,dy);
            if(n<1&&alliedCore!=null){dx=alliedCore.x()-objective.x();dy=alliedCore.y()-objective.y();n=Math.hypot(dx,dy);}
            if(n<1)return null;
            double stage=tower.stagingDistance();
            if(distance<stage+25){
                if(waitSince==0)waitSince=now;
                // Never orbit forever at a single tower: after waiting, try another lane, if known.
                if(now-waitSince>6500&&towers.stream().anyMatch(k->lane(k.marker)!=objectiveLane&&now-k.seen<6000)){
                    blockedUntil[objectiveLane]=now+12000;Control alternative=chooseObjective(controls,self,now);
                    if(alternative!=null&&d(alternative,objective)>100){objective=alternative;objectiveLane=lane(alternative);waypoint=goal=null;waitSince=0;planAt=now;return plan(controls,s,tower,now);}
                    waitSince=now;
                }
                Control wave=null;for(Control c:controls)if(c.label().equals("MAP_ALLY_WAVE")&&d(c,objective)<stage+95&&d(c,objective)>stage-15&&(wave==null||d(c,self)<d(wave,self)))wave=c;
                if(wave!=null&&d(wave,self)>30){target=wave;status="Acompañar oleada aliada";}
                else {double angle=Math.atan2(dy,dx)+(steps%10<5?.30:-.30);
                    target=bounded("MAP_STAGE",objective.x()+stage*Math.cos(angle),objective.y()+stage*Math.sin(angle));
                    status="Esperar oleada · buscar contacto en perímetro";}
            }else{waitSince=0;
                // Initial midlane prior: aim through the central corridor if well behind the tower.
                if(axis!=null&&objectiveLane==1&&axis.progress(self)<axis.length()*.39&&distance>stage+180){
                    double progress=Math.min(axis.progress(objective)-stage,Math.max(axis.length()*.40,axis.progress(self)+180));
                    target=bounded("MAP_LANE",axis.allyX()+axis.x()*progress,axis.allyY()+axis.y()*progress);
                    status="Avanzar por carril central hacia torre";
                }else{target=bounded("MAP_STAGE",objective.x()+stage*dx/n,objective.y()+stage*dy/n);status="Avanzar por carril hacia torre";}
            }
        }else {waitSince=0;status=objective.label().equals("MAP_ENEMY_CORE")?"Asedio del núcleo rojo":objective.label().startsWith("MAP_ENEMY_HERO")?"Cazar rival del minimapa":objective.label().equals("MAP_FRONTIER")?"Reconocer avance hacia núcleo":objective.label().equals("MAP_RECON")?"Buscar rivales · sector de encuentro":"Asedio con cobertura";
            // Arriving at a minimap portrait does not establish visual contact. Search nearby
            // lanes rather than returning a zero vector or standing at the stale marker.
            if(objective.label().startsWith("MAP_ENEMY_HERO")&&distance<65){
                if(contactAnchor==null||d(contactAnchor,objective)>55){contactAnchor=objective;contactSweepAt=now;contactSweep=0;waypoint=null;}
                if(now-contactSweepAt>=1400){contactSweep++;contactSweepAt=now;waypoint=null;}
                double best=-1e9;Control sweep=null;
                for(int i=0;i<8;i++){
                    double a=(i+contactSweep*3)*Math.PI/4;
                    Control candidate=bounded("MAP_SEARCH",contactAnchor.x()+95*Math.cos(a),contactAnchor.y()+95*Math.sin(a));
                    double n=d(self,candidate);if(n<35)continue;
                    double x=(candidate.x()-self.x())/n,y=(candidate.y()-self.y())/n;
                    if(!tower.safeDirection(x,y,false))continue;
                    var v=memory.read(cellKey(candidate));double q=-i*8+24/Math.sqrt(1+v.visits())+14*v.value();
                    if(q>best){best=q;sweep=candidate;}
                }
                if(sweep!=null){target=sweep;status="Buscar rival alrededor del último contacto";}
            }else contactAnchor=null;
        }
        target=bounded(target.label(),target.x(),target.y());
        if(waypoint==null||goal==null||d(goal,target)>55||d(self,waypoint)<35||stalled>=2)waypoint=route(controls,self,target,cover);
        goal=target;
        double x=waypoint.x()-self.x(),y=waypoint.y()-self.y();
        if(Math.hypot(x,y)<15){waypoint=null;x=goal.x()-self.x();y=goal.y()-self.y();}
        if(Math.hypot(x,y)<12)return null;
        return walk(stick,s,x,y,480);
    }
    boolean searchingRival(){return objective!=null&&(objective.label().startsWith("MAP_ENEMY_HERO")||objective.label().equals("MAP_RECON"));}
    OnlinePolicy.Choice farm(List<Control> controls,OnlinePolicy.State s,TowerTactics tower,long now){
        if(s.enemy()!=null||s.player()==null||tower.dangerous())return null;
        Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
        if(attack==null)return null;
        Control nearest=null;double distance=s.screenWidth()*.18;
        for(Control c:controls)if(c.label().matches("ENEMY MINION|MINION ENEMIGO|SUBDITO ENEMIGO|ENEMY CANNON MINION")
            &&TargetSafety.visibleHostile(c,controls,s.screenWidth())&&d(c,s.player())<distance){
            nearest=c;distance=d(c,s.player());
        }
        if(nearest!=null){
            if(distance<s.screenWidth()*.10)
                return new OnlinePolicy.Choice(new Move("Limpiar oleada enemiga",attack,0,0,80),"siege/farm",s);
            Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
            if(stick!=null)return new OnlinePolicy.Choice(new Move("Acercarse a oleada enemiga",stick,
                (float)((nearest.x()-s.player().x())/distance),(float)((nearest.y()-s.player().y())/distance),450),"siege/farmApproach",s);
        }
        return null;
    }
    void completed(OnlinePolicy.Choice c,long now){
        encounters.completed(c);
        if(!c.arm().equals("siege/route"))return;
        steps++;if(!planConfirmed||confirmedSelf==null||now-lastPosition>1100){trial=null;recovery++;return;}
        if(objective!=null&&waypoint!=null)trial=new Trial(confirmedSelf,objective,waypoint,objectiveLane,hp,now,c.move().dx(),c.move().dy());
    }
}
