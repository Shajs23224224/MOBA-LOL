package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Semantic detections supplement observed HUD evidence, never independently invent team identity. */
final class VisualFusion {
    static final Set<String> CONTEXT=new HashSet<>(Arrays.asList("player","enemy_hero","ally_hero","enemy_tower","ally_tower","enemy_minion","ally_minion","monster","skill_ready","skill_cooldown","objective","joystick","attack"));
    static void fuse(List<Control> controls,List<YoloDecoder.Detection> detections,int width){
        for(var d:detections){
            if(d.confidence()<.55||!CONTEXT.contains(d.label()))continue;
            int x=d.x(),y=d.y();controls.add(new Control("YOLO/"+d.label().toUpperCase(Locale.ROOT),x,y,(int)(100*d.confidence())));
            if(d.confidence()<.72)continue;
            boolean ally=d.label().startsWith("ally_"),enemy=d.label().startsWith("enemy_");
            if(!ally&&!enemy)continue;
            // A detector box is not a validated target by itself. Match existing colored health evidence.
            Control best=null;double dist=width*.09;
            for(Control c:controls){
                if(ally&&!c.label().matches("ALLY|ENEMY|ALLY TURRET")||enemy&&!c.label().equals("ENEMY"))continue;
                boolean inBox=c.x()>=d.left()-width*.015&&c.x()<=d.right()+width*.015&&c.y()>=d.top()-width*.055&&c.y()<=d.bottom();
                if(!inBox)continue;
                double n=Math.hypot(c.x()-x,c.y()-d.top());if(n<dist){dist=n;best=c;}
            }
            if(best==null)continue;
            String tag=ally?(d.label().equals("ally_tower")?"ALLY TURRET":d.label().equals("ally_minion")?"ALLY MINION":"ALLY"):
                d.label().equals("enemy_tower")?"ENEMY TURRET":d.label().equals("enemy_minion")?"ENEMY MINION":"ENEMY";
            int index=controls.indexOf(best);controls.set(index,new Control(tag,best.x(),best.y(),best.barWidth()));
        }
        TargetSafety.sanitize(controls,width);
    }
}
