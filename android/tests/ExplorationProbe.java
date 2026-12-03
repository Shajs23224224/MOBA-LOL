package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class ExplorationProbe {
    static void check(boolean v,String s){if(!v)throw new AssertionError(s);}
    static List<Control> scene(int selfX,int selfY){
        return new ArrayList<>(Arrays.asList(new Control("PLAYER",480,250,35),new Control("JOYSTICK",100,450),
            new Control("ATTACK",920,440),new Control("MAP_SELF",selfX,selfY),new Control("MAP_ENEMY_HERO",850,150),
            new Control("MAP_ALLY_STRUCTURE",300,750),new Control("PATH/0",1000,0,20),new Control("PATH/6",-707,707,50)));
    }
    static void glyph(int[] px,int w,int x,int y,int col){
        for(int yy=y-6;yy<=y+6;yy++)for(int xx=x-4;xx<=x+4;xx++)px[yy*w+xx]=col;
    }
    static void ring(int[] px,int w,int x,int y,int col){
        for(int yy=y-11;yy<=y+11;yy++)for(int xx=x-11;xx<=x+11;xx++){double d=Math.hypot(xx-x,yy-y);if(d>=8&&d<=11)px[yy*w+xx]=col;}
    }
    public static void main(String[] args)throws Exception{
        var mem=new OnlinePolicyProbe.Memory();var logs=new SessionMemory();var e=new CuriousExplorer(mem,logs);
        var c=scene(150,850);var state=OnlinePolicy.State.from(c,1000);e.observe(c,state,1000);
        var choice=e.plan(c,state,1000);check(choice!=null&&choice.move().dx()>.6&&choice.move().dy()<-.6,"map heading toward enemy");
        check(!TargetSafety.mayAttack(c,state),"map markers cannot authorize attack");
        var unknown=new ArrayList<>(c);unknown.add(new Control("TORRE",500,250));unknown.add(new Control("ALLY TURRET",500,250));
        check(new MatchPolicy().decide(unknown,1000)==null,"generic or ally tower must not trigger attack");
        unknown.add(new Control("ENEMY",505,255,30));TargetSafety.sanitize(unknown,1000);
        check(get(unknown,"ENEMY")==null,"ally evidence wins conflict");
        var visible=new ArrayList<>(c);visible.add(new Control("ENEMY TURRET",520,250,30));
        check(TargetSafety.mayAttack(visible,OnlinePolicy.State.from(visible,1000)),"confirmed hostile tower");
        e.completed(choice);c=scene(220,780);state=OnlinePolicy.State.from(c,1000);e.observe(c,state,1600);
        check(e.reward>0 && mem.read("curiosity/cell/2/7").visits()==1,"new cell and progress reward");
        var still=e.plan(c,state,1600);check(still.move().dx()>0&&still.move().dy()<0,"direction commitment");
        e.completed(still);e.observe(c,state,2300);check(e.reward<0,"no movement penalty");
        // Pixel fixtures test color/geometry logic, not gameplay skill.
        int w=230,h=200;int[] pixels=new int[w*h];Arrays.fill(pixels,0xff343c44);
        glyph(pixels,w,50,170,0xff52bbdf);glyph(pixels,w,75,155,0xff52bbdf);
        glyph(pixels,w,180,30,0xffe16b6e);glyph(pixels,w,160,60,0xffe16b6e);
        ring(pixels,w,150,100,0xffff5555);ring(pixels,w,35,180,0xff70e65e);
        var markers=MiniMapVision.scan(pixels,w,h);
        check(get(markers,"MAP_SELF")!=null&&get(markers,"MAP_ENEMY_HERO")!=null&&get(markers,"MAP_ALLY_STRUCTURE")!=null,"pixel map team recognition");
        System.out.println("fixture map markers="+markers.size()+" curiosity="+e.reward);
        if(args.length>0){
            var image=javax.imageio.ImageIO.read(new java.io.File(args[0]));
            int sh=image.getHeight(),sw=image.getWidth(),left=(int)(sh*.055),right=Math.min(sw,(int)(sh*.45)),bottom=(int)(sh*.345);
            var crop=image.getSubimage(left,0,right-left,bottom);int[] data=crop.getRGB(0,0,crop.getWidth(),crop.getHeight(),null,0,crop.getWidth());
            var actual=MiniMapVision.scan(data,crop.getWidth(),crop.getHeight());
            System.out.println("observed screenshot "+actual);
            check(get(actual,"MAP_ENEMY_STRUCTURE")!=null&&get(actual,"MAP_ALLY_STRUCTURE")!=null&&get(actual,"MAP_SELF")!=null,"actual screenshot map");
        }
    }
}
