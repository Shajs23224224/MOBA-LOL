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
        for(int i=0;i<args.length;i++){
            var img=javax.imageio.ImageIO.read(new java.io.File(args[i]));var b=new java.awt.image.BufferedImage(384,Math.round(384f*img.getHeight()/img.getWidth()),java.awt.image.BufferedImage.TYPE_INT_RGB);
            var gg=b.createGraphics();gg.drawImage(img,0,0,b.getWidth(),b.getHeight(),null);gg.dispose();
            w=b.getWidth();h=b.getHeight();px=b.getRGB(0,0,w,h,null,0,w);
            boolean present=LobbyVision.modeSelector(px,w,h);
            check(present==(i==0),"actual screenshot "+args[i]+" selector="+present);
            System.out.println(args[i]+" selector="+present);
        }
        System.out.println("Selector: both modes, OCR omission, unknown mode, home/room, and pixel evidence OK");
    }
}
