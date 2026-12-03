package org.aion.mobile;
import android.graphics.Bitmap;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Only real in-match captures generate examples. Raw HUD candidates and optional
 * YOLO provide weak supervision; prediction labels are never recycled as training truth. */
final class VisualLearning {
    private record Candidate(int x,int y,int label,int streak){}
    private List<Candidate> previous=Collections.emptyList();
    private long lastFrame;
    private final OnlineVision model;
    VisualLearning(OnlineVision model){this.model=model;}
    OnlineVision model(){return model;}
    private static int label(Control c){return c.label().equals("ALLY")||c.label().equals("PLAYER")?0:c.label().equals("ENEMY")?1:-1;}
    private static float[] patch(Bitmap image,Control c){
        int w=image.getWidth(),h=image.getHeight(),radius=Math.max(8,(int)(h*.07));
        if(c.x()-radius<0||c.x()+radius>=w||c.y()+2*radius>=h||c.y()<0)return null;
        float[] x=new float[OnlineVision.INPUT];int i=0;
        // Exclude the colored health bar itself; learn the unit appearance below it.
        for(int j=0;j<8;j++)for(int k=0;k<8;k++){
            int px=c.x()-radius+(2*k+1)*radius/8,py=c.y()+Math.max(4,h/55)+(2*j+1)*radius/8;
            if(py>=h)return null;int p=image.getPixel(px,py);
            x[i++]=((p>>16)&255)/255f;x[i++]=((p>>8)&255)/255f;x[i++]=(p&255)/255f;
        }return x;
    }
    private static boolean conflicting(Control c,int label,List<Control> controls,List<YoloDecoder.Detection> detections,int w){
        for(Control other:controls)if(other!=c&&label(other)>=0&&label(other)!=label&&TargetSafety.conflict(c,other,w))return true;
        for(var d:detections){
            if(d.confidence()<.75||!d.label().matches("(ally|enemy)_(hero|tower|minion)"))continue;
            if(c.x()<d.left()-w*.015||c.x()>d.right()+w*.015||c.y()<d.top()-w*.055||c.y()>d.bottom())continue;
            if((d.label().startsWith("enemy")?1:0)!=label)return true;
        }return false;
    }
    List<Control> observe(Bitmap image,List<Control> raw,List<YoloDecoder.Detection> detections,long now){
        if(!inMatch(stage(raw)))return Collections.emptyList();
        int w=image.getWidth(); List<Control> signals=new ArrayList<>();List<Candidate> next=new ArrayList<>();
        if(now-lastFrame>2500)previous=Collections.emptyList();lastFrame=now;
        boolean ready=model.ready();int count=0;
        for(Control c:raw){
            int kind=label(c);if(kind<0||c.barWidth()<8||count++>=16)continue;
            if(conflicting(c,kind,raw,detections,w))continue;
            float[] x=patch(image,c);if(x==null)continue;
            int streak=1;for(var p:previous)if(p.label==kind&&Math.hypot(p.x-c.x(),p.y-c.y())<w*.035){streak=Math.max(streak,p.streak+1);}
            next.add(new Candidate(c.x(),c.y(),kind,Math.min(8,streak)));
            if(ready){double p=model.hostile(x);
                if(p<.1||p>.9)signals.add(new Control(p<.1?"LEARNED/ALLY_APPEARANCE":"LEARNED/HOSTILE_APPEARANCE",c.x(),c.y(),(int)(100*Math.max(p,1-p))));
            }
            // Track consistency; skip unverified or contradictory detections. Never label from the student.
            if(streak>=3)model.observe(x,kind,now/10000);
        }
        previous=next;model.train(now/5000);return signals;
    }
    static void apply(List<Control> controls,List<Control> signals,int width){
        // Weak labels are advisory only. They may not hide current independently detected enemies.
        for(Control signal:signals){
            Control best=null;double dist=width*.022,second=width*.022;
            for(Control c:controls)if(label(c)>=0&&c.barWidth()>0){
                double q=Math.hypot(c.x()-signal.x(),c.y()-signal.y());
                if(q<dist){second=dist;dist=q;best=c;}else if(q<second)second=q;
            }
            if(best!=null&&second-dist>width*.005)controls.add(new Control(signal.label(),best.x(),best.y(),signal.barWidth()));
        }
    }
}
