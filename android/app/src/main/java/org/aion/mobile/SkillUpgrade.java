package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Confirm upgrades by disappearance of the observed plus marker, not assumed success. */
final class SkillUpgrade {
    private final OnlinePolicy.Memory memory;
    private final Map<String,Integer> streak=new HashMap<>();
    private final Map<String,Control> previous=new HashMap<>();
    private final Map<String,Long> retry=new HashMap<>();
    private Control pending;private long tapped;private int absent,confirmed;private final int[] levels=new int[4];
    SkillUpgrade(OnlinePolicy.Memory memory){this.memory=memory;}
    private static boolean near(Control a,Control b,int w){return a.label().equals(b.label())&&Math.hypot(a.x()-b.x(),a.y()-b.y())<w*.025;}
    void observe(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())){streak.clear();previous.clear();retry.clear();pending=null;absent=0;Arrays.fill(levels,0);return;}
        Map<String,Integer> next=new HashMap<>();Map<String,Control> locations=new HashMap<>();
        for(Control c:controls)if(c.label().startsWith("UPGRADE/")){
            Control old=previous.get(c.label());
            next.put(c.label(),old!=null&&near(old,c,s.screenWidth())?Math.min(4,streak.getOrDefault(c.label(),0)+1):1);
            locations.put(c.label(),c);
        }
        streak.clear();streak.putAll(next);previous.clear();previous.putAll(locations);
        if(pending==null)return;
        boolean still=false;for(Control c:controls)if(near(pending,c,s.screenWidth()))still=true;
        absent=still||s.player()==null||get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO")==null?0:absent+1;
        if(absent>=2&&now-tapped>=200){
            String k="upgrade/confirmed/"+pending.label();var v=memory.read(k);memory.update(k,new OnlinePolicy.Estimate(v.visits()+1,1));
            int slot=Integer.parseInt(pending.label().substring(8));levels[slot]++;confirmed++;pending=null;absent=0;
        }else if(now-tapped>1800){retry.put(pending.label(),now+2500);pending=null;absent=0;}
    }
    OnlinePolicy.Choice choose(List<Control> controls,OnlinePolicy.State s,long now,boolean danger){
        return choose(controls,s,now,danger,false);
    }
    OnlinePolicy.Choice choose(List<Control> controls,OnlinePolicy.State s,long now,boolean danger,boolean dyrroth){
        if(!inMatch(s.stage())||pending!=null||danger)return null;
        Control best=null;double top=-1e9;
        for(Control c:controls)if(c.label().startsWith("UPGRADE/")&&streak.getOrDefault(c.label(),0)>=2&&retry.getOrDefault(c.label(),0L)<=now){
            // Unlock the lower/basic skill first, then distribute points; do not blindly tap absent buttons.
            int slot=c.label().endsWith("/1")?1:c.label().endsWith("/2")?2:3;
            int n=memory.read("upgrade/confirmed/"+c.label()).visits();
            double score=dyrroth?(slot==3?10:levels[slot]==0?(slot==1?8:7):slot==2?5:4):3-slot*.1-.15*Math.min(10,n);
            if(score>top){top=score;best=c;}
        }
        return best==null?null:new OnlinePolicy.Choice(new Move("Mejorar habilidad",best,0,0,75),"upgrade",s);
    }
    void completed(OnlinePolicy.Choice c,long now){if(c.arm().equals("upgrade")){pending=c.move().control();tapped=now;absent=0;retry.put(pending.label(),now+1600);}}
    int confirmed(){return confirmed;}
}
