package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class MapUpgradeProbe {
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    static void plus(int[] p,int w,int x,int y,int r){
        for(int yy=y-r;yy<=y+r;yy++)for(int xx=x-r;xx<=x+r;xx++){
            double d=Math.hypot(xx-x,yy-y);if(d>r)continue;
            boolean cross=(Math.abs(xx-x)<=r*.11&&Math.abs(yy-y)<=r*.4)||(Math.abs(yy-y)<=r*.11&&Math.abs(xx-x)<=r*.4);
            p[yy*w+xx]=cross||d>r*.75?0xfffff4b5:0xffdcad60;
        }
    }
    static List<Control> map(boolean reverse){
        var c=new ArrayList<Control>(List.of(new Control("JOYSTICK",100,400),new Control("ATTACK",900,400),new Control("PLAYER",480,250,36),new Control("MAP_SELF",reverse?920:80,reverse?90:910)));
        int[] x={150,280,720,850},y={850,720,280,150};
        for(int i=0;i<4;i++)c.add(new Control((i<2)^reverse?"MAP_ALLY_STRUCTURE":"MAP_ENEMY_STRUCTURE",x[i],y[i]));return c;
    }
    public static void main(String[] args){
        // Reconstructed, non-identifying minimap coordinates from the stationary spawn regression.
        var spawn=new ArrayList<Control>(List.of(new Control("MAP_SELF",117,899),new Control("MAP_ALLY_CORE",187,831),new Control("MAP_ENEMY_CORE",823,105)));
        check(MiniMapVision.safeSpawn(spawn),"verified allied base supports fast vision");
        spawn.add(new Control("MAP_ENEMY_HERO",200,800));
        check(!MiniMapVision.safeSpawn(spawn),"nearby hostile vetoes fast vision");
        spawn.remove(3);spawn.remove(0);
        check(!MiniMapVision.safeSpawn(spawn),"missing self vetoes fast vision");
        spawn.add(new Control("MAP_SELF",500,500));
        check(!MiniMapVision.safeSpawn(spawn),"midfield vetoes fast vision");
        var mem=new OnlinePolicyProbe.Memory();
        var c=map(false);var a=MapOrientation.infer(c);check(a!=null&&a.x()>.6&&a.y()<-.6,"orientation from teams");
        var rev=MapOrientation.infer(map(true));check(rev!=null&&rev.x()<-.6&&rev.y()>.6,"reversed orientation");
        var ex=new CuriousExplorer(mem,new SessionMemory());var s=OnlinePolicy.State.from(c,1000);ex.observe(c,s,1000);
        var plan=ex.plan(c,s,1000,true);check(plan!=null&&plan.move().dx()>.5&&plan.move().dy()<-.5&&plan.arm().equals("hunt"),"startup base exit toward rival");
        var nav=new Navigation(mem);nav.steer(plan,c,s);nav.completed(plan.move());
        nav.steer(plan,c,s);check(mem.read(MapOrientation.terrainKey(get(c,"MAP_SELF"),MapOrientation.heading(plan.move().dx(),plan.move().dy()))).value()<0,"blocked direction learned");
        // Pixel evidence: traversable green corridor to the left, wall to the right.
        int tw=384,th=174;int[] ground=new int[tw*th];Arrays.fill(ground,0xff171719);
        for(int yy=68;yy<113;yy++)for(int xx=0;xx<205;xx++)ground[yy*tw+xx]=0xff558844;
        var local=new ArrayList<>(List.of(new Control("PLAYER",500,250,30),new Control("JOYSTICK",100,400),
            new Control("ATTACK",900,400),new Control("HUD/HP_PERCENT",500,250,85)));
        local.addAll(Navigation.terrain(ground,tw,th,192,90));
        check(get(local,"PATH/0").barWidth()<-18&&get(local,"PATH/8").barWidth()>5,"pixel wall versus traversable corridor");
        var localState=OnlinePolicy.State.from(local,1000);
        var localNav=new Navigation(mem);
        var recovery=localNav.localRecovery(local,localState,null);
        check(recovery!=null&&recovery.move().dx()<-.5,"local navigation without map");
        var lobby=new LobbyPolicy(LobbyPolicy.Mode.MANUAL,false);
        check(lobby.useBattleVision(local),"confirmed local terrain skips slow lobby OCR without minimap");
        local.add(new Control("HUD/MODE_SELECTOR",500,250));check(!lobby.useBattleVision(local),"real selector still uses menu OCR");
        local.removeIf(x->x.label().equals("HUD/MODE_SELECTOR"));
        local.removeIf(x->x.label().startsWith("PATH/"));
        for(int i=0;i<16;i++)local.add(new Control("PATH/"+i,(int)(Math.cos(i*Math.PI/8)*1000),(int)(Math.sin(i*Math.PI/8)*1000),-80));
        check(localNav.localRecovery(local,localState,null)==null,"do not walk through only blocked paths");
        check(localNav.steer(recovery,local,localState)==null,"reject movement into all observed walls");
        var tracker=new MapTracker();tracker.stabilize(c,1000);
        var jump=map(true);tracker.stabilize(jump,1500);check(get(jump,"MAP_SELF")==null&&get(jump,"MAP_SELF_HINT")!=null,"reject isolated map jump");
        var jump2=map(true);tracker.stabilize(jump2,2000);check(get(jump2,"MAP_SELF")!=null,"confirmed relocation accepted");
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff647957);plus(p,w,550,206,14);plus(p,w,516,270,14);
        var buttons=UpgradeVision.scan(p,w,h,1536,692);
        check(buttons.size()==2&&get(buttons,"UPGRADE/1")!=null&&get(buttons,"UPGRADE/2")!=null,"two golden plus controls");
        c.addAll(buttons);var u=new SkillUpgrade(mem);u.observe(c,s,3000);check(u.choose(c,s,3000,false)==null,"two frames required");
        u.observe(c,s,3400);check(u.choose(c,s,3400,true)==null,"no upgrades during immediate danger");
        var upgrade=u.choose(c,s,3400,false);check(upgrade!=null&&upgrade.arm().equals("upgrade")&&!TargetSafety.offensive(upgrade),"upgrade separate from attack");
        u.completed(upgrade,3450);c.remove(upgrade.move().control());u.observe(c,s,3800);u.observe(c,s,4200);
        check(u.confirmed()==1&&mem.read("upgrade/confirmed/"+upgrade.move().control().label()).visits()==1,"disappearance confirmation persistent");
        System.out.println("Map direction and reversal, obstruction learning, temporal tracking, upgrade detection and confirmation OK");
    }
}
