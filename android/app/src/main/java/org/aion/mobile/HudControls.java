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
    // Fixed calibration from the supplied 1536 x 691 landscape HUD.
    // Keep exact fractional coordinates across Android screenshot sizes.
    private static final int REF_W=1536,REF_H=691;
    private static final int[][] FIXED={{303,541},{1285,592},{1095,605},{1164,478},{1290,405},
        {780,618},{878,617},{974,616},{315,204}};
    private static final String[] FIXED_KEYS={"JOYSTICK","ATTACK","SKILL_1","SKILL_2","SKILL_3","RECALL","REGEN","REVITALIZE","MAP_EXPAND"};
    static Control fixed(String label,int index,int w,int h,int confidence){
        return new Control(label,Math.round(FIXED[index][0]*w/(float)REF_W),Math.round(FIXED[index][1]*h/(float)REF_H),confidence);
    }
    private static boolean cyan(int p){int r=p>>16&255,g=p>>8&255,b=p&255;return g>65&&b>80&&g>r+18&&b>r+24;}
    private static boolean vividSkill(int p){int r=p>>16&255,g=p>>8&255,b=p&255;return (r>70&&r>g+22&&b>g+8)||(b>65&&b>g+15&&r>g+5);}
    private static double diskFraction(int[] px,int w,int h,int i,double radius,java.util.function.IntPredicate f){
        Control c=fixed("",i,w,h,0);int rad=Math.max(3,(int)(h*radius)),n=0,count=0;
        for(int y=c.y()-rad;y<=c.y()+rad;y++)for(int x=c.x()-rad;x<=c.x()+rad;x++){
            if(x<0||y<0||x>=w||y>=h||Math.hypot(x-c.x(),y-c.y())>rad)continue;
            n++;if(f.test(px[y*w+x]))count++;
        }
        return count/(double)Math.max(1,n);
    }
    private static boolean mapPalette(int[] px,int w,int h){
        int red=0,blue=0,total=0;
        for(int y=(int)(h*.025);y<(int)(h*.31);y++)for(int x=(int)(w*.045);x<(int)(w*.185);x++){
            int p=px[y*w+x],r=p>>16&255,g=p>>8&255,b=p&255;total++;
            if(r>95&&r>g+25&&r>b+15)red++;
            if(b>105&&b>r+27&&g>r+13)blue++;
        }
        return total>0&&red>total*.005&&blue>total*.035;
    }
    private static boolean greenBar(int p){int r=p>>16&255,g=p>>8&255,b=p&255;return g>=115&&g>r*1.30&&g>b*1.35;}
    private static Control centralHealthBar(int[] px,int w,int h,int sw,int sh){
        int left=(int)(w*.34),right=(int)(w*.66),best=0,bx=0,by=0;
        for(int y=(int)(h*.25);y<(int)(h*.55);y++){
            for(int x=left;x<right;){
                if(!greenBar(px[y*w+x])){x++;continue;}
                int first=x++;while(x<right&&greenBar(px[y*w+x]))x++;
                int len=x-first;if(len<w*.026||len>w*.105||len<=best)continue;
                int same=0,border=0;
                for(int j=first;j<x;j++){
                    if(greenBar(px[(y+1)*w+j]))same++;
                    if(light(px[(y-1)*w+j])<70||light(px[(y+3)*w+j])<70)border++;
                }
                if(same<len*.6||border<len*.45)continue;
                best=len;bx=(first+x-1)/2;by=y;
            }
        }
        return best==0?null:new Control("PLAYER",bx*sw/w,by*sh/h,Math.max(1,best*384/w));
    }
    private static void replace(List<Control> out,Control c){
        out.removeIf(x->x.label().equals(c.label()));out.add(c);
    }
    /** Activate fixed coordinates only when the live hero plus independent HUD
     * palette (minimap and action cluster) agrees. No touch is inferred from
     * an ad, results, selection or a dead champion. Skill readiness remains observed. */
    static boolean applyFixed(int[] px,int w,int h,int sw,int sh,List<Control> out){
        if(w<200||h<100||px.length!=w*h||sw/(double)sh<1.8||sw/(double)sh>2.5
            ||LobbyPolicy.strongMenu(out))return false;
        Control close=LobbyPolicy.dismissControl(out,sw,sh);
        // A weak decorative cross must not prevent independent live HUD verification.
        if(close!=null&&!close.label().equals("HUD/PANEL_CLOSE_X")&&!close.label().equals("HUD/CLOSE_X"))return false;
        Control player=get(out,"PLAYER","JUGADOR"),hp=get(out,"HUD/HP_PERCENT");
        if(hp!=null&&(hp.barWidth()<=0||hp.barWidth()>100))return false;
        boolean map=mapPalette(px,w,h)||get(out,"MAP_SELF","MAP_ALLY_CORE","MAP_ENEMY_CORE")!=null;
        boolean stick=diskFraction(px,w,h,0,.055,HudControls::cyan)>.35;
        boolean attack=diskFraction(px,w,h,1,.064,HudControls::cyan)>.30;
        boolean recall=diskFraction(px,w,h,5,.032,p->matches(p,1))>.24;
        boolean regen=diskFraction(px,w,h,6,.032,p->matches(p,2))>.24;
        boolean spell=diskFraction(px,w,h,7,.032,p->matches(p,2))>.24;
        int aux=(recall?1:0)+(regen?1:0)+(spell?1:0);
        // A moving knob can leave its origin. The attack and two aux icons now
        // confirm the layout without requiring an exact joystick/skill detector.
        if(!map||!attack||(!stick&&aux<2)||aux<1)return false;
        // The profile is not a licence to invent a hero when the screen is
        // a respawn timer. Recover a missed central green bar only after HUD
        // confirmation; otherwise keep waiting for the living hero.
        if(player==null){
            player=centralHealthBar(px,w,h,sw,sh);
            if(player==null)return false;
            replace(out,player);
            if(hp==null)replace(out,new Control("HUD/HP_UNKNOWN",player.x(),player.y()));
        }
        replace(out,new Control("HUD/FIXED_PROFILE",0,0,100));
        replace(out,fixed("JOYSTICK",0,sw,sh,100));
        replace(out,fixed("ATTACK",1,sw,sh,100));
        for(int i=0;i<FIXED_KEYS.length;i++){
            boolean ready=i<2||i==5&&recall||i==6&&regen||i==7&&spell
                ||i==8&&diskFraction(px,w,h,i,.019,p->matches(p,0))>.12;
            if(i>=2&&i<=4){
                final int slot=i-1;
                Control detected=get(out,"HUD/DYRROTH_READY/"+slot),pattern=get(out,"HUD/DYRROTH_SIG/"+slot);
                double bright=diskFraction(px,w,h,i,.043,p->light(p)>=70&&vividSkill(p));
                ready=detected!=null&&Math.hypot(detected.x()-fixed("",i,sw,sh,0).x(),detected.y()-fixed("",i,sw,sh,0).y())<sh*.09||bright>.18;
                replace(out,fixed("HUD/DYRROTH_SLOT/"+slot,i,sw,sh,ready?100:0));
                out.removeIf(c->c.label().equals("HUD/DYRROTH_READY/"+slot));
                if(ready)replace(out,fixed("HUD/DYRROTH_READY/"+slot,i,sw,sh,100));
                int sig=0;
                if(pattern!=null)sig=pattern.barWidth();
                else{
                    Control center=fixed("",i,w,h,0);int radius=Math.max(3,(int)(h*.028)),sum=0;int[] sample=new int[8];
                    for(int k=0;k<8;k++){double a=k*Math.PI/4;int x=center.x()+(int)Math.round(Math.cos(a)*radius),y=center.y()+(int)Math.round(Math.sin(a)*radius);sample[k]=light(px[y*w+x]);sum+=sample[k];}
                    for(int k=0;k<8;k++)if(sample[k]>sum/8+4)sig|=1<<k;
                }
                replace(out,fixed("HUD/DYRROTH_SIG/"+slot,i,sw,sh,sig));
            }
            replace(out,fixed("HUD/CONTROL/"+FIXED_KEYS[i],i,sw,sh,ready?100:0));
            if(i>=5){String key=FIXED_KEYS[i];out.removeIf(c->c.label().equals(key));if(ready)replace(out,fixed(key,i,sw,sh,100));}
        }
        return true;
    }
    static String status(List<Control> c){
        StringBuilder b=new StringBuilder("HUD ");
        int n=0;for(Control x:c)if(x.label().startsWith("HUD/CONTROL/")){n++;b.append(x.label().substring(12)).append(x.barWidth()>0?"✓ ":"? ");}
        return n+"/9 "+b;
    }
}

