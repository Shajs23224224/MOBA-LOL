package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class Regression422Probe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static OnlinePolicy.Choice walk(List<Control> c,OnlinePolicy.State s,float dx,float dy){
        return new OnlinePolicy.Choice(new Move("Avanzar",get(c,"JOYSTICK"),dx,dy,480),"siege/route",s);
    }
    static void verify(List<Control> c){
        var memory=new OnlinePolicyProbe.Memory();var tower=new TowerTactics(memory);
        var s=OnlinePolicy.State.from(c,1536);tower.observe(c,s,1000);
        check(!tower.dangerous(),"self portrait must not create fake tower pressure");
        var nav=new Navigation(memory);
        var bad=walk(c,s,-1,0);
        var a=nav.steer(bad,c,s,tower);
        check(a!=null&&a.move().dx()>.3&&a.arm().equals("nav/recover"),"leave left edge despite wrong macro plan");
        check(tower.guard(a,c,s,1000).move().dx()>.3,"tower guard cannot undo inward recovery");
        for(int i=0;i<2;i++){nav.completed(a.move());a=nav.steer(bad,c,s,tower);}
        check(a!=null&&a.move().dx()>.25,"alternate inward path after blocked motion");
        check(!TargetSafety.mayAttack(c,s),"navigation hints never authorize combat");
    }
    public static void main(String[] args)throws Exception{
        int w=272,h=238;int[] px=new int[w*h];Arrays.fill(px,0xff343c44);
        ExplorationProbe.glyph(px,w,50,170,0xff52bbdf);ExplorationProbe.glyph(px,w,75,155,0xff52bbdf);
        ExplorationProbe.glyph(px,w,180,30,0xffe16b6e);ExplorationProbe.glyph(px,w,160,60,0xffe16b6e);
        // Red geometry inside a green self ring is avatar artwork, not a turret.
        ExplorationProbe.ring(px,w,34,47,0xff70e65e);
        BattleRegressionProbe.rect(px,w,30,41,37,52,0xffe16b6e);
        var c=new ArrayList<>(MiniMapVision.scan(px,w,h));var self=get(c,"MAP_SELF");
        check(self!=null,"self marker");
        check(c.stream().noneMatch(x->x.label().equals("MAP_ENEMY_STRUCTURE")&&Math.hypot(x.x()-self.x(),x.y()-self.y())<45),"portrait not turret");
        c.addAll(List.of(new Control("PLAYER",778,267,28),new Control("HUD/HP_PERCENT",778,267,100),new Control("JOYSTICK",302,542),new Control("ATTACK",1280,570)));
        for(int k=0;k<16;k++)c.add(new Control("PATH/"+k,(int)(1000*Math.cos(k*Math.PI/8)),(int)(1000*Math.sin(k*Math.PI/8)),k==0?45:15));
        // Defense in depth: another source supplies a coincident tower glyph.
        c.add(new Control("MAP_ENEMY_STRUCTURE",self.x()+3,self.y()+4,76));verify(c);
        var mem=new OnlinePolicyProbe.Memory();var nav=new Navigation(mem);
        var middle=new ArrayList<>(ObjectiveLearningProbe.frame(450,500,true,false));
        for(int k=0;k<16;k++)middle.add(new Control("PATH/"+k,(int)(1000*Math.cos(k*Math.PI/8)),(int)(1000*Math.sin(k*Math.PI/8)),35));
        var s=OnlinePolicy.State.from(middle,1000);var first=nav.steer(walk(middle,s,1,0),middle,s);
        nav.completed(first.move());var second=nav.steer(walk(middle,s,1,0),middle,s);
        nav.completed(second.move());var alternate=nav.steer(walk(middle,s,1,0),middle,s);
        check(Math.abs(alternate.move().dy())>.3,"repeated blocked heading excluded");
        check(mem.read(MapOrientation.terrainKey(s.map(),0)).value()<0,"stalls learn from confirmed location");
        var fight=DyrrothProbe.frame(70,35,80,0,7);var state=OnlinePolicy.State.from(fight,1000).tracked(-1);
        var attack=new OnlinePolicy.Choice(new Move("Ataque",get(fight,"ATTACK"),0,0,80),"attack",state);
        var gate=new ActionGate();check(gate.permit(attack,fight,state,1000,true,false),"basic attack remains available during identity ambiguity");
        fight.removeIf(x->x.label().equals("ENEMY"));check(!gate.permit(attack,fight,OnlinePolicy.State.from(fight,1000),1000,true,false),"no attack without hostile evidence");
        if(args.length>0){
            var im=javax.imageio.ImageIO.read(new java.io.File(args[0]));int sw=im.getWidth(),sh=im.getHeight(),left=(int)(sh*.055),right=Math.min(sw,(int)(sh*.45)),bottom=(int)(sh*.345);
            var crop=im.getSubimage(left,0,right-left,bottom);
            var map=new ArrayList<>(MiniMapVision.scan(crop.getRGB(0,0,crop.getWidth(),crop.getHeight(),null,0,crop.getWidth()),crop.getWidth(),crop.getHeight()));
            var small=new java.awt.image.BufferedImage(768,346,java.awt.image.BufferedImage.TYPE_INT_RGB);var g=small.createGraphics();g.drawImage(im,0,0,768,346,null);g.dispose();
            map.addAll(BattleVision.scan(small.getRGB(0,0,768,346,null,0,768),768,346,sw,sh));
            var low=new java.awt.image.BufferedImage(384,Math.round(384f*sh/sw),java.awt.image.BufferedImage.TYPE_INT_RGB);g=low.createGraphics();g.drawImage(im,0,0,low.getWidth(),low.getHeight(),null);g.dispose();var player=get(map,"PLAYER");
            map.addAll(Navigation.terrain(low.getRGB(0,0,low.getWidth(),low.getHeight(),null,0,low.getWidth()),low.getWidth(),low.getHeight(),player.x()*384/sw,player.y()*low.getHeight()/sh+low.getHeight()/8));
            map.add(new Control("JOYSTICK",302,542));map.add(new Control("ATTACK",1280,570));verify(map);
            var st=OnlinePolicy.State.from(map,sw);var tw=new TowerTactics(mem);tw.observe(map,st,1000);
            var sp=new SiegePlanner(mem);sp.observe(map,st,1000);var route=sp.plan(map,st,tw,1000);var recovery=new Navigation(mem).steer(route,map,st,tw);
            System.out.println("Actual screenshot: "+get(map,"MAP_SELF")+", "+tw.status()+", "+recovery.move().name()+" "+recovery.move().dx()+","+recovery.move().dy());
        }
        System.out.println("0.42.2: self portrait veto, safe edge recovery, blocked heading learning and basic attack fallback OK");
    }
}
