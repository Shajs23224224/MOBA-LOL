package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Contextual bandit. Only completed gestures with a comparable later observation get credit. */
final class OnlinePolicy {
    record Estimate(int visits,float value) {}
    interface Memory {
        Estimate read(String key);
        void update(String key, Estimate estimate);
    }
    record State(int stage, Control player, Control enemy, Control objective, int screenWidth, Control map, int targetId, int kills, Control structure) {
        State(int stage,Control player,Control enemy,Control objective,int screenWidth){this(stage,player,enemy,objective,screenWidth,null,0,-1,null);}
        State tracked(int id){return new State(stage,player,enemy,objective,screenWidth,map,id,kills,structure);}
        private static Control subject(List<Control> controls,String a,String b) {
            for(Control c:controls)if(c.barWidth()>0 && (a.equals(c.label())||b.equals(c.label())))return c;
            return get(controls,a,b);
        }
        static State from(List<Control> controls,int width) {
            Control enemy=subject(controls,"ENEMY","ENEMIGO");if(enemy==null)enemy=get(controls,"ENEMY HERO","HEROE ENEMIGO","HÉROE ENEMIGO");
            return new State(MatchPolicy.stage(controls),subject(controls,"PLAYER","JUGADOR"),
                enemy,get(controls,"OBJECTIVE","OBJETIVO"),Math.max(width,1),get(controls,"MAP_SELF"),0,get(controls,"HUD/KILLS")==null?-1:get(controls,"HUD/KILLS").barWidth(),get(controls,"ENEMY TURRET","ENEMY TOWER","ENEMY CORE","ENEMY NEXUS","TORRE ENEMIGA","NEXO ENEMIGO"));
        }
        Control goal(){return enemy!=null?enemy:objective;}
        double distance(){return player==null || goal()==null ? -1 :
            Math.hypot(player.x()-goal().x(),player.y()-goal().y())/screenWidth;}
        String context(){
            if(!inMatch(stage))return "menu"+stage;
            return (enemy!=null?"enemy":objective!=null?"goal":"lane")+(distance()<0?"Unknown":distance()<.15?"Near":"Far");
        }
    }
    record Choice(Move move,String arm,State before) {
        String key(){return before.context()+"/"+arm;}
    }
    private final Memory memory;
    final Policy tactical=Policy.newCombatPolicy();
    int neuralUpdates;
    final CombatNetwork combat=new CombatNetwork();
    final TacticalExperts experts=new TacticalExperts();
    final AdaptiveBrain brain=new AdaptiveBrain();
    final CombatTactics tactics;
    final DyrrothTactics dyrroth;
    final TowerTactics towers;
    final DodgeTactics dodge;
    final SiegePlanner siege;
    final StructureLink structures=new StructureLink();
    final ActionGate gate=new ActionGate();
    Runnable checkpoint=()->{},forceCheckpoint=()->{};
    final SkillDiscovery discovery;
    private record Recent(String key,long time) {}
    private final Deque<Recent> recent=new ArrayDeque<>();
    private Choice pending;
    private long completedAt;
    int updates;
    OnlinePolicy(Memory memory){this.memory=memory;discovery=new SkillDiscovery(memory);tactics=new CombatTactics(memory);dyrroth=new DyrrothTactics(memory);towers=new TowerTactics(memory);dodge=new DodgeTactics(memory);siege=new SiegePlanner(memory);}
    private void discard(){if(pending!=null&&inMatch(pending.before.stage))brain.performance.discarded();pending=null;}
    void completed(Choice action,long now){
        if(pending!=null)discard();
        brain.performance.completed(action);
        discovery.completed(action,now);dyrroth.completed(action,now);towers.completed(action,now);dodge.completed(action,now);siege.completed(action,now);gate.completed(action,now);
        brain.completed(action);brain.world.completed(action,now);tactics.completed(action,now);
        if(action.arm.equals("upgrade")||action.arm.equals("probe")||inMatch(action.before.stage)&&!AdaptiveBrain.supports(action)){pending=null;return;}
        pending=action;completedAt=now;
        if(inMatch(action.before.stage) && !action.arm.equals("fixed")){
            recent.addLast(new Recent(action.key(),now));
            while(recent.size()>64)recent.removeFirst();
        }
    }
    boolean hasRecentCombat(){return !recent.isEmpty();}
    void result(List<Control> controls,State state,long now){
        if(inMatch(state.stage) || recent.isEmpty())return;
        boolean won=get(controls,"VICTORIA","VICTORY")!=null;
        boolean lost=get(controls,"DERROTA","DEFEAT")!=null;
        if(won!=lost&&LobbyPolicy.strongMenu(controls)){
            brain.memory.add(SessionMemory.Kind.OUTCOME,won?"VICTORY":"DEFEAT",won?1:-1);
            Set<String> credited=new HashSet<>();
            Iterator<Recent> it=recent.descendingIterator();
            while(it.hasNext()){
                Recent action=it.next();
                long age=now-action.time;
                if(age>90000)break;
                if(credited.add(action.key))
                    update(action.key,won?1:-1,.12*Math.exp(-age/30000.));
            }
            brain.performance.result(won);recent.clear();discard();forceCheckpoint.run();
        }else if(state.stage>0){
            // A new lobby or selection breaks the previous match's eligibility trace.
            recent.clear();brain.performance.abandon();
        }
    }
    private void update(String key,double reward,double rate){
        Estimate old=memory.read(key);
        memory.update(key,new Estimate(Math.min(1000000,old.visits+1),
            (float)(old.value+rate*(reward-old.value))));
        updates++;
    }
    private void add(List<Choice> choices,Move m,String arm,State s){choices.add(new Choice(m,arm,s));}
    Choice choose(Move initial,List<Control> controls,State s){return choose(initial,controls,s,System.nanoTime()/1000000);}
    Choice choose(Move initial,List<Control> controls,State s,long now){
        if(initial==null)return inMatch(s.stage)?tactics.engage(null,controls,s,now):null;
        List<Choice> options=new ArrayList<>();
        if(!inMatch(s.stage)){
            add(options,initial,"tap",s);
            add(options,new Move(initial.name(),initial.control(),0,0,135),"hold",s);
        }else if(initial.name().equals("Regresar a base")||initial.name().equals("Compra recomendada")){
            return new Choice(initial,"fixed",s);
        }else{
            Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");
            if(stick!=null && s.distance()>(s.enemy()!=null?.065:.018)){
                float dx=s.goal().x()-s.player.x(),dy=s.goal().y()-s.player.y();
                float len=(float)Math.hypot(dx,dy);
                for(int duration:new int[]{320,510}){
                    add(options,new Move("Acercarse al objetivo",stick,dx/len,dy/len,duration),"move"+duration,s);
                }
            }
            Control attack=get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO");
            if(attack!=null && s.enemy!=null && tactics.inRange("attack",s,.16f)&&tactics.ready("attack",now))
                add(options,new Move("Ataque básico",attack,0,0,80),"attack",s);
            if(!dyrroth.active()&&s.enemy!=null && s.distance()>=0&&s.distance()<.145)for(int i=1;i<=3;i++){
                Control skill=get(controls,"HABILIDAD "+i,"SKILL "+i);
                if(skill!=null&&tactics.ready("skill"+i,now)&&tactics.inRange("skill"+i,s,.145f))add(options,new Move("Usar habilidad "+i,skill,0,0,90),"skill"+i,s);
            }
        }
        if(!dyrroth.active()&&inMatch(s.stage) && s.enemy!=null && s.distance()>=0&&s.distance()<.145)discovery.options(options,controls,s);
        if(inMatch(s.stage)&&s.enemy!=null){
            options.removeIf(c->(c.arm.startsWith("aim/")||c.arm.startsWith("cast/"))&&(!tactics.ready(c.arm,now)||!tactics.inRange(c.arm,s,.19f)));
            tactics.addMovement(options,controls,s,now);
        }
        if(options.isEmpty())return inMatch(s.stage)&&s.enemy!=null?null:new Choice(initial,"fixed",s);
        long total=0;
        for(Choice c:options)total+=memory.read(c.key()).visits;
        double[] scores=new double[options.size()];int idx=0;
        for(Choice c:options){
            Estimate e=memory.read(c.key());
            double score=e.value+.43*Math.sqrt(Math.log(total+2)/(1.+e.visits));
            if(CombatNetwork.supports(c))score+=.35*combat.predict(c)+.30*tactical.preference(c)+.35*experts.predict(c);
            if(c.move.control().equals(initial.control()))score+=.035;
            score+=tactics.bonus(c,now)+tactics.timing.bonus(c,now);
            scores[idx++]=score;
        }
        return brain.select(options,scores);
    }
    static boolean sameTarget(State a,State b){
        if(a.enemy==null||b.enemy==null||a.player==null||b.player==null||a.targetId<0||b.targetId<0)return false;
        if(a.targetId>0||b.targetId>0)return a.targetId>0&&a.targetId==b.targetId;
        return Math.hypot((a.enemy.x()-a.player.x())-(b.enemy.x()-b.player.x()),(a.enemy.y()-a.player.y())-(b.enemy.y()-b.player.y()))<=a.screenWidth*.045;
    }
    private boolean comparable(Control a,Control b,int width){
        return a!=null && b!=null && Math.hypot(a.x()-b.x(),a.y()-b.y())<=width*.14;
    }
    private double change(int before,int after){return Math.max(-1,Math.min(1,(before-after)/8.0));}
    void observe(State after,long now){observe(after,now,null);}
    void observe(State after,long now,Choice visualTravel){
        if(pending==null)return;
        if(pending.arm.equals("siege/farm")){discard();return;} // no hero/tower reward attribution to minion attacks
        Choice action=pending;
        State before=action.before;
        long age=now-completedAt;
        if(age>5500 || before.screenWidth!=after.screenWidth || action.arm.equals("fixed")){discard();return;}
        if(age<0 || age+action.move.duration()<240 || after.stage<0)return;
        double reward;
        if(!inMatch(before.stage)){
            if(before.stage==after.stage && age<3200)return;
            reward=before.stage!=after.stage?.8:-.35;
        }else{
            if(!inMatch(after.stage)){discard();return;}
            boolean motor=AdaptiveBrain.movement(action);
            if(motor&&before.map!=null&&after.map!=null&&before.enemy==null){
                double dx=after.map.x()-before.map.x(),dy=after.map.y()-before.map.y(),dist=Math.hypot(dx,dy);
                if(dist>=180){discard();return;}
                double projection=dx*action.move.dx()+dy*action.move.dy();
                reward=Math.max(-1,Math.min(1,projection*.035-(dist<6?.45:0)));
                if(before.player!=null&&after.player!=null&&before.player.barWidth()>0&&after.player.barWidth()>0)reward-=Math.max(0,change(before.player.barWidth(),after.player.barWidth()));
                Float route=siege.takeFeedback();if(action.arm.equals("siege/route")&&route!=null)reward=route;
                reward=Math.max(-1,Math.min(1,reward));
            }else if(motor && action==visualTravel && before.enemy==null && after.enemy==null){
                reward=.25;
                if(before.player!=null && after.player!=null && before.player.barWidth()>0 && after.player.barWidth()>0)
                    reward-=Math.max(0,change(before.player.barWidth(),after.player.barWidth()));
            }else if(!motor&&before.structure!=null&&before.enemy==null){
                if(after.structure==null||!before.structure.label().equals(after.structure.label())||Math.hypot(before.structure.x()-after.structure.x(),before.structure.y()-after.structure.y())>before.screenWidth*.04||before.structure.barWidth()<=0||after.structure.barWidth()<=0){discard();return;}
                reward=change(before.structure.barWidth(),after.structure.barWidth());
                if(before.player!=null&&after.player!=null&&before.player.barWidth()>0&&after.player.barWidth()>0)reward-=Math.max(0,change(before.player.barWidth(),after.player.barWidth()));
                reward=Math.max(-1,Math.min(1,reward));
            }else if(before.enemy!=null&&after.enemy==null){
                if(!motor&&before.kills>=0&&after.kills>before.kills&&age<=1500){reward=1;brain.memory.add(SessionMemory.Kind.OUTCOME,"confirmed kill",1);}
                else {brain.memory.add(SessionMemory.Kind.OUTCOME,"target lost: unverified",0);discard();return;}
            }else {
            if((before.enemy==null)!=(after.enemy==null)||before.enemy!=null&&!sameTarget(before,after)){discard();return;}
            if(!comparable(before.player,after.player,before.screenWidth)
                    || !comparable(before.goal(),after.goal(),before.screenWidth))return;
            boolean move=AdaptiveBrain.movement(action);
            boolean health=before.enemy!=null && before.enemy.barWidth()>0 && after.enemy.barWidth()>0;
            if(!move && !health)return;
            double delta=before.distance()-after.distance();
            reward=move?Math.max(-1,Math.min(1,delta*14)):0;
            if(action.arm.equals("moveBack"))reward=Math.max(-1,Math.min(1,-delta*10));
            if(action.arm.startsWith("moveKite"))reward=Math.max(-.4,Math.min(.2,-Math.abs(delta)*4));
            if(health)reward+=change(before.enemy.barWidth(),after.enemy.barWidth());
            if(before.player.barWidth()>0 && after.player.barWidth()>0)
                reward-=Math.max(0,change(before.player.barWidth(),after.player.barWidth()));
            reward=Math.max(-1,Math.min(1,reward));
            }
        }
        pending=null;
        if(deferLearning){deferred=new Training(action,after,reward);return;}
        learn(action,after,reward);
    }
    boolean deferLearning;
    private record Training(Choice action,State after,double reward){}
    private Training deferred;
    void flushLearning(){Training job=deferred;deferred=null;if(job!=null)learn(job.action,job.after,job.reward);}
    private void learn(Choice action,State after,double reward){
        State before=action.before;
        Estimate old=memory.read(action.key());
        float rate=Math.max(.16f,1f/(1+old.visits));
        tactics.outcome(action,after);
        if(CombatNetwork.supports(action)&&sameTarget(before,after)){combat.train(action,reward);tactical.experience(action,after,reward);experts.train(action,reward);}
        brain.performance.verified(action,reward);
        if(AdaptiveBrain.supports(action)){int checks=brain.learning.promotions()+brain.learning.rejections();boolean promoted=brain.observe(action,after,reward);neuralUpdates++;if(promoted||checks!=brain.learning.promotions()+brain.learning.rejections())forceCheckpoint.run();checkpoint.run();}
        update(action.key(),reward,rate);
    }
}
