package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Tactics grounded in observed health, distances, group pressure and executed action outcomes. */
final class CombatTactics {
    private final OnlinePolicy.Memory memory;
    private int peakHealth,lastHealth=-1,hostiles,allies;
    private long pressureUntil,lastAttack=-10000;
    private String lastOffense="",chainPrefix="";private Control lastEnemy;
    private Control locked;
    private final Map<String,Long> used=new HashMap<>();
    CombatTactics(OnlinePolicy.Memory memory){this.memory=memory;}
    private double dist(Control a,Control b,int w){return Math.hypot(a.x()-b.x(),a.y()-b.y())/w;}
    private boolean hero(Control c){return c.label().matches("ENEMY|ENEMIGO|ENEMY HERO|HEROE ENEMIGO");}
    void track(List<Control> controls,int width,long now){
        if(!inMatch(stage(controls))){peakHealth=0;lastHealth=-1;locked=null;pressureUntil=0;used.clear();lastOffense="";lastEnemy=null;chainPrefix="";return;}
        Control player=get(controls,"PLAYER","JUGADOR");if(player==null)return;
        int hp=player.barWidth();if(hp>0){
            peakHealth=Math.max(peakHealth,hp);
            if(lastHealth>0&&lastHealth-hp>=3)pressureUntil=now+1800;
            lastHealth=hp;
        }
        hostiles=allies=0;
        for(Control c:controls){
            if(hero(c)&&TargetSafety.visibleHostile(c,controls,width)&&dist(c,player,width)<.22)hostiles++;
            if(!c.label().startsWith("MAP_")&&TargetSafety.ally(c.label())&&!TargetSafety.turret(c.label())&&dist(c,player,width)<.18)allies++;
        }
        Control best=null;double value=-Double.MAX_VALUE;
        for(Control c:controls)if(hero(c)&&TargetSafety.visibleHostile(c,controls,width)){
            double d=dist(player,c,width);double score=1.6-5*d;
            if(c.barWidth()>0&&c.barWidth()<15&&d<.16)score+=.20;
            if(locked!=null&&dist(locked,c,width)<.045)score+=.26;
            if(score>value){value=score;best=c;}
        }
        locked=best;
        if(best!=null){controls.remove(best);controls.add(0,best);}
    }
    boolean threatened(long now){return now<pressureUntil||hostiles>=2&&hostiles>allies+1;}
    boolean retreat(long now){return peakHealth>=16&&lastHealth>0&&(lastHealth<.30*peakHealth || (threatened(now)&&lastHealth<.54*peakHealth));}
    private float range(String arm,float fallback){
        var e=memory.read("tactics/range/"+arm);return e.visits()<3?fallback:Math.min(.20f,Math.max(.045f,.04f+e.value()));
    }
    boolean inRange(String arm,OnlinePolicy.State s,float fallback){return s.distance()<0||s.distance()<=range(arm,fallback);}
    private String cooldownKey(String arm){return arm.startsWith("aim/")||arm.startsWith("cast/")?"icon/"+arm.substring(arm.indexOf('/')+1):arm;}
    boolean ready(String arm,long now){return now-used.getOrDefault(cooldownKey(arm),-10000L)>=(arm.equals("attack")?180:750);}
    private boolean offensive(String a){return a.equals("attack")||a.startsWith("skill")||a.startsWith("aim/")||a.startsWith("cast/");}
    private boolean sameOpponent(Control a,Control b,int width){return a!=null&&b!=null&&dist(a,b,width)<.065;}
    private String chain(OnlinePolicy.Choice c,long now){
        return !lastOffense.isEmpty()&&now-lastAttack<=2500&&sameOpponent(lastEnemy,c.before().enemy(),c.before().screenWidth())?
            "tactics/chain/"+lastOffense+"/"+c.arm():"";
    }
    void addMovement(List<OnlinePolicy.Choice> options,List<Control> controls,OnlinePolicy.State s,long now){
        if(s.enemy()==null||s.player()==null||s.distance()<.01||s.distance()>.23&&!retreat(now))return;
        Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");if(stick==null)return;
        float x=s.enemy().x()-s.player().x(),y=s.enemy().y()-s.player().y(),len=(float)Math.hypot(x,y);
        if(len<1)return;x/=len;y/=len;
        if(retreat(now)){
            options.clear();options.add(new OnlinePolicy.Choice(new Move("Retirada táctica",stick,-x,-y,510),"moveBack",s));return;
        }
        if(threatened(now)||s.distance()<.065){
            options.add(new OnlinePolicy.Choice(new Move("Reposicionar flanco izquierdo",stick,-y,x,320),"moveKiteL",s));
            options.add(new OnlinePolicy.Choice(new Move("Reposicionar flanco derecho",stick,y,-x,320),"moveKiteR",s));
            if(threatened(now))options.add(new OnlinePolicy.Choice(new Move("Mantener distancia",stick,-x,-y,320),"moveBack",s));
        }
    }
    double bonus(OnlinePolicy.Choice c,long now){
        if(c.before().enemy()==null)return 0;
        String a=c.arm();double d=c.before().distance();
        if(a.equals("moveBack"))return retreat(now)?2.0:threatened(now)?.35:-.15;
        if(a.startsWith("moveKite"))return threatened(now)?.25:-.10;
        double chain=0;String key=chain(c,now);if(!key.isEmpty()){var e=memory.read(key);if(e.visits()>=2)chain=.25*e.value();}
        if(a.equals("attack"))return (d>=0&&d<range("attack",.11f)?.15:0)+chain;
        if(a.startsWith("skill")||a.startsWith("aim")||a.startsWith("cast")){
            return (c.before().enemy().barWidth()>0&&c.before().enemy().barWidth()<15?.12:0)+(threatened(now)?-.06:0)+chain;
        }
        return a.startsWith("move")?(d>range("attack",.14f)?.18:d<range("attack",.11f)?-.12:0):0;
    }
    void completed(OnlinePolicy.Choice c,long now){
        chainPrefix="";
        if(offensive(c.arm())){
            chainPrefix=chain(c,now);used.put(cooldownKey(c.arm()),now);
            lastAttack=now;lastOffense=c.arm();lastEnemy=c.before().enemy();
        }
    }
    void outcome(OnlinePolicy.Choice c,OnlinePolicy.State after){
        if(c.before().enemy()==null||after.enemy()==null||c.before().distance()<0)return;
        String a=c.arm();if(a.startsWith("move")||c.before().enemy().barWidth()<=0||after.enemy().barWidth()<=0)return;
        int damage=c.before().enemy().barWidth()-after.enemy().barWidth();
        if(!chainPrefix.isEmpty()){
            int loss=c.before().player()!=null&&after.player()!=null&&c.before().player().barWidth()>0&&after.player().barWidth()>0?
                Math.max(0,c.before().player().barWidth()-after.player().barWidth()):0;
            float reward=Math.max(-1,Math.min(1,(damage-loss)/8f));var old=memory.read(chainPrefix);
            memory.update(chainPrefix,new OnlinePolicy.Estimate(old.visits()+1,old.value()+.18f*(reward-old.value())));
            chainPrefix="";
        }
        // Positive evidence only; do not infer a range from a missed or off-screen target.
        if(damage>=2&&c.before().distance()<=.23){
            String k="tactics/range/"+a;var old=memory.read(k);
            float v=(float)c.before().distance();
            memory.update(k,new OnlinePolicy.Estimate(old.visits()+1,Math.max(old.value(),v)));
        }
    }
}
