package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class TeamVisionProbe {
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    static long count(List<Control> c,String name){return c.stream().filter(x->x.label().equals(name)).count();}
    public static void main(String[] args){
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff688b58);
        BattleRegressionProbe.rect(p,w,354,127,418,135,0xff202020);
        BattleRegressionProbe.rect(p,w,355,129,412,133,0xff70e020);
        BattleRegressionProbe.rect(p,w,355,137,416,139,0xffd02828);
        BattleRegressionProbe.rect(p,w,500,79,528,82,0xff171717);
        BattleRegressionProbe.rect(p,w,501,80,506,80,0xffaf514d); // very low health, single red pixel row
        BattleRegressionProbe.rect(p,w,600,115,620,119,0xffd93434); // unbounded red scenery
        var bars=BattleVision.scan(p,w,h,1536,692);
        check(count(bars,"ENEMY")==1&&get(bars,"ENEMY").x()>990,"only bounded red health bar is an enemy");
        w=230;h=200;p=new int[w*h];Arrays.fill(p,0xff343c44);
        ExplorationProbe.glyph(p,w,50,170,0xff52bbdf);ExplorationProbe.glyph(p,w,75,155,0xff52bbdf);
        ExplorationProbe.glyph(p,w,180,30,0xffe16b6e);ExplorationProbe.glyph(p,w,160,60,0xffe16b6e);
        ExplorationProbe.ring(p,w,150,100,0xffff5555);ExplorationProbe.ring(p,w,35,180,0xff70e65e);
        BattleRegressionProbe.rect(p,w,95,90,119,114,0xff70e65e); // larger green square is not self
        var map=MiniMapVision.scan(p,w,h);Control self=get(map,"MAP_SELF");
        check(count(map,"MAP_ENEMY_STRUCTURE")==2&&count(map,"MAP_ENEMY_HERO")==1,"red towers and hero independently recognized");
        check(self!=null&&Math.abs(self.x()-152)<10&&Math.abs(self.y()-900)<10,"green circle center, not green square");
        map.add(new Control("PLAYER",400,250));map.add(new Control("ATTACK",900,400));map.add(new Control("JOYSTICK",100,400));
        check(!TargetSafety.mayAttack(map,OnlinePolicy.State.from(map,1000)),"minimap enemy positions never become screen targets");
        System.out.println("Red health, weak single-row health, resource/scenery rejection, red towers, green circle and map coordinate safety OK");
    }
}
