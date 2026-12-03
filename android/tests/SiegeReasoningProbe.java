package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class SiegeReasoningProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static List<Control> map(int x,int y,boolean tower){
        var f=new ArrayList<Control>(List.of(new Control("PLAYER",450,250,35),new Control("JOYSTICK",150,420),new Control("ATTACK",850,420),
            new Control("HUD/HP_PERCENT",450,250,80),new Control("MAP_SELF",x,y),new Control("MAP_ALLY_CORE",170,830),new Control("MAP_ENEMY_CORE",830,170)));
        if(tower)f.add(new Control("MAP_ENEMY_STRUCTURE",550,450));
        return f;
    }
    public static void main(String[] args)throws Exception{
        var mem=new OnlinePolicyProbe.Memory();var tower=new TowerTactics(mem);var plan=new SiegePlanner(mem);
        var f=map(200,700,true);var s=OnlinePolicy.State.from(f,1000);tower.observe(f,s,1000);plan.observe(f,s,1000);
        var toward=plan.plan(f,s,tower,1000);check(toward!=null&&toward.move().dx()>0&&toward.move().dy()<0,"strategic initial advance");
        check(!TargetSafety.mayAttack(f,s),"minimap tower and core cannot authorize combat");
        var contact=map(200,700,true);
        contact.add(new Control("MAP_ENEMY_HERO",130,690));
        var intercept=plan.plan(contact,s,tower,1150);
        check(intercept!=null&&intercept.move().dx()<-.8,"new nearby rival interrupts cached tower route");
        check(!TargetSafety.mayAttack(contact,s),"map contact only steers");
        check(plan.plan(f,s,tower,1300).move().dx()>0,"lost contact resumes advance");
        var distant=map(200,700,true);
        distant.add(new Control("MAP_ENEMY_HERO",150,200));
        var hunt=plan.plan(distant,s,tower,1400);
        check(hunt!=null&&hunt.move().dy()<-.9&&hunt.move().dx()<0,"distant exposed rival takes priority over tower");
        check(!TargetSafety.mayAttack(distant,s),"distant marker never authorizes attack");
        var close=map(350,550,true);close.add(new Control("MAP_ENEMY_HERO",350,550));
        var cs=OnlinePolicy.State.from(close,1000);var seeker=new SiegePlanner(mem);
        tower.observe(close,cs,2000);seeker.observe(close,cs,2000);
        var search=seeker.plan(close,cs,tower,2000);
        check(search!=null&&seeker.searchingRival()&&Math.hypot(search.move().dx(),search.move().dy())>.9,"search in the vicinity of a coincident enemy marker");
        check(!TargetSafety.mayAttack(close,cs),"no screen attack without enemy");
        var laterSearch=seeker.plan(close,cs,tower,3500);
        check(laterSearch!=null&&search.move().dx()*laterSearch.move().dx()+search.move().dy()*laterSearch.move().dy()<.85,"sweep changes heading when contact stays hidden");
        var hints=map(200,700,true);hints.add(new Control("MAP_ENEMY_HERO_HINT",110,660));
        var hs=OnlinePolicy.State.from(hints,1000);var scout=new SiegePlanner(mem);tower.observe(hints,hs,4000);scout.observe(hints,hs,4000);
        var hintRoute=scout.plan(hints,hs,tower,4000);
        check(hintRoute!=null&&scout.searchingRival()&&hintRoute.move().dx()<-.7,"partial enemy portrait prompts reconnaissance ahead of tower");
        var axis=MapOrientation.infer(f);check(axis!=null&&axis.x()>.6&&axis.y()<-.6,"core-to-core orientation");
        f=map(410,490,true);s=OnlinePolicy.State.from(f,1000);tower.observe(f,s,3000);plan.observe(f,s,3000);
        var wait=plan.plan(f,s,tower,3000);check(wait!=null&&plan.status().contains("oleada"),"waiting still patrols");
        check(!TargetSafety.hostileStructure(new Control("ROCK STRUCTURE",550,250),f,1000),"rock not enemy tower");
        check(!TargetSafety.hostileStructure(new Control("ENEMY WALL",550,250),f,1000),"wall not enemy tower");
        var link=new StructureLink();var near=map(490,450,true);
        near.add(new Control("ENEMY",696,250,30)); // 60 map units east maps to ~246 screen pixels at width 1000
        link.fuse(near,1000,3400);check(get(near,"ENEMY TURRET")==null,"one observation insufficient");
        link.fuse(near,1000,3700);check(get(near,"ENEMY TURRET")!=null,"red bar plus matching map structure");
        var contested=map(490,450,true);contested.add(new Control("MAP_ENEMY_HERO",558,451));contested.add(new Control("ENEMY",696,250,30));
        link.fuse(contested,1000,4000);link.fuse(contested,1000,4300);check(get(contested,"ENEMY TURRET")==null,"hero nearby forbids ambiguous tower labeling");
        var cleared=new SiegePlanner(mem);f=map(620,380,false);s=OnlinePolicy.State.from(f,1000);tower.observe(f,s,5000);cleared.observe(f,s,5000);
        var core=cleared.plan(f,s,tower,5000);check(core!=null&&core.move().dx()>0&&core.move().dy()<0,"attack outer perimeter of final core when towers gone");
        // Construct a grid where the obvious straight route is obstructed. Planner must return a nonzero alternative.
        f=map(200,700,true);for(int y=0;y<18;y++)for(int x=0;x<18;x++)f.add(new Control("MAP_TERRAIN",(x*1000+500)/18,(y*1000+500)/18,x==4&&y>=8&&y<=13?100:0));
        s=OnlinePolicy.State.from(f,1000);tower.observe(f,s,7000);var routed=new SiegePlanner(mem);routed.observe(f,s,7000);var path=routed.plan(f,s,tower,7000);
        check(path!=null&&Math.abs(path.move().dy())>.7&&Math.abs(path.move().dx())<.8,"avoid expensive wall with grid path");
        // A persistent area remains hazardous even after one step, and after one missing frame.
        var hero=new DyrrothTactics(mem);var dodge=new DodgeTactics(mem);
        f=EvasionProbe.frame(90,true,0);f.add(new Control("THREAT/AREA",450,300,90));s=OnlinePolicy.State.from(f,1000);
        hero.observe(f,s,9000,true);tower.observe(f,s,9000);dodge.observe(f,s,9000);dodge.observe(f,s,9300);
        var e=dodge.choose(f,s,9300,hero,tower);check(e!=null&&e.move().duration()>=300,"sustained joystick dodge");dodge.completed(e,9600);
        f=EvasionProbe.frame(86,true,0);f.add(new Control("THREAT/AREA",444,300,90));s=OnlinePolicy.State.from(f,1000);dodge.observe(f,s,9700);
        check(dodge.urgent()&&dodge.choose(f,s,9700,hero,tower)!=null,"damage and present threat require another escape action");
        f.removeIf(c->c.label().equals("THREAT/AREA"));dodge.observe(f,s,10000);
        check(dodge.urgent(),"one missing frame not all-clear");dodge.observe(f,s,10300);check(!dodge.urgent(),"two clear observations stop escape");
        if(args.length>0){
            var img=javax.imageio.ImageIO.read(new java.io.File(args[0]));
            int w=img.getWidth(),h=img.getHeight();
            var markers=MiniMapVision.scan(img.getRGB(0,0,w,h,null,0,w),w,h);
            Control red=get(markers,"MAP_ENEMY_CORE"),blue=get(markers,"MAP_ALLY_CORE");
            check(red!=null&&red.x()>750&&red.y()<200&&blue!=null&&blue.x()<250&&blue.y()>750,"actual screenshot both cores");
            check(get(markers,"MAP_SELF")!=null&&markers.stream().filter(c->c.label().equals("MAP_TERRAIN")).count()>200,"actual map self and terrain grid");
            System.out.println("Actual map: red core "+red+" blue core "+blue+" self "+get(markers,"MAP_SELF"));
        }
        System.out.println("Core and lane planning, obstacle semantics, grid routing, minion staging and sustained evasion OK");
    }
}
