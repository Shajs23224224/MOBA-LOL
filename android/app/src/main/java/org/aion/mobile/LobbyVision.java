package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Pixel evidence for wide golden menu buttons. Coordinates are measured from
 * the component, not a hard-coded tap. Text and screen context determine its purpose. */
final class LobbyVision {
    private static boolean gold(int p){
        int r=p>>16&255,g=p>>8&255,b=p&255;
        return r>=165&&g>=115&&r>=g*.96&&r-b>=40&&g-b>=20;
    }
    private static boolean blue(int p){
        int r=p>>16&255,g=p>>8&255,b=p&255;
        return b>=145&&g>=115&&g-r>=35&&b-r>=55&&b>=g*.99;
    }
    // Require the stacked warm and blue cards, not just one golden button.
    static boolean modeSelector(int[] px,int w,int h){
        if(w<200||h<90||px.length!=w*h)return false;
        return palette(px,w,h,.60,.75,.10,.35,true)>.50
            &&palette(px,w,h,.60,.75,.38,.53,true)>.70
            &&palette(px,w,h,.60,.75,.56,.62,true)>.38
            &&palette(px,w,h,.60,.75,.65,.85,false)>.50
            &&palette(px,w,h,.60,.75,.90,.98,false)>.65;
    }
    private static double palette(int[] px,int w,int h,double l,double r,double t,double b,boolean warm){
        int hit=0,total=0;
        for(int y=(int)(h*t);y<(int)(h*b);y++)for(int x=(int)(w*l);x<(int)(w*r);x++){
            int p=px[y*w+x],red=p>>16&255,g=p>>8&255,blue=p&255;
            if(warm?red>g*1.04&&g>blue*1.35&&red>105:blue>red*1.3&&g>red*1.1&&blue>60)hit++;
            total++;
        }
        return total==0?0:(double)hit/total;
    }
    private static int light(int color) {
        return ((color >> 16 & 255) + 2 * (color >> 8 & 255) + (color & 255)) / 4;
    }

    // A light cross with four darker gaps. Reject multiple distinct candidates.
    private static Control closeIcon(int[] pixels,int w,int h,int sw,int sh) {
        int best=0,bx=0,by=0;
        for(int y=Math.max(7,h/35);y<h*.45;y++) for(int x=w*3/5;x<w-7;x++) {
            int i=y*w+x;
            if(light(pixels[i])<165)continue;
            for(int radius=3;radius<=6;radius++){
                int score=255;
                for(int k=2;k<=radius;k++){
                    int row=k*w;
                    int arms=Math.min(Math.min(light(pixels[i-row-k]),light(pixels[i-row+k])),
                        Math.min(light(pixels[i+row-k]),light(pixels[i+row+k])));
                    int gaps=Math.max(Math.max(light(pixels[i-row]),light(pixels[i+row])),
                        Math.max(light(pixels[i-k]),light(pixels[i+k])));
                    score=Math.min(score,arms-gaps);
                }
                if(score<62)continue;
                if(best>0 && Math.hypot(x-bx,y-by)>7)return null;
                if(score>best){best=score;bx=x;by=y;}
            }
        }
        if(best==0)return null;
        // For an image-only card, verify a bright panel edge on both sides
        // of its upper-right corner against a dimmed background.
        boolean top=false,right=false;
        for(int gap=3;gap<=h/8;gap++){
            int above=by-gap, outside=bx+gap;
            if(above>=2){
                int hits=0;
                for(int n=1;n<=5;n++){
                    int x=bx-n*w/16;
                    if(light(pixels[(above+2)*w+x])-light(pixels[(above-2)*w+x])>=44)hits++;
                }
                if(hits>=4)top=true;
            }
            if(outside+2<w){
                int hits=0;
                for(int n=1;n<=5;n++){
                    int y=by+n*h/14;
                    if(light(pixels[y*w+outside-2])-light(pixels[y*w+outside+2])>=44)hits++;
                }
                if(hits>=4)right=true;
            }
        }
        return new Control(top&&right?"HUD/PANEL_CLOSE_X":"HUD/CLOSE_X",bx*sw/w,by*sh/h);
    }

