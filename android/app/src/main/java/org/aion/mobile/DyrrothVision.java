package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Finds the three purple skill discs on the observed HUD; never emits a guessed tap.
 * The HUD is evidence for the configured hero, not a general image classifier. */
final class DyrrothVision {
    private record Disc(int x,int y,int r,int brightness,int signature,double score){}
    private static int lum(int p){return (3*(p>>16&255)+6*(p>>8&255)+(p&255))/10;}
    private static boolean purple(int p){int r=p>>16&255,g=p>>8&255,b=p&255;return b>g+10&&r>g+5&&b>30;}
    private static Disc measure(int[] rgb,int w,int h,int x,int y,int r){
        int in=0,colors=0,light=0,bright=0,edge=0;int[] sums=new int[8],counts=new int[8];
        if(x-r-3<0||y-r-3<0||x+r+3>=w||y+r+3>=h)return null;
        for(int dy=-r;dy<=r;dy+=2)for(int dx=-r;dx<=r;dx+=2){
            if(dx*dx+dy*dy>r*r*.64)continue;
            int p=rgb[(y+dy)*w+x+dx],l=lum(p);in++;if(purple(p))colors++;light+=l;if(l>=88)bright++;
            int b=(dx>=0?1:0)+(dy>=0?2:0)+(Math.abs(dx)>Math.abs(dy)?4:0);sums[b]+=l;counts[b]++;
        }
        for(int k=0;k<20;k++){
            double a=k*Math.PI/10;
            int xi=x+(int)Math.round(Math.cos(a)*r*.89),yi=y+(int)Math.round(Math.sin(a)*r*.89);
            int xo=x+(int)Math.round(Math.cos(a)*(r+3)),yo=y+(int)Math.round(Math.sin(a)*(r+3));
            if(Math.abs(lum(rgb[yi*w+xi])-lum(rgb[yo*w+xo]))>=17)edge++;
        }
        if(in==0||colors<in*.28||edge<8)return null;
        int avg=light/in,sig=0;for(int k=0;k<8;k++)if(counts[k]>0&&sums[k]/counts[k]>avg+4)sig|=1<<k;
        double score=colors/(double)in*2+edge/20.0;
        return new Disc(x,y,r,avg,sig,score+(bright/(double)in)*.12);
    }
    static List<Control> scan(int[] rgb,int w,int h,int sw,int sh){
        ArrayList<Control> out=new ArrayList<>();
        if(w<200||h<100||rgb.length!=w*h)return out;
        // Relative search windows follow the standard skill arc, but only pixel-verified discs are returned.
        double[][] anchors={{.711,.873},{.754,.69},{.840,.586}};
        for(int i=0;i<3;i++){
            int ax=(int)(w*anchors[i][0]),ay=(int)(h*anchors[i][1]);Disc best=null;
            int span=Math.max(4,(int)(h*.044)),r0=Math.max(7,(int)(h*.051));
            for(int y=ay-span;y<=ay+span;y+=3)for(int x=ax-span;x<=ax+span;x+=3)
                for(int r=r0;r<=h*.067;r+=3){
                    Disc d=measure(rgb,w,h,x,y,r);if(d==null)continue;
                    double distance=Math.hypot(x-ax,y-ay)/h;
                    d=new Disc(d.x,d.y,d.r,d.brightness,d.signature,d.score-distance*4);
                    if(best==null||d.score>best.score)best=d;
                }
            if(best==null)continue;
            int slot=i+1,x=best.x*sw/w,y=best.y*sh/h;
            out.add(new Control("HUD/DYRROTH_SLOT/"+slot,x,y,best.brightness));
            out.add(new Control("HUD/DYRROTH_SIG/"+slot,x,y,best.signature));
            // Dark/unlearned/cooling icons are not castable. OCR cooldown overrides this candidate.
            if(best.brightness>=60)out.add(new Control("HUD/DYRROTH_READY/"+slot,x,y,best.brightness));
        }
        return out;
    }
}
