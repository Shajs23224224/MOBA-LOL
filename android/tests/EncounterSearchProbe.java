package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class EncounterSearchProbe {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static List<Control> frame(int x,int y){
        return new ArrayList<>(List.of(new Control("PLAYER",450,250,35),new Control("JOYSTICK",100,430),
            new Control("ATTACK",850,430),new Control("HUD/HP_PERCENT",450,250,90),new Control("MAP_SELF",x,y),
            new Control("MAP_ALLY_CORE",170,830),new Control("MAP_ENEMY_CORE",830,170)));
    }
    static OnlinePolicy.State state(List<Control> c){return OnlinePolicy.State.from(c,1000);}
    public static void main(String[] args){
        var mem=new OnlinePolicyProbe.Memory();
        var search=new EncounterSearch(mem);
        var c=frame(350,650);var axis=MapOrientation.infer(c);
        search.observe(c,state(c),1000);
        check(!search.urgent(4999)&&search.urgent(5000),"bounded no-contact timer");
        var target=new Control("MAP_RECON",650,450);
        // A history of actual encounters in a different match is a useful prior.
        mem.update(EncounterSearch.key(target),new OnlinePolicy.Estimate(20,.95f));
        var first=search.choose(c,get(c,"MAP_SELF"),axis,List.of(),5000);
        check(first!=null&&EncounterSearch.cell(first)==EncounterSearch.cell(target),"historical hotspot preferred");
        check(search.choose(c,get(c,"MAP_SELF"),axis,List.of(),5300).equals(first),"commit to search waypoint");
        var alternative=search.choose(c,get(c,"MAP_SELF"),axis,List.of(),8000);
        check(alternative!=null&&EncounterSearch.cell(alternative)!=EncounterSearch.cell(first),"stalled waypoint replaced");
        var protectedGoal=search.choose(c,get(c,"MAP_SELF"),axis,List.of(alternative),8100);
        check(protectedGoal!=null&&Math.hypot(protectedGoal.x()-alternative.x(),protectedGoal.y()-alternative.y())>=135,"avoid hostile tower sector");
        var marker=frame(450,550);marker.add(new Control("MAP_ENEMY_HERO",450,550));
        search.observe(marker,state(marker),8500);
        check(mem.read(EncounterSearch.key(get(marker,"MAP_SELF"))).visits()==0,"map marker alone cannot train contact");
        marker.add(new Control("ENEMY HERO",550,250,34));
        search.observe(marker,state(marker),8800);
        check(!search.urgent(8800)&&mem.read(EncounterSearch.key(get(marker,"MAP_SELF"))).value()>0,"verified visual contact learns sector");
        search.observe(marker,state(marker),9000);
        check(mem.read(EncounterSearch.key(get(marker,"MAP_SELF"))).visits()==1,"same encounter not overcounted");
        search.observe(List.of(),state(List.of()),10000);
        check(!search.urgent(20000),"outside match resets timer");
        var planner=new SiegePlanner(mem);var tower=new TowerTactics(mem);
        c=frame(350,650);c.add(new Control("MAP_ENEMY_STRUCTURE",550,450));
        planner.observe(c,state(c),1000);tower.observe(c,state(c),1000);
        check(planner.plan(c,state(c),tower,1000)!=null,"normal initial route");
        planner.observe(c,state(c),5200);tower.observe(c,state(c),5200);
        var choice=planner.plan(c,state(c),tower,5200);
        check(choice!=null&&planner.searchingRival()&&planner.status().contains("sector"),"timeout interrupts tower-only route");
        c.add(new Control("MAP_ENEMY_HERO",230,550));
        planner.observe(c,state(c),5500);tower.observe(c,state(c),5500);
        choice=planner.plan(c,state(c),tower,5500);
        check(choice!=null&&planner.status().contains("minimapa"),"fresh rival marker interrupts learned patrol");
        check(!TargetSafety.mayAttack(c,state(c)),"recon does not authorize blind attack");
        System.out.println("Encounter learning, no-contact timer, search retarget and safety OK");
    }
}
