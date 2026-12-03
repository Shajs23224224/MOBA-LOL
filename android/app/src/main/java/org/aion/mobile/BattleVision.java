package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Higher-resolution health-bar proposals. Red secondary resources and blue allies are not hostile.
 * Coordinates are full display pixels; HP uses explicit empty track evidence, and can be unknown. */
final class BattleVision {
    private record Bar(int team,int left,int right,int top,int bottom){
        int x(){return (left+right)/2;} int y(){return (top+bottom)/2;} int width(){return right-left+1;}
    }
    private static int color(int p){
        int r=(p>>16)&255,g=(p>>8)&255,b=p&255;
        if(g>=110&&g>r*1.23&&g>b*1.30)return 1;
        if(r>=112&&r-g>=43&&r-b>=30&&r>g*1.38&&r>b*1.24)return 2;
        if(b>=125&&g>=80&&b>r*1.6&&g>r*1.2&&b>g*1.12)return 3;
        return 0;
    }
    private static boolean dark(int p){return ((p>>16)&255)<82&&((p>>8)&255)<82&&(p&255)<82;}
    private static boolean hud(int x,int y,int w,int h){
        return (x<w*.20&&y<h*.36)||(x>w*.30&&x<w*.73&&y<h*.13)||(x>w*.76&&y<h*.075)||(x<w*.30&&y>h*.57)||(x>w*.67&&y>h*.43)||y>h*.84;
    }
    // Short, partially depleted minion health tracks can lack a black outline
    // over the filled segment. Validate the empty track independently instead.
    private static boolean compactTrack(Bar b,int[] rgb,int w,int h){
        if(b.team!=2||b.width()<5||b.width()>w*.027||b.bottom-b.top>3)return false;
        int y=b.y(),end=b.right,limit=Math.min(w-3,b.left+(int)(w*.095));
        while(end<limit&&dark(rgb[y*w+end+1]))end++;
        int tail=end-b.right,total=end-b.left+1;
        if(tail<Math.max(3,w/220)||total<w*.013||total>w*.034||end==limit)return false;
        int bounded=0;
        for(int x=b.right+1;x<=end;x++)
            if(dark(rgb[Math.max(0,y-1)*w+x])||dark(rgb[Math.min(h-1,y+1)*w+x]))bounded++;
        return bounded>=tail*.65;
    }
    private static boolean hasEmptyHealthTrack(Bar bar,int[] pixels,int width){
        int run=0;
        for(int x=bar.right+1;x<Math.min(width,bar.right+width/32);x++){
            int p=pixels[bar.y()*width+x],r=p>>16&255,g=p>>8&255,b=p&255;
            if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=12&&r>=25&&r<=85){
                if(++run>=5)return true;
            }else if(x>bar.right+3)return false;
            else run=0;
        }
        return false;
    }
    static List<Control> scan(int[] rgb,int w,int h,int sw,int sh){
        ArrayList<Control> out=new ArrayList<>();if(w<200||h<90||rgb.length!=w*h)return out;
        ArrayList<Bar> bars=new ArrayList<>();
        // Kill announcements have two long red decorative rules, not world health bars.
        int bannerTop=-1,bannerBottom=-1;
        for(int y=(int)(h*.12);y<h*.32;y++){
            int red=0;
            for(int x=(int)(w*.32);x<w*.68;x++)if(color(rgb[y*w+x])==2)red++;
            if(red>w*.115){
                if(bannerTop<0)bannerTop=y;
                else if(y-bannerTop>=h*.045&&y-bannerTop<=h*.13)bannerBottom=y;
            }
        }
        for(int y=Math.max(3,h/35);y<h*.84;y++){
            for(int x=2;x<w-2;){
                int k=color(rgb[y*w+x]),start=x++;
                if(k==0)continue;
                while(x<w-2&&color(rgb[y*w+x])==k)x++;
                // Health and rage tracks can contain thin level/half-resource separators.
                // Bridge only short gaps between horizontal runs of the same team color.
                while((k==1||k==2)&&x-start<Math.max(8,w*.105)){
                    int next=x,maxGap=Math.max(2,w/170);
                    while(next<w-2&&next-x<=maxGap&&color(rgb[y*w+next])==0)next++;
                    if(next==x||next-x>maxGap||next>=w-2||color(rgb[y*w+next])!=k)break;
                    int endRun=next;
                    while(endRun<w-2&&color(rgb[y*w+endRun])==k)endRun++;
                    if(endRun-next<Math.max(3,w/220)||endRun-start>w*.105)break;
                    x=endRun;
                }
                int len=x-start,cx=(start+x-1)/2;
                if(len<(k==2?Math.max(5,w/150):Math.max(8,w/100))||len>w*.15||hud(cx,y,w,h))continue;
                // Merge overlapping thin runs into components. Very thick regions are scenery, not HUD bars.
                int found=-1;
                for(int j=bars.size()-1;j>=0;j--){Bar b=bars.get(j);if(y-b.bottom>2)continue;
                    if(b.team==k&&Math.abs(b.x()-cx)<Math.max(3,len*.28)&&Math.min(b.right,x-1)-Math.max(b.left,start)>=Math.min(b.width(),len)*.5){found=j;break;}}
                if(found<0)bars.add(new Bar(k,start,x-1,y,y));
                else{Bar b=bars.get(found);bars.set(found,new Bar(k,Math.min(b.left,start),Math.max(b.right,x-1),b.top,y));}
            }
        }
        bars.removeIf(b->(b.bottom==b.top&&b.team!=2)||b.bottom-b.top+1>Math.max(4,h*.022)||b.width()<(b.team==1?1.6:2.7)*(b.bottom-b.top+1));
        Bar player=null;double best=Double.MAX_VALUE;
        for(Bar b:bars)if(b.team==1&&b.width()>=w*.012){
            double proximity=Math.hypot((b.x()-w*.5)/w,(b.y()-h*.39)/h);
            double d=proximity-Math.min(.07,b.width()/(double)w);
            if(d<best&&proximity<.24){best=d;player=b;}
        }
        for(Bar b:bars){
            if(b==player)continue;
            int darkCount=0,both=0,n=0;
            for(int x=b.left;x<=b.right;x+=2){
                n++;boolean above=dark(rgb[Math.max(0,b.top-1)*w+x]),below=dark(rgb[Math.min(h-1,b.bottom+1)*w+x]);if(above||below)darkCount++;if(above&&below)both++;}
            boolean compact=compactTrack(b,rgb,w,h);
            if(!compact&&darkCount<Math.max(2,n*.30))continue;
            // A thin or depleted red bar is hostile only with a bounded health track.
            if(!compact&&(b.bottom==b.top||b.width()<Math.max(8,w/100))&&both<Math.max(2,n*.65))continue;
            if(b.team==2){
                if(bannerBottom>=0&&b.x()>w*.34&&b.x()<w*.67&&b.y()>=bannerTop-h*.025&&b.y()<=bannerBottom+h*.025)continue;
                if(!compact&&b.width()<w*.014&&both<Math.max(2,n*.80))continue;
                boolean resource=player!=null&&b.y()>player.y()&&b.y()-player.y()<h*.034&&
                    (Math.abs(b.left-player.left)<w*.015||Math.min(b.right,player.right)-Math.max(b.left,player.left)>=b.width()*.55);
                for(Bar a:bars)if(a.team!=2&&b.y()>a.y()&&b.y()-a.y()<Math.max(5,h*.035)&&Math.abs(b.x()-a.x())<Math.max(5,a.width()*.22)&&b.width()>=a.width()*.65&&b.width()<=a.width()*1.55){
                    resource=true;break;}
                if(resource)continue;
                // Red armor beneath the own health bar is not an enemy HUD.
                // When a real foe overlaps our model require a bordered track,
                // rather than accepting a weak dark background alone.
                boolean body=player!=null&&b.y()-player.y()>h*.035&&b.y()-player.y()<h*.22
                    &&Math.abs(b.x()-player.x())<w*.057;
                boolean framed=both>=Math.max(2,n*.80);
                // Compact orange item badges can travel above allied heroes. A short
                // hostile fill needs a framed bar or an independently verified track.
                if(!compact&&b.width()<w*.021&&!framed)continue;
                if(body){
                    // A compact remnant within the own model is not enough to identify a minion.
                    if(compact&&Math.abs(b.x()-player.x())<w*.035&&b.y()-player.y()<h*.16)continue;
                    // Avatar clothing has uneven borders; in the overlapping body region
                    // demand a thin, contiguous bar with a dark frame on both edges.
                    int solid=0;
                    for(int x=b.left;x<=b.right;x++)if(color(rgb[b.y()*w+x])==2)solid++;
                    if(!compact&&(both<Math.max(3,n*.85)||solid<b.width()*.90||b.bottom-b.top>3&&(!hasEmptyHealthTrack(b,rgb,w)||b.width()<w*.03)))continue;
                }
            }
            out.add(new Control(compact?"ENEMY MINION":b.team==2?"ENEMY":"ALLY",b.x()*sw/w,b.y()*sh/h,Math.max(1,b.width()*384/w)));
            if(b.team==2&&!compact){
                int end=b.right,limit=Math.min(w-3,b.left+(int)(w*.095));
                for(int x=b.right+1;x<=limit;x++){
                    if(!dark(rgb[b.y()*w+x])||!dark(rgb[Math.max(0,b.top-1)*w+x])||!dark(rgb[Math.min(h-1,b.bottom+1)*w+x]))break;
                    end=x;
                }
                int total=end-b.left+1;
                if(total>=w*.022&&total<=w*.095&&end-b.right>=2&&end-b.right<Math.max(7,b.width()*3)){
                    out.add(new Control("VISION/BAR_CENTER",(b.left+end)*sw/(2*w),b.y()*sh/h,Math.round(100f*b.width()/total)));
                }
            }
        }
        if(player!=null){
            int px=player.x()*sw/w,py=player.y()*sh/h;
            out.add(new Control("PLAYER",px,py,Math.max(1,player.width()*384/w)));
            // Empty health track: require a dark interior strip bounded by darker top and bottom.
            int right=player.right, y=player.y(),end=right;
            int limit=Math.min(w-3,player.left+(int)(w*.105));
            for(int x=right+1;x<=limit;x++){
                if(!dark(rgb[y*w+x]))break;
                boolean edge=dark(rgb[Math.max(0,player.top-1)*w+x])&&dark(rgb[Math.min(h-1,player.bottom+1)*w+x]);
                if(!edge)break;end=x;
            }
            int total=end-player.left+1,fill=player.width();
            int hp=Math.round(100f*fill/Math.max(1,total));
            // A very small green patch without a clearly visible track is not reliable health.
            if(total>=w*.035&&total<=w*.105){
                out.add(new Control("HUD/HP_PERCENT",px,py,hp));
                Bar rage=null;
                for(Bar b:bars)if(b.team==2&&b.y()>player.y()&&b.y()-player.y()<h*.034
                    &&Math.abs(b.left-player.left)<Math.max(3,w*.009)&&b.width()<=total*1.15
                    &&(rage==null||b.width()>rage.width()))rage=b;
                if(rage!=null)out.add(new Control("HUD/RAGE_PERCENT",px,py,Math.min(100,Math.round(100f*rage.width()/total))));
            }
            else out.add(new Control("HUD/HP_UNKNOWN",px,py));
        }else out.add(new Control("HUD/HP_UNKNOWN",0,0));
        return out;
    }
}