    static List<Control> scan(int[] px,int w,int h,int sw,int sh){
        var out=new ArrayList<Control>();if(w<200||h<90||px.length!=w*h)return out;
        Control close=closeIcon(px,w,h,sw,sh);
        if(close!=null)out.add(close);
        if(modeSelector(px,w,h))out.add(new Control("HUD/MODE_SELECTOR",sw*2/3,sh/2));
        for(int kind=0;kind<2;kind++){
        boolean[] used=new boolean[px.length];int[] q=new int[px.length];
        for(int y=(int)(h*.70);y<h-1;y++)for(int x=1;x<w-1;x++){
            int at=y*w+x;if(used[at]||!(kind==0?gold(px[at]):blue(px[at])))continue;
            used[at]=true;q[0]=at;int head=0,tail=1,minX=x,maxX=x,minY=y,maxY=y;
            while(head<tail){
                int p=q[head++],xx=p%w,yy=p/w;
                minX=Math.min(minX,xx);maxX=Math.max(maxX,xx);minY=Math.min(minY,yy);maxY=Math.max(maxY,yy);
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    int nx=xx+dx,ny=yy+dy;if(nx<0||nx>=w||ny<(int)(h*.67)||ny>=h)continue;
                    int k=ny*w+nx;if(!used[k]&&(kind==0?gold(px[k]):blue(px[k]))){used[k]=true;q[tail++]=k;}
                }
            }
            int bw=maxX-minX+1,bh=maxY-minY+1;
            if(bw<w*.10||bw>w*.36||bh<h*.035||bh>h*.17||bw<2.15*bh||tail<bw*bh*.49)continue;
            // Blue confirmation buttons are narrower and restricted to the lower right.
            if(kind==1&&(minX<w*.66||minY<h*.78||bw>w*.24||bh>h*.12))continue;
            out.add(new Control(kind==0?"HUD/LOBBY_GOLD":"HUD/LOBBY_BLUE",(minX+maxX)*sw/(2*w),(minY+maxY)*sh/(2*h),bw*sw/w));
        }
        }
        return out;
    }
    static Control portrait(int[] px,int w,int h,int sw,int sh,Control name){
        int x=Math.round(name.x()*w/(float)sw),y=Math.round(name.y()*h/(float)sh);
        if(x<w*.73||y<h*.14||y>h*.82)return name;
        int bestX=x,bestY=y;double best=0;
        int cy=y-(int)(h*.09);
        for(int yy=cy-(int)(h*.025);yy<=cy+(int)(h*.025);yy+=2)for(int xx=x-(int)(h*.022);xx<=x+(int)(h*.022);xx+=2){
            int r=Math.max(6,Math.round(h*.060f));if(xx-r-2<0||xx+r+2>=w||yy-r-2<0||yy+r+2>=h)continue;
            int edge=0;
            for(int k=0;k<20;k++){
                double a=k*Math.PI/10;int ix=xx+(int)Math.round((r-2)*Math.cos(a)),iy=yy+(int)Math.round((r-2)*Math.sin(a));
                int ox=xx+(int)Math.round((r+2)*Math.cos(a)),oy=yy+(int)Math.round((r+2)*Math.sin(a));
                int v=px[iy*w+ix],u=px[oy*w+ox];int d=Math.abs((v>>16&255)-(u>>16&255))+Math.abs((v>>8&255)-(u>>8&255))+Math.abs((v&255)-(u&255));
                if(d>65)edge++;
            }
            double score=edge-Math.hypot(xx-x,yy-cy)*.15;
            if(edge>=10&&score>best){best=score;bestX=xx;bestY=yy;}
        }
        return best>0?new Control("HUD/DYRROTH_PORTRAIT",bestX*sw/w,bestY*sh/h):name;
    }
}
