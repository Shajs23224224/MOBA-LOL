package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
public class VisionProbe {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        List<String> labels=List.of("ally_tower","enemy_hero");
        float[] row={160,160,80,80,.92f,.1f, 161,160,80,80,.85f,.1f, 240,160,40,40,.1f,.9f};
        var detections=YoloDecoder.decode(row,new int[]{1,3,6},labels,false,false,320,320,640,320,.55f);
        check(detections.size()==2,"NMS");
        check(detections.get(0).x()==320&&detections.get(0).y()==160,"letterbox inverse");
        float[] t=new float[row.length];for(int i=0;i<3;i++)for(int j=0;j<6;j++)t[j*3+i]=row[i*6+j];
        check(detections.equals(YoloDecoder.decode(t,new int[]{1,6,3},labels,false,false,320,320,640,320,.55f)),"transpose");
        float[] normalized={.5f,.5f,.25f,.25f,.9f,.95f,.05f};
        check(YoloDecoder.decode(normalized,new int[]{1,1,7},labels,true,true,320,320,640,320,.55f).get(0).x()==320,"normalized objectness");
        var controls=new ArrayList<Control>();
        controls.add(new Control("ENEMY",320,80,60));
        VisualFusion.fuse(controls,detections,640);
        check(controls.stream().anyMatch(c->c.label().equals("ALLY TURRET")),"ally overrides red");
        check(controls.stream().noneMatch(c->TargetSafety.visibleHostile(c,controls,640)),"no hostile from context only");
        var lines=List.of(new ScreenSemantics.Line("Enemy hero",20,20,120,40),new ScreenSemantics.Line("$1234",500,10,600,30),new ScreenSemantics.Line("02:35",200,10,260,30),new ScreenSemantics.Line("RECALL",260,250,320,280));
        controls.addAll(ScreenSemantics.interpret(lines,640,320));
        check(controls.stream().anyMatch(c->c.label().equals("HUD/GOLD")&&c.barWidth()==1234),"gold");
        check(controls.stream().anyMatch(c->c.label().equals("HUD/TIME")&&c.barWidth()==155),"timer");
        check(controls.stream().anyMatch(c->c.label().equals("HUD/TEXT/RECALL")),"recall");
        check(controls.stream().noneMatch(c->TargetSafety.visibleHostile(c,controls,640)),"OCR not target");
        System.out.println("Vision decoder, inverse letterbox, NMS, OCR and ally safety OK");
    }
}
