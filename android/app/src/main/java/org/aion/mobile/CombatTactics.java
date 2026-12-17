package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Tactics grounded in observed health, distances, group pressure and executed action outcomes. */
final class CombatTactics {
    private final OnlinePolicy.Memory memory;
    final CombatTiming timing;
    private int peakHealth,lastHealth=-1,hostiles,allies;
    private long pressureUntil,lastAttack=-10000;
    private boolean measured,withdrawing;
    private int confirmedHp=-1,lowFrames;
    private long hpAt=-1;
    private String lastOffense="",chainPrefix="";private Control lastEnemy;
    private Control locked;private OnlinePolicy.State lastTargetState;
    private final Map<String,Long> used=new HashMap<>();
    CombatTactics(OnlinePolicy.Memory memory){this.memory=memory;timing=new CombatTiming(memory);}
    private double dist(Control a,Control b,int w){return Math.hypot(a.x()-b.x(),a.y()-b.y())/w;}
    static boolean hero(Control c){return c.label().matches("ENEMY|ENEMIGO|ENEMY HERO|HEROE ENEMIGO|HÉROE ENEMIGO");}
    private static void countOnce(List<Control> team,Control c,int width){
        for(Control seen:team)if(TargetSafety.near(seen,c,width))return;
        team.add(c);
    }
    private boolean outnumbered(){return hostiles>allies+1;}
    void track(List<Control> controls,int width,long now){
        if(!inMatch(stage(controls))){
            withdrawing=false;hpAt=-1;hostiles=allies=0;peakHealth=0;lastHealth=-1;locked=null;
            pressureUntil=0;measured=false;confirmedHp=-1;lowFrames=0;lastAttack=-10000;
            used.clear();lastOffense="";lastEnemy=null;lastTargetState=null;chainPrefix="";return;
        }
        Control health=get(controls,"HUD/HP_PERCENT"),unknown=get(controls,"HUD/HP_UNKNOWN");
        Control player=get(controls,"PLAYER","JUGADOR");
        List<Control> foes=new ArrayList<>(),support=new ArrayList<>();
        if(player!=null)for(Control c:controls){
            if(hero(c)&&TargetSafety.visibleHostile(c,controls,width)&&dist(c,player,width)<.22)
                countOnce(foes,c,width);
            if((c.label().matches("ALLY HERO|HEROE ALIADO")||c.label().equals("ALLY")&&c.barWidth()>12)
                    &&dist(c,player,width)<.18)countOnce(support,c,width);
        }
        hostiles=foes.size();allies=support.size();
        boolean recent=hpAt>=0&&now>=hpAt&&now-hpAt<=1500;
        measured=health!=null||unknown!=null||recent;
        if(measured){
            int hp=health==null||player==null?-1:health.barWidth();
            if(!recent){confirmedHp=-1;lowFrames=0;withdrawing=false;}
            if(hp>=0&&hp<=100&&now>hpAt){
                if(confirmedHp-hp>=7)pressureUntil=now+1500;
                confirmedHp=hp;hpAt=now;
                boolean critical=hp<=22||hp<=30&&threatened(now)||hp<=45&&outnumbered();
                lowFrames=critical?Math.min(2,lowFrames+1):0;
                // Keep an established retreat through a small heal or a brief
                // missing HP reading. Fresh healthy evidence ends it immediately.
                withdrawing=lowFrames>=2||withdrawing&&(hp<35||outnumbered()&&hp<50);
            }else if(hp<0||hp>100)lowFrames=0;
            // Raw filled-pixel width is not a health percentage.
            peakHealth=0;lastHealth=-1;
        }else if(player!=null){
            int hp=player.barWidth();if(hp>0){peakHealth=Math.max(peakHealth,hp);if(lastHealth>0&&lastHealth-hp>=3)pressureUntil=now+1800;lastHealth=hp;}
        }
        if(player==null){hostiles=allies=0;locked=null;return;}
        Control best=null;double value=-Double.MAX_VALUE;
        for(Control c:controls)if(hero(c)&&TargetSafety.visibleHostile(c,controls,width)){
            double d=dist(player,c,width);double score=1.6-5*d;
            if(c.barWidth()>0&&c.barWidth()<15&&d<.16)score+=.20;
            for(Control signal:controls)if(signal.label().equals("LEARNED/HOSTILE_APPEARANCE")&&signal.barWidth()>=90&&dist(signal,c,width)<.012){score+=.10;break;}
            if(locked!=null&&dist(locked,c,width)<.045)score+=.26;
            if(score>value){value=score;best=c;}
        }
        locked=best;
        if(best!=null){controls.remove(best);controls.add(0,best);}
    }
    boolean threatened(long now){return now<pressureUntil||outnumbered();}
    boolean retreat(long now){
        if(measured)return withdrawing&&now>=hpAt&&now-hpAt<=1500;
        return peakHealth>=16&&lastHealth>0&&(lastHealth<.30*peakHealth || (threatened(now)&&lastHealth<.54*peakHealth));
    }
    boolean defensive(long now){return retreat(now)||measured&&lowFrames>0&&now>=hpAt&&now-hpAt<=1500;}
    private float range(String arm,float fallback){
        var e=memory.read("tactics/range/"+arm);return e.visits()<3?fallback:Math.min(.20f,Math.max(.045f,.04f+e.value()));
    }
    boolean inRange(String arm,OnlinePolicy.State s,float fallback){return s.distance()<0||s.distance()<=range(arm,fallback);}
    private String cooldownKey(String arm){return arm.startsWith("aim/")||arm.startsWith("cast/")?"icon/"+arm.substring(arm.indexOf('/')+1):arm;}
    boolean ready(String arm,long now){return timing.ready(arm,now)&&now-used.getOrDefault(cooldownKey(arm),-10000L)>=(arm.equals("attack")?180:750);}
    private boolean offensive(String a){return a.equals("attack")||a.startsWith("skill")||a.startsWith("aim/")||a.startsWith("cast/");}
    private boolean sameOpponent(Control a,Control b,int width){return a!=null&&b!=null&&dist(a,b,width)<.065;}
    private String chain(OnlinePolicy.Choice c,long now){
        return !lastOffense.isEmpty()&&now-lastAttack<=2500&&lastTargetState!=null&&OnlinePolicy.sameTarget(lastTargetState,c.before())?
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
        if((threatened(now)&&confirmedHp<0||threatened(now)&&confirmedHp<50)||s.distance()<.065){
            options.add(new OnlinePolicy.Choice(new Move("Reposicionar flanco izquierdo",stick,-y,x,320),"moveKiteL",s));
            options.add(new OnlinePolicy.Choice(new Move("Reposicionar flanco derecho",stick,y,-x,320),"moveKiteR",s));
            if(threatened(now)&&(!measured||confirmedHp>=0&&confirmedHp<45))options.add(new OnlinePolicy.Choice(new Move("Mantener distancia",stick,-x,-y,320),"moveBack",s));
        }
    }
    double bonus(OnlinePolicy.Choice c,long now){
        if(c.before().enemy()==null)return 0;
        String a=c.arm();double d=c.before().distance();
        if(a.equals("moveBack"))return retreat(now)?2.0:-.65;
        if(a.startsWith("moveKite"))return threatened(now)?.05:-.30;
        double chain=0;String key=chain(c,now);if(!key.isEmpty()){var e=memory.read(key);if(e.visits()>=2)chain=.25*e.value();}
        if(a.equals("attack"))return (d>=0&&d<range("attack",.16f)?.65:.15)+chain;
        if(a.startsWith("skill")||a.startsWith("aim")||a.startsWith("cast")){
            return (c.before().enemy().barWidth()>0&&c.before().enemy().barWidth()<15?.12:0)+.25+chain;
        }
        return a.startsWith("move")?(d>range("attack",.14f)?.18:d<range("attack",.11f)?-.12:0):0;
    }
    OnlinePolicy.Choice openingAttack(List<Control> controls,OnlinePolicy.State state,long now){
        if(state.enemy()==null||state.player()==null||now-lastAttack<1100||retreat(now)
                ||state.distance()>TargetSafety.basicReach(controls,state)||!ready("attack",now)
                ||!TargetSafety.visibleHostile(state.enemy(),controls,state.screenWidth()))return null;
        Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
        return attack==null?null:new OnlinePolicy.Choice(new Move("Atacar al entrar en alcance",attack,0,0,80),"attack",state);
    }
    OnlinePolicy.Choice engage(OnlinePolicy.Choice preferred,List<Control> controls,OnlinePolicy.State s,long now){
        if(s.enemy()==null||s.player()==null||retreat(now))return preferred;
        Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
        Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");
        double reach=TargetSafety.basicReach(controls,s);
        if(preferred!=null&&TargetSafety.offensive(preferred)&&ready(preferred.arm(),now)
                &&(TargetSafety.skill(preferred)||s.distance()<=reach))return timing.aim(preferred);
        if(attack!=null&&s.distance()<=reach&&ready("attack",now))
            return new OnlinePolicy.Choice(new Move("Iniciar ataque",attack,0,0,80),"attack",s);
        if(stick!=null&&s.distance()>reach){
            float dx=s.enemy().x()-s.player().x(),dy=s.enemy().y()-s.player().y();
            Control v=get(controls,"TRACK/VELOCITY");
            if(s.targetId()>0&&v!=null&&v.barWidth()>=70){
                float lead=Math.min(.22f,(float)(s.distance()*.9));
                float vx=v.x()*s.screenWidth()/1000f,vy=v.y()*s.screenWidth()/1000f;
                // Cap predicted correction to one third of measured target distance.
                float limit=(float)Math.hypot(dx,dy)/3;
                float correction=(float)Math.hypot(vx*lead,vy*lead);
                float scale=correction>limit?limit/correction:1;
                dx+=vx*lead*scale;dy+=vy*lead*scale;
            }
            float len=(float)Math.hypot(dx,dy);
            if(len>1)return new OnlinePolicy.Choice(new Move("Perseguir rival visible",stick,dx/len,dy/len,510),"move510",s);
        }
        if(stick!=null&&s.distance()>.01&&s.distance()<=.16){
            float x=s.enemy().x()-s.player().x(),y=s.enemy().y()-s.player().y(),len=(float)Math.hypot(x,y);
            int side=((int)(now/1500)%2==0)?1:-1;
            return new OnlinePolicy.Choice(new Move("Flanquear durante recarga",stick,-side*y/len,side*x/len,320),"moveKite"+(side==1?"L":"R"),s);
        }
        return null;
    }
    void completed(OnlinePolicy.Choice c,long now){
        chainPrefix="";timing.completed(c,now);
        if(offensive(c.arm())){
            chainPrefix=chain(c,now);used.put(cooldownKey(c.arm()),now);
            lastAttack=now;lastOffense=c.arm();lastEnemy=c.before().enemy();lastTargetState=c.before();
        }
    }
    void outcome(OnlinePolicy.Choice c,OnlinePolicy.State after){
        if(!OnlinePolicy.sameTarget(c.before(),after)||c.before().distance()<0)return;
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
