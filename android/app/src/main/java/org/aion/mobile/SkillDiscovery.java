package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** A candidate must darken after a tap and recover twice before normal use. */
final class SkillDiscovery {
    private final OnlinePolicy.Memory memory;
    private Map<String,Integer> streak=new HashMap<>();
    private final Map<String,Long> tried=new HashMap<>();
    private Control trial;
    private OnlinePolicy.State before;
    private String observedEffect;
    private long began,lastProbe=-20000;
    private boolean dark;
    String status="";
    SkillDiscovery(OnlinePolicy.Memory memory){this.memory=memory;}
    void reset(){streak.clear();trial=null;tried.clear();status="";lastProbe=-20000;}
    private boolean icon(Control c){return c.label().startsWith("ICON/");}
    private String key(Control c){return "discovery/"+c.label();}
    boolean known(Control c){return memory.read(key(c)).value()>=2;}
    void observe(List<Control> controls,OnlinePolicy.State state,long now){
        Map<String,Integer> next=new HashMap<>();
        for(Control c:controls)if(icon(c))next.put(c.label(),Math.min(4,1+streak.getOrDefault(c.label(),0)));
        streak=next;
        if(trial==null)return;
        long age=now-began;
        if(!inMatch(state.stage())||age>20000){trial=null;return;}
        Control nearest=null;double best=state.screenWidth()*.016;
        for(Control c:controls)if(icon(c)){
            double d=Math.hypot(c.x()-trial.x(),c.y()-trial.y());
            if(d<best){best=d;nearest=c;}
        }
        if(nearest==null)return;
        if(age<=3000 && nearest.barWidth()<=trial.barWidth()*.72){
            dark=true;
            if(comparable(before.enemy(),state.enemy(),state.screenWidth())
                    && before.enemy().barWidth()-state.enemy().barWidth()>=3)observedEffect="daño";
            else if(comparable(before.player(),state.player(),state.screenWidth())
                    && state.player().barWidth()-before.player().barWidth()>=3)observedEffect="curación";
        }
        if(dark && age>=700 && nearest.label().equals(trial.label()) && nearest.barWidth()>=trial.barWidth()*.91){
            var old=memory.read(key(trial));
            var evidence=new OnlinePolicy.Estimate(old.visits()+1,Math.min(2,old.value()+1));
            memory.update(key(trial),evidence);
            if(observedEffect!=null){
                String effectKey=key(trial)+"/"+observedEffect;
                var effect=memory.read(effectKey);
                memory.update(effectKey,new OnlinePolicy.Estimate(effect.visits()+1,0));
            }
            status=evidence.value()>=2?"Control descubierto":"Primera activación observada";
            trial=null;
        }
    }
    private boolean comparable(Control a,Control b,int width){
        return a!=null && b!=null && a.barWidth()>0 && b.barWidth()>0
            && Math.hypot(a.x()-b.x(),a.y()-b.y())<width*.08;
    }
    OnlinePolicy.Choice probe(List<Control> controls,OnlinePolicy.State state,long now){
        if(trial!=null || now-lastProbe<7500 || state.enemy()==null || !inMatch(state.stage()))return null;
        Control best=null;long oldest=Long.MAX_VALUE;
        for(Control c:controls){
            if(!icon(c)||c.barWidth()<38||streak.getOrDefault(c.label(),0)<3||known(c))continue;
            long when=tried.getOrDefault(c.label(),-60000L);
            if(now-when>=12500 && when<oldest){oldest=when;best=c;}
        }
        return best==null?null:new OnlinePolicy.Choice(new Move("Explorar control",best,0,0,85),"probe",state);
    }
    void completed(OnlinePolicy.Choice c,long now){
        if(!c.arm().equals("probe"))return;
        trial=c.move().control();before=c.before();observedEffect=null;began=now;lastProbe=now;dark=false;tried.put(trial.label(),now);
        status="Observando activación";
    }
    void options(List<OnlinePolicy.Choice> options,List<Control> controls,OnlinePolicy.State s){
        for(Control c:controls)if(icon(c)&&known(c)&&c.barWidth()>=38 && streak.getOrDefault(c.label(),0)>=2)
        {
            String effect=memory.read(key(c)+"/daño").visits()>=2?" · daño observado":
                memory.read(key(c)+"/curación").visits()>=2?" · curación observada":"";
            options.add(new OnlinePolicy.Choice(new Move("Usar control descubierto"+effect,c,0,0,85),"cast/"+c.label(),s));
            if(s.player()!=null && s.enemy()!=null){
                float dx=s.enemy().x()-s.player().x(),dy=s.enemy().y()-s.player().y();
                float range=(float)Math.hypot(dx,dy);
                if(range>0)options.add(new OnlinePolicy.Choice(new Move("Apuntar control descubierto"+effect,c,
                    dx/range,dy/range,210),"aim/"+c.label(),s));
            }
        }
    }
}
