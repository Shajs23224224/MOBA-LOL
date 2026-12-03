package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Pixel proposals for red/orange telegraphs and compact effects near the hero.
 * Proposals are NOT classified as enemy casts; temporal evidence is required by DodgeTactics. */
final class ThreatVision {
    static boolean warning(int p){int r=p>>16&255,g=p>>8&255,b=p&255;
        return r>=165&&r-g>=55&&r-b>=50&&g>=20&&g<190&&b<155;
    }
    static List<Control> scan(int[] px,int w,int h,int sw,int sh,Control player,List<Control> entities){
        var out=new ArrayList<Control>();if(player==null||w<200||h<100||px.length!=w*h)return out;
        int ox=player.x()*w/sw,oy=Math.min(h-1,player.y()*h/sh+(int)(h*.105));
        out.add(new Control("THREAT/ORIGIN",ox*sw/w,oy*sh/h));
        int r=(int)(w*.26),l=Math.max((int)(w*.20),ox-r),rr=Math.min((int)(w*.75),ox+r),
            t=Math.max((int)(h*.10),oy-r),b=Math.min((int)(h*.84),oy+r);
        if(l>=rr||t>=b)return out;
        byte[] mask=new byte[w*h];int[] q=new int[(rr-l)*(b-t)];
        for(int y=t;y<b;y++)for(int x=l;x<rr;x++){
            if(!warning(px[y*w+x]))continue;
            boolean bar=false;
            for(Control e:entities)if(e.label().matches("PLAYER|ALLY|ENEMY|ENEMY MINION|ALLY MINION")
                &&Math.abs(e.x()*w/sw-x)<Math.max(8,e.barWidth()*w/768+12)&&Math.abs(e.y()*h/sh-y)<h*.035){bar=true;break;}
            if(!bar)mask[y*w+x]=1;
        }
        for(int y=t;y<b;y++)for(int x=l;x<rr;x++){
            int at=y*w+x;if(mask[at]!=1)continue;
            mask[at]=2;q[0]=at;int head=0,tail=1,minX=x,maxX=x,minY=y,maxY=y,sx=0,sy=0;
            while(head<tail){int p=q[head++],xx=p%w,yy=p/w;sx+=xx;sy+=yy;minX=Math.min(minX,xx);maxX=Math.max(maxX,xx);minY=Math.min(minY,yy);maxY=Math.max(maxY,yy);
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){int nx=xx+dx,ny=yy+dy;if(nx<l||nx>=rr||ny<t||ny>=b)continue;int k=ny*w+nx;if(mask[k]==1){mask[k]=2;q[tail++]=k;}}}
            int bw=maxX-minX+1,bh=maxY-minY+1;if(tail<6||bw>w*.27||bh>h*.6||Math.max(bw,bh)<3)continue;
            double aspect=Math.max(bw,bh)/(double)Math.min(bw,bh),fill=tail/(double)(bw*bh);
            int cx=(minX+maxX)/2,cy=(minY+maxY)/2;
            if(bw>=w*.035&&bh>=w*.026&&aspect<2.5&&fill<.68&&fill>.025){
                // Require colored boundary in multiple angular sectors, excluding mere red text/bars.
                int ring=0;double radius=(bw+bh)*.25;
                for(int i=0;i<12;i++){double a=i*Math.PI/6;boolean hit=false;
                    for(double f:new double[]{.62,.78,.95,1.10}){int xx=(int)Math.round(cx+Math.cos(a)*bw*.5*f),yy=(int)Math.round(cy+Math.sin(a)*bh*.5*f);if(xx>=l&&xx<rr&&yy>=t&&yy<b&&mask[yy*w+xx]>0)hit=true;}
                    if(hit)ring++;}
                if(ring>=7)out.add(new Control("THREAT/AREA",cx*sw/w,cy*sh/h,(int)Math.round(radius*sw/w)));
            }else if(Math.max(bw,bh)>=w*.045&&aspect>=3&&bh>=3&&bw>=3){
                // Long telegraph: preserve its two endpoints; only diagonal/vertical lines, not health bars.
                if(bh>=w*.023)out.add(new Control("THREAT/LINE",cx*sw/w,cy*sh/h,Math.max(bw,bh)*sw/w/2));
            }else if(bw<=w*.04&&bh<=h*.075&&aspect<3&&fill>=.28){
                // Red armor and minion bodies are not independent missile evidence.
                boolean body=false;
                for(Control e:entities)if(e.label().matches("PLAYER|ALLY|ENEMY|ENEMY MINION|ALLY MINION")){
                    double dx=Math.abs(cx-e.x()*w/(double)sw),dy=cy-e.y()*h/(double)sh;
                    if(dx<w*.029&&dy>=-h*.008&&dy<(e.label().equals("PLAYER")?h*.19:h*.13)){body=true;break;}
                }
                if(!body)out.add(new Control("THREAT/PROJECTILE",sx*sw/(tail*w),sy*sh/(tail*h),Math.max(bw,bh)*sw/w/2));
            }
        }
        out.sort(Comparator.comparingDouble(c->Math.hypot(c.x()-ox*sw/(double)w,c.y()-oy*sh/(double)h)));
        return out.size()>20?new ArrayList<>(out.subList(0,20)):out;
    }
}
