package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Regression for parallel capture scheduling, predictive pursuit and continued contact. */
final class ContinuousMotionProbe {
    static void check(boolean good,String message){if(!good)throw new AssertionError(message);}
    static MotionTrace.Scene scene(int offset, int hero, int seed, boolean local) {
        int w=384,h=172;
        int[] pixels=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int shifted=x-(local && (x>w/2 || y>h/2)?0:offset);
            int hash=(shifted*73856093 ^ y*19349663 ^ seed)*0x45d9f3b;
            int light=(hash ^ hash>>>16)&255;
            pixels[y*w+x]=light*0x010101;
        }
        return new MotionTrace.Scene(pixels,w,h,hero,86);
    }
    static void terrainFeedback(){
        var before=scene(0,192,0,false);
        var moving=scene(-12,192,0,false);
        check(before.result(moving,1,0)==1,"terrain movement aligned");
        check(before.result(moving,-1,0)==0,"wrong direction");
        check(before.result(scene(-12,180,0,false),1,0)<0,"camera moves hero and terrain together");
        check(before.result(scene(-12,192,0,true),1,0)<=0,"local animation");
        check(before.result(scene(0,192,123456,false),1,0)<=0,"scene cut");
        var signals=new ArrayList<>(List.of(new Control("PLAYER",450,285,40),new Control("JOYSTICK",120,492),
                new Control("ATTACK",851,493),new Control("PATH/0",1000,0,52)));
        var state=OnlinePolicy.State.from(signals,1000);
        var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());
        var walk=new Navigation().localRecovery(signals,state,learner.towers);
        var trace=new MotionTrace();
        trace.begin(1,1000,650,false,false,null,1,0);
        trace.trackScene(before,walk);
        trace.accepted(1);trace.complete(1,false);learner.completed(walk,1650);
        check(trace.observeScene(moving,null,800)==null,"stale frame");
        var confirmed=trace.observeScene(moving,null,1700);
        check(confirmed==walk && trace.verified()==1,"map-free visual confirmation");
        check(trace.observeScene(moving,null,1800)==null,"single credit per gesture");
        var backend=new GestureBackend();
        backend.result(confirmed!=null);
        check(backend.continuous(),"map-free continuous joystick");
        learner.observe(state,1700,confirmed);
        check(learner.brain.learning.verified()==1,"map-free movement reaches learning");
    }
    public static void main(String[] args){
        terrainFeedback();
        check(MotionCapture.requestDelay(620,1000,980)==485,"capture overlaps final portion of motion");
        check(MotionCapture.requestDelay(320,1000,900)==-1,"do not overlap a short reactive touch");
        check(MotionCapture.requestDelay(350,1000,1000)==-1,"respect capture throttle");
        check(MotionCapture.usable(1000,1200)&&!MotionCapture.usable(1000,1351)&&!MotionCapture.usable(1000,999),"strict snapshot lifetime");
        OperationWatchdog motor=new OperationWatchdog(),capture=new OperationWatchdog();
        long a=motor.begin(),b=capture.begin();
        check(capture.finish(b)&&motor.current(a),"independent capture cannot cancel gesture");
        check(motor.finish(a),"gesture completion remains valid");
        OnlinePolicy.Memory memory=new OnlinePolicy.Memory(){
            public OnlinePolicy.Estimate read(String k){return new OnlinePolicy.Estimate(0,0);}
            public void update(String k,OnlinePolicy.Estimate e){}
        };
        Control player=new Control("PLAYER",500,300,30),enemy=new Control("ENEMY",700,300,30);
        Control stick=new Control("JOYSTICK",120,500),attack=new Control("ATTACK",850,500);
        List<Control> frame=new ArrayList<>(List.of(player,enemy,stick,attack,new Control("TRACK/VELOCITY",0,250,90)));
        var state=new OnlinePolicy.State(5,player,enemy,null,1000,null,3,-1,null);
        var tactics=new CombatTactics(memory);
        var pursuit=tactics.engage(null,frame,state,2000);
        check(pursuit!=null&&pursuit.move().dx()>.9&&pursuit.move().dy()>.1,"lead current visible rival");
        var skill=new OnlinePolicy.Choice(new Move("Skill",new Control("SKILL 1",900,500),0,0,80),"skill1",state);
        check(tactics.engage(skill,frame,state,2000)==skill,"selected ready skill survives generic engage");
        frame.remove(enemy);frame.remove(stick);
        var lost=new OnlinePolicy.State(5,player,null,null,1000,null,-1,-1,null);
        check(tactics.engage(null,frame,lost,2000)==null,"velocity alone cannot generate attack");
        var trace=new MotionTrace();
        trace.begin(10,1000,620,false,false,new Control("MAP_SELF",500,500),1,0);
        trace.moving(10);trace.complete(10,true);
        trace.observe(new Control("MAP_SELF",515,500),1500);
        check(trace.status().contains("avance observado 1"),"physical result separate from callback");
        trace.begin(11,2000,620,true,false,new Control("MAP_SELF",515,500),1,0);
        trace.complete(11,true);
        trace.observe(new Control("MAP_SELF",515,500),2500);
        check(trace.status().contains("sin avance 1"),"completed gesture is not verified displacement");
        System.out.println("Continuous motion: capture overlap, watchdog isolation, target lead and skill retention OK");
    }
}
