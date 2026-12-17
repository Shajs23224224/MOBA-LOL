package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Closed-loop navigation: confirmed displacement, short corridor scores and
 * a temporary per-heading blacklist. Contact with the map edge is not an objective. */
final class Navigation {
    private int[] previous;
    private int stuck,detour,side=1,detourFailures,frame,uncertainProbes,probeAxis;
    private float lastX,lastY,blockedX,blockedY,lastHeadingX,lastHeadingY;
    private boolean moved,haveHeading;
    private Control previousMap,alliedCore,enemyCore;
    private final int[] avoidUntil=new int[16];
    private final OnlinePolicy.Memory memory;
    SpatialWorld world;
    Navigation(){this(null);}
    Navigation(OnlinePolicy.Memory memory){this.memory=memory;}
    void completed(Move m){
        moved=(m.dx()!=0||m.dy()!=0)&&m.control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");
        if(moved){lastX=m.dx();lastY=m.dy();if(m.name().equals("Sondear HUD sin mapa"))uncertainProbes++;else uncertainProbes=0;}
    }
    void observe(List<Control> controls,OnlinePolicy.State state){
        observe(controls,state,0);
    }
    void observe(List<Control> controls,OnlinePolicy.State state,int sceneMotion){
        if(!inMatch(state.stage())){previous=null;previousMap=alliedCore=enemyCore=null;moved=false;stuck=detour=frame=uncertainProbes=0;side=1;haveHeading=false;Arrays.fill(avoidUntil,0);return;}
        Control ally=get(controls,"MAP_ALLY_CORE"),enemy=get(controls,"MAP_ENEMY_CORE");
        if(ally!=null)alliedCore=ally;
        if(enemy!=null)enemyCore=enemy;
        int[] samples=new int[24];int n=0;
        for(Control c:controls)if(c.label().equals("SCENE")&&n<24)samples[n++]=c.barWidth();
        Control map=get(controls,"MAP_SELF");
        if(moved){
            frame++;
            boolean measured=false,blocked=false;
            if(map!=null&&previousMap!=null){
                double mx=map.x()-previousMap.x(),my=map.y()-previousMap.y(),travel=Math.hypot(mx,my);
                if(travel<130){
                    measured=true;blocked=travel<7;
                    if(memory!=null){
                        String key=MapOrientation.terrainKey(previousMap,MapOrientation.heading(lastX,lastY));var old=memory.read(key);
                        float reward=blocked?-.8f:(float)Math.max(-1,Math.min(1,(mx*lastX+my*lastY)/22.0));
                        memory.update(key,new OnlinePolicy.Estimate(Math.min(1000000,old.visits()+1),old.value()+.22f*(reward-old.value())));
                    }
                }else {Arrays.fill(avoidUntil,0);detour=stuck=0;}
            }else if(sceneMotion!=0){
                // Coherent terrain motion is stronger than a change in sampled brightness.
                measured=true;blocked=sceneMotion<0;
            }else if(n==24&&previous!=null){
                int still=0;for(int i=0;i<n;i++)if(Math.abs(samples[i]-previous[i])<7)still++;
                measured=true;blocked=still>=19;
            }
            if(measured){
                if(blocked){
                    stuck++;
                    int k=MapOrientation.heading(lastX,lastY);
                    if(stuck>=2||detour>0){
                        avoidUntil[k]=frame+8;avoidUntil[(k+15)%16]=Math.max(avoidUntil[(k+15)%16],frame+3);avoidUntil[(k+1)%16]=Math.max(avoidUntil[(k+1)%16],frame+3);
                        blockedX=lastX;blockedY=lastY;detour=4;side=-side;detourFailures++;stuck=0;
                    }
                }else {stuck=0;uncertainProbes=0;if(detour>0)detour--;}
            }
        }
        previous=n==24?samples:null;previousMap=map;moved=false;
    }
    /** Score actual escape corridors independently from the normal route.
     * A good approach to the enemy is a bad escape even if the path is clear. */
    OnlinePolicy.Choice withdraw(List<Control> controls,OnlinePolicy.State s,TowerTactics towers){
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK"),player=s.player();
        if(stick==null||player==null||!inMatch(s.stage()))return null;
        Control self=s.map(),home=get(controls,"MAP_ALLY_CORE");
        if(home==null)home=alliedCore;
        double hx=0,hy=0;
        if(self!=null&&home!=null){
            hx=home.x()-self.x();hy=home.y()-self.y();
            double length=Math.hypot(hx,hy);
            if(length>65){hx/=length;hy/=length;}else{hx=hy=0;}
        }else if(get(controls,"MAP_SELF_HINT")==null){
            // The tracker temporarily substitutes a hint on a large jump,
            // including a return to base. Wait for confirmation unless a
            // visible opponent already supplies an independent escape vector.
            var front=MapOrientation.infer(controls);
            if(front!=null){hx=-front.x();hy=-front.y();}
        }
        List<Control> foes=new ArrayList<>();
        int[] terrain=new int[16];Arrays.fill(terrain,-100);
        boolean scanned=false;
        for(Control c:controls){
            if(c.label().startsWith("PATH/")&&Math.hypot(c.x(),c.y())>=800){
                terrain[MapOrientation.heading(c.x(),c.y())]=c.barWidth();scanned=true;
            }
            if(CombatTactics.hero(c)&&TargetSafety.visibleHostile(c,controls,s.screenWidth())
                &&Math.hypot(c.x()-player.x(),c.y()-player.y())<s.screenWidth()*.30)foes.add(c);
        }
        if(foes.isEmpty()&&hx==0&&hy==0)return null;
        int best=-1;double score=-Double.MAX_VALUE;
        for(int k=0;k<16;k++){
            if(scanned&&terrain[k]<-18)continue;
            double x=Math.cos(k*Math.PI/8),y=Math.sin(k*Math.PI/8);
            if(!towers.safeDirection(x,y,false))continue;
            double homeward=hx*x+hy*y,clearance=1;
            for(Control foe:foes){
                double dx=player.x()-foe.x(),dy=player.y()-foe.y();
                double d=Math.max(1,Math.hypot(dx,dy));
                clearance=Math.min(clearance,(dx*x+dy*y)/d);
            }
            if(foes.isEmpty()?homeward<.2:clearance<-.05)continue;
            double value=110*clearance+45*homeward+(scanned?Math.min(40,terrain[k]):0);
            if(avoidUntil[k]>frame)value-=80;
            if(value>score){best=k;score=value;}
        }
        if(best<0)return null;
        float x=(float)Math.cos(best*Math.PI/8),y=(float)Math.sin(best*Math.PI/8);
        return new OnlinePolicy.Choice(new Move("Replegarse por ruta segura",stick,x,y,300),"moveBack",s);
    }
    /** Fast fallback when no map route or combat choice exists. Uses only
     * a currently visible local corridor and verified battlefield controls. */
    OnlinePolicy.Choice localRecovery(List<Control> controls,OnlinePolicy.State state,TowerTactics tower){
        if(!inMatch(state.stage())||LobbyPolicy.strongMenu(controls)||state.player()==null||state.enemy()!=null||tower!=null&&tower.dangerous())return null;
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK"),hp=get(controls,"HUD/HP_PERCENT");
        if(stick==null||hp!=null&&hp.barWidth()<=22)return null;
        var axis=MapOrientation.infer(controls);
        double[] inside=inward(get(controls,"MAP_SELF","MAP_SELF_HINT"));
        Control best=null;double score=-Double.MAX_VALUE;
        for(Control c:controls)if(c.label().startsWith("PATH/")&&c.barWidth()>=-35){
            float x=c.x()/1000f,y=c.y()/1000f;
            if(Math.hypot(x,y)<.8||tower!=null&&!tower.safeDirection(x,y,false))continue;
            int k=MapOrientation.heading(x,y);
            if(Math.hypot(inside[0],inside[1])>.5&&x*inside[0]+y*inside[1]<.1)continue;
            double q=c.barWidth()*2+(haveHeading&&detour==0?20*(x*lastHeadingX+y*lastHeadingY):0);
            if(avoidUntil[k]>frame)q-=200; // soft blacklist: cannot deadlock if only one corridor remains
            if(axis!=null)q+=28*(x*axis.x()+y*axis.y());
            if(detour>0)q-=50*(x*blockedX+y*blockedY);
            if(q>score){score=q;best=c;}
        }
        if(best==null){
            // The minimap can identify the allied spawn before corridor analysis
            // stabilizes. Only use it if there is no contradictory local terrain.
            if(controls.stream().anyMatch(c->c.label().startsWith("PATH/")))return null;
            Control own=get(controls,"MAP_SELF"),core=get(controls,"MAP_ALLY_CORE");
            if(own!=null&&core!=null&&axis!=null&&hp!=null&&hp.barWidth()>=70
                &&Math.hypot(own.x()-core.x(),own.y()-core.y())<150
                &&(tower==null||tower.safeDirection(axis.x(),axis.y(),false))){
                lastHeadingX=axis.x();lastHeadingY=axis.y();haveHeading=true;
                return new OnlinePolicy.Choice(new Move("Avanzar desde base verificada",stick,lastHeadingX,lastHeadingY,420),"nav/recover",state);
            }
            // No route is claimed. A short, movement-only probe uses the known
            // analog and live hero. Without measured progress vary the heading;
            // never override explicit bad terrain, danger or a low health state.
            if(!LobbyPolicy.liveHud(controls)||!LobbyPolicy.localHud(controls)||hp==null||hp.barWidth()<55)return null;
            // Probe either side of the original heading. Accumulating turns
            // from the last probe would trace a closed square every 8 strokes.
            if(uncertainProbes==0){
                probeAxis=axis!=null?MapOrientation.heading(axis.x(),axis.y()):
                    haveHeading?MapOrientation.heading(lastHeadingX,lastHeadingY):MapOrientation.heading(.707f,-.707f);
            }
            int offset=switch((uncertainProbes/2)%4){case 1 -> 3;case 3 -> -3;default -> 0;};
            int preferred=Math.floorMod(probeAxis+offset*side,16);
            for(int j=0;j<16;j++){
                int k=Math.floorMod(preferred+side*(j%2==0?-j/2:(j+1)/2),16);
                if(avoidUntil[k]>frame)continue;
                float dx=(float)Math.cos(k*Math.PI/8),dy=(float)Math.sin(k*Math.PI/8);
                if(Math.cos((k-probeAxis)*Math.PI/8)<.15)continue;
                if(Math.hypot(inside[0],inside[1])>.5&&dx*inside[0]+dy*inside[1]<.1)continue;
                if(tower!=null&&!tower.safeDirection(dx,dy,false))continue;
                lastHeadingX=dx;lastHeadingY=dy;haveHeading=true;
                return new OnlinePolicy.Choice(new Move("Sondear HUD sin mapa",stick,dx,dy,320),"nav/recover",state);
            }
            return null;
        }
        lastHeadingX=best.x()/1000f;lastHeadingY=best.y()/1000f;haveHeading=true;
        return new OnlinePolicy.Choice(new Move(best.barWidth()>=5?"Explorar corredor transitable":"Sondear terreno incierto",stick,lastHeadingX,lastHeadingY,best.barWidth()>=5?460:220),"nav/recover",state);
    }
    static List<Control> terrain(int[] rgb,int w,int h,int px,int py){
        var out=new ArrayList<Control>();
        if(rgb.length!=w*h||w<80||h<60)return out;
        for(int k=0;k<16;k++){
            double a=k*Math.PI/8,dx=Math.cos(a),dy=Math.sin(a);
            double sum=0,weight=0,nearBad=0,nearCount=0;
            for(int d=Math.max(5,h/15);d<h*.37;d+=2)for(int side=-4;side<=4;side+=2){
                int x=(int)Math.round(px+dx*d-dy*side),y=(int)Math.round(py+dy*d+dx*side);
                boolean near=d<h*.20;double wt=near?2.4:1;weight+=wt;if(near)nearCount++;
                if(x<3||x>=w-3||y<h*.10||y>=h*.94){sum-=100*wt;if(near)nearBad++;continue;}
                int v=rgb[y*w+x],r=v>>16&255,g=v>>8&255,b=v&255;
                int light=(r*3+g*6+b)/10;
                boolean voidOrWall=b>r+26&&b>g+10||light<38;
                boolean path=g-r>=12&&g-b>=21&&light>=43;
                boolean grey=Math.abs(r-g)<35&&Math.abs(g-b)<27&&b>g-30;
                int edge=Math.abs(luminance(rgb[y*w+x+2])-luminance(rgb[y*w+x-2]))+Math.abs(luminance(rgb[(y+2)*w+x])-luminance(rgb[(y-2)*w+x]));
                // Muted rock is a soft penalty (stone roads exist); blue void and
                // black barriers are strong penalties. Local corridor dominates distant HUD.
                double vscore=voidOrWall?-105:path?52:grey?5:17;
                vscore-=Math.min(42,edge*.55);
                sum+=vscore*wt;if(near&&voidOrWall)nearBad++;
            }
            out.add(new Control("PATH/"+k,(int)(dx*1000),(int)(dy*1000),(int)Math.round(sum/Math.max(1,weight)-60*nearBad/Math.max(1,nearCount))));
        }
        return out;
    }
    private static int luminance(int p){return ((p>>16&255)*3+(p>>8&255)*6+(p&255))/10;}
    static double[] inward(Control map){
        if(map==null)return new double[]{0,0};
        double x=map.x()<155?1:map.x()>845?-1:0,y=map.y()<135?1:map.y()>865?-1:0;
        double n=Math.hypot(x,y);return n==0?new double[]{0,0}:new double[]{x/n,y/n};
    }
    OnlinePolicy.Choice leaveSpawn(List<Control> controls,OnlinePolicy.State state,TowerTactics tower){
        if(!inMatch(state.stage())||state.player()==null||state.enemy()!=null||tower.dangerous())return null;
        Control self=get(controls,"MAP_SELF"),core=get(controls,"MAP_ALLY_CORE"),hp=get(controls,"HUD/HP_PERCENT");
        if(core==null)core=alliedCore;
        if(self==null||core==null||hp==null||hp.barWidth()<80||Math.hypot(self.x()-core.x(),self.y()-core.y())>=150)return null;
        var route=new ArrayList<>(controls);
        if(get(route,"MAP_ALLY_CORE")==null)route.add(core);
        if(enemyCore!=null&&get(route,"MAP_ENEMY_CORE")==null)route.add(enemyCore);
        var step=steer(null,route,state,tower);
        return step!=null&&tower.safeDirection(step.move().dx(),step.move().dy(),false)?step:null;
    }
    OnlinePolicy.Choice steer(OnlinePolicy.Choice c,List<Control> controls,OnlinePolicy.State s){return steer(c,controls,s,null);}
    OnlinePolicy.Choice steer(OnlinePolicy.Choice choice,List<Control> controls,OnlinePolicy.State state,TowerTactics tower){
        observe(controls,state);
        if(!inMatch(state.stage()))return choice;
        Control map=get(controls,"MAP_SELF","MAP_SELF_HINT");
        double[] inward=inward(map);boolean emergency=choice!=null&&(choice.arm().startsWith("dodge/")||choice.arm().equals("tower/retreat")||choice.arm().equals("moveBack"));
        Control core=get(controls,"MAP_ALLY_CORE"),hp=get(controls,"HUD/HP_PERCENT");
        MapOrientation.Axis axis=MapOrientation.infer(controls);
        boolean base=!emergency&&state.enemy()==null&&state.player()!=null&&map!=null&&core!=null&&hp!=null&&hp.barWidth()>=65&&axis!=null&&Math.hypot(map.x()-core.x(),map.y()-core.y())<175;
        boolean edge=!emergency&&state.enemy()==null&&Math.hypot(inward[0],inward[1])>.5;
        if(choice==null&&(edge||base)){
            Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
            if(stick!=null)choice=new OnlinePolicy.Choice(new Move("Avanzar hacia el frente",stick,base?axis.x():(float)inward[0],base?axis.y():(float)inward[1],560),"nav/recover",state);
            else return null;
        }
        if(choice==null)return null;
        Move m=choice.move();
        if(!m.control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK"))return choice;
        boolean avoiding=detour>0,strategic=choice.arm().equals("siege/route");
        double best=-Double.MAX_VALUE;Control selected=null;int corridors=0;
        for(Control c:controls)if(c.label().startsWith("PATH/")){
            corridors++;
            if(!emergency&&c.barWidth()<-18)continue;
            double x=c.x()/1000.,y=c.y()/1000.,heading=x*m.dx()+y*m.dy(),inside=x*inward[0]+y*inward[1];
            if(tower!=null&&!tower.safeDirection(x,y,false))continue;
            if(edge&&inside<.30)continue;
            if(base&&!avoiding&&x*axis.x()+y*axis.y()<.15)continue; // explicitly leave the edge, not simply score it lower
            if(!edge&&!avoiding&&!emergency&&heading<-.15&&(strategic||c.barWidth()<10))continue;
            double score=Math.max(-105,Math.min(65,c.barWidth()))*2.5+heading*(strategic?95:state.enemy()!=null?105:75);
            int k=MapOrientation.heading((float)x,(float)y);
            if(avoidUntil[k]>frame)score-=260;
            if(c.barWidth()<-25)score-=145;
            if(memory!=null&&map!=null){var e=memory.read(MapOrientation.terrainKey(map,k));if(e.visits()>0)score+=55*e.value()*Math.min(1,e.visits()/3.0);}
            if(world!=null&&map!=null&&!emergency)score-=12*world.edgePenalty(map,k);
            if(edge)score+=160*inside;
            if(base)score+=190*(x*axis.x()+y*axis.y());
            if(haveHeading&&!avoiding&&!edge)score+=(strategic?10:18)*(x*lastHeadingX+y*lastHeadingY);
            if(avoiding)score+=35*side*(blockedX*y-blockedY*x)-100*(blockedX*x+blockedY*y);
            if(score>best){best=score;selected=c;}
        }
        if(selected==null){
            if(edge&&corridors<8&&(tower==null||tower.safeDirection(inward[0],inward[1],false)))
                return new OnlinePolicy.Choice(new Move("Salir del borde y buscar combate",m.control(),(float)inward[0],(float)inward[1],560),"nav/recover",state);
            return corridors>=8&&!emergency?null:choice;
        }
        lastHeadingX=selected.x()/1000f;lastHeadingY=selected.y()/1000f;haveHeading=true;
        boolean recovery=edge||avoiding||base;
        Move step=new Move(base&&!avoiding?"Salir de base hacia el frente":edge?"Salir del borde y buscar combate":avoiding?"Rodear obstáculo":m.name(),m.control(),lastHeadingX,lastHeadingY,recovery?Math.max(520,m.duration()):m.duration());
        return new OnlinePolicy.Choice(step,edge&&!emergency?"nav/recover":choice.arm(),state);
    }
}

