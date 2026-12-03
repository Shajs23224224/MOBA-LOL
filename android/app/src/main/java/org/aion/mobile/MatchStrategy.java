package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

final class MatchStrategy {
    enum Goal { COMBATIR, ROTAR, REPLEGARSE, FARMEAR, DEFENDER, ASEDIAR, DRAGON, BARON }
    private Control landmark(Goal g,List<Control> signals){
        switch(g){
            case FARMEAR:return get(signals,"ENEMY MINION","SUBDITO ENEMIGO","MINION ENEMIGO","ENEMY CANNON MINION");
            case DEFENDER:return get(signals,"ALLY TOWER UNDER ATTACK","TORRE ALIADA BAJO ATAQUE","DEFEND TURRET","DEFEND BASE","BASE UNDER ATTACK");
            case ASEDIAR:return get(signals,"ENEMY TURRET","ENEMY TOWER","TORRE ENEMIGA","ENEMY NEXUS","NEXO ENEMIGO");
            case DRAGON:return get(signals,"DRAGON","DRAKE","DRAGON ANCIANO","ELDER DRAGON","TURTLE","TORTUGA");
            case BARON:return get(signals,"BARON NASHOR","BARON","HERALDO","RIFT HERALD","LORD");
            default:return null;
        }
    }
    private Control startLandmark;
    private String mapContext="";
    private final OnlinePolicy.Memory memory;
    private final Map<String,Integer> matchVisits=new HashMap<>();
    private Goal active,previous;
    private String key;
    private OnlinePolicy.State start;
    private long matchStart=-1,began;
    private int steps,lastHealth=-1,peakHealth;
    private long pressureUntil;
    private boolean credited;
    MatchStrategy(OnlinePolicy.Memory memory){this.memory=memory;}
    String label(){return active==null?"":active.toString().toLowerCase(Locale.ROOT);}
    private void learn(String k,double target,double rate){
        var old=memory.read(k);
        memory.update(k,new OnlinePolicy.Estimate(Math.min(1000000,old.visits()+1),
            (float)(old.value()+rate*(target-old.value()))));
    }
    private void clearOption(){active=null;steps=0;credited=false;}
    private void endMatch(){lastHealth=-1;peakHealth=0;pressureUntil=0;clearOption();previous=null;matchVisits.clear();matchStart=-1;}
    void boundary(List<Control> controls,OnlinePolicy.State s,long now){
        if(inMatch(s.stage())){if(matchStart<0)matchStart=now;return;}
        boolean won=get(controls,"VICTORY","VICTORIA")!=null,lost=get(controls,"DEFEAT","DERROTA")!=null;
        if(won!=lost&&LobbyPolicy.strongMenu(controls)){
            for(var entry:matchVisits.entrySet()){
                double weight=Math.min(.35,.13+.04*Math.log1p(entry.getValue()));
                learn(entry.getKey(),won?1:-1,weight);
            }
            endMatch();
        }else if(s.stage()>0)endMatch();
    }
    private static Control stick(List<Control> c){return get(c,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");}
    private List<Goal> possible(List<Control> c,OnlinePolicy.State s){
        List<Goal> goals=new ArrayList<>();
        if(s.enemy()!=null)goals.add(Goal.COMBATIR);
        if(stick(c)!=null && s.player()!=null){
            if(s.objective()!=null && distance(s,s.objective())>.012)goals.add(Goal.ROTAR);
            if(s.enemy()!=null && distance(s,s.enemy())>.005)goals.add(Goal.REPLEGARSE);
            for(Goal g:Goal.values())if(landmark(g,c)!=null)goals.add(g);
        }
        return goals;
    }
    private double distance(OnlinePolicy.State s,Control c){
        return Math.hypot(s.player().x()-c.x(),s.player().y()-c.y())/s.screenWidth();
    }
    private String context(OnlinePolicy.State s,long now){
        long phase=Math.min(2,(now-matchStart)/300000);
        return "macro/"+phase+"/"+s.context()+mapContext+"/"+(s.objective()!=null)+"/"+(previous==null?"inicio":previous);
    }
    private double progress(OnlinePolicy.State end,List<Control> controls){
        double r=0;
        if(start.screenWidth()!=end.screenWidth() || end.player()==null||start.player()==null)return 0;
        int hp=start.player().barWidth(), next=end.player().barWidth();
        if(hp>0 && next>0)r+=Math.min(0,(next-hp)/10.);
        Control a=startLandmark!=null?startLandmark:active==Goal.ROTAR?start.objective():start.enemy();
        Control b=startLandmark!=null?landmark(active,controls):active==Goal.ROTAR?end.objective():end.enemy();
        if(a!=null && b!=null && Math.hypot(b.x()-a.x(),b.y()-a.y())<end.screenWidth()*.24){
            double change=distance(start,a)-distance(end,b);
            if(active==Goal.REPLEGARSE)r-=change*5;
            if(active==Goal.ROTAR || startLandmark!=null)r+=change*5;
            if(active==Goal.COMBATIR && a.barWidth()>0 && b.barWidth()>0)r+=(a.barWidth()-b.barWidth())/10.;
        }
        return Math.max(-1,Math.min(1,r));
    }
    OnlinePolicy.Choice choose(OnlinePolicy.Choice micro,List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage()))return micro;
        if(micro!=null && micro.arm().equals("fixed")){clearOption();return micro;}
        List<Goal> goals=possible(controls,s);
        Goal requested=null;
        for(Goal goal:Goal.values())if(get(controls,"MISSION/"+goal)!=null){requested=goal;break;}
        Control measured=get(controls,"HUD/HP_PERCENT"),unknown=get(controls,"HUD/HP_UNKNOWN");
        int hp=measured!=null?measured.barWidth():unknown!=null?-1:s.player()==null?-1:s.player().barWidth();
        int hostiles=0;
        for(Control c:controls)if(c.label().equals("ENEMY"))hostiles++;
        if(hostiles>=2 && hp>0 && lastHealth>=hp+4&&(measured==null||hp<=30))pressureUntil=now+1400;
        if(hp>0)peakHealth=Math.max(peakHealth,hp);
        if(peakHealth>=16 && hp>0 && (measured!=null?hp<=22:hp<=.30*peakHealth) && hostiles>0)pressureUntil=now+2500;
        if(measured!=null&&hp>35){pressureUntil=0;goals.remove(Goal.REPLEGARSE);}
        lastHealth=hp;
        if(now<pressureUntil && goals.contains(Goal.REPLEGARSE))requested=Goal.REPLEGARSE;
        if(requested!=null){
            Goal pursue=goals.contains(requested)?requested:
                (requested==Goal.ASEDIAR && goals.contains(Goal.ROTAR)?Goal.ROTAR:null);
            if(pursue!=null)goals.retainAll(java.util.Collections.singleton(pursue));
        }
        StringBuilder markers=new StringBuilder();
        for(Goal g:goals)if(landmark(g,controls)!=null)markers.append('-').append(g.ordinal());
        int enemies=0;
        for(Control c:controls)if(c.label().equals("ENEMY"))enemies++;
        mapContext=markers.toString()+(enemies>1?"/grupo":"")+(requested==null?"":"/"+requested);
        if(active!=null && (steps>=5 || now-began>=6500 || !goals.contains(active))){
            if(steps>0){
                previous=active;
                double next=Double.NEGATIVE_INFINITY;
                for(Goal g:goals)next=Math.max(next,memory.read(context(s,now)+"/"+g).value());
                learn(key,progress(s,controls)+.75*(goals.isEmpty()?0:next),.24);
            }
            clearOption();
        }
        if(goals.isEmpty())return micro;
        if(active==null){
            String ctx=context(s,now);
            long total=0;
            for(Goal g:goals)total+=memory.read(ctx+"/"+g).visits();
            double highest=Double.NEGATIVE_INFINITY;
            for(Goal g:goals){
                var q=memory.read(ctx+"/"+g);
                double score=q.value()+.55*Math.sqrt(Math.log(total+2)/(1.+q.visits()));
                if(score>highest){highest=score;active=g;}
            }
            key=ctx+"/"+active;began=now;start=s;startLandmark=landmark(active,controls);
        }
        if(active==Goal.COMBATIR)return micro;
        Control poi=landmark(active,controls);
        Control target=poi!=null?poi:active==Goal.ROTAR?s.objective():s.enemy();
        if(poi!=null && distance(s,poi)<.09){
            Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
            if(attack!=null && TargetSafety.mayAttack(controls,s) && (active!=Goal.DEFENDER || s.enemy()!=null))
                return new OnlinePolicy.Choice(new Move("Ataque · "+label(),attack,0,0,85),"macro/"+active,s);
            return micro;
        }
        float dx=target.x()-s.player().x(),dy=target.y()-s.player().y();
        float length=(float)Math.hypot(dx,dy);
        if(length<1)return micro;
        float scale=(active==Goal.REPLEGARSE?-1:1)/length;
        return new OnlinePolicy.Choice(new Move(active==Goal.REPLEGARSE?"Replegarse":"Avanzar · "+label(),
            stick(controls),dx*scale,dy*scale,410),"macro/"+active,s);
    }
    void completed(OnlinePolicy.Choice c){
        if(active==null || !inMatch(c.before().stage()) || c.arm().equals("fixed"))return;
        if(!c.arm().equals("macro/"+active)&&!(active==Goal.COMBATIR&&c.before().enemy()!=null&&(TargetSafety.offensive(c)||c.arm().startsWith("move"))))return;
        steps++;
        if(!credited){matchVisits.merge(key,1,Integer::sum);credited=true;}
    }
}
