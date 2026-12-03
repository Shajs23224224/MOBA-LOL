package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class PerceptionTrackingProbe {
    static void check(boolean v,String why){if(!v)throw new AssertionError(why);}
    static ArrayList<Control> frame(int... xs){
        var c=new ArrayList<Control>(List.of(new Control("PLAYER",400,200,48),new Control("JOYSTICK",150,400),new Control("ATTACK",850,400)));
        for(int x:xs)c.add(new Control("ENEMY",x,200,40));return c;
    }
    static OnlinePolicy.State follow(TargetTracker t,List<Control> c,long now){return t.track(c,OnlinePolicy.State.from(c,1000),now);}
    public static void main(String[] args){
        var tracker=new TargetTracker();var a=frame(470,620);var s=follow(tracker,a,1000);
        int id=s.targetId();var b=frame(500,590);check(follow(tracker,b,1300).targetId()==id,"motion association");
        var c=frame(530,560);check(follow(tracker,c,1600).targetId()==id,"predicted movement and unique association");
        Control velocity=get(c,"TRACK/VELOCITY");check(velocity!=null&&velocity.x()>70&&velocity.barWidth()>=70,"filtered speed");
        var crossing=frame(546,554);check(follow(tracker,crossing,1900).targetId()<0,"ambiguous crossing cannot claim identity");
        check(get(crossing,"TRACK/VELOCITY")==null,"no velocity when overlapping");
        tracker.reset();var first=follow(tracker,frame(470),3000);follow(tracker,frame(),3300);
        var recovered=follow(tracker,frame(475),3600);check(recovered.targetId()!=first.targetId(),"occlusion breaks reward continuity");
        var mt=new MapTracker();var map=ObjectiveLearningProbe.frame(200,800,true,true);map.add(new Control("MAP_ENEMY_HERO",500,500));mt.stabilize(map,1000);
        map=ObjectiveLearningProbe.frame(225,775,true,true);map.add(new Control("MAP_ENEMY_HERO",530,500));mt.stabilize(map,1400);
        var missing=ObjectiveLearningProbe.frame(0,0,false,true);mt.stabilize(missing,1650);
        check(get(missing,"MAP_SELF")==null&&get(missing,"MAP_SELF_HINT")!=null,"estimated self does not supervise navigation");
        check(get(missing,"MAP_ENEMY_HERO_HINT")!=null&&get(missing,"MAP_ENEMY_HERO")==null,"last-seen enemy is only a hint");
        check(!TargetSafety.mayAttack(missing,OnlinePolicy.State.from(missing,1000)),"hints never authorize attacks");
        var expired=ObjectiveLearningProbe.frame(0,0,false,true);mt.stabilize(expired,3000);check(get(expired,"MAP_ENEMY_HERO_HINT")==null,"hint TTL");
        mt.reset();var rings=ObjectiveLearningProbe.frame(0,0,false,true);rings.add(new Control("MAP_SELF_CANDIDATE",200,800));rings.add(new Control("MAP_SELF_CANDIDATE",800,200));mt.stabilize(rings,4000);check(get(rings,"MAP_SELF")==null,"ambiguous rings do not invent a position");
        var fusion=frame(500);var boxes=List.of(new YoloDecoder.Detection("ally_hero",.95f,470,200,530,280),new YoloDecoder.Detection("enemy_hero",.93f,470,200,530,280));
        VisualFusion.fuse(fusion,boxes,1000);check(get(fusion,"UNKNOWN UNIT")!=null&&get(fusion,"VISION/CONFLICT")!=null&&get(fusion,"ENEMY")==null,"conflicting labels do not depend on order");
        check(!TargetSafety.mayAttack(fusion,OnlinePolicy.State.from(fusion,1000)),"conflict is non-actionable");
        var lines=ScreenSemantics.interpret(List.of(new ScreenSemantics.Line("73ms",310,5,360,25)),1000,450);
        check(get(lines,"HUD/PING_MS")!=null&&get(lines,"HUD/PING_MS").barWidth()==73,"localized ping semantic");
        var vision=new OnlineVision();float[] x=new float[OnlineVision.INPUT];Arrays.fill(x,.45f);check(vision.observe(x,0,0),"first sample");
        float[] similar=x.clone();Arrays.fill(similar,.46f);check(!vision.observe(similar,0,4),"near-duplicate cannot leak into validation");
        check(!TargetSafety.explicitEnemy("VISION/ENEMY_HP")&&!TargetSafety.explicitEnemy("TRACK/ENEMY"),"metadata not enemies");
        // Modest bounded workload: 1,000 frames with 10 distinct moving candidates.
        long start=System.nanoTime();
        for(int i=0;i<1000;i++){var f=frame(460,510,560,610,660,710,760,810,860,910);follow(tracker,f,10000L+i*300);}
        System.out.printf(Locale.ROOT,"Perception: predictive association, conflict/occlusion, map hints, OCR and validation leakage OK; %.3f ms/frame (JVM fixture, not device)%n",(System.nanoTime()-start)/1e6/1000);
    }
}
