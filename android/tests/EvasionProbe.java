package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class EvasionProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static List<Control> frame(int hp,boolean enemy,int ready){
        var c=DyrrothProbe.frame(110,40,80,ready,7);
        c.removeIf(x->x.label().equals("HUD/HP_PERCENT")||!enemy&&x.label().equals("ENEMY"));
        c.add(new Control("HUD/HP_PERCENT",450,250,hp));
        c.add(new Control("THREAT/ORIGIN",450,300));
        return c;
    }
    static OnlinePolicy.Choice skill(OnlinePolicy.State s,int n){return new OnlinePolicy.Choice(new Move("Skill",new Control("SKILL "+n,700+n*45,470-n*55),1,0,180),"skill"+n,s);}
    public static void main(String[] args){
        var mem=new OnlinePolicyProbe.Memory();var gate=new ActionGate();var hero=new DyrrothTactics(mem);var tower=new TowerTactics(mem);var dodge=new DodgeTactics(mem);
        var f=frame(90,false,14);var s=OnlinePolicy.State.from(f,1000);
        gate.observe(f,s,1000);hero.observe(f,s,1000,true);
        for(int i=1;i<=3;i++)check(!gate.permit(skill(s,i),f,s,1000,true,false),"no enemy: no offensive S"+i);
        var mistaken=new OnlinePolicy.Choice(new Move("Ataque",new Control("ATTACK",745,415),0,0,80),"attack",s);
        check(!gate.permit(mistaken,f,s,1000,true,false),"attack touch overlapping skill rejected");
        var falsePlus=new OnlinePolicy.Choice(new Move("Mejora",new Control("UPGRADE/1",745,415),0,0,75),"upgrade",s);
        check(!gate.permit(falsePlus,f,s,1000,true,false),"upgrade overlapping skill rejected");
        f=frame(90,true,14);s=OnlinePolicy.State.from(f,1000);gate.observe(f,s,1200);
        check(!gate.permit(skill(s,1),f,s,1200,true,false),"single hostile observation insufficient");
        gate.observe(f,s,1400);check(gate.permit(skill(s,1),f,s,1400,true,false),"confirmed hostile and ready skill permitted");
        var lost=frame(90,false,14);var empty=OnlinePolicy.State.from(lost,1000);gate.observe(lost,empty,1600);
        check(!gate.permit(skill(empty,1),lost,empty,1600,true,false),"lost target cancels authorization");
        // No enemy needed to evade a genuinely approaching tracked red effect.
        f=frame(90,false,0);f.add(new Control("THREAT/PROJECTILE",540,300,8));s=OnlinePolicy.State.from(f,1000);
        hero.observe(f,s,2000,true);tower.observe(f,s,2000);dodge.observe(f,s,2000);
        check(!dodge.urgent(),"unconfirmed single particle");
        f=frame(90,false,0);f.add(new Control("THREAT/PROJECTILE",505,300,8));s=OnlinePolicy.State.from(f,1000);dodge.observe(f,s,2200);
        check(dodge.urgent(),"approaching projectile predicted");
        var evade=dodge.choose(f,s,2200,hero,tower);
        check(evade!=null&&evade.arm().startsWith("dodge/")&&Math.abs(evade.move().dy())>.8,"cross trajectory with joystick");
        dodge.completed(evade,2250);
        f=frame(90,false,0);s=OnlinePolicy.State.from(f,1000);dodge.observe(f,s,3000);
        check(mem.read("dodge/projectile/walk").visits()==1,"outcome learned from subsequent HP");
        check(!dodge.urgent(),"stop evading after threat disappears");
        // S2 only when the emergency planner explicitly authorized it.
        f=frame(85,true,4);f.add(new Control("THREAT/AREA",450,300,90));s=OnlinePolicy.State.from(f,1000);
        hero.observe(f,s,4000,true);dodge.observe(f,s,4000);tower.observe(f,s,4000);
        f=frame(85,true,4);f.add(new Control("THREAT/AREA",450,300,90));s=OnlinePolicy.State.from(f,1000);
        hero.observe(f,s,4200,true);dodge.observe(f,s,4200);tower.observe(f,s,4200);
        var dash=dodge.choose(f,s,4200,hero,tower);
        check(dash!=null&&dash.arm().equals("skill2dodge"),"urgent area escape with S2");
        check(gate.permit(dash,f,s,4200,true,true),"emergency dash authorized");
        check(!gate.permit(dash,f,s,4200,true,false),"no unauthorized dash");
        hero.completed(dash,4250);
        check(!hero.mobilityReady(4300),"shared dash cooldown");
        // Travel is a distinct authorization: no enemies, confirmed open terrain, distant map hazards, and multiple completed steps.
        var traveler=new DyrrothTactics(mem);var route=new ActionGate();
        f=frame(90,false,4);f.add(new Control("MAP_SELF",200,700));f.add(new Control("MAP_ENEMY_STRUCTURE",800,100));
        f.add(new Control("PATH/0",1000,0,40));s=OnlinePolicy.State.from(f,1000);traveler.observe(f,s,7000,true);tower.observe(f,s,7000);
        var walk=new OnlinePolicy.Choice(new Move("Avanzar",get(f,"JOYSTICK"),1,0,510),"hunt",s);
        check(route.travel(walk,f,s,7000,traveler,tower,false)==null,"no immediate travel dash");
        for(int i=0;i<3;i++)route.completed(walk,7050+i*100);
        var move=route.travel(walk,f,s,7500,traveler,tower,false);
        check(move!=null&&move.arm().equals("skill2travel")&&route.permit(move,f,s,7500,true,true),"safe travel dash only");
        f.add(new Control("MAP_ENEMY_HERO",300,700));
        check(route.travel(walk,f,s,7700,traveler,tower,false)==null,"reserve dash near enemy on minimap");
        var motor=new MotorIntent();motor.command(1,0,510,false);var fast=motor.reactive(0,-1,180);
        check(fast.x()==0&&fast.y()==-1&&fast.durationMs()==180,"no smoothing or long hold during dodge");
        // Pixel geometry tests: a ring is a proposal, and a health bar is excluded.
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff688b58);
        for(int y=150;y<225;y++)for(int x=335;x<410;x++){double d=Math.hypot(x-372,y-188);if(d>=29&&d<=32)p[y*w+x]=0xffe74b32;}
        var player=new Control("PLAYER",744,302,32);
        var hints=ThreatVision.scan(p,w,h,1536,692,player,List.of(player));
        check(get(hints,"THREAT/AREA")!=null,"red ring geometry");
        System.out.println("Evasion: target gate, skill coordinates, tracked intercept, lateral joystick, evasive dash, cooldown and feedback OK");
    }
}
