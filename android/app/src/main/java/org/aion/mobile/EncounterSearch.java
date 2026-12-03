package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Online search policy: learns encounter likelihood from battlefield observations,
 * not from a minimap icon, a completed gesture or a guessed kill. */
final class EncounterSearch {
    private final OnlinePolicy.Memory memory;
    private final long[] visitedAt=new long[100];
    private final long[] sampledAt=new long[100];
    private final long[] unavailableUntil=new long[100];
    private long noContactSince=-1,goalAt,lastProgressAt;
    private Control goal,lastPosition;
    private int attempts,confirmed,empty;
    private boolean moved,visibleLast;
    EncounterSearch(OnlinePolicy.Memory memory){this.memory=memory;reset();}
    void reset(){Arrays.fill(visitedAt,-1);Arrays.fill(sampledAt,-1);Arrays.fill(unavailableUntil,0);noContactSince=-1;goalAt=lastProgressAt=0;
        goal=lastPosition=null;attempts=confirmed=empty=0;moved=visibleLast=false;}
    static int cell(Control c){return Math.max(0,Math.min(9,c.y()/100))*10+Math.max(0,Math.min(9,c.x()/100));}
    static String key(Control c){return "encounter/v2/"+cell(c);}
    private static double dist(Control a,Control b){return Math.hypot(a.x()-b.x(),a.y()-b.y());}
    private void learn(Control self,float reward,long now){
        int i=cell(self);var old=memory.read(key(self));
        float rate=reward>0?.35f:.12f;
        memory.update(key(self),new OnlinePolicy.Estimate(Math.min(1000000,old.visits()+1),old.value()+rate*(reward-old.value())));
        sampledAt[i]=now;if(reward>0)confirmed++;else empty++;
    }
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())||LobbyPolicy.strongMenu(controls)){reset();return;}
        if(s.player()==null){noContactSince=-1;goal=null;lastPosition=null;moved=visibleLast=false;return;}
        Control self=get(controls,"MAP_SELF");
        boolean contact=controls.stream().anyMatch(c->c.label().matches("ENEMY|ENEMIGO|ENEMY HERO|HEROE ENEMIGO|HÉROE ENEMIGO")
            &&TargetSafety.visibleHostile(c,controls,s.screenWidth()));
        if(contact){
            if(self!=null&&(!visibleLast||sampledAt[cell(self)]<0||now-sampledAt[cell(self)]>=10000))learn(self,1,now);
            noContactSince=-1;goal=null;
        }else{
            if(noContactSince<0)noContactSince=now;
            if(self!=null&&moved&&lastPosition!=null&&dist(self,lastPosition)>=8&&dist(self,lastPosition)<180){
                visitedAt[cell(self)]=now;
                // Empty sector is weak evidence, not proof there are no enemies.
                if(urgent(now)&&(sampledAt[cell(self)]<0||now-sampledAt[cell(self)]>=5000))learn(self,-.25f,now);
                lastProgressAt=now;
            }
        }
        if(self!=null&&lastPosition==null)lastProgressAt=now;
        lastPosition=self;visibleLast=contact;moved=false;
    }
    void completed(OnlinePolicy.Choice c){
        moved=c!=null&&c.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK")&&Math.hypot(c.move().dx(),c.move().dy())>.15;
    }
    boolean urgent(long now){return noContactSince>=0&&now-noContactSince>=4000;}
    long seconds(long now){return noContactSince<0?0:Math.max(0,(now-noContactSince)/1000);}
    String status(long now){return "Sin contacto "+seconds(now)+" s · búsquedas "+attempts+" · encuentros "+confirmed+" · sectores sin contacto "+empty;}
    private static boolean protectedSector(Control candidate,List<Control> hazards){
        for(Control h:hazards)if(dist(candidate,h)<135)return true;
        return false;
    }
    Control choose(List<Control> controls,Control self,MapOrientation.Axis axis,List<Control> hazards,long now){
        if(!urgent(now)||self==null)return null;
        if(goal!=null){
            boolean arrived=dist(self,goal)<65;
            boolean stalled=now-goalAt>=2600&&now-lastProgressAt>=2200;
            boolean expired=now-goalAt>=6500;
            if(!arrived&&!stalled&&!expired&&!protectedSector(goal,hazards))return goal;
            visitedAt[cell(goal)]=now;unavailableUntil[cell(goal)]=now+12000;goal=null;
        }
        List<Control> candidates=new ArrayList<>();
        // Front/lane sectors are plausible priors, then real contact history dominates.
        for(int y=150;y<=850;y+=100)for(int x=150;x<=850;x+=100)
            candidates.add(new Control("MAP_RECON",x,y));
        for(Control c:controls)if(c.label().matches("MAP_(ALLY|ENEMY)_WAVE")){
            // Approach a wave from the allied side rather than aim inside a hostile tower.
            double x=c.x()-(axis==null?0:axis.x()*70),y=c.y()-(axis==null?0:axis.y()*70);
            candidates.add(new Control("MAP_RECON",(int)Math.max(100,Math.min(900,x)),(int)Math.max(100,Math.min(900,y))));
        }
        double best=-Double.MAX_VALUE;
        for(Control c:candidates){
            double d=dist(self,c);if(d<100||d>650||now<unavailableUntil[cell(c)]||protectedSector(c,hazards))continue;
            double p=axis==null?.5:axis.progress(c)/axis.length();
            if(axis!=null&&(p<.25||p>.86))continue;
            var e=memory.read(key(c));double confidence=e.visits()/(e.visits()+2.);
            long last=visitedAt[cell(c)];
            double recency=last<0?0:Math.max(0,1-(now-last)/18000.);
            double q=240*e.value()*confidence+20/Math.sqrt(1+e.visits())-d*.15-160*recency
                -90*Math.abs(p-.58);
            for(Control wave:controls)if(wave.label().matches("MAP_(ALLY|ENEMY)_WAVE")&&dist(c,wave)<125)q+=wave.label().equals("MAP_ENEMY_WAVE")?65:35;
            if(q>best){best=q;goal=c;}
        }
        if(goal!=null){goalAt=now;lastProgressAt=now;attempts++;}
        return goal;
    }
}
