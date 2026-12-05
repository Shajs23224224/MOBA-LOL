package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
import static org.aion.mobile.LobbySequenceProbe.*;
final class LobbySelectorProbe {
    public static void main(String[] args)throws Exception{
        var menu=list(c("Clasificatoria",1024,405),c("Clásica",985,645),c("Guerrero III",1070,28),c("Tutorial",1320,447));
        // c() normalizes slash markers, use a raw vision signal.
        menu.add(new Control("HUD/MODE_SELECTOR",1024,346));
        check(LobbyPolicy.strongMenu(menu),"selector recognized");
        check(LobbyPolicy.fastMenu(menu,1500,680),"exact selector skips redundant OCR");
        check(!LobbyPolicy.fastMenu(list(new Control("HUD/MODE_SELECTOR",1024,346),c("Clasificatoria",1024,405)),1500,680),"partial OCR requires refinement");
        check(LobbyPolicy.fastMenu(list(c("Clásica",320,35),c("Comenzar Juego",579,575)),1500,680),"exact room start can use fast path");
        check(!LobbyPolicy.fastMenu(list(c("Comenzar Juego",579,575)),1500,680),"room button without mode confirmation is not fast path");
        var ranked=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var classic=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        check(step(ranked,menu,1000,"Elegir Clasificatoria").control().y()==405,"rank card");
        check(step(classic,menu,1000,"Elegir Clásico").control().y()==645,"classic card alias");
        var missed=list(new Control("HUD/MODE_SELECTOR",1024,346),c("Clasificatoria",1024,405));
        var q=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        LobbySequenceProbe.wait(q,missed,3500,"missed Clásica; no incorrect tap");
        var partial=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        step(partial,missed,3500,"Elegir Clasificatoria");
        var custom=new LobbyPolicy(LobbyPolicy.Mode.CUSTOM,true);
        LobbySequenceProbe.wait(custom,menu,1000,"unavailable mode");
        var home=list(c("Tienda",100,225),c("Preparación",395,649),c("Inventario",925,649),c("Modo",1105,658),c("Clasificatoria",1360,638));
        step(q,home,6000,"Abrir modos de juego");
        step(q,menu,8500,"Elegir Clásico");
        var classicHome=list(c("Tienda",100,225),c("Preparación",395,649),c("Inventario",925,649),c("Modo",1105,658),c("Clásica",1360,638));
        step(q,classicHome,11000,"Abrir Clásico");
        step(q,list(c("Clásica",320,35),c("Comenzar Juego",579,575)),13500,"Buscar partida");
        // Pixel-pattern unit test, plus optional actual screenshots.
        int w=384,h=173;int[] px=new int[w*h];
        Arrays.fill(px,0xff363738);
        for(int y=0;y<h;y++)for(int x=(int)(w*.55);x<(int)(w*.79);x++)px[y*w+x]=y<h*.63?0xffa67a32:0xff07508d;
        check(LobbyVision.modeSelector(px,w,h),"stacked cards");
        Arrays.fill(px,0xff07508d);check(!LobbyVision.modeSelector(px,w,h),"blue only not selector");
        // Current selector has a blue top card; its centre crest is not
        // uniformly gold. No OCR labels are necessary after geometry verification.
        Arrays.fill(px,0xff242c55);
        for(int y=(int)(h*.29);y<(int)(h*.714);y++)for(int x=(int)(w*.54);x<(int)(w*.80);x++)px[y*w+x]=0xffc99a47;
        for(int y=(int)(h*.35);y<(int)(h*.55);y++)for(int x=(int)(w*.62);x<(int)(w*.72);x++)px[y*w+x]=0xff777d8a;
        var fixed=LobbyVision.fixedModeCards(px,w,h,1536,691);
        check(fixed.size()==3,"new blue-gold-blue layout");
        var fr=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var fc=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,true);
        check(fr.fixedModeReady(fixed,1536,691),"fast path with no OCR");
        check(!fr.gameplay(fixed)&&!fr.useBattleVision(fixed),"no combat touches on menu");
        check(LobbyPolicy.dismissControl(fixed,1536,691)==null,"selector isn't a popup");
        check(fr.priorityMenu(fixed,1000,1536,691),"selector priority");
        check(fr.plan(fixed,1000,1536,691)==null,"first observation");
        Move rank=fr.plan(fixed,1120,1536,691);
        check(rank!=null&&rank.control().x()==1018&&rank.control().y()==461,"exact ranked centre");
        fr.completed(rank,1120);
        check(fc.plan(fixed,1000,1536,691)==null,"classic first observation");
        Move cl=fc.plan(fixed,1120,1536,691);
        check(cl!=null&&cl.control().x()==990&&cl.control().y()==652,"exact classic centre");
        check(!custom.fixedModeReady(fixed,1536,691),"unavailable mode no fallback");
        check(!new LobbyPolicy(LobbyPolicy.Mode.MANUAL,true).fixedModeReady(fixed,1536,691),"manual no selection");
        var room=list(c("Clasificatoria",250,35),c("Comenzar Juego",578,569));
        check(fr.plan(room,3500,1536,691)==null,"room verified first observation");
        Move start=fr.plan(room,3650,1536,691);
        check(start!=null&&start.name().equals("Buscar partida"),"selector followed by room start");
        fr.completed(start,3650);
        check(fr.plan(fixed,4000,1536,691)==null,"visible selector resets stale queue");
        check(fr.plan(fixed,4150,1536,691)!=null,"recover stuck selector after stale queue");
        var blocked=new ArrayList<>(fixed);blocked.add(new Control("HUD/PROFILE_CLOSE",1299,84));
        check(!fr.fixedModeReady(blocked,1536,691),"popup overrides mode selection");
        Arrays.fill(px,0xff07508d);check(!LobbyVision.fixedSelector(px,w,h),"blue screen not new selector");
        for(int i=0;i<args.length;i++){
            var img=javax.imageio.ImageIO.read(new java.io.File(args[i]));var b=new java.awt.image.BufferedImage(384,Math.round(384f*img.getHeight()/img.getWidth()),java.awt.image.BufferedImage.TYPE_INT_RGB);
            var gg=b.createGraphics();gg.drawImage(img,0,0,b.getWidth(),b.getHeight(),null);gg.dispose();
            w=b.getWidth();h=b.getHeight();px=b.getRGB(0,0,w,h,null,0,w);
            boolean present=LobbyVision.fixedSelector(px,w,h)||LobbyVision.modeSelector(px,w,h);
            check(present==(i==0),"actual screenshot "+args[i]+" selector="+present);
            System.out.println(args[i]+" selector="+present+" fixed="+LobbyVision.fixedModeCards(px,w,h,img.getWidth(),img.getHeight()));
            if(i==0&&LobbyVision.fixedSelector(px,w,h)){
                for(int size:new int[]{384,768,1024}){
                    var scaled=new java.awt.image.BufferedImage(size,Math.round((float)size*img.getHeight()/img.getWidth()),java.awt.image.BufferedImage.TYPE_INT_RGB);
                    var g=scaled.createGraphics();g.drawImage(img,0,0,scaled.getWidth(),scaled.getHeight(),null);g.dispose();
                    check(LobbyVision.fixedSelector(scaled.getRGB(0,0,scaled.getWidth(),scaled.getHeight(),null,0,scaled.getWidth()),scaled.getWidth(),scaled.getHeight()),"real selector at "+size);
                }
            }
        }
        System.out.println("Selector: both modes, OCR omission, unknown mode, home/room, and pixel evidence OK");
    }
}

