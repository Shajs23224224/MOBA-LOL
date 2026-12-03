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
        var realRoute=new CuriousExplorer(mem,new SessionMemory());
        realRoute.observe(c,state,3000);
        var route=new OnlinePolicy.Choice(new Move("Intercepción",get(c,"JOYSTICK"),1,0,480),"siege/route",state);
        realRoute.completed(route);
        var advanced=scene(330,680);advanced.add(new Control("ENEMY",560,250,32));
        realRoute.observe(advanced,OnlinePolicy.State.from(advanced,1000),3500);
        check(realRoute.reward>0&&mem.read("encounter/curiosity/cell/3/6").visits()>0,"actual siege hunt feeds curiosity and discovered contact reward");
        // Pixel fixtures test color/geometry logic, not gameplay skill.
        int w=230,h=200;int[] pixels=new int[w*h];Arrays.fill(pixels,0xff343c44);
        glyph(pixels,w,50,170,0xff52bbdf);glyph(pixels,w,75,155,0xff52bbdf);
        glyph(pixels,w,180,30,0xffe16b6e);glyph(pixels,w,160,60,0xffe16b6e);
        ring(pixels,w,150,100,0xffff5555);ring(pixels,w,35,180,0xff70e65e);
        var markers=MiniMapVision.scan(pixels,w,h);
        check(get(markers,"MAP_SELF")!=null&&get(markers,"MAP_ENEMY_HERO")!=null&&get(markers,"MAP_ALLY_STRUCTURE")!=null,"pixel map team recognition");
        // Shift the map left of the original fixed crop. The reader should
        // recover its own position using an alternative viewport.
        int screenH=580,roiW=290,roiH=237;int[] roi=new int[roiW*roiH];Arrays.fill(roi,0xff27272b);
        int[] offset=pixels.clone();for(int yy=168;yy<=192;yy++)for(int xx=23;xx<=47;xx++)offset[yy*w+xx]=0xff343c44;
        ring(offset,w,18,180,0xff70e65e);
        for(int yy=0;yy<h;yy++)System.arraycopy(offset,yy*w,roi,yy*roiW+8,w);
        var reader=new MiniMapVision.HudReader();List<Control> shifted=List.of();
        for(int i=0;i<5;i++)shifted=reader.read(roi,roiW,roiH,screenH);
        check(get(shifted,"MAP_SELF")!=null&&get(shifted,"MAP_ENEMY_STRUCTURE")!=null&&get(shifted,"HUD/MAP_LAYOUT").barWidth()!=0,"shifted HUD position recovered");
        // With no minimap position, the explorer re-evaluates newly blocked terrain instead of committing blindly.
        var blind=new ArrayList<>(List.of(new Control("PLAYER",480,250,30),new Control("JOYSTICK",100,450),
            new Control("ATTACK",900,440),new Control("PATH/0",1000,0,45),new Control("PATH/8",-1000,0,-50)));
        var localExplorer=new CuriousExplorer(mem,new SessionMemory());var blindState=OnlinePolicy.State.from(blind,1000);
        var first=localExplorer.plan(blind,blindState,1000);
        check(first!=null&&first.move().dx()>.8,"local corridor used without map");
        blind.set(3,new Control("PATH/0",1000,0,-55));blind.set(4,new Control("PATH/8",-1000,0,40));
        var turn=localExplorer.plan(blind,blindState,1300);
        check(turn!=null&&turn.move().dx()<-.8,"closed corridor immediately replanned");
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
