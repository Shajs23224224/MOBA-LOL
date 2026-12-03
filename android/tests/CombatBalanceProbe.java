package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class CombatBalanceProbe {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static List<Control> fight(int hp,int enemy){return new ArrayList<>(Arrays.asList(new Control("PLAYER",400,200,hp),new Control("ENEMY",470,200,enemy),new Control("JOYSTICK",100,400),new Control("ATTACK",900,400),new Control("SKILL 1",790,400)));}
    public static void main(String[] args){
        var mem=new OnlinePolicyProbe.Memory();var tactics=new CombatTactics(mem);
        var c=fight(36,28);tactics.track(c,1000,1000);
        var s=OnlinePolicy.State.from(c,1000);var learner=new OnlinePolicy(mem);
        var balance=new CombatBalance();var explore=new CuriousExplorer(mem,new SessionMemory());
        var micro=new OnlinePolicy.Choice(new Move("Ataque básico",c.get(3),0,0,80),"attack",s);
        for(int i=0;i<20;i++){
            var arm=balance.hunt()?"hunt":"explore";
            balance.completed(new OnlinePolicy.Choice(new Move(arm,new Control("JOYSTICK",100,400),1,0,500),arm,s));
        }
        check(balance.combatPercent()==50,"equal intent budgets");
        check(balance.choose(micro,null,c,s,tactics,explore,1500)==micro,"visible enemy priority");
        c=fight(11,28);tactics.track(c,1000,1800);s=OnlinePolicy.State.from(c,1000);
        var opts=new ArrayList<OnlinePolicy.Choice>();tactics.addMovement(opts,c,s,1800);
        check(opts.size()==1&&opts.get(0).arm().equals("moveBack")&&opts.get(0).move().dx()<0,"critical retreat");
        check(tactics.threatened(1800),"health loss pressure");
        var safe=fight(36,20);var safeState=OnlinePolicy.State.from(safe,1000);
        var after=OnlinePolicy.State.from(fight(36,12),1000);
        var shot=new OnlinePolicy.Choice(new Move("Ataque",new Control("ATTACK",900,400),0,0,80),"attack",safeState);
        tactics.outcome(shot,after);
        check(mem.read("tactics/range/attack").visits()==1,"learn range from observed damage");
        var map=ExplorationProbe.scene(150,850);var mState=OnlinePolicy.State.from(map,1000);
        var hunter=new CuriousExplorer(mem,new SessionMemory());hunter.observe(map,mState,1000);
        check(hunter.plan(map,mState,1000,true).arm().equals("hunt"),"map pursuit is combat intent");
        var scout=new CuriousExplorer(mem,new SessionMemory());scout.observe(map,mState,1000);
        check(scout.plan(map,mState,1000,false).arm().equals("explore"),"curiosity remains separate");
        System.out.println("balanced intent="+balance.combatPercent()+"%; combat priority, retreat, range learning, pursuit verified");
    }
}
