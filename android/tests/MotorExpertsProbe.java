package org.aion.mobile;
import java.util.List;
import static org.aion.mobile.MatchPolicy.*;
final class MotorExpertsProbe {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        var motor=new MotorIntent();
        var first=motor.command(1,0,510,false);
        check(first.durationMs()==510 && first.x()==1);
        var next=motor.command(.8f,.6f,410,false);
        check(next.x()>.9f && next.y()<.2f && next.durationMs()==410);
        var detour=motor.command(0,1,410,true);
        check(detour.x()==0 && detour.y()==1);
        motor.reset();check(motor.command(-1,0,90,false).durationMs()==320);
        var state=OnlinePolicy.State.from(OnlinePolicyProbe.fight(30,28),1000);
        var c=new OnlinePolicy.Choice(new Move("Ataque",new Control("ATTACK",850,400),0,0,80),"attack",state);
        var model=new TacticalExperts();float initial=model.predict(c);
        for(int i=0;i<160;i++)model.train(c,.8);
        float after=model.predict(c);check(after>.65 && after>initial);
        var restored=new TacticalExperts();restored.restore(model.snapshot());check(restored.predict(c)==after);
        restored.restore(new byte[]{1});check(restored.predict(c)==after);
        var controls=List.of(new Control("PLAYER",400,200,30),new Control("ENEMY",760,200,30),new Control("ATTACK",850,400),new Control("JOYSTICK",100,400));
        var far=OnlinePolicy.State.from(controls,1000);var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());
        var move=learner.choose(new MatchPolicy().decide(controls,0),controls,far);
        check(move.arm().startsWith("move"));
        learner.completed(move,1000);
        var closer=List.of(new Control("PLAYER",420,200,30),new Control("ENEMY",740,200,30),new Control("ATTACK",850,400),new Control("JOYSTICK",100,400));
        learner.observe(OnlinePolicy.State.from(closer,1000),1050);
        check(learner.neuralUpdates==1);
        System.out.printf("motor duration=%dms, experts=%d params=%d score %.4f -> %.4f%n",first.durationMs(),TacticalExperts.COUNT,TacticalExperts.PARAMETERS,initial,after);
    }
}
