package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class LobbySequenceProbe {
    static final int W=1536,H=692;
    static Control c(String label,int x,int y){return new Control(normalize(label),x,y);}
    static Control gold(int x,int y){return new Control("HUD/LOBBY_GOLD",x,y,220);}
    static List<Control> list(Control... c){return new ArrayList<>(Arrays.asList(c));}
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static Move step(LobbyPolicy p,List<Control> c,long t,String expected){
        check(p.plan(c,t,W,H)==null,"first observation "+expected);
        Move a=p.plan(c,t+400,W,H);check(a!=null&&a.name().equals(expected),expected+" != "+a+" · "+p.status());
        p.completed(a,t+450);return a;
    }
    static void wait(LobbyPolicy p,List<Control> c,long t,String m){
        check(!p.gameplay(c),"non-gameplay "+m);
        check(p.plan(c,t,W,H)==null&&p.plan(c,t+500,W,H)==null,"no taps "+m);
    }
    static void popup(LobbyPolicy policy, List<Control> controls, long now, String expected){
        var control=LobbyPolicy.dismissControl(controls,W,H);
        check(control!=null && control.label().equals(expected),"popup target "+expected);
        check(policy.dismiss(control,now,W)==null,"requires second observation");
        Move move=policy.dismiss(control,now+400,W);
        check(move!=null,"confirmed popup");
        policy.completed(move,now+500);
        check(policy.dismiss(control,now+600,W)==null,"no immediate double tap");
    }
    // Abstract shapes only. Recreate the two blue screens previously
    // confused with Entrar without storing any personal screenshots.
    private static void paint(int[] pixels,int x,int y,int w,int h,int color){
        for(int j=y;j<y+h;j++)Arrays.fill(pixels,j*W+x,j*W+x+w,color);
    }
    private static void rankedSequence(List<Control> entry){
        int[] px=new int[W*H];Arrays.fill(px,0xff172747);
        int gold=0xffefca65,blue=0xff46a3df,ink=0xff352717;
        paint(px,1262,594,206,80,gold);
        check(LobbyVision.fixedHomeControls(px,W,H,W,H).isEmpty(),"gold alone never identifies a mode");
        for(int x:new int[]{275,502,690,893})paint(px,x,632,12,28,0xffc9ddee);
        paint(px,1076,604,58,75,blue);paint(px,1080,605,30,36,0xffeefaff);
        paint(px,1174,645,54,28,blue);
        for(int x=1312;x<1420;x+=30)paint(px,x,600,12,12,ink);
        for(int x=1320;x<1420;x+=10)paint(px,x,631,4,15,ink);
        var shortName=LobbyVision.scan(px,W,H,W,H);
        var ranked=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(ranked.needsHomeLabel(shortName)&&get(shortName,"HUD/HOME_RANKED")==null,"short title needs crop");
        var classic=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        shortName.add(c("Clásica",1364,637));
        step(classic,shortName,1000,"Abrir Clásico");
        for(int x=1266;x<1465;x+=10)paint(px,x,631,4,15,ink);
        var home=LobbyVision.scan(px,W,H,W,H);
        check(!ranked.needsHomeLabel(home)&&get(home,"HUD/HOME_RANKED")!=null,"ranked badge and title");
        check(step(classic,home,3600,"Abrir modos de juego").control().x()==1106,"switch mode instead of playing ranked");
        wait(new LobbyPolicy(LobbyPolicy.Mode.MANUAL,true),home,1000,"manual home");
        var single=new LobbyPolicy(LobbyPolicy.Mode.RANKED,false);single.observeMatch();
        wait(single,home,1100,"no unrequested repeat");
        var notice=new ArrayList<>(home);notice.add(c("Cerrar anuncio",1299,84));
        wait(ranked,notice,1200,"popup before home");
        var open=step(ranked,home,2000,"Abrir Clasificatoria");
        check(open.control().x()==1364&&open.control().y()==639,"direct ranked tile");
        int[] seats=new int[W*H];Arrays.fill(seats,0xff151b47);
        paint(seats,0,0,W,100,0xff10163a);paint(seats,421,545,309,60,gold);
        check(LobbyVision.fixedControls(seats,W,H,W,H).isEmpty(),"plain navy is neither Entrar nor a room");
        for(int i=0;i<5;i++)paint(seats,175+i*167,110,138,345,0xff20305f);
        var room=LobbyVision.scan(seats,W,H,W,H);
        check(get(room,"HUD/ROOM_SCREEN")!=null&&get(room,"HUD/ENTRY_SCREEN")==null,"dim room without V");
        check(!ranked.needsRoomHeader(room,W,H),"recognized mode persists into the room");
        room.add(c("Vincular Facebook",1396,570));
        check(step(ranked,room,3100,"Buscar partida").control().x()==578,"start on gold only");
        paint(px,658,40,222,26,blue);paint(px,730,43,70,15,0xffffffff);
        var timer=LobbyVision.scan(px,W,H,W,H);
        check(get(timer,"HUD/QUEUE_SCREEN")!=null,"timer inhibits stale gold button");
        paint(px,658,40,222,26,0xff101929);paint(px,1262,594,206,80,blue);
        var queue=LobbyVision.scan(px,W,H,W,H);
        check(get(queue,"HUD/QUEUE_SCREEN")!=null,"queue when badge covers timer");
        wait(ranked,queue,13000,"no return to room");
        var cold=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        wait(cold,queue,16000,"started in queue");
        check(cold.awaitingEntry(17500),"remember observed queue");
        wait(cold,home,18000,"brief flash of home");
        step(cold,home,23000,"Abrir Clasificatoria");
        var accept=ranked.plan(entry,24000,W,H);
        check(accept!=null&&accept.name().equals("Aceptar partida"),"Enter supersedes queue");
        System.out.println("Ranked visual sequence, mode mismatch, dim room, queue, cancellation and immediate Entrar OK");
    }
    private static void visualPick(List<Control> preview){
        var screen=new Control("HUD/DRAFT_SCREEN",768,345);
        var roster=new Control("HUD/ROSTER_PICK",1284,341);
        var face=new Control("HUD/DYRROTH_PORTRAIT",1284,131);
        var ring=new Control("HUD/DYRROTH_RING",1284,131);
        var pick=list(screen,roster,face,c("Fijar",1340,640));
        check(!LobbyPolicy.draftNeedsText(pick,W,H),"portrait bypasses OCR");
        var p=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        wait(new LobbyPolicy(LobbyPolicy.Mode.MANUAL,true),pick,1000,"manual selection");
        wait(p,list(screen,roster,face,c("Fase de veto",500,60)),1500,"ban phase");
        wait(p,list(screen,roster,face,c("Cerrar aviso",1280,110)),2300,"notice covers portrait");
        wait(p,list(screen,roster,new Control("HUD/DYRROTH_DIM",1284,131)),3000,"taken hero");
        var tap=step(p,pick,4000,"Seleccionar Dyrroth");
        check(tap.control()==face&&TouchGeometry.lobbyAllowed(tap,W,H,false),"pick the actual portrait");
        check(!p.dyrrothConfirmed(),"tap is not a lock");
        wait(p,pick,4600,"let the preview animate");
        step(p,pick,6700,"Seleccionar Dyrroth");
        wait(p,list(screen,roster,ring,c("Dyrroth",435,33),c("Fijar",1340,640)),7300,"grey lock");
        var wrong=new ArrayList<>(preview);wrong.add(c("Dyrroth",1284,196));wrong.add(c("Layla",435,33));
        wait(p,wrong,8000,"roster text with another preview");
        var selected=new ArrayList<>(preview);selected.add(ring);
        check(!LobbyPolicy.draftNeedsText(selected,W,H),"verified ring bypasses OCR");
        var lock=p.plan(selected,8900,W,H);
        check(lock!=null&&lock.name().equals("Confirmar Dyrroth")&&TouchGeometry.lobbyAllowed(lock,W,H,false),"gold lock");
        p.completed(lock,8990);
        check(p.lockPending()&&!p.dyrrothConfirmed(),"Android completion is not game acknowledgement");
        wait(p,selected,9050,"no instant repeat");
        var moved=list(screen,new Control("HUD/PROFILE_LOCK",1340,639),new Control("HUD/DYRROTH_TITLE",435,33));
        check(!LobbyPolicy.draftNeedsText(moved,W,H),"title independently confirms the selected hero");
        Move retry=p.plan(moved,10100,W,H);
        check(retry!=null&&retry.control().y()==639&&retry.duration()>lock.duration(),"fresh retry uses current gold centre");
        p.completed(retry,10250);
        var unlocked=new ArrayList<>(selected);unlocked.add(c("Desbloquear",1340,656));
        wait(p,unlocked,11200,"never undo lock");
        check(!p.lockPending()&&p.dyrrothConfirmed(),"Desbloquear confirms the pick");
        wait(p,selected,13000,"ignore late gold after acknowledged lock");
        var noGold=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var text=list(c("Dyrroth",435,33),c("Dyrroth",1284,343),c("Fijar",1340,640),c("Apariencias",1406,28));
        wait(noGold,text,1000,"OCR Fijar on grey control");
        text.add(gold(1340,640));
        step(noGold,text,2000,"Confirmar Dyrroth");
        wait(noGold,list(screen,roster,ring,c("Fijar",1340,640)),3600,"no retry on grey");
        wait(noGold,wrong,4500,"no retry with a different hero preview");
        check(noGold.lockPending()&&!noGold.dyrrothConfirmed(),"unconfirmed gesture remains pending");
        wait(noGold,list(c("Cargando partida",700,540)),5600,"wait for match");
        check(!noGold.lockPending()&&noGold.dyrrothConfirmed(),"loading after lock closes retry window");
        var missing=list(screen,roster);
        check(LobbyPolicy.draftNeedsText(missing,W,H),"local roster OCR fallback");
        var scroll=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        step(scroll,missing,1000,LobbyPolicy.SEARCH_ROSTER);
        var next=new Control("HUD/DYRROTH_PORTRAIT",1403,277);
        check(scroll.plan(pick,2200,W,H)==null,"first observation");
        check(step(scroll,list(screen,roster,next),2600,"Seleccionar Dyrroth").control()==next,"track shifted row");
        System.out.println("Draft: visible portrait, delayed selection, dim, ban, other preview, ring, lock, unlock and scroll OK");
    }
    private static void movingLock(){
        int[] px=new int[W*H];
        for(int cy:new int[]{620,639,656,666}){
            Arrays.fill(px,0xff101932);
            paint(px,1225,34,113,14,0xff49accf);
            paint(px,1199,331,9,20,0xffa9dbfc);
            paint(px,1227,cy-21,227,43,0xffffd360);
            paint(px,1320,cy-7,40,14,0xff553216);
            var controls=LobbyVision.fixedControls(px,W,H,W,H);
            var center=get(controls,"HUD/PROFILE_LOCK");
            check(center!=null&&Math.abs(center.y()-cy)<=2,"measure moving Fijar independently of skills at "+cy);
            var p=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
            wait(p,controls,1000,"gold alone is not enough");
            var named=new ArrayList<>(controls);
            named.add(c("Dyrroth",435,33));
            var m=p.plan(named,1600,W,H);
            check(m!=null&&m.control()==center&&TouchGeometry.lobbyAllowed(m,W,H,false),"tap measured button");
            paint(px,1274,cy-9,132,18,0xff553216);
            check(get(LobbyVision.fixedControls(px,W,H,W,H),"HUD/PROFILE_LOCK")==null,"reject wide caption");
            paint(px,1227,cy-21,227,43,0xff939596);
            check(get(LobbyVision.fixedControls(px,W,H,W,H),"HUD/PROFILE_LOCK")==null,"never fire on grey");
        }
        System.out.println("Fijar: measured centres, missing skills, grey and wider captions OK");
    }
    public static void main(String[] args)throws Exception{
        movingLock();
        int pw=768,ph=346;int[] promo=new int[pw*ph];Arrays.fill(promo,0xff10151d);
        for(int y=53;y<280;y++)for(int x=180;x<588;x++)promo[y*pw+x]=0xffc49a42;
        for(int k=-7;k<=7;k++){promo[(42+k)*pw+650+k]=0xffeffaff;promo[(42+k)*pw+650-k]=0xffeffaff;}
        var profileClose=LobbyVision.fixedPopup(promo,pw,ph,1536,691);
        check(profileClose!=null&&Math.abs(profileClose.x()-1299)<10&&Math.abs(profileClose.y()-84)<10,"calibrated advertisement X");
        var modal=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(LobbyPolicy.dismissControl(list(profileClose),W,H)!=null,"profile close bypasses OCR");
        check(modal.dismiss(profileClose,1000,W)!=null,"immediate close with independent visual evidence");
        Arrays.fill(promo,0xff788468);
        check(LobbyVision.fixedPopup(promo,pw,ph,1536,691)==null,"no fixed X on battlefield");
        // Match confirmation may contain a tutorial hand covering the word
        // Entrar. The V-shaped screen and enabled gold button suffice.
        int ew=768,eh=346;int[] entryPixels=new int[ew*eh];
        Arrays.fill(entryPixels,0xff3592f0);
        for(int sy=220;sy<=460;sy+=60){
            int yy=Math.round(eh*sy/691f),half=120-(sy-220)/3;
            for(int x:new int[]{Math.round(ew*(770-half)/1536f),Math.round(ew*(770+half)/1536f)})
                for(int i=-2;i<=2;i++)entryPixels[yy*ew+x+i]=0xff104078;
        }
        for(int y=(int)(eh*.85);y<eh*.90;y++)for(int x=(int)(ew*.43);x<ew*.57;x++)entryPixels[y*ew+x]=0xffffda35;
        var profileEntry=LobbyVision.fixedEntryControls(entryPixels,ew,eh,1536,691);
        rankedSequence(profileEntry);
        check(profileEntry.size()==2,"recognize V + enabled gold button");
        var ep=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(ep.priorityMenu(profileEntry,1000,1536,691),"entry visual bypasses OCR");
        check(!ep.gameplay(profileEntry)&&!ep.useBattleVision(profileEntry),"entry not combat");
        Move instant=ep.plan(profileEntry,1000,1536,691);
        check(instant!=null&&instant.name().equals("Aceptar partida")&&instant.control().x()==768&&instant.control().y()==604,"immediate calibrated Entrar");
        ep.completed(instant,1100);
        check(ep.plan(profileEntry,1500,1536,691)==null,"don't spam entry");
        check(ep.plan(profileEntry,2100,1536,691)!=null,"retry still enabled on fresh frame");
        var popupEntry=new ArrayList<>(profileEntry);popupEntry.add(profileClose);
        check(ep.plan(popupEntry,2200,1536,691)==null,"advertisement has priority");
        check(new LobbyPolicy(LobbyPolicy.Mode.MANUAL,true).plan(profileEntry,1000,1536,691)==null,"manual mode no entry tap");
        for(int y=(int)(eh*.85);y<eh*.90;y++)for(int x=(int)(ew*.43);x<ew*.57;x++)entryPixels[y*ew+x]=0xff718899;
        var acceptedEntry=LobbyVision.fixedEntryControls(entryPixels,ew,eh,1536,691);
        check(acceptedEntry.size()==1&&ep.plan(acceptedEntry,2500,1536,691)==null,"wait after button disappears");
        check(!ep.gameplay(acceptedEntry),"accepted countdown is not combat");
        Arrays.fill(entryPixels,0xff3592f0);
        for(int y=(int)(eh*.85);y<eh*.90;y++)for(int x=(int)(ew*.43);x<ew*.57;x++)entryPixels[y*ew+x]=0xffffda35;
        check(LobbyVision.fixedEntryControls(entryPixels,ew,eh,1536,691).isEmpty(),"generic gold button is not Entrar");
        // An active Fijar tile is only actionable with the selected hero name
        // at the preview header, never the name beneath a roster portrait.
        int dw=384,dh=173;int[] draftPixels=new int[dw*dh];Arrays.fill(draftPixels,0xff302a30);
        for(double cy:new double[]{.44,.555,.672,.789})
            for(int y=(int)(dh*(cy-.018));y<dh*(cy+.018);y++)
                for(int x=(int)(dw*.21);x<dw*.23;x++)draftPixels[y*dw+x]=0xffaa33dd;
        for(int y=(int)(dh*.015);y<dh*.06;y++)for(int x=(int)(dw*.80);x<dw*.87;x++)draftPixels[y*dw+x]=0xff2299dd;
        for(int y=(int)(dh*.925);y<dh*.975;y++)for(int x=(int)(dw*.81);x<dw*.935;x++)draftPixels[y*dw+x]=0xffffd565;
        var draftProfile=new ArrayList<>(LobbyVision.fixedDraftControls(draftPixels,dw,dh,1536,691));
        check(draftProfile.size()==2,"draft geometry");
        visualPick(draftProfile);
        var pick=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        draftProfile.add(c("Dyrroth",1285,195));
        check(!LobbyPolicy.fixedDraftName(draftProfile,1536,691),"roster name alone not selected");
        draftProfile.add(c("Dyrroth",451,32));
        Move lockNow=pick.plan(draftProfile,1500,1536,691);
        check(lockNow!=null&&lockNow.name().equals("Confirmar Dyrroth")&&lockNow.control().x()==1340
            &&Math.abs(lockNow.control().y()-656)<=2,"instant Fijar within half a scaled pixel");
        pick.completed(lockNow,1590);check(pick.plan(draftProfile,1800,1536,691)==null,"Fijar cooldown");
        check(new LobbyPolicy(LobbyPolicy.Mode.MANUAL,true).plan(draftProfile,1500,1536,691)==null,"manual draft not locked");
        var p=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var home=list(c("Tienda",100,225),c("Preparación",395,649),c("Inventario",925,649),c("Modo",1105,658),c("Clasificatoria",1360,638),gold(1364,633));
        var a=step(p,home,1000,"Abrir Clasificatoria");check(a.control().x()>1200,"mode tile, not selector");
        var room=list(c("Clasificatoria",320,35),c("Clasificatoria Flexible 5v5",1170,33),c("Comenzar Juego",579,575),gold(576,571));
        step(p,room,3500,"Buscar partida");
        int[] pixels=new int[384*173];
        for(int i=-5;i<=5;i++){
            pixels[(24+i)*384+335+i]=0xffffffff;
            pixels[(24+i)*384+335-i]=0xffffffff;
        }
        var notice=LobbyVision.scan(pixels,384,173,W,H);
        check(LobbyPolicy.dismissControl(notice,W,H)==null,"isolated X is not an ad");
        notice.add(c("Anuncio",700,120));
        popup(p,notice,4800,"HUD/CLOSE_X");
        for(int y=12;y<139;y++)for(int x=56;x<=345;x++)
            if(pixels[y*384+x]==0)pixels[y*384+x]=0xff707070;
        var card=LobbyVision.scan(pixels,384,173,W,H);
        check(LobbyPolicy.dismissControl(card,W,H)!=null,"image card with verified edges and X");
        var coarse=LobbyPolicy.dismissControl(card,W,H);
        var refined=LobbyVision.closeIcon(pixels,384,173,W,H,coarse);
        check(refined!=null&&refined.label().equals("HUD/PANEL_CLOSE_X")&&Math.hypot(coarse.x()-refined.x(),coarse.y()-refined.y())<20,"localized refinement retains confirmed close");
        // Left-hand image panel, smaller close icon and multiple decorative X marks.
        int[] leftPanel=new int[384*173];
        for(int y=12;y<139;y++)for(int x=38;x<328;x++)leftPanel[y*384+x]=0xff707070;
        for(int i=-4;i<=4;i++){leftPanel[(24+i)*384+48+i]=0xffe8e8e8;leftPanel[(24+i)*384+48-i]=0xffe8e8e8;}
        for(int i=-3;i<=3;i++){leftPanel[(60+i)*384+345+i]=0xffeeeeee;leftPanel[(60+i)*384+345-i]=0xffeeeeee;}
        var leftClose=LobbyPolicy.dismissControl(LobbyVision.scan(leftPanel,384,173,W,H),W,H);
        check(leftClose!=null&&leftClose.x()<W*.20,"left corner and decorative cross");
        int[] bottomPanel=new int[384*173];
        for(int y=15;y<125;y++)for(int x=60;x<324;x++)bottomPanel[y*384+x]=0xff707070;
        for(int i=-4;i<=4;i++){bottomPanel[(142+i)*384+192+i]=0xffeeeeee;bottomPanel[(142+i)*384+192-i]=0xffeeeeee;}
        var bottomClose=LobbyPolicy.dismissControl(LobbyVision.scan(bottomPanel,384,173,W,H),W,H);
        check(bottomClose!=null&&bottomClose.y()>H*.75,"bottom centre image modal");
        var adTitle=list(c("¡Recompensa diaria especial!",768,100),c("X",200,142));
        check(LobbyPolicy.dismissControl(adTitle,W,H)!=null,"expanded popup heading and left X");
        check(LobbyPolicy.dismissControl(list(c("Cerrar",1100,500)),W,H)!=null,"literal close in menu");
        check(LobbyPolicy.dismissControl(list(c("Elige un héroe",760,180),c("Cerrar",1100,500)),W,H)==null,"draft close is protected");
        check(LobbyPolicy.dismissControl(list(c("Partida encontrada",760,180),c("Entrar",768,550),c("Cerrar",1100,500)),W,H)==null,"entry dialogue is protected");
        check(LobbyPolicy.dismissControl(list(c("Aviso de actualización",760,100),c("Ahora no",768,540)),W,H)!=null,"notice skip");
        // Dark close glyph on a bright ad background.
        int[] darkPanel=new int[384*173];
        for(int y=12;y<139;y++)for(int x=56;x<345;x++)darkPanel[y*384+x]=0xffd8d8d8;
        for(int i=-4;i<=4;i++){darkPanel[(24+i)*384+335+i]=0xff202020;darkPanel[(24+i)*384+335-i]=0xff202020;}
        check(LobbyPolicy.dismissControl(LobbyVision.scan(darkPanel,384,173,W,H),W,H)!=null,"dark X on bright popup");
        var labels=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        check(labels.dismiss(c("X",1200,100),1000,W)==null,"first close observation");
        check(labels.dismiss(new Control("HUD/PANEL_CLOSE_X",1204,102),1400,W)!=null,"close label changes without losing confirmation");
        var startOnly=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(startOnly,home,1000,"Abrir Clasificatoria");
        var partial=list(c("Comenzar el juego",1135,571),c("Inventario",60,80),c("Tienda",50,35));
        step(startOnly,partial,3000,"Buscar partida");
        var splitStart=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(splitStart,home,1000,"Abrir Clasificatoria");
        step(splitStart,list(c("Comenzar",1090,571),c("Jueg0",1170,571)),3000,"Buscar partida");
        var queued=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(queued,room,1000,"Buscar partida");
        wait(queued,home,2500,"lobby background remains queued");
        var midEntry=list(c("Entrar",768,450),c("Tienda",100,225),c("Inventario",925,649),c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300));
        check(!queued.useBattleVision(midEntry),"queue keeps OCR active");
        check(queued.entryControl(midEntry,3000,W,H)!=null,"middle entry with background");
        step(queued,midEntry,3500,"Aceptar partida");
        step(queued,midEntry,6500,"Aceptar partida");
        var late=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        step(late,list(c("Clásica",320,35),c("Comenzar juego",579,575)),1000,"Buscar partida");
        step(late,list(c("Entrar a la partida",768,390)),150000,"Aceptar partida");
        check(!late.refineEntry(list(c("Elige un héroe",768,292)),151000,W,H),"draft stops entry crop");
        var retry=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var joinedTitle=list(c("Clasificatoria 5v5",320,35),c("Comenzarjuego",579,575));
        check(retry.priorityMenu(joinedTitle,1000,W,H),"combined OCR title and start");
        step(retry,joinedTitle,1000,"Buscar partida");
        wait(retry,joinedTitle,2000,"no retry immediately after start");
        var waiting=new ArrayList<>(joinedTitle);waiting.add(c("Buscando partida 00:06",768,180));
        wait(retry,waiting,8000,"visible queue blocks re-tapping start");
        step(retry,joinedTitle,10000,"Buscar partida");
        step(retry,joinedTitle,18000,"Buscar partida");
        wait(retry,joinedTitle,26000,"bounded start retries");
        var foundEntry=new ArrayList<>(joinedTitle);foundEntry.add(c("En trar",768,180));
        check(retry.priorityMenu(foundEntry,27000,W,H),"entry overrides persistent start button");
        check(retry.plan(foundEntry,27000,W,H)==null,"entry confirmed next frame");
        var reread=new ArrayList<>(joinedTitle);reread.add(c("Entrar",770,182));
        Move accepted=retry.plan(reread,31500,W,H);
        check(accepted!=null&&accepted.name().equals("Aceptar partida")&&accepted.control().y()==182,"slow OCR and spelling variants share confirmed intent");
        retry.completed(accepted,31600);
        // Reproduction of the December room: dark player slots, gold start
        // button, title; full screen OCR omits the start label.
        int rw=384,rh=173;int[] roomPixels=new int[rw*rh];Arrays.fill(roomPixels,0xff308bdc);
        for(int i=0;i<4;i++){
            int x=(int)(rw*(.268+i*.109));
            for(int y=42;y<56;y++)for(int j=x-7;j<=x+7;j++)roomPixels[y*rw+j]=0xff132e48;
        }
        for(int y=136;y<151;y++)for(int x=116;x<175;x++)roomPixels[y*rw+x]=0xffffd635;
        var observedRoom=LobbyVision.scan(roomPixels,rw,rh,W,H);
        check(get(observedRoom,"HUD/ROOM_CARDS")!=null&&get(observedRoom,"HUD/LOBBY_GOLD")!=null,"independent visual room and measured start");
        check(get(observedRoom,"HUD/ROOM_SCREEN")!=null&&get(observedRoom,"HUD/PROFILE_START")!=null,"fixed room active");
        var fb=new ArrayList<>(observedRoom);fb.add(c("Clasificatoria",320,35));
        fb.add(c("Comenzar Juego",1392,572));fb.add(c("Entrar",758,640));
        fb.add(c("Vincular Facebook",1392,572));
        var safeRoom=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var conflict=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var overlap=list(c("Clasificatoria",320,35),c("Comenzar Juego",681,575),c("Vincular Facebook",543,575));
        wait(conflict,overlap,1000,"different text over the calibrated start point");
        var covered=new ArrayList<>(fb);covered.add(c("Link your account",580,574));
        wait(conflict,covered,2000,"account label over visual start");
        var badEntry=list(new Control("HUD/ENTRY_SCREEN",768,345),new Control("HUD/PROFILE_ENTRY",768,604),
            c("Facebook",769,590));
        wait(conflict,badEntry,3000,"social action overlapping the visual entry button");
        var mixed=new ArrayList<>(profileEntry);mixed.add(c("Fase de veto",650,42));
        wait(conflict,mixed,4000,"entry plus ban phase");
        Move safeStart=step(safeRoom,fb,1000,"Buscar partida");
        check(safeStart.control().label().equals("HUD/PROFILE_START")&&safeStart.control().x()==578&&Math.abs(safeStart.control().y()-575)<2,"ignore misleading OCR/social button");
        check(safeRoom.entryControl(fb,2000,W,H)==null,"stale queue cannot authorize unrelated Enter in room");
        wait(safeRoom,fb,2500,"no immediate repeat");
        var disabled=new ArrayList<>(fb);disabled.removeIf(v->v.label().equals("HUD/PROFILE_START")||v.label().equals("HUD/LOBBY_GOLD"));
        wait(safeRoom,disabled,9000,"button disabled, no Facebook tap");
        var wrongRoomFb=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        wait(wrongRoomFb,fb,1000,"known wrong room no arbitrary tap");
        var selectedRank=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(selectedRank,home,1000,"Abrir Clasificatoria");
        check(!selectedRank.needsRoomHeader(observedRoom,W,H),"known selected mode skips OCR");
        step(selectedRank,observedRoom,3500,"Buscar partida");
        var realRoom=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(realRoom.needsRoomHeader(observedRoom,W,H),"missing header recovered by targeted OCR");
        observedRoom.add(c("Clasificatoria",322,35));observedRoom.add(c("No hay amigos en linea",1250,125));
        check(realRoom.priorityMenu(observedRoom,1000,W,H),"visual start overrides slow OCR and entry crop");
        var visualStart=step(realRoom,observedRoom,1000,"Buscar partida");
        check(visualStart.control().x()>W*.30&&visualStart.control().x()<W*.45,"measured start button");
        step(realRoom,observedRoom,7500,"Buscar partida");
        step(realRoom,observedRoom,14000,"Buscar partida");
        wait(realRoom,observedRoom,20000,"retry cooldown after three failed starts");
        step(realRoom,observedRoom,31000,"Buscar partida");
        var activeQueue=new ArrayList<>(observedRoom);activeQueue.add(c("Buscando partida 00:08",760,170));
        wait(realRoom,activeQueue,50000,"never tap underlying room with visible queue");
        activeQueue.add(c("Entrar",768,450));activeQueue.add(c("Partida encontrada",768,200));
        step(realRoom,activeQueue,51000,"Aceptar partida");
        var wrongVisual=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        check(!wrongVisual.priorityMenu(observedRoom,1000,W,H),"do not start another mode");
        var wrongMode=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(!wrongMode.priorityMenu(list(c("Clásica 5v5",320,35),c("Comenzar juego",579,575)),1000,W,H),"wrong mode not started");
        var draftSearch=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var hidden=list(c("Elige un héroe",768,292),c("Apariencias",1406,28),c("Fijar",1340,655));
        for(int page=0;page<12;page++){
            Move swipe=step(draftSearch,hidden,2000+page*2500,LobbyPolicy.SEARCH_ROSTER);
            check(page<6?swipe.dy()<0:swipe.dy()>0,"roster direction");
        }
        wait(draftSearch,hidden,34000,"bounded scroll");
        var revealed=new ArrayList<>(hidden);revealed.add(c("Dyrroth",1280,340));
        step(draftSearch,revealed,36000,"Seleccionar Dyrroth");
        var accept=list(c("26",769,300),c("9 / 10",771,344),c("Entrar",768,606),gold(766,603),c("Una vez en la batalla, no puedes descargar recursos adicionales",760,665));
        step(p,accept,6000,"Aceptar partida");
        var draft=list(c("Tiempo 00:30",164,42),c("Elige un héroe",768,292),c("Apariencias",1406,28),c("Dyrroth",1284,343),c("Fijar",1340,655),new Control("HUD/DYRROTH_PORTRAIT",1282,278));
        var hero=step(p,draft,8500,"Seleccionar Dyrroth");check(hero.control().y()==278,"portrait instead of name");
        var preview=list(c("Dyrroth",435,33),c("Dyrroth",1284,343),c("Fijar",1340,655),c("Apariencias",1406,28),gold(1338,655));
        step(p,preview,11000,"Confirmar Dyrroth");
        var locked=list(c("Dyrroth",435,33),c("Apariencias",1406,28),c("Desbloquear",1340,655),c("Tiempo 00:11",165,42),c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300));
        wait(p,locked,13000,"locked draft");
        var loading=list(c("40%",177,300),c("36%",364,300),c("35%",552,300),c("39%",740,300),c("Consejo: Después de los 18 minutos",760,344),c("Dyrroth",137,240),c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300));
        wait(p,loading,16000,"loading");
        wait(p,list(c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300)),17500,"false HUD during load");
        var partialBattle=list(c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300),new Control("HUD/HP_PERCENT",760,300,90));
        for(int k=0;k<16;k++)partialBattle.add(new Control("PATH/"+k,(int)(1000*Math.cos(k*Math.PI/8)),(int)(1000*Math.sin(k*Math.PI/8)),22));
        check(p.gameplay(partialBattle)&&p.useBattleVision(partialBattle),"live battlefield after loading without minimap");
        partialBattle.add(c("Elige un héroe",700,120));check(!p.gameplay(partialBattle),"actual draft still blocks all combat");
        partialBattle.remove(partialBattle.size()-1);
        partialBattle.add(new Control("HUD/PANEL_CLOSE_X",1350,105));
        check(LobbyPolicy.dismissControl(partialBattle,W,H)==null,"live HUD rejects uncorroborated panel close");
        check(!LobbyPolicy.needsNoticeOcr(partialBattle,false),"unverified cross must not stall live gestures through synchronous OCR");
        check(LobbyPolicy.needsNoticeOcr(partialBattle,true),"cached notice plus visual close still requests confirmation");
        var overlay=new ArrayList<>(partialBattle);
        overlay.add(new Control("HUD/MODAL_CLOSE_X",1351,106));
        check(LobbyPolicy.dismissControl(overlay,W,H).label().equals("HUD/MODAL_CLOSE_X"),"confirmed image overlay overrides visible game background");
        overlay.add(c("Partida encontrada",760,200));
        check(LobbyPolicy.dismissControl(overlay,W,H)==null,"confirmed panel never cancels entry without a notice");
        overlay.add(c("Aviso del sistema",760,100));
        check(LobbyPolicy.dismissControl(overlay,W,H)!=null,"independent notice protects essential flow from overlapping ad");
        var closeGlyph=list(c("X",1350,106),new Control("HUD/CLOSE_X",1348,104));
        check(LobbyPolicy.dismissControl(closeGlyph,W,H)!=null,"visual and OCR close agree in menu");
        check(!LobbyPolicy.needsNoticeOcr(list(new Control("HUD/CLOSE_X",1350,100)),false),"decorative X alone not a notice");

        var recovery=new Navigation().localRecovery(partialBattle,OnlinePolicy.State.from(partialBattle,W),null);
        check(recovery!=null&&recovery.move().duration()>=420,"mapless battle produces joystick movement");
        var hudOnly=list(c("Joystick",290,550),c("Attack",1300,550),c("Player",760,300),
            new Control("HUD/HP_PERCENT",760,300,90),new Control("HUD/DYRROTH_SLOT/1",1090,580,100),
            new Control("HUD/DYRROTH_SLOT/2",1160,460,28),new Control("HUD/DYRROTH_SLOT/3",1290,390,28));
        check(p.gameplay(hudOnly)&&p.useBattleVision(hudOnly),"independent HUD recognizes match without map or terrain");
        var navigator=new Navigation();var localState=OnlinePolicy.State.from(hudOnly,W);
        var shortStep=navigator.localRecovery(hudOnly,localState,null);
        check(shortStep!=null&&shortStep.move().name().equals("Sondear HUD sin mapa")&&shortStep.move().duration()<=420,"bounded joystick-only fallback");
        navigator.completed(shortStep.move());navigator.observe(hudOnly,localState);
        navigator.completed(shortStep.move());navigator.observe(hudOnly,localState);
        var alternate=navigator.localRecovery(hudOnly,localState,null);
        check(alternate!=null&&Math.hypot(alternate.move().dx()-shortStep.move().dx(),alternate.move().dy()-shortStep.move().dy())>.8,"unverified direction changes");
        var unsafe=new ArrayList<>(hudOnly);unsafe.add(c("Elige un héroe",700,120));
        check(!p.gameplay(unsafe)&&navigator.localRecovery(unsafe,localState,null)==null,"actual menu vetoes complete-looking HUD");
        var badTerrain=new ArrayList<>(hudOnly);badTerrain.add(new Control("PATH/0",1000,0,-99));
        check(navigator.localRecovery(badTerrain,localState,null)==null,"no blind movement through explicit blocked terrain");
        var missing=new ArrayList<>(hudOnly);missing.removeIf(c->c.label().startsWith("HUD/DYRROTH_SLOT/"));
        check(!p.gameplay(missing),"insufficient mapless evidence remains safe");
        var battle=list(c("Joystick",100,550),c("Attack",1300,550),c("Player",760,300),new Control("MAP_ALLY_STRUCTURE",100,800),new Control("MAP_ENEMY_STRUCTURE",800,100));
        check(p.gameplay(battle),"real battle");p.observeMatch();
        popup(p,list(c("Mensaje del sistema",600,110),c("Regresar",400,520)),92000,"REGRESAR");
        check(p.inPlay()&&p.gameplay(battle),"resume same match");
        popup(p,list(c("Aviso",600,110),c("Pulsa atrás para cerrar",600,520)),94500,"SYSTEM_BACK");
        check(LobbyPolicy.dismissControl(list(c("Regresar",400,520)),W,H)==null,"no blind back");
        var rank=list(c("Puntos de Ascenso",410,320),c("Puntos de Protección",1230,320),c("Continuar",1276,635),gold(1274,631));
        step(p,rank,100000,"Volver al menú");
        popup(p,list(c("Cerrar anuncio",1130,90)),101400,"CERRAR ANUNCIO");
        var award=list(c("Remontada Épica",299,522),c("Compartir",1270,590),c("Continuar",1362,640),gold(1360,637));
        step(p,award,103000,"Volver al menú");
        step(p,home,106000,"Abrir Clasificatoria");
        step(p,room,109000,"Buscar partida");
        var wrong=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        step(wrong,home,1000,"Abrir modos de juego");
        var bare=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(bare.plan(list(c("Entrar",768,605)),1000,W,H)==null,"unrelated enter never clicked");
        // Fallback when full-screen OCR misses the golden button label.
        var q=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(q,list(c("Clasificatoria Flexible",1170,32),gold(576,571)),1000,"Buscar partida");
        step(q,list(c("Una vez en la batalla, no puedes descargar recursos adicionales",760,665),gold(766,603)),3500,"Aceptar partida");
        for(int i=0;i<args.length;i++){
            var img=javax.imageio.ImageIO.read(new java.io.File(args[i]));
            for(int size:new int[]{384,768,1024}){
                var scaled=new java.awt.image.BufferedImage(size,Math.round((float)size*img.getHeight()/img.getWidth()),java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g=scaled.createGraphics();g.drawImage(img,0,0,scaled.getWidth(),scaled.getHeight(),null);g.dispose();
                var r=LobbyVision.fixedRoomControls(scaled.getRGB(0,0,scaled.getWidth(),scaled.getHeight(),null,0,scaled.getWidth()),scaled.getWidth(),scaled.getHeight(),img.getWidth(),img.getHeight());
                check((get(r,"HUD/PROFILE_START")!=null)==(i<2),"real screen room recognition at "+size+" "+args[i]);
                System.out.println(args[i]+" "+size+" "+r);
            }
        }
        System.out.println("Actual UI sequence: home, mode, Comenzar Juego, Entrar, portrait, Fijar, locked, loading, combat, two results, repeat; gold fallback and mode safety OK");
        if(args.length>0){
            for(String arg:args){
                var img=javax.imageio.ImageIO.read(new java.io.File(arg));var b=new java.awt.image.BufferedImage(384,Math.round(384f*img.getHeight()/img.getWidth()),java.awt.image.BufferedImage.TYPE_INT_RGB);
                var gg=b.createGraphics();gg.drawImage(img,0,0,b.getWidth(),b.getHeight(),null);gg.dispose();
                int w=b.getWidth(),h=b.getHeight();int[] px=b.getRGB(0,0,w,h,null,0,w);
                var found=LobbyVision.scan(px,w,h,img.getWidth(),img.getHeight());
                System.out.println(arg+" "+found);
            }
        }
    }
}

