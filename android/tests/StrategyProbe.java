package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
class StrategyProbe {
    static void check(boolean v){if(!v)throw new AssertionError();}
    static List<Control> scene(int energy,int hp){
        return Arrays.asList(new Control("JOYSTICK",120,510),new Control("ATTACK",930,495),
            new Control("PLAYER",480,260,36),new Control("ENEMY",540,265,hp),
            new Control("OBJECTIVE",390,210),new Control("ICON/21/14/5",825,415,energy));
    }
    static OnlinePolicy.State state(List<Control> c){return OnlinePolicy.State.from(c,1000);}
    public static void main(String[] args){
        var memory=new OnlinePolicyProbe.Memory();var discovery=new SkillDiscovery(memory);
        var ready=scene(100,35);var cool=scene(47,27);var s=state(ready);
        for(int i=0;i<2;i++){
            long t=1000+i*16000;
            for(int j=0;j<3;j++)discovery.observe(ready,s,t+j*100);
            var probe=discovery.probe(ready,s,t+250);check(probe!=null);
            check(!discovery.known(probe.move().control()));
            discovery.completed(probe,t+300);
            discovery.observe(cool,state(cool),t+900);
            check(!discovery.known(probe.move().control()));
            discovery.observe(ready,s,t+2500);
        }
        var restored=new SkillDiscovery(memory);
        restored.observe(ready,s,50000);restored.observe(ready,s,51000);
        var options=new ArrayList<OnlinePolicy.Choice>();restored.options(options,ready,s);
        check(options.size()==2 && options.get(0).move().name().contains("daño") && options.get(1).move().dx()>0);
        var bad=new SkillDiscovery(new OnlinePolicyProbe.Memory());
        for(int j=0;j<3;j++)bad.observe(ready,s,1000+j*100);
        var trial=bad.probe(ready,s,1350);bad.completed(trial,1350);
        bad.observe(ready,s,2700);bad.observe(ready,s,25000);
        check(!bad.known(trial.move().control()));
        var strat=new MatchStrategy(memory);
        var micro=new OnlinePolicy.Choice(new Move("Ataque",ready.get(1),0,0,80),"attack",s);
        strat.boundary(ready,s,1000);strat.choose(micro,ready,s,1000);strat.completed(micro);
        var siege=new ArrayList<Control>();
        siege.add(new Control("JOYSTICK",100,120));siege.add(new Control("PLAYER",450,220));
        siege.add(new Control("ENEMY TURRET",750,200));siege.add(new Control("ATTACK",900,400));
        var siegeState=state(siege);
        var siegePolicy=new MatchStrategy(memory);
        siegePolicy.boundary(siege,siegeState,2100);
        var approach=siegePolicy.choose(null,siege,siegeState,2100);
        check(approach.arm().equals("macro/ASEDIAR") && approach.move().dx()>0);
        siege.set(2,new Control("ENEMY TURRET",470,205));
        var hit=siegePolicy.choose(null,siege,state(siege),2500);
        check(hit.arm().equals("macro/ASEDIAR") && hit.move().control().label().equals("ATTACK"));
        var loss=List.of(new Control("DEFEAT",20,20),new Control("CONTINUAR",800,400));
        strat.boundary(loss,state(loss),5000);
        check(memory.entries.entrySet().stream().anyMatch(e->e.getKey().startsWith("macro/")&&e.getValue().value()<0));
        strat=new MatchStrategy(memory);strat.boundary(ready,s,10000);
        var rotate=strat.choose(micro,ready,s,10000);
        check(rotate.arm().equals("macro/ROTAR") && rotate.move().dx()<0);
        for(int j=0;j<5;j++)strat.completed(rotate);
        strat.choose(micro,ready,s,14500);
        check(memory.entries.keySet().stream().anyMatch(k->k.endsWith("/ROTAR")));
    }
}
