package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Reject isolated portrait jumps. A short-lived hint can orient navigation but never supervise training. */
final class MapTracker {
    private Control last,candidate;private long seen;private int consistent;
    void reset(){last=candidate=null;seen=0;consistent=0;}
    void stabilize(List<Control> controls,long now){
        if(!inMatch(stage(controls))){reset();return;}
        Control self=get(controls,"MAP_SELF");
        if(self!=null){
            boolean jump=last!=null&&now-seen<2400&&Math.hypot(self.x()-last.x(),self.y()-last.y())>155;
            if(jump){
                if(candidate!=null&&Math.hypot(candidate.x()-self.x(),candidate.y()-self.y())<70)consistent++;
                else{candidate=self;consistent=1;}
                if(consistent<2){controls.remove(self);self=null;}
            }
            if(self!=null){last=self;seen=now;candidate=null;consistent=0;}
        }
        if(self==null&&last!=null&&now-seen<=1400)
            controls.add(new Control("MAP_SELF_HINT",last.x(),last.y(),last.barWidth()));
    }
}
