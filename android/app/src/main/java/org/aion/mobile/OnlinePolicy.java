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
    record State(int stage, Control player, Control enemy, Control objective, int screenWidth) {
        private static Control subject(List<Control> controls,String a,String b) {
            for(Control c:controls)if(c.barWidth()>0 && (a.equals(c.label())||b.equals(c.label())))return c;
            return get(controls,a,b);
        }
        static State from(List<Control> controls,int width) {
            Control enemy=subject(controls,"ENEMY","ENEMIGO");if(enemy==null)enemy=get(controls,"ENEMY HERO","HEROE ENEMIGO","HÉROE ENEMIGO");
            return new State(MatchPolicy.stage(controls),subject(controls,"PLAYER","JUGADOR"),
                enemy,get(controls,"OBJECTIVE","OBJETIVO"),Math.max(width,1));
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
    Runnable checkpoint=()->{};
    final SkillDiscovery discovery;
    private record Recent(String key,long time) {}
    private final Deque<Recent> recent=new ArrayDeque<>();
    private Choice pending;
    private long completedAt;
    int updates;
    OnlinePolicy(Memory memory){this.memory=memory;discovery=new SkillDiscovery(memory);tactics=new CombatTactics(memory);dyrroth=new DyrrothTactics(memory);towers=new TowerTactics(memory);dodge=new DodgeTactics(memory);siege=new SiegePlanner(memory);}
    void completed(Choice action,long now){
        discovery.completed(action,now);dyrroth.completed(action,now);towers.completed(action,now);dodge.completed(action,now);siege.completed(action,now);gate.completed(action,now);
        brain.completed(action);tactics.completed(action,now);
        if(action.arm.startsWith("siege/")||action.arm.startsWith("dodge/")||action.arm.equals("skill2dodge")||action.arm.equals("skill2travel")||action.arm.startsWith("tower/") || action.arm.equals("upgrade") || action.arm.equals("probe") || (action.arm.equals("explore")||action.arm.equals("hunt")) || action.arm.startsWith("macro/")){pending=null;return;}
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
        if(won!=lost){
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
            recent.clear();pending=null;
        }else if(state.stage>0){
            // A new lobby or selection breaks the previous match's eligibility trace.
            recent.clear();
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
    private boolean comparable(Control a,Control b,int width){
        return a!=null && b!=null && Math.hypot(a.x()-b.x(),a.y()-b.y())<=width*.14;
    }
    private double change(int before,int after){return Math.max(-1,Math.min(1,(before-after)/8.0));}
    void observe(State after,long now){
        if(pending==null)return;
        Choice action=pending;
        State before=action.before;
        long age=now-completedAt;
        if(age>5500 || before.screenWidth!=after.screenWidth || action.arm.equals("fixed")){pending=null;return;}
        if(age<0 || age+action.move.duration()<240 || after.stage<0)return;
        double reward;
        if(!inMatch(before.stage)){
            if(before.stage==after.stage && age<3200)return;
            reward=before.stage!=after.stage?.8:-.35;
        }else{
            if(!inMatch(after.stage) || (before.enemy==null)!=(after.enemy==null))return;
            if(!comparable(before.player,after.player,before.screenWidth)
                    || !comparable(before.goal(),after.goal(),before.screenWidth))return;
            boolean move=action.arm.startsWith("move");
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
        Estimate old=memory.read(action.key());
        float rate=Math.max(.16f,1f/(1+old.visits));
        tactics.outcome(action,after);
        if(CombatNetwork.supports(action)){combat.train(action,reward);tactical.experience(action,after,reward);experts.train(action,reward);}
        if(AdaptiveBrain.supports(action)){brain.observe(action,after,reward);neuralUpdates++;checkpoint.run();}
        update(action.key(),reward,rate);
        pending=null;
    }
}
