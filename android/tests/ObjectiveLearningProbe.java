package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

final class ObjectiveLearningProbe {
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static List<Control> frame(int x,int y,boolean self,boolean towers){
        var f=new ArrayList<Control>(List.of(new Control("JOYSTICK",150,420),new Control("ATTACK",850,420),
            new Control("PLAYER",450,250,48),new Control("HUD/HP_PERCENT",450,250,100),
            new Control("MAP_ALLY_CORE",130,870),new Control("MAP_ENEMY_CORE",870,130),
            new Control("MAP_ALLY_STRUCTURE",330,670)));
        if(self)f.add(new Control("MAP_SELF",x,y));
        if(towers){f.add(new Control("MAP_ENEMY_STRUCTURE",600,400));f.add(new Control("MAP_ENEMY_STRUCTURE",760,240));
            f.add(new Control("MAP_ENEMY_STRUCTURE",130,300));f.add(new Control("MAP_ENEMY_STRUCTURE",700,870));}
        return f;
    }
    static OnlinePolicy.Choice choose(SiegePlanner p,TowerTactics t,List<Control> f,long now){
        var s=OnlinePolicy.State.from(f,1000);t.observe(f,s,now);p.observe(f,s,now);return p.plan(f,s,t,now);
    }
    public static void main(String[] args)throws Exception{
        var mem=new OnlinePolicyProbe.Memory();var p=new SiegePlanner(mem);var t=new TowerTactics(mem);
        var f=frame(80,940,true,true);var s=OnlinePolicy.State.from(f,1000);
        var a=choose(p,t,f,1000);
        check(a!=null&&a.move().dx()>.55&&a.move().dy()<-.55&&p.status().contains("central"),"central opening toward red towers, not screen edge");
        check(p.knownTowers()==4,"multiple distinct towers retained");
        var fixed=new OnlinePolicy.Choice(new Move("Acercarse al objetivo",get(f,"JOYSTICK"),-1,0,320),"fixed",s);
        check(SiegePlanner.supersedes(fixed),"generic fixed movement cannot shadow siege");
        check(!SiegePlanner.supersedes(new OnlinePolicy.Choice(new Move("Regresar a base",get(f,"JOYSTICK"),0,0,80),"fixed",s)),"recall preserved");
        p.completed(a,1100);f=frame(125,895,true,true);a=choose(p,t,f,1450);
        check(mem.read("siege/v3/lane/1").value()>0&&mem.read("siege/v3/lane/1").visits()==1,"confirmed advance reinforces route");
        // Actual observed immobility penalizes the blocked lane and triggers selection of an alternative.
        for(int i=0;i<3;i++){p.completed(a,1600+i*600);a=choose(p,t,f,1800+i*600);check(a!=null,"replan never freezes on an obstruction");}
        check(mem.read("siege/v3/lane/1").visits()==4,"observed failures learned");
        check(Math.abs(a.move().dx()+a.move().dy())>.20,"stalls select a different known lane");
        // Missing self marker should not stop a new match, but blind gestures never create rewards.
        var unknown=new SiegePlanner(mem);var lost=frame(0,0,false,true);
        var blind=choose(unknown,t,lost,5000);check(blind!=null&&blind.move().dx()>.6&&blind.move().dy()<-.6,"orientation recovery without green ring");
        int before=mem.read("siege/v3/lane/1").visits();unknown.completed(blind,5100);
        choose(unknown,t,lost,5600);check(mem.read("siege/v3/lane/1").visits()==before,"no synthetic training from missing position");
        // Occluded markers retain context briefly; the core is reached after towers disappear from readable frames.
        var finalP=new SiegePlanner(new OnlinePolicyProbe.Memory());var all=frame(510,490,true,true);choose(finalP,t,all,1000);
        var clear=frame(510,490,true,false);choose(finalP,t,clear,1500);check(finalP.knownTowers()==4,"brief occlusion not destruction");
        var aCore=choose(finalP,t,clear,6500);check(finalP.knownTowers()==0&&aCore!=null&&aCore.move().dx()>0&&aCore.move().dy()<0,"progress to actual enemy core once prior towers unobserved");
        check(!TargetSafety.mayAttack(clear,OnlinePolicy.State.from(clear,1000)),"no attacks just because a map icon exists");
        if(args.length>0){
            var im=javax.imageio.ImageIO.read(new java.io.File(args[0]));int w=im.getWidth(),h=im.getHeight();
            var markers=new ArrayList<>(MiniMapVision.scan(im.getRGB(0,0,w,h,null,0,w),w,h));
            check(get(markers,"MAP_SELF")!=null&&get(markers,"MAP_ENEMY_CORE")!=null,"user image self and red core");
            markers.addAll(List.of(new Control("PLAYER",450,250,48),new Control("JOYSTICK",150,420),new Control("ATTACK",850,420),new Control("HUD/HP_PERCENT",450,250,100)));
            var actual=new SiegePlanner(new OnlinePolicyProbe.Memory());var actualAction=choose(actual,new TowerTactics(new OnlinePolicyProbe.Memory()),markers,1000);
            check(actualAction!=null&&actualAction.move().dx()>0&&actualAction.move().dy()<0,"actual image produces inward central advance");
            System.out.println("User map: "+actual.knownTowers()+" tower candidates, "+actual.status()+" direction="+actualAction.move().dx()+","+actualAction.move().dy());
        }
        System.out.println("Adaptive objective inventory, central prior, fallback, empirical learning and core progression verified");
    }
}
