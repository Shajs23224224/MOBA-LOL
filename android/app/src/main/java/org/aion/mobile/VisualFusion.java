package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Object detections are matched to independent current HUD evidence one-to-one.
 * Conflicting classes are made non-actionable rather than chosen by processing order. */
final class VisualFusion {
    static final Set<String> CONTEXT=new HashSet<>(Arrays.asList("player","enemy_hero","ally_hero","enemy_tower","ally_tower","enemy_minion","ally_minion","monster","skill_ready","skill_cooldown","objective","joystick","attack"));
    private static boolean team(YoloDecoder.Detection d){return d.label().startsWith("ally_")||d.label().startsWith("enemy_");}
    private static double distance(Control c,YoloDecoder.Detection d,int w){
        if(c.x()<d.left()-w*.015||c.x()>d.right()+w*.015||c.y()<d.top()-w*.055||c.y()>d.top()+Math.min(w*.045,(d.bottom()-d.top())*.45))return Double.POSITIVE_INFINITY;
        return Math.hypot(c.x()-d.x(),c.y()-d.top());
    }
    private static String tag(YoloDecoder.Detection d){
        boolean ally=d.label().startsWith("ally_");
        return d.label().endsWith("_tower")?(ally?"ALLY TURRET":"ENEMY TURRET"):d.label().endsWith("_minion")?(ally?"ALLY MINION":"ENEMY MINION"):ally?"ALLY":"ENEMY";
    }
    static void fuse(List<Control> controls,List<YoloDecoder.Detection> detections,int width){
        List<Control> bars=new ArrayList<>();
        for(Control c:controls)if(c.barWidth()>0&&c.label().matches("ALLY|ENEMY|ALLY TURRET|ENEMY TURRET|ALLY MINION|ENEMY MINION"))bars.add(c);
        List<YoloDecoder.Detection> valid=new ArrayList<>();
        for(var d:detections){
            if(d.confidence()<.55||!CONTEXT.contains(d.label()))continue;
            controls.add(new Control("YOLO/"+d.label().toUpperCase(Locale.ROOT),d.x(),d.y(),(int)(100*d.confidence())));
            if(d.confidence()>=.72&&team(d))valid.add(d);
        }
        Map<Control,List<YoloDecoder.Detection>> matched=new LinkedHashMap<>();
        for(var d:valid){
            Control best=null;double v=width*.09,second=width*.09;
            for(Control b:bars){
                // Enemy detectors cannot turn independent blue/green bars into hostile targets.
                if(d.label().startsWith("enemy_")&&TargetSafety.ally(b.label()))continue;
                double q=distance(b,d,width);if(q<v){second=v;v=q;best=b;}else if(q<second)second=q;
            }
            if(best!=null&&second-v>width*.009)matched.computeIfAbsent(best,k->new ArrayList<>()).add(d);
        }
        for(var entry:matched.entrySet()){
            Control bar=entry.getKey();List<YoloDecoder.Detection> candidates=entry.getValue();
            var first=candidates.get(0);boolean conflict=candidates.stream().anyMatch(d->!tag(d).equals(tag(first)));
            String label=conflict?"UNKNOWN UNIT":tag(first);
            // Explicit known tower identity cannot be silently overwritten by a different hostile class.
            if(TargetSafety.turret(bar.label())&&!TargetSafety.turret(label)&&!TargetSafety.ally(label))label="UNKNOWN UNIT";
            int index=controls.indexOf(bar);if(index>=0)controls.set(index,new Control(label,bar.x(),bar.y(),bar.barWidth()));
            if(conflict)controls.add(new Control("VISION/CONFLICT",bar.x(),bar.y(),candidates.size()));
        }
        TargetSafety.sanitize(controls,width);
    }
}
