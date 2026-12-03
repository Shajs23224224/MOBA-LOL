package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class Regression421Probe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff688b58);
        BattleRegressionProbe.rect(p,w,359,127,420,136,0xff202020);
        BattleRegressionProbe.rect(p,w,360,129,408,133,0xff70e020);
        BattleRegressionProbe.rect(p,w,360,136,418,139,0xffd02828);
        // Depleted minion track with colored surroundings, as observed in the reported frame.
        BattleRegressionProbe.rect(p,w,323,151,331,153,0xffc53739);
        BattleRegressionProbe.rect(p,w,332,151,342,153,0xff1b1307);
        BattleRegressionProbe.rect(p,w,323,155,326,158,0xffd44433);
        BattleRegressionProbe.rect(p,w,382,161,384,164,0xffd44433);
        var controls=BattleVision.scan(p,w,h,1536,692);
        check(get(controls,"ENEMY MINION")!=null,"short depleted hostile bar detected");
        check(get(controls,"ENEMY")==null,"minion and own red rage are not enemy heroes");
        var hero=get(controls,"PLAYER");
        var hazards=ThreatVision.scan(p,w,h,1536,692,hero,controls);
        check(get(hazards,"THREAT/PROJECTILE")==null,"model colors not missiles");
        controls.add(new Control("ATTACK",1290,570));controls.add(new Control("JOYSTICK",300,540));
        var s=OnlinePolicy.State.from(controls,1536);
        var memory=new OnlinePolicyProbe.Memory();var tower=new TowerTactics(memory);tower.observe(controls,s,1000);
        var planner=new SiegePlanner(memory);var farm=planner.farm(controls,s,tower,1000);
        check(farm!=null&&farm.arm().equals("siege/farm"),"near minion attacked");
        var gate=new ActionGate();check(gate.permit(farm,controls,s,1000,true,false),"safe basic attack authorized");
        var timing=new CombatTiming(memory);timing.completed(farm,1000);
        check(!timing.ready("attack",1001),"farm shares basic attack cadence");
        controls.removeIf(c->c.label().equals("ENEMY MINION"));check(planner.farm(controls,s,tower,1200)==null,"no attack without enemy");
        var motor=new MotorIntent();var chase=motor.pursuit(.7f,.7f,510);
        check(chase.durationMs()==510&&Math.hypot(chase.x(),chase.y())>=.92,"full pursuit duration and directional amplitude");
        var tail=MotorIntent.holdTail(380,540,80,0,510);check(tail.length>30,"compatible gesture holds target position");
        for(var xy:tail)check(Math.hypot(xy[0]-380,xy[1]-540)<=4.01,"no return to center during hold");
        check(motor.reactive(0,-1,180).durationMs()==180,"emergency response unchanged");
        System.out.println("0.42.1: depleted minion, false projectile suppression, farm gate/cadence and sustained movement OK");
    }
}
