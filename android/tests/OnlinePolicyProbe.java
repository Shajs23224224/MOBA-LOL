package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class OnlinePolicyProbe {
    static class Memory implements OnlinePolicy.Memory {
        final Map<String,OnlinePolicy.Estimate> entries=new HashMap<>();
        public OnlinePolicy.Estimate read(String k){return entries.getOrDefault(k,new OnlinePolicy.Estimate(0,0));}
        public void update(String k,OnlinePolicy.Estimate v){entries.put(k,v);}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static List<Control> fight(int hp,int enemy){
        return List.of(new Control("PLAYER",400,200,hp),new Control("ENEMY",450,215,enemy),
            new Control("ATTACK",850,400),new Control("SKILL 1",770,390));
    }
    public static void main(String[] args){
        var mem=new Memory();var learner=new OnlinePolicy(mem);var rules=new MatchPolicy();
        var controls=fight(30,28);var state=OnlinePolicy.State.from(controls,1000);
        var baseline=rules.decide(controls,0);var first=learner.choose(baseline,controls,state);
        check(first.arm().equals("attack"));
        learner.observe(state,200);check(mem.entries.isEmpty());
        learner.completed(first,300);
        learner.observe(OnlinePolicy.State.from(List.of(),1000),900);check(mem.entries.isEmpty());
        learner.observe(OnlinePolicy.State.from(fight(20,28),1000),950);
        check(learner.updates==1 && mem.read(first.key()).value()<0);
        var next=learner.choose(baseline,controls,state);check(next.arm().equals("skill1"));
        learner.completed(next,1100);
        learner.observe(OnlinePolicy.State.from(fight(30,18),1000),1700);
        learner.observe(state,1900);check(learner.updates==2 && mem.read(next.key()).visits()==1);
        check(new OnlinePolicy(mem).choose(baseline,controls,state).arm().equals("skill1"));
        learner.completed(next,2000);learner.observe(state,8000);check(learner.updates==2);
        var menu=List.of(new Control("PLAY",100,100));var lobby=OnlinePolicy.State.from(menu,1000);
        var tap=learner.choose(rules.decide(menu,9000),menu,lobby);
        learner.completed(tap,9000);learner.observe(lobby,9500);check(learner.updates==2);
        learner.observe(lobby,12500);check(learner.choose(rules.decide(menu,12600),menu,lobby).arm().equals("hold"));
        var result=List.of(new Control("VICTORIA",400,50),new Control("CONTINUAR",200,190));
        int prior=learner.updates;
        learner.result(result,OnlinePolicy.State.from(result,1000),13000);
        check(learner.updates==prior+2);
        learner.result(result,OnlinePolicy.State.from(result,1000),13100);check(learner.updates==prior+2);
    }
}
