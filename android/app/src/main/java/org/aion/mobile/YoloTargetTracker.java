package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Turns repeated, high-confidence YOLO world detections into short-lived tactical evidence. */
final class YoloTargetTracker {
    private record Track(String label,float x,float y,float width,float height,float confidence,int hits,long frame){}
    private List<Track> tracks=List.of();
    private long appliedFrame=-1;

    void reset(){tracks=List.of();appliedFrame=-1;}

    void fuse(List<Control> controls,List<YoloDecoder.Detection> detections,int width,int height,long frame){
        controls.removeIf(c->c.label().startsWith("YOLO_TRACK/"));
        if(frame>0&&frame!=appliedFrame&&width>0&&height>0){
        appliedFrame=frame;
        ArrayList<Track> next=new ArrayList<>();
        boolean[] used=new boolean[tracks.size()];
        for(YoloDecoder.Detection detection:detections){
            String tactical=label(detection.label());
            if(tactical==null||detection.confidence()<.78f)continue;
            float x=detection.x(),y=detection.y(),w=detection.right()-detection.left(),h=detection.bottom()-detection.top();
            int best=-1;double distance=Double.POSITIVE_INFINITY;
            for(int i=0;i<tracks.size();i++){
                Track old=tracks.get(i);
                if(used[i]||!old.label.equals(tactical)||frame-old.frame>1800)continue;
                double gap=Math.hypot(x-old.x,y-old.y);
                double gate=Math.max(30,Math.min(width,height)*.09);
                if(gap<gate&&gap<distance){best=i;distance=gap;}
            }
            int hits=1;
            if(best>=0){
                Track old=tracks.get(best);used[best]=true;
                hits=old.hits+1;
                x=.45f*x+.55f*old.x;y=.45f*y+.55f*old.y;
            }
            Track current=new Track(tactical,x,y,w,h,detection.confidence(),hits,frame);
            next.add(current);
        }
        for(int i=0;i<tracks.size();i++){
            Track old=tracks.get(i);
            if(!used[i]&&frame-old.frame<=850&&next.size()<32)next.add(old);
        }
        tracks=List.copyOf(next);
        }
        for(Track track:tracks)if(track.hits>=2&&frame>=track.frame&&frame-track.frame<=850){
            controls.add(new Control("YOLO_TRACK/"+track.label,Math.round(track.x),Math.round(track.y),Math.max(1,Math.round(100*track.confidence))));
            controls.add(new Control(track.label,Math.round(track.x),Math.round(track.y),Math.max(1,Math.round(100*track.confidence))));
        }
    }

    private static String label(String raw){
        return switch(raw){
            case "enemy_hero" -> "ENEMY HERO";
            case "enemy_tower" -> "ENEMY TURRET";
            case "enemy_minion" -> "ENEMY MINION";
            default -> null;
        };
    }
}
