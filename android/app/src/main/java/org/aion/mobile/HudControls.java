package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Profile-specific, pixel-confirmed HUD controls. Relative anchors define search
 * windows, never unconditional touch coordinates. No original screenshot is bundled. */
final class HudControls {
    private record Spec(String key,double x,double y,double radius,int color){}
    private static final Spec[] AUX={
        new Spec("MAP_EXPAND",.204,.293,.021,0),
        new Spec("RECALL",.508,.893,.045,1),
        new Spec("REGEN",.571,.893,.045,2),
        new Spec("REVITALIZE",.635,.893,.045,2)};
    private static int light(int p){return (3*(p>>16&255)+6*(p>>8&255)+(p&255))/10;}
    private static boolean matches(int p,int code){
        int r=p>>16&255,g=p>>8&255,b=p&255;
        return code==0?Math.min(r,Math.min(g,b))>120&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<75:
            code==1?b>90&&b-r>30:g>75&&g-r>25&&g-b>25;
    }
    private record Disc(int x,int y,int evidence,int brightness,double score){}
    private static Disc locate(int[] pixels,int w,int h,Spec s){
        int ax=(int)Math.round(s.x*w),ay=(int)Math.round(s.y*h),r=Math.max(4,(int)Math.round(s.radius*h)),span=Math.max(3,(int)(h*.022));
        Disc best=null;
        for(int y=ay-span;y<=ay+span;y+=2)for(int x=ax-span;x<=ax+span;x+=2){
            if(x-r-3<0||x+r+3>=w||y-r-3<0||y+r+3>=h)continue;
            int n=0,color=0,lum=0,edge=0;
            for(int dy=-r;dy<=r;dy++)for(int dx=-r;dx<=r;dx++){
                if(dx*dx+dy*dy>r*r*.77)continue;int p=pixels[(y+dy)*w+x+dx];n++;if(matches(p,s.color))color++;lum+=light(p);
            }
            for(int i=0;i<24;i++){
                double a=i*Math.PI/12;int xi=x+(int)Math.round(Math.cos(a)*r*.75),yi=y+(int)Math.round(Math.sin(a)*r*.75);
                int xo=x+(int)Math.round(Math.cos(a)*(r+3)),yo=y+(int)Math.round(Math.sin(a)*(r+3));
                if(Math.abs(light(pixels[yi*w+xi])-light(pixels[yo*w+xo]))>=16)edge++;
            }
            double fraction=color/(double)Math.max(1,n);
            if(fraction<(s.color==0?.21:.43)||edge<(s.color==0?4:8))continue;
            double score=fraction*3+edge/24.0-Math.hypot(x-ax,y-ay)/Math.max(1,span)*.42;
            var d=new Disc(x,y,(int)Math.round(fraction*100),lum/Math.max(1,n),score);
            if(best==null||d.score>best.score)best=d;
        }
        return best;
    }
    /** Only use this layout when the actual stick, attack, player and at least two
     * of the three matched skill slots are visible. Missing icons stay unknown. */
    static List<Control> scan(int[] pixels,int w,int h,int sw,int sh,List<Control> context){
        ArrayList<Control> out=new ArrayList<>();
        if(w<200||h<100||pixels.length!=w*h||LobbyPolicy.strongMenu(context))return out;
        Control stick=get(context,"JOYSTICK"),attack=get(context,"ATTACK"),player=get(context,"PLAYER");
        if(stick==null||attack==null||player==null||Math.abs(stick.x()/(double)sw-.197)>.055||
            Math.abs(stick.y()/(double)sh-.782)>.11||Math.abs(attack.x()/(double)sw-.83)>.065||attack.y()<sh*.72)return out;
        int count=0;for(int i=1;i<=3;i++)if(get(context,"HUD/DYRROTH_SLOT/"+i)!=null)count++;
        if(count<2)return out;
        out.add(new Control("HUD/CONTROL/JOYSTICK",stick.x(),stick.y(),100));
        out.add(new Control("HUD/CONTROL/ATTACK",attack.x(),attack.y(),100));
        for(int i=1;i<=3;i++){
            Control slot=get(context,"HUD/DYRROTH_SLOT/"+i);
            if(slot==null)continue;
            out.add(new Control("HUD/CONTROL/SKILL_"+i,slot.x(),slot.y(),get(context,"HUD/DYRROTH_READY/"+i)!=null?100:0));
        }
        for(Spec spec:AUX){
            Disc d=locate(pixels,w,h,spec);if(d==null)continue;
            int x=d.x*sw/w,y=d.y*sh/h;
            boolean ready=spec.color==0||d.brightness>=65;
            out.add(new Control("HUD/CONTROL/"+spec.key,x,y,ready?d.evidence:0));
            if(ready)out.add(new Control(spec.key,x,y,d.evidence));
        }
        return out;
    }
    static String status(List<Control> c){
        StringBuilder b=new StringBuilder("HUD ");
        int n=0;for(Control x:c)if(x.label().startsWith("HUD/CONTROL/")){n++;b.append(x.label().substring(12)).append(x.barWidth()>0?"✓ ":"? ");}
        return n+"/9 "+b;
    }
}
