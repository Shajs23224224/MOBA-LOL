package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class YoloTrackingProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static List<YoloDecoder.Detection> hero(){return List.of(new YoloDecoder.Detection("enemy_hero",.94f,450,190,510,270));}
    static ArrayList<Control> frame(){return new ArrayList<>();}
    static long targets(List<Control> c){return c.stream().filter(x->x.label().equals("ENEMY HERO")).count();}
    public static void main(String[] args){
        var t=new YoloTargetTracker();
        var a=frame();t.fuse(a,hero(),1000,500,1000,1100);check(targets(a)==0,"one observation is insufficient");
        a=frame();t.fuse(a,hero(),1000,500,1000,1200);check(targets(a)==0,"cached observation is not another hit");
        a=frame();t.fuse(a,hero(),1000,500,1800,1900);check(targets(a)==1,"distinct frames confirm hero");
        check(a.stream().filter(x->x.label().equals("ENEMY HERO")).findFirst().orElseThrow().barWidth()==0,"confidence is not health");
        check(a.stream().filter(x->x.label().startsWith("YOLO_TRACK/")).noneMatch(x->TargetSafety.explicitEnemy(x.label())),"diagnostic marker is not a second enemy");
        a=frame();a.add(new Control("ENEMY",480,200,40));t.fuse(a,hero(),1000,500,1800,2000);check(targets(a)==0,"preserve real bar without duplicate hero");
        a=frame();a.add(new Control("ALLY",480,200,40));t.fuse(a,hero(),1000,500,1800,2000);check(targets(a)==0,"independent ally evidence vetoes");
        a=frame();t.fuse(a,hero(),1000,500,1800,3301);check(targets(a)==0,"cached target expires on actual clock");
        a=frame();t.fuse(a,hero(),1000,500,1700,2050);check(targets(a)==0,"older result is ignored");
        System.out.println("YOLO temporal identity, expiry, ally veto and honest health semantics OK");
    }
}
