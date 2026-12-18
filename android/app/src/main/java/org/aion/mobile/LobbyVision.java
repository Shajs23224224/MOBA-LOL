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
    // Current MLBB selector: blue Coliseo on top, golden Clasificatoria
    // in the middle, blue Clásica below, and a separate dark-blue sidebar.
    // Sampling the flanks avoids the rank emblem and map illustration.
    static boolean fixedSelector(int[] px,int w,int h){
        if(w<200||h<90||px.length!=w*h)return false;
        return palette(px,w,h,.60,.75,.10,.25,false)>.62
            &&palette(px,w,h,.57,.61,.35,.60,true)>.84
            &&palette(px,w,h,.73,.78,.35,.60,true)>.84
            &&palette(px,w,h,.60,.75,.56,.62,true)>.76
            &&palette(px,w,h,.56,.79,.64,.70,true)>.42
            &&palette(px,w,h,.55,.59,.76,.88,false)>.70
            &&palette(px,w,h,.60,.75,.90,.98,false)>.78
            &&palette(px,w,h,.85,.94,.32,.64,false)>.85
            &&palette(px,w,h,.82,.91,.72,.98,false)>.85
            &&palette(px,w,h,.34,.48,.35,.60,true)<.35;
    }
    static List<Control> fixedModeCards(int[] px,int w,int h,int sw,int sh){
        if(!fixedSelector(px,w,h))return List.of();
        return List.of(new Control("HUD/MODE_SELECTOR",sw*2/3,sh/2),
            new Control("HUD/PROFILE_RANKED",Math.round(sw*1018f/1536),Math.round(sh*461f/691),100),
            new Control("HUD/PROFILE_CLASSIC",Math.round(sw*990f/1536),Math.round(sh*652f/691),100));
    }
    // Match-found screen: a narrow cyan V converges above the central
    // button. Five cross sections must follow the two dark diagonal borders.
    // This stays valid as the countdown and portraits change.
    static boolean fixedEntryScreen(int[] px,int w,int h){
        if(w<200||h<90||px.length!=w*h)return false;
        if(palette(px,w,h,.37,.43,.35,.52,false)<.75
            ||palette(px,w,h,.57,.63,.35,.52,false)<.75
            ||palette(px,w,h,.44,.46,.33,.43,false)<.65
            ||palette(px,w,h,.54,.56,.33,.43,false)<.65)return false;
        int left=0,right=0;
        for(int sy=220;sy<=460;sy+=60){
            int y=Math.round(h*sy/691f),half=120-(sy-220)/3;
            if(entryEdge(px,w,y,Math.round(w*(770-half)/1536f),false))left++;
            if(entryEdge(px,w,y,Math.round(w*(770+half)/1536f),true))right++;
        }
        return left>=4&&right>=4;
    }
    private static boolean entryEdge(int[] px,int w,int y,int cx,boolean right){
        int reach=Math.max(3,Math.round(w*.012f));
        int dark=-1,cyan=-1;
        for(int x=Math.max(0,cx-reach);x<=Math.min(w-1,cx+reach);x++){
            int p=px[y*w+x],r=p>>16&255,g=p>>8&255,b=p&255;
            // A dark-blue room also covers all ten sample points. Require
            // the bright inner rim immediately beside each outside border.
            if(r<90&&g<115&&b<200&&b>g+18)dark=x;
            if(g>=135&&b>=175&&g-r>=45&&b-r>=65)cyan=x;
            if(dark>=0&&cyan>=0&&(right?dark>cyan:cyan>dark)&&Math.abs(cyan-dark)<=reach)return true;
        }
        return false;
    }
    static List<Control> fixedEntryControls(int[] px,int w,int h,int sw,int sh){
        if(!fixedEntryScreen(px,w,h))return List.of();
        List<Control> out=new ArrayList<>();
        out.add(new Control("HUD/ENTRY_SCREEN",sw/2,sh/2));
        // Bright gold button still present; don't tap the same place once
        // acceptance hides/disables the button and the other players confirm.
        int goldCount=0,total=0;
        for(int y=(int)(h*.85);y<h*.90;y++)
            for(int x=(int)(w*.43);x<w*.57;x++){if(gold(px[y*w+x]))goldCount++;total++;}
        if(total>0&&goldCount>=total*.76)
            out.add(new Control("HUD/PROFILE_ENTRY",Math.round(sw*768f/1536),Math.round(sh*604f/691),100));
        return out;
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

    // Sample in 1536 x 691 reference space, with the same rounding on both
    // sides of each strip. No OCR, avatar, user name or lobby artwork needed.
    private static double fraction(int[] px,int w,int h,int l,int t,int r,int b,
                                   java.util.function.IntPredicate match){
        int x0=Math.round(w*l/1536f),x1=Math.round(w*r/1536f);
        int y0=Math.round(h*t/691f),y1=Math.round(h*b/691f),hits=0;
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)if(match.test(px[y*w+x]))hits++;
        return hits/(double)Math.max(1,(x1-x0)*(y1-y0));
    }
    private static boolean rankedTile(int[] px,int w,int h){
        // Shield above the blue rank pedestal, stars, then a single long
        // dark line spanning the gold tile. A short Clásica label fails.
        if(fraction(px,w,h,1174,645,1229,671,LobbyVision::blue)<.60
            ||fraction(px,w,h,1174,590,1229,625,p->light(p)<135)<.40
            ||fraction(px,w,h,1308,596,1428,618,p->light(p)<164)<.07
            ||fraction(px,w,h,1265,651,1465,669,LobbyVision::gold)<.82)return false;
        for(int x=1265;x<1465;x+=40){
            double ink=fraction(px,w,h,x,629,x+40,648,p->light(p)<140);
            if(ink<.10||ink>.78)return false;
        }
        return true;
    }
    static List<Control> fixedHomeControls(int[] px,int w,int h,int sw,int sh){
        if(w<200||h<90||px.length!=w*h)return List.of();
        // The separate blue Modo tile has a bright stacked-card icon.
        if(fraction(px,w,h,1080,605,1121,645,p->light(p)>150)<.22
            ||fraction(px,w,h,1076,604,1132,676,LobbyVision::blue)<.27
            ||fraction(px,w,h,265,619,1024,680,p->light(p)<95)<.68)return List.of();
        int icons=0;
        for(int x:new int[]{275,502,690,893})
            if(fraction(px,w,h,x,632,x+30,665,p->light(p)>120)>.08)icons++;
        if(icons<3)return List.of();
        // Volver a Sala replaces the gold button. The timer can be partly
        // covered by the stop badge, so either queue cue inhibits all taps.
        boolean back=fraction(px,w,h,1265,598,1468,671,LobbyVision::blue)>.60;
        boolean timer=fraction(px,w,h,724,40,811,64,p->light(p)>205)>.10
            &&fraction(px,w,h,658,40,880,66,p->blue(p)&&(p>>16&255)<95)>.47;
        if(back||timer)return List.of(new Control("HUD/QUEUE_SCREEN",sw/2,sh/12));
        if(fraction(px,w,h,1265,598,1468,671,LobbyVision::gold)<.68)return List.of();
        var home=new ArrayList<Control>();
        home.add(new Control("HUD/HOME_SCREEN",sw/2,sh/2));
        home.add(new Control("HUD/PROFILE_MODE",Math.round(sw*1106f/1536),Math.round(sh*637f/691)));
        home.add(new Control("HUD/HOME_GOLD",Math.round(sw*1364f/1536),Math.round(sh*638f/691),Math.round(sw*250f/1536)));
        if(rankedTile(px,w,h))
            home.add(new Control("HUD/HOME_RANKED",Math.round(sw*1364f/1536),Math.round(sh*638f/691)));
        return home;
    }

    private record Cross(int x,int y,int radius,int score,boolean panel){}
    private static int at(int[] px,int w,int h,int x,int y){
        return x<0||x>=w||y<0||y>=h?-1:light(px[y*w+x]);
    }
    // Detect the contrast between the artwork and its dimmed surroundings.
    // Either side of an upper/lower corner can carry the close control.
    private static boolean cornerPanel(int[] px,int w,int h,int bx,int by,int sx,int sy){
        int pad=Math.max(2,h/90),reach=h/8;
        boolean horizontal=false,vertical=false;
        for(int gap=-reach;gap<=reach;gap++){
            int edgeY=by-sy*gap, edgeX=bx-sx*gap;
            int yh=0,xh=0;
            for(int n=1;n<=5;n++){
                int x=bx+sx*n*w/16,y=by+sy*n*h/14;
                int inside=at(px,w,h,x,edgeY+sy*pad),outside=at(px,w,h,x,edgeY-sy*pad);
                if(inside>=0&&outside>=0&&inside-outside>=36)yh++;
                inside=at(px,w,h,edgeX+sx*pad,y);outside=at(px,w,h,edgeX-sx*pad,y);
                if(inside>=0&&outside>=0&&inside-outside>=36)xh++;
            }
            horizontal|=yh>=4;vertical|=xh>=4;
            if(horizontal&&vertical)return true;
        }
        return false;
    }
    private static boolean bottomPanel(int[] px,int w,int h,int bx,int by){
        // Some promotional cards put the X below the artwork, in the centre.
        if(bx<w*.34||bx>w*.66||by<h*.60)return false;
        int pad=Math.max(2,h/90);boolean bottom=false,left=false,right=false;
        for(int gap=-h/12;gap<=h/6;gap++){
            int y=by-gap,hit=0;
            for(int n=-2;n<=2;n++){
                int x=bx+n*w/14;
                int in=at(px,w,h,x,y-pad),out=at(px,w,h,x,y+pad);
                if(in>=0&&out>=0&&in-out>=36)hit++;
            }
            bottom|=hit>=4;
        }
        if(!bottom)return false;
        for(int offset=(int)(w*.12);offset<=w*.44;offset+=Math.max(1,w/100)){
            int l=bx-offset,r=bx+offset,lh=0,rh=0;
            for(int n=1;n<=5;n++){
                int y=by-n*h/11;
                int li=at(px,w,h,l+pad,y),lo=at(px,w,h,l-pad,y);
                int ri=at(px,w,h,r-pad,y),ro=at(px,w,h,r+pad,y);
                if(li>=0&&lo>=0&&li-lo>=36)lh++;
                if(ri>=0&&ro>=0&&ri-ro>=36)rh++;
            }
            left|=lh>=4;right|=rh>=4;
            if(left&&right)return true;
        }
        return false;
    }
    /** Pixel-measured X; rank verified panel corners above decorative crosses.
     * A raw cross still requires text context and must not authorize blind taps. */
    static Control closeIcon(int[] pixels,int w,int h,int sw,int sh) {
        return closeIcon(pixels,w,h,sw,sh,null);
    }
    // Refine a measured location instead of searching the whole 768px frame
    // again on every gameplay decision with a decorative cross.
    static Control closeIcon(int[] pixels,int w,int h,int sw,int sh,Control near) {
        int minR=Math.max(3,h/90),maxR=Math.max(6,(int)(h*.048)),margin=minR+1;
        int reach=Math.max(5,h/14),nx=near==null?0:near.x()*w/sw,ny=near==null?0:near.y()*h/sh;
        int left=near==null?margin:Math.max(margin,nx-reach),right=near==null?w-margin:Math.min(w-margin,nx+reach+1);
        int top=near==null?margin:Math.max(margin,ny-reach),bottom=near==null?h-margin:Math.min(h-margin,ny+reach+1);
        ArrayList<Cross> candidates=new ArrayList<>();
        for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
            if(!(y<h*.48&&(x<w*.48||x>w*.52)||y>h*.58&&x>w*.25&&x<w*.75))continue;
            int center=light(pixels[y*w+x]);boolean bright=center>=120;
            int score=0,rr=0;
            for(int radius=minR;radius<=Math.min(maxR,Math.min(Math.min(x,w-1-x),Math.min(y,h-1-y)));radius++){
                int q=255;
                for(int k=Math.max(2,radius/2);k<=radius;k++){
                    int i=y*w+x,row=k*w;
                    int a=light(pixels[i-row-k]),b=light(pixels[i-row+k]),c=light(pixels[i+row-k]),d=light(pixels[i+row+k]);
                    int e=light(pixels[i-row]),f=light(pixels[i+row]),g=light(pixels[i-k]),j=light(pixels[i+k]);
                    int arms=bright?Math.min(Math.min(a,b),Math.min(c,d)):Math.min(Math.min(255-a,255-b),Math.min(255-c,255-d));
                    int gaps=bright?Math.max(Math.max(e,f),Math.max(g,j)):Math.max(Math.max(255-e,255-f),Math.max(255-g,255-j));
                    q=Math.min(q,arms-gaps);if(q<46)break;
                }
                if(q>=46&&q>score){score=q;rr=radius;}
            }
            if(score==0)continue;
            boolean duplicate=false;
            for(int n=0;n<candidates.size();n++){
                Cross old=candidates.get(n);
                if(Math.hypot(x-old.x,y-old.y)<=Math.max(5,h/25)){
                    if(score>old.score)candidates.set(n,new Cross(x,y,rr,score,false));
                    duplicate=true;break;
                }
            }
            if(!duplicate&&candidates.size()<32)candidates.add(new Cross(x,y,rr,score,false));
        }
        Cross best=null;int strong=0;
        for(Cross c:candidates){
            boolean panel=cornerPanel(pixels,w,h,c.x,c.y,c.x<w/2?1:-1,c.y<h/2?1:-1)
                ||bottomPanel(pixels,w,h,c.x,c.y);
            if(panel){strong++;if(best==null||!best.panel||c.score>best.score)best=new Cross(c.x,c.y,c.radius,c.score,true);}
            else if(best==null||!best.panel&&c.score>best.score)best=c;
        }
        if(best==null||strong>1||strong==0&&candidates.size()!=1)return null;
        return new Control(best.panel?"HUD/PANEL_CLOSE_X":"HUD/CLOSE_X",best.x*sw/w,best.y*sh/h);
    }

    /** Close X for the supplied promotional panel: the white diagonal cross
     * at 84.6%,12.2% plus a genuinely dimmed outer screen. No generic GO tap. */
    static Control fixedPopup(int[] px,int w,int h,int sw,int sh){
        if(w<200||h<90||px.length!=w*h)return null;
        double outer=0,center=0;int on=0,cn=0;
        for(int y=(int)(h*.15);y<h*.78;y+=2)for(int x=0;x<w;x+=2){
            if(x<w*.14||x>w*.90){outer+=light(px[y*w+x]);on++;}
            else if(x>w*.24&&x<w*.77){center+=light(px[y*w+x]);cn++;}
        }
        if(on==0||cn==0||outer/on>43||center/cn<65||center/cn-outer/on<36)return null;
        int ax=Math.round(sw*1299f/1536),ay=Math.round(sh*84f/691);
        Control near=new Control("HUD/PROFILE_CLOSE",ax,ay);
        Control cross=closeIcon(px,w,h,sw,sh,near);
        if(cross!=null&&Math.hypot(cross.x()-ax,cross.y()-ay)<sh*.055)
            return new Control("HUD/PROFILE_CLOSE",cross.x(),cross.y(),100);
        // A small anti-aliased X may not satisfy the general candidate detector.
        // Verify four white diagonal rays and a darker axial neighbourhood.
        int xx=Math.round(w*1299f/1536),yy=Math.round(h*84f/691);
        int reach=Math.max(2,h/70),best=0,bx=0,by=0;
        for(int y=yy-reach;y<=yy+reach;y++)for(int x=xx-reach;x<=xx+reach;x++){
            for(int r=Math.max(2,h/110);r<=Math.max(3,h/40);r++){
                if(x-r<0||y-r<0||x+r>=w||y+r>=h)continue;
                int diagonal=0,axis=0;
                for(int k=Math.max(1,r/2);k<=r;k++){
                    int a=light(px[(y-k)*w+x-k]),b=light(px[(y-k)*w+x+k]),c=light(px[(y+k)*w+x-k]),d=light(px[(y+k)*w+x+k]);
                    diagonal+=Math.min(Math.min(a,b),Math.min(c,d));
                    axis+=Math.max(Math.max(light(px[(y-k)*w+x]),light(px[(y+k)*w+x])),Math.max(light(px[y*w+x-k]),light(px[y*w+x+k])));
                }
                int n=r-Math.max(1,r/2)+1,score=(diagonal-axis)/n;
                if(diagonal/n>=92&&score>best&&score>=27){best=score;bx=x;by=y;}
            }
        }
        return best==0?null:new Control("HUD/PROFILE_CLOSE",bx*sw/w,by*sh/h,100);
    }

    // The room has four evenly spaced dark invitation tiles on tall blue
    // cards. This is independent of the decorative gold start button/OCR.
    static boolean roomCards(int[] px,int w,int h){
        if(w<200||h<90||px.length!=w*h)return false;
        int found=0;
        for(int slot=0;slot<4;slot++){
            double cx=.268+slot*.109;
            int dark=0,blue=0,total=0;
            for(int y=(int)(h*.245);y<(int)(h*.32);y++)
                for(int x=(int)(w*(cx-.015));x<(int)(w*(cx+.015));x++){
                    int c=px[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
                    if(r<65&&g<100&&b<135&&b>g+12&&g>r+10)dark++;
                    total++;
                }
            int around=0;
            for(int y=(int)(h*.35);y<(int)(h*.49);y++)
                for(int x=(int)(w*(cx-.028));x<(int)(w*(cx+.028));x++){
                    int c=px[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
                    if(b>125&&b>g+35&&g>r+30)blue++;
                    around++;
                }
            if(total>0&&around>0&&dark>=total*.48&&blue>=around*.70)found++;
        }
        return found>=3;
    }

    // Full or partly filled rooms retain the blue vertical seat panels;
    // unlike the question-mark detector this does not require empty seats.
    private static boolean roomColumns(int[] px,int w,int h){
        int panels=0;
        for(int i=0;i<5;i++){
            double cx=.159+i*.109;
            double body=palette(px,w,h,cx-.025,cx+.025,.34,.49,false);
            double shoulder=palette(px,w,h,cx-.041,cx-.028,.17,.34,false);
            if(body>.80&&shoulder>.75)panels++;
        }
        if(panels<4||palette(px,w,h,.70,.99,.17,.67,false)<.84)return false;
        // Look for the repeated gutters as well. A solid blue backdrop
        // with an unrelated gold button is not a room.
        int edges=0;
        for(int i=0;i<4;i++){
            int cx=411+167*i;
            int contrast=0;
            for(int y=135;y<=315;y+=30){
                int row=Math.round(h*y/691f)*w;
                int seat=px[row+Math.round(w*(cx-51)/1536f)];
                int gap=px[row+Math.round(w*(cx-84)/1536f)];
                if((seat&255)>(seat>>8&255)+24&&light(seat)>=light(gap)+7)contrast++;
            }
            if(contrast>=5)edges++;
        }
        return edges>=3;
    }
    // Current five-player room, independent of OCR. A visible gold
    // button must occupy the exact lower-left-centre slot, never Facebook.
    static List<Control> fixedRoomControls(int[] px,int w,int h,int sw,int sh){
        if(w<200||h<90||px.length!=w*h)return List.of();
        if(palette(px,w,h,.82,.94,.29,.58,false)<.80)return List.of();
        // The navy variant has a nearly black title bar and dimmer seats.
        if(palette(px,w,h,.12,.62,.03,.13,false)<.72
            &&fraction(px,w,h,180,58,973,100,p->light(p)<55&&(p&255)>(p>>16&255)+25)<.88)return List.of();
        if(!roomCards(px,w,h)&&!roomColumns(px,w,h))return List.of();
        List<Control> out=new ArrayList<>();
        out.add(new Control("HUD/ROOM_SCREEN",sw*2/5,sh/3));
        out.add(new Control("HUD/ROOM_CARDS",sw*2/5,sh/3));
        int count=0,total=0;
        for(int y=(int)(h*.80);y<h*.86;y++)
            for(int x=(int)(w*.315);x<w*.435;x++){if(gold(px[y*w+x]))count++;total++;}
        if(total>0&&count>=total*.73){
            int x=Math.round(TouchGeometry.startX(sw)),y=Math.round(TouchGeometry.startY(sh));
            out.add(new Control("HUD/PROFILE_START",x,y,Math.round(sw*230f/1536)));
            out.add(new Control("HUD/LOBBY_GOLD",x,y,Math.round(sw*230f/1536)));
        }
        return out;
    }
    private static boolean greyLock(int p){
        int r=p>>16&255,g=p>>8&255,b=p&255;
        return g>105&&g<186&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<28;
    }
    // Locate both gold flanks on the same rows. Fijar can be higher in
    // the roster than in the full preview, and its text interrupts the fill.
    private static int lockCenter(int[] px,int w,int h){
        int left=Math.round(w*1248f/1536),right=Math.round(w*1378f/1536);
        int span=Math.round(w*54f/1536),start=0,length=0,run=0;
        for(int y=(int)(h*.865);y<h;y++){
            int a=0,b=0;
            for(int i=0;i<span;i++){
                if(gold(px[y*w+left+i]))a++;
                if(gold(px[y*w+right+i]))b++;
            }
            run=Math.min(a,b)>=span*.60?run+1:0;
            if(run>length){length=run;start=y+1-run;}
        }
        if(length<h*.034||length>h*.096)return -1;
        int center=Math.round((start+length*.5f)*691/h);
        if(center<610||center>678)return -1;
        // A longer caption such as Desbloquear must never toggle the pick.
        if(fraction(px,w,h,1275,center-9,1307,center+9,p->light(p)<140)>.13
            ||fraction(px,w,h,1373,center-9,1405,center+9,p->light(p)<140)>.13)return -1;
        return center;
    }
    // Before a pick, the hero tab and roster are already visible, but
    // there are no skill discs and the disabled Fijar bar sits higher.
    static List<Control> fixedDraftControls(int[] px,int w,int h,int sw,int sh){
        if(w<200||h<90||px.length!=w*h)return List.of();
        boolean grey=fraction(px,w,h,1229,625,1450,654,LobbyVision::greyLock)>.78;
        boolean tab=fraction(px,w,h,1225,34,1338,48,p->(p>>8&255)>(p>>16&255)+36&&(p&255)>118)>.34;
        boolean panel=tab&&fraction(px,w,h,1194,328,1215,354,p->light(p)>125)>.055
            &&fraction(px,w,h,1222,65,1471,600,p->light(p)<96)>.59;
        if(grey&&panel){
            var out=new ArrayList<Control>();
            out.add(new Control("HUD/DRAFT_SCREEN",sw/2,sh/2));
            out.add(new Control("HUD/ROSTER_PICK",Math.round(sw*1284f/1536),Math.round(sh*341f/691)));
            Control face=DyrrothVision.rosterFace(px,w,h,sw,sh);
            if(face!=null)out.add(face);
            return out;
        }
        int center=lockCenter(px,w,h);
        if(center<0)return List.of();
        // The roster can become interactive before the skills finish appearing.
        // Keep the older full-preview layout as a separate way to locate it.
        int discs=0;
        if(!panel)for(double cy:new double[]{.44,.555,.672,.789}){
            int count=0,total=0;
            for(int y=(int)(h*(cy-.018));y<h*(cy+.018);y++)
                for(int x=(int)(w*.21);x<w*.23;x++){
                    int p=px[y*w+x],r=p>>16&255,g=p>>8&255,b=p&255;
                    if(b>g+25&&r>g+12&&b>80)count++;total++;
                }
            if(total>0&&count>=total*.52)discs++;
        }
        if(!panel&&(discs<3||palette(px,w,h,.80,.87,.015,.06,false)<.18
            ||fraction(px,w,h,1214,69,1520,580,p->light(p)<100)<.65))return List.of();
        var out=new ArrayList<Control>();
        out.add(new Control("HUD/DRAFT_SCREEN",sw/2,sh/2));
        out.add(new Control("HUD/PROFILE_LOCK",Math.round(sw*1340f/1536),Math.round(sh*center/691f),100));
        Control face=DyrrothVision.rosterFace(px,w,h,sw,sh);
        if(face!=null&&face.label().equals("HUD/DYRROTH_RING"))out.add(face);
        else if(face!=null&&face.label().equals("HUD/DYRROTH_DIM")&&DyrrothVision.previewTitle(px,w,h))
            out.add(new Control("HUD/DYRROTH_TITLE",Math.round(sw*435f/1536),Math.round(sh*33f/691)));
        return out;
    }
    static List<Control> fixedControls(int[] px,int w,int h,int sw,int sh){
        List<Control> entry=fixedEntryControls(px,w,h,sw,sh);
        if(!entry.isEmpty())return entry;
        List<Control> home=fixedHomeControls(px,w,h,sw,sh);
        if(!home.isEmpty())return home;
        List<Control> fixed=fixedModeCards(px,w,h,sw,sh);
        if(!fixed.isEmpty())return fixed;
        List<Control> room=fixedRoomControls(px,w,h,sw,sh);
        if(!room.isEmpty())return room;
        return fixedDraftControls(px,w,h,sw,sh);
    }
    static List<Control> scan(int[] px,int w,int h,int sw,int sh){
        List<Control> fixed=fixedControls(px,w,h,sw,sh);
        if(!fixed.isEmpty())return fixed;
        return scanGeneric(px,w,h,sw,sh);
    }
    static List<Control> scanGeneric(int[] px,int w,int h,int sw,int sh){
        var out=new ArrayList<Control>();if(w<200||h<90||px.length!=w*h)return out;
        Control close=closeIcon(px,w,h,sw,sh);
        if(close!=null)out.add(close);
        if(modeSelector(px,w,h))out.add(new Control("HUD/MODE_SELECTOR",sw*2/3,sh/2));
        if(roomCards(px,w,h))out.add(new Control("HUD/ROOM_CARDS",sw*2/5,sh/3));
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

