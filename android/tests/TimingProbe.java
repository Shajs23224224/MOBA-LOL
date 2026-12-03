package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class TimingProbe {
    static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);}
    static List<Control> fight(int hp,int enemy,int x){
        return new ArrayList<>(List.of(new Control("PLAYER",400,200,hp),new Control("ENEMY",x,200,enemy),new Control("JOYSTICK",100,400),new Control("ATTACK",900,400),new Control("ICON/55/12/3",800,360,100)));
    }
    static OnlinePolicy.Choice attack(List<Control> c){return new OnlinePolicy.Choice(new Move("Ataque",get(c,"ATTACK"),0,0,80),"attack",OnlinePolicy.State.from(c,1000));}
    public static void main(String[] args){
        var mem=new OnlinePolicyProbe.Memory();var timing=new CombatTiming(mem);
        var c=fight(36,30,470);
        timing.observe(c,OnlinePolicy.State.from(c,1000),1000);
        timing.completed(attack(c),1100);
        check(!timing.ready("attack",1200),"no repeated taps during attack interval");
        var hit=fight(36,26,470);timing.observe(hit,OnlinePolicy.State.from(hit,1000),1450);
        check(timing.ready("attack",1450),"observed effect permits next attack");
        timing.completed(attack(hit),1500);
        var damage=fight(36,20,470);timing.observe(damage,OnlinePolicy.State.from(damage,1000),1850);
        check(mem.entries.keySet().stream().anyMatch(k->k.startsWith("timing/cadence/")),"cadence learned from real transition interface");
        var icon=get(damage,"ICON/55/12/3");
        timing.completed(new OnlinePolicy.Choice(new Move("Skill",icon,0,0,85),"cast/"+icon.label(),OnlinePolicy.State.from(damage,1000)),2000);
        var dark=fight(36,20,470);dark.set(4,new Control("ICON/55/12/7",800,360,35));
        timing.observe(dark,OnlinePolicy.State.from(dark,1000),2400);
        check(!timing.ready("aim/ICON/55/12/7",3000),"dark icon remains blocked even if pattern changes");
        timing.observe(damage,OnlinePolicy.State.from(damage,1000),4200);
        check(timing.ready("cast/ICON/55/12/3",4200),"recovered icon unlocked");
        check(mem.read("timing/cooldown/icon/55/12").visits()==1,"observed cooldown persisted");
        var tactics=new CombatTactics(mem);var balance=new CombatBalance();var explorer=new CuriousExplorer(mem,new SessionMemory());
        var map=ExplorationProbe.scene(400,600);var s=OnlinePolicy.State.from(map,1000);
        // Even after excessive combat intent, search for enemy instead of novelty-only routes.
        for(int i=0;i<20;i++)balance.completed(new OnlinePolicy.Choice(new Move("hunt",get(map,"JOYSTICK"),1,0,500),"hunt",s));
        check(!balance.hunt(),"legacy telemetry favors exploration");
        explorer.observe(map,s,5000);var hunt=balance.choose(null,null,map,s,tactics,explorer,5000);
        check(hunt!=null&&hunt.arm().equals("hunt")&&hunt.move().dx()>0&&hunt.move().dy()<0,"proactive enemy pursuit");
        explorer.completed(hunt);
        var contact=fight(36,25,470);contact.add(new Control("MAP_SELF",450,550));
        explorer.observe(contact,OnlinePolicy.State.from(contact,1000),5600);
        check(mem.entries.keySet().stream().anyMatch(k->k.startsWith("encounter/")&&mem.read(k).value()>0),"contact rewards search");
        tactics.track(contact,1000,5600);
        var decision=balance.choose(null,null,contact,OnlinePolicy.State.from(contact,1000),tactics,explorer,5600);
        check(decision!=null&&decision.arm().equals("attack"),"initiate at healthy visible foe without incoming damage");
        System.out.println("Timing: cadence, cooldown recovery, proactive contact search, contact reward, initiation verified");
    }
}
