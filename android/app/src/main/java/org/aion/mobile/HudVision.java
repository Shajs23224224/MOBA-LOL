package org.aion.mobile;

import android.graphics.Bitmap;
import java.util.List;

/** Conservative geometry fallback for landscape HUDs with a left stick and right attack ring. */
final class HudVision {
    private final int[] rgb;
    private final int w,h;
    private HudVision(Bitmap b) {
        w=b.getWidth();h=b.getHeight();rgb=new int[w*h]; b.getPixels(rgb,0,w,0,0,w,h);
    }
    private int luma(int x,int y) {
        int v=rgb[y*w+x];return (3*((v>>16)&255)+6*((v>>8)&255)+(v&255))/10;
    }
    private int[] ring(double left,double right,double top,double bottom,int maxRadius) {
        int best=0; int[] point=null;
        for(int r=Math.max(5,h/24);r<=maxRadius;r+=2){
            int[] xi=new int[20],yi=new int[20],xo=new int[20],yo=new int[20];
            for(int k=0;k<20;k++){
                double a=k*Math.PI/10;
                xi[k]=(int)Math.round((r-2)*Math.cos(a)); yi[k]=(int)Math.round((r-2)*Math.sin(a));
                xo[k]=(int)Math.round((r+1)*Math.cos(a)); yo[k]=(int)Math.round((r+1)*Math.sin(a));
            }
            for(int y=Math.max(r+2,(int)(h*top));y<Math.min(h-r-2,h*bottom);y+=3)
                for(int x=Math.max(r+2,(int)(w*left));x<Math.min(w-r-2,w*right);x+=3){
                    int score=0,pos=0,neg=0;
                    for(int k=0;k<20;k++){
                        int delta=luma(x+xi[k],y+yi[k])-luma(x+xo[k],y+yo[k]);
                        if(delta>14)pos++; if(delta< -14)neg++;
                        score+=Math.min(65,Math.abs(delta));
                    }
                    if(Math.max(pos,neg)>=14 && score>best){ best=score;point=new int[]{x,y}; }
                }
        }
        return point;
    }
    // Scan the action cluster for rings smaller than the primary attack button.
    private void icons(Bitmap source,int[] attack,List<MatchPolicy.Control> out){
        java.util.ArrayList<int[]> peaks=new java.util.ArrayList<>();
        int[] cx={10,7,0,-7,-10,-7,0,7},cy={0,7,10,7,0,-7,-10,-7};
        for(int r=Math.max(9,h/17);r<=h/13;r+=2){
            for(int y=Math.max(r+2,(int)(h*.43));y<Math.min(h-r-2,h*.95);y+=3)
                for(int x=(int)(w*.59);x<Math.min(w-r-2,w*.97);x+=3){
                    if(Math.hypot(x-attack[0],y-attack[1])<h*.13)continue;
                    int up=0,down=0;
                    for(int k=0;k<8;k++){
                        int d=luma(x+cx[k]*(r-1)/10,y+cy[k]*(r-1)/10)
                            -luma(x+cx[k]*(r+2)/10,y+cy[k]*(r+2)/10);
                        if(d>20)up+=Math.min(70,d);
                        if(d< -20)down+=Math.min(70,-d);
                    }
                    int score=Math.max(up,down);
                    int color=rgb[y*w+x],red=(color>>16)&255,green=(color>>8)&255,blue=color&255;
                    boolean yellowUpgrade=red>170&&green>125&&blue<100&&red>green*1.08;
                    if(score>=300&&!yellowUpgrade)peaks.add(new int[]{x,y,r,score});
                }
        }
        peaks.sort((a,b)->Integer.compare(b[3],a[3]));
        java.util.ArrayList<int[]> accepted=new java.util.ArrayList<>();
        for(int[] c:peaks){
            boolean overlaps=false;
            for(int[] prev:accepted)if(Math.hypot(prev[0]-c[0],prev[1]-c[1])<prev[2]+c[2])overlaps=true;
            if(overlaps)continue;
            int[] samples=new int[4];int sum=0;
            for(int k=0;k<4;k++){
                samples[k]=luma(c[0]+cx[2*k]*c[2]/20,c[1]+cy[2*k]*c[2]/20);
                sum+=samples[k];
            }
            int brightness=sum/4,pattern=0;
            for(int k=0;k<4;k++)if(samples[k]>brightness+6)pattern|=1<<k;
            String id="ICON/"+Math.round(c[0]/14f)+"/"+Math.round(18f*c[1]/h)+"/"+pattern;
            out.add(new MatchPolicy.Control(id,c[0]*source.getWidth()/w,c[1]*source.getHeight()/h,brightness));
            accepted.add(c);
            if(accepted.size()==5)break;
        }
    }
    private int[] stickKnob(){
        int[] best=null;
        int highest=0,offset=Math.max(3,h/34);
        for(int y=h*45/100;y<h*85/100;y++)for(int x=w/9;x<w/4;x++){
            int color=rgb[y*w+x],r=(color>>16)&255,g=(color>>8)&255,b=color&255;
            if(g-r<48 || b<g || b-g>28 || r>85 || g>180)continue;
            int contrast=0;boolean teal=true;
            for(int k=0;k<4;k++){
                int sx=x+(k==0?offset:k==1?-offset:0),sy=y+(k==2?offset:k==3?-offset:0);
                int v=rgb[sy*w+sx];
                if(((v>>8)&255)-((v>>16)&255)<30 || luma(x,y)-luma(sx,sy)<15)teal=false;
            }
            for(int ox:new int[]{-offset,offset})for(int oy:new int[]{-offset,offset})
                {
                    int v=rgb[(y+oy)*w+x+ox];
                    if(((v>>8)&255)-((v>>16)&255)<21 || (v&255)-((v>>16)&255)<22)teal=false;
                    contrast+=luma(x,y)-luma(x+ox,y+oy);
                }
            if(teal && contrast>highest && contrast>80){highest=contrast;best=new int[]{x,y};}
        }
        return best;
    }
    private boolean notificationAt(int x,int y){
        if(x<w*.36 || x>w*.64 || y<h*.15 || y>h*.28)return false;
        int letters=0;
        for(int yy=Math.max(0,y-5);yy<=Math.min(h-1,y+5);yy++)
            for(int xx=w*44/100;xx<w*56/100;xx++){
                int c=rgb[yy*w+xx],r=(c>>16)&255,g=(c>>8)&255,b=c&255;
                if(r>135 && g>125 && r>b+30)letters++;
            }
        return letters>=12;
    }
    private int[] mobileStickAnchor(){
        int x=(int)(w*.196),y=(int)(h*.782),count=0;
        int left=Math.max(0,x-h/14),right=Math.min(w,x+h/14);
        int top=Math.max(0,y-h/14),bottom=Math.min(h,y+h/14);
        for(int yy=top;yy<bottom;yy+=2)for(int xx=left;xx<right;xx+=2){
            int color=rgb[yy*w+xx],r=(color>>16)&255,g=(color>>8)&255,b=color&255;
            if(g>r*1.35&&b>r*1.35&&Math.abs(g-b)<100)count++;
        }
        return count>=12?new int[]{x,y}:null;
    }
    private int[] sword(){
        // The cyan sword sits below the skill arc. Its asymmetric silhouette is not a ring.
        int n=0,sx=0,sy=0;
        for(int y=(int)(h*.75);y<h*.96;y++)for(int x=(int)(w*.78);x<w*.89;x++){
            int color=rgb[y*w+x],r=(color>>16)&255,g=(color>>8)&255,b=color&255;
            if(g>145 && b>165 && b>r+55 && g>r+45){n++;sx+=x;sy+=y;}
        }
        return n>=w*h*.0009?new int[]{sx/n,sy/n}:null;
    }
    private boolean barPixel(int color,boolean green){
        int r=(color>>16)&255,g=(color>>8)&255,b=color&255;
        return green?g>90 && g>r*1.35 && g>b*1.35:r>110 && r>g*1.6 && r>b*1.4;
    }
    private List<int[]> bars(boolean green,int ax,int ay) {
        List<int[]> found=new java.util.ArrayList<>();
        for(int y=h/7;y<3*h/4;y++) {
            for(int x=w/12;x<11*w/12;){
                int begin=x;
                while(x<11*w/12 && barPixel(rgb[y*w+x],green)) x++;
                int len=x-begin;
                if(len>=8 && len<=w/8) {
                    int cx=(begin+x)/2;
                    if(barPixel(rgb[(y-3)*w+cx],green)||barPixel(rgb[(y+3)*w+cx],green)) continue;
                    int[] same=null;
                    for(int[] b:found)if(Math.abs(b[1]-y)<=4 && Math.abs(b[0]-cx)<=(len+b[2])/2+2){same=b;break;}
                    if(same==null)found.add(new int[]{cx,y,len});
                    else if(len>same[2]){same[0]=cx;same[1]=y;same[2]=len;}
                }
                if(len==0)x++;
            }
        }
        found.sort(java.util.Comparator.comparingDouble(b->Math.hypot(b[0]-ax,b[1]-ay)));
        return found;
    }
    // Score short corridors from the hero's feet. Blue void, dark walls and strong
    // edges reduce the score; small bright violet route markers increase it.
    private void terrain(int[] player,Bitmap source,List<MatchPolicy.Control> out){
        int px=player[0],py=Math.min(h-1,player[1]+h/8);
        out.addAll(Navigation.terrain(rgb,w,h,px,py));
        // Sample the world away from the hero and HUD to measure camera motion.
        for(int row=0;row<4;row++)for(int col=0;col<6;col++){
            int x=w*(24+col*9)/100,y=h*(32+row*11)/100;
            out.add(new MatchPolicy.Control("SCENE",col,row,luma(x,y)));
        }
    }
    static MotionTrace.Scene add(Bitmap source,List<MatchPolicy.Control> out,MiniMapVision.HudReader mapReader) {
        return add(source,out,mapReader,false);
    }
    static MotionTrace.Scene add(Bitmap source,List<MatchPolicy.Control> out,MiniMapVision.HudReader mapReader,boolean startup) {
        if(source.getWidth()<source.getHeight() || source.getWidth()<256) return null;
        int h=Math.round(384f*source.getHeight()/source.getWidth());
        if(h<96)return null;
        Bitmap b=Bitmap.createScaledBitmap(source,384,h,true);
        try {
            HudVision v=new HudVision(b);
            MatchPolicy.Control popup=LobbyVision.fixedPopup(v.rgb,v.w,v.h,source.getWidth(),source.getHeight());
            if(popup!=null){out.add(popup);return null;}
            int sw=source.getWidth(),sh=source.getHeight();
            List<MatchPolicy.Control> early=LobbyVision.fixedEntryControls(v.rgb,v.w,v.h,sw,sh);
            if(early.isEmpty())early=LobbyVision.fixedModeCards(v.rgb,v.w,v.h,sw,sh);
            if(early.isEmpty())early=LobbyVision.fixedRoomControls(v.rgb,v.w,v.h,sw,sh);
            if(early.isEmpty())early=LobbyVision.fixedDraftControls(v.rgb,v.w,v.h,sw,sh);
            // Keep current accessibility evidence (queue, account links, mode)
            // when the low-resolution menu recognizer succeeds.
            if(!early.isEmpty()){out.addAll(early);return null;}
            // Test the live profile before the slow generic close/ring scan.
            // At startup, low-resolution vision suffices for safe movement,
            // but never for a speculative attack or a loading screen.
            List<MatchPolicy.Control> earlyMap=null;
            if(startup&&!LobbyPolicy.strongMenu(out)&&LobbyPolicy.dismissControl(out,sw,sh)==null){
                List<MatchPolicy.Control> quick=BattleVision.scan(v.rgb,v.w,v.h,sw,sh);
                MatchPolicy.Control qHero=MatchPolicy.get(quick,"PLAYER");
                if(qHero!=null&&quick.stream().noneMatch(c->c.label().startsWith("ENEMY"))&&
                   HudControls.applyFixed(v.rgb,v.w,v.h,sw,sh,quick)){
                    quick.addAll(ThreatVision.scan(v.rgb,v.w,v.h,sw,sh,qHero,quick));
                    MatchPolicy.Control hp=MatchPolicy.get(quick,"HUD/HP_PERCENT");
                    if(hp!=null&&hp.barWidth()>=80&&quick.stream().noneMatch(c->c.label().startsWith("THREAT/")&&!c.label().equals("THREAT/ORIGIN"))){
                        earlyMap=new java.util.ArrayList<>();readMap(source,mapReader,earlyMap);quick.addAll(earlyMap);
                        int[] qPlayer={qHero.x()*384/sw,qHero.y()*h/sh,qHero.barWidth()};
                        v.terrain(qPlayer,source,quick);
                        if(MiniMapVision.safeSpawn(quick)){
                            out.clear();out.addAll(quick);return new MotionTrace.Scene(v.rgb,v.w,v.h,qPlayer[0],qPlayer[1]);
                        }
                    }
                }
            }
            out.addAll(LobbyVision.scan(v.rgb,v.w,v.h,sw,sh));
            if(MatchPolicy.get(out,"HUD/PROFILE_RANKED","HUD/ENTRY_SCREEN","HUD/ROOM_SCREEN","HUD/DRAFT_SCREEN")!=null)return null;
            // Verified room geometry is enough to route this frame to menu OCR.
            // Do not run enemy, minimap or combat-ring scans on a room screen.
            if(MatchPolicy.get(out,"HUD/ROOM_CARDS")!=null&&out.stream().anyMatch(c->c.label().equals("HUD/LOBBY_GOLD")
                &&c.x()>source.getWidth()*.25&&c.x()<source.getWidth()*.54
                &&c.y()>source.getHeight()*.73&&c.y()<source.getHeight()*.93
                &&c.barWidth()>source.getWidth()*.115&&c.barWidth()<source.getWidth()*.25))return null;
            int bw=Math.min(768,source.getWidth()),bh=Math.round((float)bw*source.getHeight()/source.getWidth());
            Bitmap battle=Bitmap.createScaledBitmap(source,bw,bh,true);
            int[] battlePixels=new int[bw*bh];battle.getPixels(battlePixels,0,bw,0,0,bw,bh);
            popup=LobbyVision.fixedPopup(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            if(popup!=null){out.add(popup);if(battle!=source)battle.recycle();return null;}
            List<MatchPolicy.Control> entryCards=LobbyVision.fixedEntryControls(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            if(!entryCards.isEmpty()){out.removeIf(c->c.label().startsWith("HUD/"));out.addAll(entryCards);if(battle!=source)battle.recycle();return null;}
            List<MatchPolicy.Control> modeCards=LobbyVision.fixedModeCards(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            if(!modeCards.isEmpty()){out.removeIf(c->c.label().startsWith("HUD/"));out.addAll(modeCards);if(battle!=source)battle.recycle();return null;}
            List<MatchPolicy.Control> roomCards=LobbyVision.fixedRoomControls(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            if(!roomCards.isEmpty()){out.removeIf(c->c.label().startsWith("HUD/"));out.addAll(roomCards);if(battle!=source)battle.recycle();return null;}
            List<MatchPolicy.Control> draftCards=LobbyVision.fixedDraftControls(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            if(!draftCards.isEmpty()){out.removeIf(c->c.label().startsWith("HUD/"));out.addAll(draftCards);if(battle!=source)battle.recycle();return null;}
            List<MatchPolicy.Control> entities=BattleVision.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            MatchPolicy.Control hero=MatchPolicy.get(entities,"PLAYER");
            List<MatchPolicy.Control> hazards=ThreatVision.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight(),hero,entities);
            if(battle!=source)battle.recycle();
            MatchPolicy.Control self=MatchPolicy.get(entities,"PLAYER");
            int[] player=self==null?null:new int[]{self.x()*384/source.getWidth(),self.y()*h/source.getHeight(),self.barWidth()};
            // The calibrated profile is the normal fast path, not a secondary
            // ring-search fallback. Avoid expensive repeated UI classification.
            List<MatchPolicy.Control> fixed=new java.util.ArrayList<>(out);
            fixed.addAll(entities);fixed.addAll(hazards);
            if(HudControls.applyFixed(battlePixels,bw,bh,source.getWidth(),source.getHeight(),fixed)){
                MatchPolicy.Control detected=MatchPolicy.get(fixed,"PLAYER","JUGADOR");
                int[] fixedPlayer={detected.x()*384/source.getWidth(),detected.y()*h/source.getHeight(),detected.barWidth()};
                out.clear();out.addAll(fixed);
                if(!startup)out.addAll(UpgradeVision.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight()));
                if(earlyMap==null)readMap(source,mapReader,out);else out.addAll(earlyMap);v.terrain(fixedPlayer,source,out);
                return new MotionTrace.Scene(v.rgb,v.w,v.h,fixedPlayer[0],fixedPlayer[1]);
            }
            int[] stick=v.stickKnob();
            if(stick==null)stick=v.ring(.07,.28,.57,.94,Math.max(h/8,(int)(h*.23)));
            if(stick==null)stick=v.mobileStickAnchor();
            int[] attack=v.sword();
            // Confirm a strong close candidate on the higher-resolution image
            // before the optional spawn fast path can ignore an overlay.
            MatchPolicy.Control coarse=MatchPolicy.get(out,"HUD/PANEL_CLOSE_X","HUD/CLOSE_X");
            if(coarse!=null&&bw>384){
                MatchPolicy.Control refined=LobbyVision.closeIcon(battlePixels,bw,bh,source.getWidth(),source.getHeight(),coarse);
                if(refined!=null&&refined.label().equals("HUD/PANEL_CLOSE_X")
                    &&Math.hypot(refined.x()-coarse.x(),refined.y()-coarse.y())<source.getHeight()*.06){
                    out.remove(coarse);
                    out.add(new MatchPolicy.Control("HUD/MODAL_CLOSE_X",refined.x(),refined.y()));
                }
            }
            // A verified safe allied spawn needs movement before optional skills/upgrade scans.
            // Never bypass modal, threat, hero, or independent minimap checks.
            boolean mapRead=earlyMap!=null;
            if(mapRead)out.addAll(earlyMap);
            if(startup&&!mapRead&&player!=null&&stick!=null&&attack!=null
                &&MatchPolicy.get(entities,"HUD/HP_PERCENT")!=null
                &&MatchPolicy.get(entities,"HUD/HP_PERCENT").barWidth()>=80&&!LobbyPolicy.strongMenu(out)
                &&LobbyPolicy.dismissControl(out,source.getWidth(),source.getHeight())==null
                &&MatchPolicy.get(out,"HUD/PANEL_CLOSE_X","HUD/MODAL_CLOSE_X")==null
                &&entities.stream().noneMatch(c->c.label().startsWith("ENEMY"))
                &&hazards.stream().noneMatch(c->!c.label().equals("THREAT/ORIGIN"))){
                List<MatchPolicy.Control> map=new java.util.ArrayList<>();
                readMap(source,mapReader,map);mapRead=true;
                if(MiniMapVision.safeSpawn(map)){
                    out.addAll(entities);out.addAll(hazards);out.addAll(map);v.terrain(player,source,out);
                    addControls(source,out,h,stick,attack);
                    return new MotionTrace.Scene(v.rgb,v.w,v.h,player[0],player[1]);
                }
                // The reader is stateful: don't read the same frame twice.
                out.addAll(map);
            }
            List<MatchPolicy.Control> heroSkills=DyrrothVision.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            List<MatchPolicy.Control> upgrades=UpgradeVision.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight());
            // The attack ring is lower than the ability arc. Reject any overlap with detected skill discs.
            if(attack==null)attack=v.ring(.79,.93,.76,.94,Math.max(h/8,(int)(h*.16)));
            if(attack!=null){
                int ax=attack[0]*source.getWidth()/384,ay=attack[1]*source.getHeight()/h;
                if(heroSkills.stream().anyMatch(c->c.label().startsWith("HUD/DYRROTH_SLOT/")&&Math.hypot(c.x()-ax,c.y()-ay)<source.getWidth()*.04))attack=null;
            }
            // Small or anti-aliased close icons can disappear at 384px.
            if(MatchPolicy.get(out,"HUD/PANEL_CLOSE_X","HUD/MODAL_CLOSE_X")==null&&bw>384
                &&(player==null||stick==null||attack==null)){
                MatchPolicy.Control refined=LobbyVision.closeIcon(battlePixels,bw,bh,source.getWidth(),source.getHeight());
                if(refined!=null){
                    out.removeIf(c->c.label().equals("HUD/CLOSE_X"));
                    out.add(refined);
                }
            }
            // Retain independent observations even when control recognition fails.
            // Do not stop before the calibrated HUD has a chance to recover a missed hero/control.
            out.addAll(entities);
            out.addAll(upgrades);
            out.addAll(heroSkills);
            out.addAll(hazards);
            if(attack!=null)v.icons(source,attack,out);
            out.removeIf(c->c.label().startsWith("ICON/")&&upgrades.stream().anyMatch(u->Math.hypot(c.x()-u.x(),c.y()-u.y())<source.getHeight()*.047));
            if(player!=null)v.terrain(player,source,out);
            if(!mapRead)readMap(source,mapReader,out);
            addControls(source,out,h,stick,attack);
            if(!HudControls.applyFixed(battlePixels,bw,bh,source.getWidth(),source.getHeight(),out))
                out.addAll(HudControls.scan(battlePixels,bw,bh,source.getWidth(),source.getHeight(),out));
            else if(player==null){
                MatchPolicy.Control recovered=MatchPolicy.get(out,"PLAYER","JUGADOR");
                if(recovered!=null){player=new int[]{recovered.x()*384/source.getWidth(),recovered.y()*h/source.getHeight(),recovered.barWidth()};v.terrain(player,source,out);}
            }
            return player==null?null:new MotionTrace.Scene(v.rgb,v.w,v.h,player[0],player[1]);
        } finally { if(b!=source)b.recycle(); }
    }
    private static void readMap(Bitmap source,MiniMapVision.HudReader mapReader,List<MatchPolicy.Control> out){
            int sh=source.getHeight(),sw=source.getWidth();
            int mw=Math.min(sw,(int)(sh*.50)),mh=Math.min(sh,(int)(sh*.41));
            if(mw>=64&&mh>=52){
                Bitmap crop=Bitmap.createBitmap(source,0,0,mw,mh);
                float scale=Math.min(1f,740f/sh);
                int targetW=Math.round(mw*scale),targetH=Math.round(mh*scale);
                Bitmap region=Bitmap.createScaledBitmap(crop,targetW,targetH,true);
                try{
                    int[] pixels=new int[targetW*targetH];region.getPixels(pixels,0,targetW,0,0,targetW,targetH);
                    out.addAll(mapReader.read(pixels,targetW,targetH,Math.round(sh*scale)));
                }finally{if(region!=crop)region.recycle();if(crop!=source)crop.recycle();}
            }
    }
    private static void addControls(Bitmap source,List<MatchPolicy.Control> out,int h,int[] stick,int[] attack){
            String[] names={"JOYSTICK","ATTACK"};
            int[][] pts={stick,attack};
            for(int i=0;i<pts.length;i++)if(pts[i]!=null)
                out.add(new MatchPolicy.Control(names[i],pts[i][0]*source.getWidth()/384,pts[i][1]*source.getHeight()/h,pts[i].length==3?pts[i][2]:-1));
    }
}

