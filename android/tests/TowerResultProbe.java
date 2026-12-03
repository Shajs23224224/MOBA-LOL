package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class TowerResultProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static Control c(String l,int x,int y){return new Control(l,x,y);}
    static List<Control> frame(int selfX,int hp,boolean enemy,boolean cover){
        var f=new ArrayList<Control>(List.of(c("PLAYER",450,250),c("JOYSTICK",150,420),c("ATTACK",850,420),new Control("HUD/HP_PERCENT",450,250,hp),c("MAP_SELF",selfX,500),c("MAP_ENEMY_STRUCTURE",600,500),c("MAP_ALLY_STRUCTURE",150,500)));
        if(enemy)f.add(new Control("ENEMY",570,250,30));
        if(cover){f.add(c("ENEMY TURRET",550,250));f.add(c("ALLY MINION",590,260));}
        return f;
    }
    static OnlinePolicy.Choice walk(List<Control> c,OnlinePolicy.State s){return new OnlinePolicy.Choice(new Move("Perseguir rival",get(c,"JOYSTICK"),1,0,510),"move510",s);}
    public static void main(String[] args)throws Exception{
        var mem=new OnlinePolicyProbe.Memory();var towers=new TowerTactics(mem);
        var f=frame(300,90,false,false);var s=OnlinePolicy.State.from(f,1000);
        towers.observe(f,s,1000);var explorer=new CuriousExplorer(mem,new SessionMemory());
        explorer.observe(f,s,1000);var hunt=explorer.plan(f,s,1000);
        check(hunt!=null&&hunt.arm().equals("hunt")&&hunt.move().dx()>.8,"approach tower lane");
        check(towers.guard(walk(f,s),f,s,1000).move().dx()==1,"far approach allowed");
        f=frame(455,90,true,false);s=OnlinePolicy.State.from(f,1000);towers.observe(f,s,1500);
        var flank=towers.guard(walk(f,s),f,s,1500);
        check(flank!=null&&flank.arm().equals("tower/flank")&&flank.move().dx()<0,"bait pursuit becomes flank");
        var dash=new OnlinePolicy.Choice(new Move("S2",c("SKILL 2",800,350),1,0,180),"skill2",s);
        check(towers.guard(dash,f,s,1500).arm().equals("tower/flank"),"dash into turret rejected; walk around instead");
        f=frame(540,80,true,false);s=OnlinePolicy.State.from(f,1000);towers.observe(f,s,2000);
        var exit=towers.guard(walk(f,s),f,s,2000);check(exit!=null&&exit.arm().equals("tower/retreat")&&exit.move().dx()<0,"exit zone");
        f.removeIf(x->x.label().equals("MAP_ENEMY_STRUCTURE"));towers.observe(f,s,2300);
        check(towers.guard(walk(f,s),f,s,2300).arm().equals("tower/retreat"),"occluded tower remembered");
        towers=new TowerTactics(mem);f=frame(540,80,false,true);s=OnlinePolicy.State.from(f,1000);towers.observe(f,s,3000);
        check(towers.guard(null,f,s,3000).arm().equals("tower/attack"),"siege with confirmed allied minions");
        f=frame(540,65,false,true);s=OnlinePolicy.State.from(f,1000);towers.observe(f,s,3500);
        check(towers.guard(null,f,s,3500).arm().equals("tower/retreat"),"damage even with cover withdraw");
        check(mem.read("tower/risk/map").visits()>0,"damage-conditioned risk learning");
        var p=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        var result=LobbySequenceProbe.list(c("DEFEAT",380,100),c("Confirmar",1277,636),c("Supervivencia",960,390),c("Daño recibido",970,260));
        result.replaceAll(x->new Control(normalize(x.label()),x.x(),x.y()));
        LobbySequenceProbe.step(p,result,1000,"Volver al menú");
        var prompt=LobbySequenceProbe.list(c("DELE CLICK PARA CONTINUAR",760,650));
        LobbySequenceProbe.step(p,prompt,3500,"Volver al menú");
        var noText=LobbySequenceProbe.list(c("DEFEAT",380,100),c("HUD/LOBBY_BLUE",1277,636),c("SUPERVIVENCIA",960,390),c("DANO RECIBIDO",970,260));
        LobbySequenceProbe.step(new LobbyPolicy(LobbyPolicy.Mode.RANKED,true),noText,1000,"Volver al menú");
        var unrelated=LobbySequenceProbe.list(c("CONFIRMAR",1277,636));
        LobbySequenceProbe.wait(new LobbyPolicy(LobbyPolicy.Mode.RANKED,true),unrelated,1000,"unrelated confirmation");
        if(args.length>0){var img=javax.imageio.ImageIO.read(new java.io.File(args[0]));
            int w=384,h=Math.round(384f*img.getHeight()/img.getWidth());var b=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
            var g=b.createGraphics();g.drawImage(img,0,0,w,h,null);g.dispose();
            var found=LobbyVision.scan(b.getRGB(0,0,w,h,null,0,w),w,h,img.getWidth(),img.getHeight());
            System.out.println("Results screenshot: "+found);
            check(get(found,"HUD/LOBBY_BLUE")!=null,"blue confirm button from screenshot");
        }
        System.out.println("Tower approach, bait, retreat, covered siege, occluded marker, damage learning, contextual confirm and continue prompt OK");
    }
}
