package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Golden circular level-up button with a light plus glyph. Does not confuse a skill itself with its upgrade. */
final class UpgradeVision {
    private record Candidate(int x,int y,int r,int score){}
    private static boolean bright(int c){int r=c>>16&255,g=c>>8&255,b=c&255;return r>=225&&g>=205&&b>=125&&r>=b+30&&g>=b+22;}
    private static boolean gold(int c){int r=c>>16&255,g=c>>8&255,b=c&255;return r>=168&&g>=115&&r>g*.96&&g>b+30&&r>b+60;}
    static List<Control> scan(int[] px,int w,int h,int sw,int sh){
        ArrayList<Candidate> peaks=new ArrayList<>();ArrayList<Control> out=new ArrayList<>();
        if(w<200||h<100||px.length!=w*h)return out;
        for(int y=(int)(h*.37);y<h*.88;y+=2)for(int x=(int)(w*.59);x<w*.85;x+=2){
            if(!bright(px[y*w+x]))continue;
            for(int r=Math.max(7,Math.round(h*.034f));r<=Math.round(h*.049f);r+=2){
                if(x-r<1||x+r>=w||y-r<1||y+r>=h)continue;
                int s=Math.max(2,Math.round(r*.26f)),arm=0,diag=0,fill=0,ring=0;
                for(int k=-1;k<=1;k+=2){
                    if(bright(px[y*w+x+k*s]))arm++;
                    if(bright(px[(y+k*s)*w+x]))arm++;
                    for(int j=-1;j<=1;j+=2){
                        if(gold(px[(y+k*s)*w+x+j*s])&&!bright(px[(y+k*s)*w+x+j*s]))diag++;
                        int a=Math.round(r*.44f);
                        if(gold(px[(y+k*a)*w+x+j*a]))fill++;
                    }
                }
                for(int k=0;k<12;k++){
                    double a=k*Math.PI/6;int xx=x+(int)Math.round(.88*r*Math.cos(a)),yy=y+(int)Math.round(.88*r*Math.sin(a));
                    if(bright(px[yy*w+xx])||gold(px[yy*w+xx]))ring++;
                }
                if(arm>=4&&diag>=3&&fill>=3&&ring>=9)peaks.add(new Candidate(x,y,r,arm*4+diag*5+fill*3+ring));
            }
        }
        peaks.sort((a,b)->Integer.compare(b.score,a.score));ArrayList<Candidate> kept=new ArrayList<>();
        for(var c:peaks){if(kept.stream().anyMatch(k->Math.hypot(k.x-c.x,k.y-c.y)<Math.max(k.r,c.r)*1.4))continue;
            kept.add(c);int slot=c.y>h*.70?1:c.y>h*.53?2:3;
            out.add(new Control("UPGRADE/"+slot,c.x*sw/w,c.y*sh/h,c.score));
            if(kept.size()==3)break;
        }return out;
    }
}
