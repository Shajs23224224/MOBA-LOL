package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Finds the three purple skill discs on the observed HUD; never emits a guessed tap.
 * The HUD is evidence for the configured hero, not a general image classifier. */
final class DyrrothVision {
    // Cyan strokes of the Dyrroth preview title, sampled at 384 px width.
    // Each bit is one cell, starting at the left. Compare normalized contrast
    // over the entire word, including spaces between the letter strokes.
    private static final int[] TITLE={0x0a0007,0x3aeb99,0x2b29a9,0x2ba969,0x02c047,0x000020};
    static boolean previewTitle(int[] px,int w,int h){
        for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
            double total=0,squares=0,ink=0;
            int n=0,letters=0;
            for(int row=0;row<TITLE.length;row++)for(int col=0;col<22;col++){
                int left=98+dx+col,top=6+dy+row;
                int x0=Math.round(left*w/384f),x1=Math.round((left+1)*w/384f);
                int y0=Math.round(top*h/173f),y1=Math.round((top+1)*h/173f);
                if(x1<=x0||y1<=y0)continue;
                double cyan=0;
                for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
                    int p=px[y*w+x],g=p>>8&255;
                    cyan+=Math.max(0,Math.min(g,p&255)-(p>>16&255))*Math.min(1,Math.max(0,(g-65)/45.0));
                }
                cyan/=(x1-x0)*(y1-y0);
                total+=cyan;squares+=cyan*cyan;n++;
                if((TITLE[row]&(1<<col))!=0){ink+=cyan;letters++;}
            }
            if(n<110)continue;
            double energy=squares-total*total/n,mask=letters-letters*(double)letters/n;
            if(energy>n*36&&ink-total*letters/n>.69*Math.sqrt(energy*mask))return true;
        }
        return false;
    }

    // Normalized luminance and red-minus-blue contrasts in a 5x5 grid
    // inside the portrait. Omit the corner occupied by the role badge.
    // The selected face is dimmed, so match contrast before checking brightness.
    private static final int[] FACE_LIGHT={
        41,-5,-1,-5,-2, 24,-20,-7,6,-10, 42,20,2,-8,-52, 23,18,9,-14,-15, -13,-13,-20,-1};
    private static final int[] FACE_COLOR={
        -32,-26,-26,-12,1, -23,25,-11,17,27, -25,-20,-12,12,17, -16,-14,-1,19,29, 2,9,24,35};
    private static double contrast(double[] samples,int[] reference,double mean){
        double dot=0,energy=0;
        for(int i=0;i<samples.length;i++){
            double d=samples[i]-mean;
            dot+=d*reference[i];energy+=d*d;
        }
        return energy<24*36?0:dot/(100*Math.sqrt(energy));
    }
    private static boolean selectedRing(int[] px,int w,int h,double cx,double cy){
        int bright=0;
        for(int k=0;k<32;k++){
            double angle=k*Math.PI/16,dx=Math.cos(angle)*w/1536,dy=Math.sin(angle)*h/691;
            for(int r=43;r<=51;r+=2){
                int p=px[(int)(cy+dy*r)*w+(int)(cx+dx*r)];
                int red=p>>16&255,green=p>>8&255,blue=p&255;
                if(red>170&&green>145&&blue>80&&red>blue+10&&green>blue+4){bright++;break;}
            }
        }
        return bright>=18;
    }
    // Only called inside a verified two-column roster. Search continuously
    // along both columns, including rows displaced by a partial scroll.
    static Control rosterFace(int[] px,int w,int h,int sw,int sh){
        if(w<256||h<100||px.length!=w*h||Math.abs(w/(double)h-1536.0/691)>.18)return null;
        int cell=Math.round(w*12f/1536),side=cell*5,step=Math.max(1,Math.round(w/384f));
        double[] light=new double[24],color=new double[24];
        double best=.84,brightness=0,cx=0,cy=0;
        for(int column:new int[]{1284,1403})for(int shift=-1;shift<=1;shift++){
            int left=Math.round(column*w/1536f-side*.5f)+shift*step;
            for(int top=Math.round(h*102f/691-side*.5f);top+side*.5<h*565f/691;top+=step){
                double l=0,c=0;
                for(int i=0;i<24;i++){
                    int start=(top+i/5*cell)*w+left+i%5*cell,ls=0,cs=0;
                    for(int y=0;y<cell;y++)for(int x=0;x<cell;x++){
                        int p=px[start+y*w+x],red=p>>16&255,blue=p&255;
                        ls+=red+2*(p>>8&255)+blue;cs+=red-blue;
                    }
                    l+=light[i]=ls/(4.0*cell*cell);
                    c+=color[i]=cs/(double)(cell*cell);
                }
                l/=24;c/=24;
                double a=contrast(light,FACE_LIGHT,l);
                if(a<.74)continue;
                double b=contrast(color,FACE_COLOR,c);
                if(b<.74)continue;
                double score=.6*a+.4*b;
                if(score<=.84)continue;
                double x=left+side*.5,y=top+side*.5;
                if(cx!=0&&Math.hypot(x-cx,y-cy)>side*.6)return null;
                if(score>best){best=score;cx=x;cy=y;brightness=l;}
            }
        }
        if(cx==0)return null;
        String state=selectedRing(px,w,h,cx,cy)?"HUD/DYRROTH_RING":
            brightness>=94?"HUD/DYRROTH_PORTRAIT":"HUD/DYRROTH_DIM";
        return new Control(state,(int)Math.round(cx*sw/w),(int)Math.round(cy*sh/h));
    }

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
