package org.aion.mobile;
import java.util.List;
import java.util.ArrayList;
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
        var moving=new MotorIntent();
        moving.command(1,0,510,false);
        var live=new ArrayList<>(List.of(new Control("PLAYER",400,200,30),new Control("ENEMY",530,200,30),
            new Control("ATTACK",850,400),new Control("JOYSTICK",100,400),new Control("HUD/HP_PERCENT",400,200,85),
            new Control("MAP_SELF",500,500),new Control("PATH/0",1000,0,40)));
        var movingState=OnlinePolicy.State.from(live,1000);
        var attack=new OnlinePolicy.Choice(new Move("Ataque",get(live,"ATTACK"),0,0,80),"attack",movingState);
        // The same directional intent survives arbitrarily many fresh decisions, including attacks.
        for(int frame=0;frame<120;frame++){
            check(moving.keepFor(attack,live,true));
            check(moving.continueChoice(live,movingState,true)!=null);
        }
        check(!moving.keepFor(attack,live,false)); // danger or stale image
        live.set(1,new Control("ENEMY",435,200,30));
        var near=OnlinePolicy.State.from(live,1000);
        check(!moving.keepFor(new OnlinePolicy.Choice(attack.move(),"attack",near),live,true));
        // A flank remains active at close range; no forced release after an attack.
        moving.command(0,1,510,true);
        check(moving.keepFor(new OnlinePolicy.Choice(attack.move(),"attack",near),live,true));
        var recall=new OnlinePolicy.Choice(new Move("Regresar a base",new Control("RECALL",90,90),0,0,80),"fixed",near);
        check(!moving.keepFor(recall,live,true));
        var dash=new OnlinePolicy.Choice(new Move("Dash",new Control("SKILL 2",90,90),1,0,150),"skill2",near);
        check(!moving.keepFor(dash,live,true));
        moving.command(1,0,510,true);
        live.set(6,new Control("PATH/0",1000,0,-50));
        check(moving.continueChoice(live,movingState,true)==null);
        live.set(6,new Control("PATH/0",1000,0,40));
        live.set(5,new Control("MAP_SELF",920,500));
        check(!moving.canContinue(live,movingState,true,true));
        live.set(5,new Control("MAP_SELF",500,500));
        live.set(4,new Control("HUD/HP_PERCENT",400,200,15));
        check(!moving.canContinue(live,movingState,true,true));
        moving.reset();
        check(!moving.moving());
        check(moving.continueChoice(live,movingState,true)==null);
        var travelMotor=new MotorIntent();
        live.set(4,new Control("HUD/HP_PERCENT",400,200,90));
        var cruise=travelMotor.travel(1,0,320,live,true,false);
        check(cruise.durationMs()==1200&&cruise.x()>=.92f);
        var caution=travelMotor.travel(1,0,320,live,false,false);
        check(caution.durationMs()==320);
        live.set(6,new Control("PATH/0",1000,0,-50));
        check(travelMotor.travel(1,0,320,live,true,false).durationMs()<=620);
        var tail=MotorIntent.holdTail(430,540,105,0,1200);
        check(tail.length>120);
        for(var pt:tail)check(Math.hypot(pt[0]-430,pt[1]-540)<=4.01);
        check(MotorIntent.freshForMovement(1000)&&!MotorIntent.freshForAttack(1000));
        check(!MotorIntent.freshForMovement(1300)&&MotorIntent.renewalBudget(1500,1400)==800);
        var noKnob=new ArrayList<>(live);noKnob.removeIf(c0->c0.label().equals("JOYSTICK"));
        check(MotorIntent.recoverAnchor(noKnob,true,true));
        check(!MotorIntent.recoverAnchor(noKnob,false,true));
        noKnob.removeIf(c0->c0.label().equals("PLAYER"));
        check(!MotorIntent.recoverAnchor(noKnob,true,true));
        // Preserve original anchor even if the displaced knob is detected elsewhere.
        var anchorFrame=new ArrayList<>(live);
        check(MotorIntent.stabilizeAnchor(anchorFrame,true,true,100,400,1000,500));
        check(get(anchorFrame,"JOYSTICK").x()==100 && get(anchorFrame,"JOYSTICK").y()==400);
        anchorFrame.removeIf(c0->c0.label().equals("JOYSTICK"));
        anchorFrame.add(new Control("JOYSTICK",170,420));
        check(MotorIntent.stabilizeAnchor(anchorFrame,true,true,100,400,1000,500));
        check(anchorFrame.stream().filter(c0->c0.label().equals("JOYSTICK")).count()==1);
        check(get(anchorFrame,"JOYSTICK").x()==100);
        check(!MotorIntent.stabilizeAnchor(anchorFrame,false,true,100,400,1000,500));
        check(!MotorIntent.stabilizeAnchor(anchorFrame,true,true,900,400,1000,500));
        check(MotorIntent.feedbackInterval(1200,false)==620);
        check(MotorIntent.feedbackInterval(1200,true)==850);
        check(MotorIntent.feedbackInterval(180,false)==180);
        check(MotorIntent.captureTime(1000,4000,5000)==1000);
        check(!MotorIntent.freshForMovement(5000-MotorIntent.captureTime(1000,4000,5000)));
        check(MotorIntent.captureTime(0,4000,5000)==4000);
        check(MotorIntent.renewalBudget(500,0)==0);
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
