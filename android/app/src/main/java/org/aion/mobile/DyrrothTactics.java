package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Hero-specific receding-horizon controller. Every decision re-scores feasible actions
 * from current observations and persistent, context-conditioned experience. */
final class DyrrothTactics {
    private final OnlinePolicy.Memory memory;
    CombatPredictor predictor;
    private final CombatSequence sequence=new CombatSequence();
    private final long[] castAt={-60000,-60000,-60000,-60000};
    private final boolean[] dark=new boolean[4],effectSeen=new boolean[4];
    private final int[] streak=new int[4];
    private final Control[] buttons=new Control[4];
    private final int[] sig={-1,-1,-1,-1};
    private record Trial(OnlinePolicy.Choice choice,String key,String transition,long time,int hp,int signature,double distance,int phase){}
    private Trial pending,firstDash;
    private OnlinePolicy.State previousState;
    private long recastUntil,defenseUntil,windupUntil,lastBasic=-10000,lastOffense=-10000;
    private int proof,phase,basicParity,rage=-1,hp=-1,updates,confirmed;
    private int peakEnemy,movesWithoutAttack;private Control enemy,player;private long seen;
    private double vx,vy;private boolean active;
    private String previous="start",verifiedPrevious="start";
    private long verifiedAt,headingAt;private float headingX,headingY;
    private String status="Perfil Dyrroth en espera";
    private final IdentityHashMap<OnlinePolicy.Choice,String> keys=new IdentityHashMap<>();
    DyrrothTactics(OnlinePolicy.Memory memory){this.memory=memory;}
    boolean active(){return active;}
    boolean targetLocked(long now){return active&&(phase==2||firstDash!=null||waiting(now));}
    boolean waiting(long now){
        if(casting(now))return true;
        if(!active||pending==null||phase==2)return false;
        int i=slot(pending.choice.arm());
        return i>0&&(i==3||!effectSeen[i]||now-pending.time<330)&&now-pending.time<(i==3?1000:700);
    }
    boolean casting(long now){return active&&now<windupUntil;}
    String status(){return status;}
    private static int clamp(int v,int min,int max){return Math.max(min,Math.min(max,v));}
    private static boolean near(Control a,Control b,int w){return a!=null&&b!=null&&Math.hypot(a.x()-b.x(),a.y()-b.y())<w*.095;}
    private static boolean cooldownText(List<Control> controls,Control c,int w){
        if(c==null)return false;
        for(Control t:controls)if(t.label().matches("TEXT/[0-9]{1,2}(\\.[0-9])?")&&Math.hypot(c.x()-t.x(),c.y()-t.y())<w*.018)return true;
        return false;
    }
    private void reset(){
        previousState=null;active=false;proof=phase=basicParity=peakEnemy=movesWithoutAttack=0;rage=hp=-1;pending=firstDash=null;recastUntil=defenseUntil=windupUntil=0;
        Arrays.fill(castAt,-60000);Arrays.fill(dark,false);Arrays.fill(effectSeen,false);Arrays.fill(streak,0);Arrays.fill(buttons,null);Arrays.fill(sig,-1);
        enemy=player=null;seen=0;vx=vy=0;lastBasic=lastOffense=-10000;previous=verifiedPrevious="start";verifiedAt=headingAt=0;headingX=headingY=0;keys.clear();
    }
    void observe(List<Control> controls,OnlinePolicy.State s,long now,boolean verifiedHero){
        if(predictor!=null)predictor.frame(controls,s,now);
        if(!inMatch(s.stage())){reset();status="Perfil Dyrroth en espera";return;}
        Control resource=get(controls,"HUD/RAGE_PERCENT"),health=get(controls,"HUD/HP_PERCENT");
        rage=resource==null?-1:clamp(resource.barWidth(),0,100);hp=health==null?-1:health.barWidth();
        int observed=0;
        for(int i=1;i<=3;i++){
            Control slot=get(controls,"HUD/DYRROTH_SLOT/"+i),ready=get(controls,"HUD/DYRROTH_READY/"+i);
            Control explicit=get(controls,"SKILL "+i,"HABILIDAD "+i),pattern=get(controls,"HUD/DYRROTH_SIG/"+i);
            if(slot!=null)observed++;
            boolean available=(ready!=null||explicit!=null&&slot==null)&&!cooldownText(controls,slot!=null?slot:explicit,s.screenWidth());
            buttons[i]=available?(ready!=null?ready:explicit):null;
            sig[i]=pattern==null?-1:pattern.barWidth();
            streak[i]=available?Math.min(4,streak[i]+1):0;
            if(!available&&slot!=null&&now-castAt[i]<40000)dark[i]=true;
        }
        // Prefer selection confirmation; otherwise require repeated visual evidence of the purple arc and rage.
        if(verifiedHero||observed>=2&&rage>=0)proof=Math.min(4,proof+1);else if(!active)proof=0;
        active=active||verifiedHero||proof>=2;
        if(!active){status="Perfil Dyrroth sin confirmar";return;}
        boolean same=previousState!=null&&OnlinePolicy.sameTarget(previousState,s);
        if(same&&now>seen&&now-seen<=1400){
            double dt=(now-seen)/1000.,w=s.screenWidth();
            vx=Math.max(-.20,Math.min(.20,((s.enemy().x()-s.player().x())-(enemy.x()-player.x()))/w/dt));
            vy=Math.max(-.20,Math.min(.20,((s.enemy().y()-s.player().y())-(enemy.y()-player.y()))/w/dt));
            peakEnemy=Math.max(peakEnemy,s.enemy().barWidth());
        }else{vx=vy=0;peakEnemy=s.enemy()==null?0:s.enemy().barWidth();if(enemy!=null){phase=0;firstDash=null;pending=null;defenseUntil=0;previous=verifiedPrevious="start";verifiedAt=headingAt=0;}}
        Control v=get(controls,"TRACK/VELOCITY");if(v!=null&&v.barWidth()>=70&&s.targetId()>0){vx=Math.max(-.20,Math.min(.20,v.x()/1000.));vy=Math.max(-.20,Math.min(.20,v.y()/1000.));}
        enemy=s.enemy();player=s.player();seen=now;previousState=s;
        if(firstDash!=null){
            Trial t=firstDash;long age=now-t.time;
            boolean target=OnlinePolicy.sameTarget(t.choice.before(),s);
            boolean changed=sig[2]>=0&&t.signature>=0&&Integer.bitCount(sig[2]^t.signature)>=2;
            boolean approach=target&&s.distance()>=0&&t.distance-s.distance()>.016;
            if(age>=120&&age<=3000&&target&&streak[2]>0&&(changed||approach)){
                phase=2;recastUntil=t.time+3400;firstDash=null;confirmed++;
            }else if(age>1500||!target){phase=0;firstDash=null;}
        }
        if(phase==2&&now>recastUntil){phase=0;castAt[2]=now-700;dark[2]=false;}
        if(now-lastOffense>3500)previous="start";
        if(now-verifiedAt>3500)verifiedPrevious="start";
        if(pending!=null){
            Trial t=pending;long age=now-t.time;
            if(age>=180&&OnlinePolicy.sameTarget(t.choice.before(),s)&&t.choice.before().enemy().barWidth()>0&&s.enemy().barWidth()>0){
                int damage=t.choice.before().enemy().barWidth()-s.enemy().barWidth();
                int loss=t.hp>=0&&hp>=0?Math.max(0,t.hp-hp):0;
                String arm=t.choice.arm();int slot=slot(arm);
                boolean applied=damage>=2||slot>0&&dark[slot];
                if(slot>0&&applied)effectSeen[slot]=true;
                if(arm.equals("skill2b")&&damage>=2&&age<=1200){defenseUntil=t.time+4000;confirmed++;}
                if(arm.equals("attack")&&damage>=2)basicParity=(basicParity+1)%2;
                if(damage>=2||slot>0&&slot!=3&&dark[slot]&&age>=330||age>=(slot==3?1000:700)){
                    double reward=Math.max(-1,Math.min(1,(damage-loss*.3)/8.0-(slot>0&&damage<2?.35:0)));
                    if(arm.startsWith("move"))reward=Math.max(-1,Math.min(1,(t.distance-s.distance())*10-loss*.025));
                    if(arm.equals("skill2escape"))reward=Math.max(-1,Math.min(1,(s.distance()-t.distance)*12-loss*.025));
                    var old=memory.read(t.key);memory.update(t.key,new OnlinePolicy.Estimate(old.visits()+1,(float)(old.value()+Math.max(.18,1.0/(old.visits()+1))*(reward-old.value()))));
                    // Learn the transition separately, only against a still-matched target.
                    // A visible cooldown confirms execution, not a hit; damage/loss determines value.
                    if(slot>0||arm.equals("attack")){
                        if(applied){
                            verifiedPrevious=arm;verifiedAt=now;
                            var oldStyle=memory.read(t.transition);
                            memory.update(t.transition,new OnlinePolicy.Estimate(oldStyle.visits()+1,
                                (float)(oldStyle.value()+Math.max(.15,1.0/(oldStyle.visits()+1))*(reward-oldStyle.value()))));
                        }
                    }
                    updates++;pending=null;
                }
            }
            if(pending!=null&&age>1300)pending=null;
        }
        status="Dyrroth · ira "+(rage<0?"?":rage+"%")+" · S2 "+(phase==2?"segunda fase":firstDash!=null?"verificando":"normal")+" · combo "+previous+" · aprendizaje "+updates+" · efectos "+confirmed+(predictor==null?"":" · predicción "+predictor.samples());
    }
    private static int slot(String arm){return arm.startsWith("skill1")?1:arm.startsWith("skill2")?2:arm.startsWith("skill3")?3:0;}
    private boolean ready(int i,long now){
        if(buttons[i]==null||streak[i]<1)return false;
        if(i==2&&phase==2)return now<recastUntil&&now-lastOffense>=180;
        if(i==2&&firstDash!=null)return false;
        long age=now-castAt[i];
        // Recover only on actually visible bright state; allow a bounded retry of an unobserved cast.
        return age>=60000||dark[i]&&streak[i]>=2&&age>=(i==3?8000:1800)
            ||!dark[i]&&streak[i]>=2&&age>=(i==3?28000:6000);
    }
    boolean mobilityReady(long now){return active&&!casting(now)&&phase==0&&firstDash==null&&ready(2,now);}
    OnlinePolicy.Choice mobility(OnlinePolicy.State s,long now,float x,float y,String arm,String name){
        if(!mobilityReady(now))return null;Control b=buttons[2];
        return new OnlinePolicy.Choice(new Move(name,new Control("SKILL 2",b.x(),b.y(),b.barWidth()),x,y,140),arm,s);
    }
    private String context(OnlinePolicy.State s,long now){
        int distance=s.distance()<.07?0:s.distance()<.13?1:2;
        int enemyHp=peakEnemy>=8&&s.enemy().barWidth()>0?clamp(3*s.enemy().barWidth()/peakEnemy,0,3):3;
        return "hero/dyrroth/"+distance+"/"+(rage<0?"?":rage>=50?"high":"low")+"/"+enemyHp+"/"+(now<defenseUntil?1:0)+"/"+previous+"/";
    }
    private OnlinePolicy.Choice make(OnlinePolicy.State s,int slot,String arm,String name,double lead,boolean escape){
        Control b=buttons[slot];Control c=new Control("SKILL "+slot,b.x(),b.y(),b.barWidth());
        float x=(float)(s.enemy().x()-s.player().x()+vx*lead*s.screenWidth()),y=(float)(s.enemy().y()-s.player().y()+vy*lead*s.screenWidth());
        if(predictor!=null&&!escape){double[] p=predictor.projection(s,lead);x=(float)(p[0]*s.screenWidth());y=(float)(p[1]*s.screenWidth());}
        float n=(float)Math.hypot(x,y);if(n<1){x=1;y=0;n=1;}
        // S2 second activation has target lock; still aim toward the intended opponent.
        return new OnlinePolicy.Choice(new Move(name,c,escape?-x/n:x/n,escape?-y/n:y/n,slot==2&&arm.equals("skill2b")?150:180),arm,s);
    }
    // Demonstration-inspired priors (not inferred raw touch labels): ranged poke,
    // follow-up after a confirmed hit, basics between skills and coherent strafing.
    private String transition(OnlinePolicy.State s,String arm){
        int band=s.distance()<.075?0:s.distance()<.135?1:2;
        return "hero/dyrroth/style/"+band+"/"+verifiedPrevious+"/"+arm;
    }
    private double style(OnlinePolicy.Choice c,String variant,long now){
        String arm=c.arm();double d=c.before().distance();
        double b=0;
        if(arm.equals("skill1")&&d>=.09&&d<=.16)b+=.42;
        if(arm.equals("skill1")&&verifiedPrevious.equals("skill2b"))b+=.40;
        if(arm.equals("skill3")&&(verifiedPrevious.equals("skill1")||verifiedPrevious.equals("skill2b")))b+=.38;
        if(arm.equals("attack")&&d<.10&&!verifiedPrevious.equals("attack"))b+=.25;
        if(variant.startsWith("flank")){
            b+=.20;
            if(headingAt>0&&now-headingAt<1700)
                b+=.48*(headingX*c.move().dx()+headingY*c.move().dy());
        }
        var e=memory.read(transition(c.before(),arm));
        return b+.55*e.value()*Math.min(1,e.visits()/3.);
    }
    private void add(List<OnlinePolicy.Choice> cs,List<Double> scores,OnlinePolicy.Choice c,String ctx,String variant,double score){
        String k=ctx+c.arm()+"/"+variant;var e=memory.read(k);
        if(predictor!=null&&variant.startsWith("dash")&&e.visits()==0){var old=memory.read(ctx+c.arm()+"/dash");if(old.visits()>0)score+=.65*old.value();}
        keys.put(c,k);cs.add(c);scores.add(score+style(c,variant,seen)+.9*e.value()+.18/Math.sqrt(1+e.visits()));
    }
    OnlinePolicy.Choice choose(OnlinePolicy.Choice fallback,List<Control> controls,OnlinePolicy.State s,long now,CombatTactics generic,CombatNetwork net){
        return choose(fallback,controls,s,now,generic,net,null,null);
    }
    OnlinePolicy.Choice choose(OnlinePolicy.Choice fallback,List<Control> controls,OnlinePolicy.State s,long now,CombatTactics generic,CombatNetwork net,AdaptiveBrain brain,TacticalExperts experts){
        if(!active)return fallback;
        if(s.enemy()==null||s.player()==null||!TargetSafety.mayAttack(controls,s))
            return TargetSafety.skill(fallback)?null:fallback;
        keys.clear();
        if(casting(now))return null;
        if(waiting(now)&&!generic.retreat(now))return null;
        double d=s.distance();
        if(generic.retreat(now)){
            if(ready(2,now)&&phase==0&&d<.15)return make(s,2,"skill2escape","Dyrroth · escape espectral",0,true);
            return fallback!=null&&!TargetSafety.offensive(fallback)?fallback:null;
        }
        List<OnlinePolicy.Choice> cs=new ArrayList<>();List<Double> scores=new ArrayList<>();
        String ctx=context(s,now);boolean empowered=rage>=50,debuff=now<defenseUntil,finish=peakEnemy>=10&&s.enemy().barWidth()>0&&s.enemy().barWidth()<peakEnemy*.58;
        if(predictor!=null)finish=finish||predictor.finish();
        if(ready(2,now)&&phase==2&&d<.16){
            var recast=make(s,2,"skill2b","Dyrroth · golpe fatal (S2½)",predictor==null?.08:predictor.lead(2),false);
            keys.put(recast,ctx+"skill2b/recast");
            return recast; // confirmed short recast window, before expensive model search
        }
        if(ready(2,now)&&phase==0&&d<=.18&&d>=.025)
            for(double lead:(predictor==null?new double[]{.13}:predictor.leads(1)))add(cs,scores,make(s,2,"skill2","Dyrroth · paso espectral",lead,false),ctx,predictor==null?"dash":"dash"+Math.round(lead*20),1.6+(empowered?.55:0)+(d>.08?.35:0)-(debuff?.9:0));
        if(ready(1,now)&&d<=(empowered?.16:.13))
            for(double lead:(predictor==null?new double[]{.08,.22,.05,.15}:predictor.leads(0)))add(cs,scores,make(s,1,"skill1","Dyrroth · ráfaga dirigida",lead,false),ctx,"lead"+(predictor==null?lead:Math.round(lead*20)/20.),1.45+(debuff?.75:0)+(empowered?.35:0)-(phase==2?.6:0));
        if(ready(3,now)&&d<=.125&&(finish||debuff)&&(predictor!=null||Math.hypot(vx,vy)<.19)){
            for(double lead:(predictor==null?new double[]{.25,.45,.20,.35}:predictor.leads(3)))add(cs,scores,make(s,3,"skill3","Dyrroth · golpe abismal predictivo",lead,false),ctx,"lead"+(predictor==null?lead:Math.round(lead*20)/20.),1.15+(finish?1.45:0)+(debuff?.65:0)-(phase==2?.8:0));
        }
        Control atk=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
        if(atk!=null&&d<=Math.min(.135,TargetSafety.basicReach(controls,s))&&generic.timing.ready("attack",now)&&now-lastBasic>=230)
            add(cs,scores,new OnlinePolicy.Choice(new Move("Dyrroth · ataque básico",atk,0,0,75),"attack",s),ctx,"basic",1.15+(basicParity==1?.48:0)+(debuff?.30:0)+(!ready(1,now)&&!ready(2,now)&&!ready(3,now)?.65:0));
        Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");
        if(stick!=null&&d>.065){
            float dx=(s.enemy().x()-s.player().x()),dy=(s.enemy().y()-s.player().y()),n=(float)Math.hypot(dx,dy);
            if(n>=1)add(cs,scores,new OnlinePolicy.Choice(new Move("Dyrroth · cerrar distancia",stick,dx/n,dy/n,320),"move320",s),ctx,"approach",d>.14?1.65:.32);
        }
        if(stick!=null&&d>.035&&d<.14){
            double[] p=predictor==null?new double[]{(s.enemy().x()-s.player().x())/(double)s.screenWidth(),(s.enemy().y()-s.player().y())/(double)s.screenWidth()}:predictor.projection(s,.30);double n=Math.hypot(p[0],p[1]);
            if(n>.005){
                // Reposition rather than idle during cooldowns, and maintain range
                // instead of walking straight into a moving opponent.
                float dx=(float)(p[0]/n),dy=(float)(p[1]/n);
                for(int side:new int[]{-1,1})for(int angle:new int[]{35,65,95}){
                    float cos=(float)Math.cos(Math.toRadians(angle)),sin=(float)Math.sin(Math.toRadians(angle));
                    float x=dx*cos-dy*side*sin,y=dy*cos+dx*side*sin;
                    add(cs,scores,new OnlinePolicy.Choice(new Move("Dyrroth · flanqueo táctico",stick,x,y,320),"move320",s),ctx,"flank"+side+"/"+angle,d<.07?.42:.18);
                }
                if(predictor!=null&&predictor.pressure()>.30)add(cs,scores,new OnlinePolicy.Choice(new Move("Dyrroth · retirada táctica",stick,-dx,-dy,380),"move320",s),ctx,"reset",.15+predictor.pressure());
            }
        }
        for(int i=cs.size()-1;i>=0;i--)if(cs.get(i).arm().startsWith("move")&&!walkable(cs.get(i),controls)){cs.remove(i);scores.remove(i);}
        if(predictor!=null&&!cs.isEmpty()){
            // Cheap robust geometry screens all 40 aim proposals per skill.
            // Only four per action reach expensive world-model/sequence inference.
            final List<OnlinePolicy.Choice> all=cs;final List<Double> priors=scores;
            List<Integer> ids=new ArrayList<>();for(int i=0;i<all.size();i++)ids.add(i);
            double[] geometry=new double[all.size()];for(int i=0;i<geometry.length;i++)geometry[i]=predictor.geometry(all.get(i));
            ids.sort((i,j)->Double.compare(priors.get(j)+2*geometry[j],priors.get(i)+2*geometry[i]));
            int[] count=new int[6];cs=new ArrayList<>();scores=new ArrayList<>();
            for(int i:ids){var c=all.get(i);int a=CombatPredictor.action(c.arm());int k=a<0?5:a;
                if((a==0||a==1||a==3)&&geometry[i]<.32)continue;
                if(a<0&&!walkable(c,controls))continue;
                if(count[k]++>=(k==5?8:4))continue;
                cs.add(c);scores.add(priors.get(i));}
        }
        if(cs.isEmpty())return fallback!=null&&!TargetSafety.offensive(fallback)?fallback:null;
        // Prevent an untrained predictive scorer from orbiting a melee opponent
        // indefinitely. Preserve confirmed recast/timing and all safety gates.
        if(phase!=2&&d<.105&&movesWithoutAttack>=3&&now-lastOffense>=1250)
            for(var candidate:cs)if(candidate.arm().equals("attack"))return candidate;
        int best=0;double value=-Double.MAX_VALUE;
        double[] planning=brain==null?new double[cs.size()]:brain.tacticalBonuses(cs);
        int availability=(ready(1,now)?1:0)|(ready(2,now)&&phase==0?2:0)|(ready(2,now)&&phase==2?4:0)|(ready(3,now)?8:0)|(atk!=null&&generic.timing.ready("attack",now)?16:0);
        double[] combos=predictor==null?new double[cs.size()]:sequence.rank(cs,predictor,debuff,phase==2,availability);

        for(int i=0;i<cs.size();i++){int a=CombatPredictor.action(cs.get(i).arm());if(predictor!=null&&(a==0||a==1||a==3)&&predictor.geometry(cs.get(i))<.32)continue;double v=scores.get(i)+.24*net.predict(cs.get(i))+planning[i]+combos[i]+(predictor==null?0:predictor.bonus(cs.get(i),debuff,phase==2,ready(1,now),ready(3,now)))+(experts==null?0:.24*experts.predict(cs.get(i)));if(v>value){best=i;value=v;}}
        return value==-Double.MAX_VALUE?(fallback!=null&&!TargetSafety.offensive(fallback)?fallback:null):cs.get(best);
    }
    OnlinePolicy.Choice verificationMovement(List<Control> controls,OnlinePolicy.State s,long now){
        if(casting(now)||s.enemy()==null||s.player()==null)return null;
        Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");
        if(stick==null)return null;
        float x=s.enemy().x()-s.player().x(),y=s.enemy().y()-s.player().y(),n=(float)Math.hypot(x,y);
        if(n<1)return null;
        x/=n;y/=n;
        // Advance only when outside melee; otherwise move laterally while awaiting evidence.
        float[][] dirs=s.distance()>.12?new float[][]{{x,y},{(x-y)*.707f,(x+y)*.707f},{(x+y)*.707f,(y-x)*.707f}}:
            new float[][]{{-y,x},{y,-x}};
        OnlinePolicy.Choice best=null;double value=-Double.MAX_VALUE;
        for(float[] dir:dirs){
            var c=new OnlinePolicy.Choice(new Move("Dyrroth · reposicionar mientras verifica",stick,dir[0],dir[1],320),"move320",s);
            if(!walkable(c,controls))continue;
            double score=headingAt>0&&now-headingAt<1700?headingX*dir[0]+headingY*dir[1]:0;
            if(score>value){best=c;value=score;}
        }
        return best;
    }
    private boolean walkable(OnlinePolicy.Choice c,List<Control> controls){
        Control best=null;double align=-2;
        for(Control p:controls)if(p.label().startsWith("PATH/")){double a=(p.x()*c.move().dx()+p.y()*c.move().dy())/1000.;if(a>align){align=a;best=p;}}
        return best==null||best.barWidth()>=-25;
    }
    void completed(OnlinePolicy.Choice c,long now){
        if(!active||c.before().player()==null)return;
        // A mobility cast has a real shared S2 cooldown even without an enemy.
        if(c.arm().equals("skill2dodge")||c.arm().equals("skill2travel")){
            if(predictor!=null)predictor.committed(c,now);castAt[2]=now;dark[2]=false;effectSeen[2]=false;streak[2]=0;phase=0;firstDash=null;recastUntil=0;lastOffense=now;previous=c.arm();pending=null;return;
        }
        if(c.before().enemy()==null)return;
        if(predictor!=null)predictor.committed(c,now);
        int i=slot(c.arm());if(i==0&&!c.arm().equals("attack")&&!c.arm().startsWith("move"))return;
        if(i>0||c.arm().equals("attack"))movesWithoutAttack=0;else movesWithoutAttack=Math.min(10,movesWithoutAttack+1);
        String k=keys.get(c);if(k==null)k=context(c.before(),now)+c.arm()+"/other";
        Trial t=new Trial(c,k,transition(c.before(),c.arm()),now,hp,i>0?sig[i]:-1,c.before().distance(),phase);
        boolean movement=i==0&&!c.arm().equals("attack");
        if(movement){
            headingX=c.move().dx();headingY=c.move().dy();headingAt=now;
            if(pending!=null&&(slot(pending.choice.arm())>0||pending.choice.arm().equals("attack")))return;
        }
        pending=t;
        if(i>0){
            castAt[i]=now;dark[i]=false;effectSeen[i]=false;streak[i]=0;lastOffense=now;previous=c.arm();
            if(c.arm().equals("skill2")){firstDash=t;phase=0;}
            else if(i==2){phase=0;firstDash=null;recastUntil=0;}
            if(i==3)windupUntil=now+610;
        }else if(c.arm().equals("attack")){lastBasic=lastOffense=now;previous="attack";}
    }
}
