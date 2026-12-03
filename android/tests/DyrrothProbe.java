package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class DyrrothProbe {
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    static List<Control> frame(int distance,int enemyHp,int rage,int ready,int sig){
        var c=new ArrayList<Control>(List.of(new Control("PLAYER",450,250,48),new Control("ENEMY",450+distance,250,enemyHp),new Control("ATTACK",840,410),new Control("JOYSTICK",180,400),new Control("HUD/HP_PERCENT",450,250,80),new Control("HUD/RAGE_PERCENT",450,250,rage)));
        for(int i=1;i<=3;i++){
            c.add(new Control("HUD/DYRROTH_SLOT/"+i,700+i*45,470-i*55,(ready&(1<<i))!=0?100:28));
            c.add(new Control("HUD/DYRROTH_SIG/"+i,700+i*45,470-i*55,i==2?sig:7));
            if((ready&(1<<i))!=0)c.add(new Control("HUD/DYRROTH_READY/"+i,700+i*45,470-i*55,100));
        }return c;
    }
    static OnlinePolicy.Choice choose(DyrrothTactics d,CombatTactics g,CombatNetwork n,List<Control> c,long now){
        var s=OnlinePolicy.State.from(c,1000).tracked(1);g.track(c,1000,now);g.timing.observe(c,s,now);d.observe(c,s,now,true);return d.choose(null,c,s,now,g,n);
    }
    public static void main(String[] args)throws Exception{
        var memory=new OnlinePolicyProbe.Memory();var d=new DyrrothTactics(memory);var g=new CombatTactics(memory);var n=new CombatNetwork();
        var a=choose(d,g,n,frame(140,40,80,14,7),1000);check(a!=null&&a.arm().equals("skill2"),"empowered initiation");d.completed(a,1050);
        var b=choose(d,g,n,frame(62,38,25,14,112),1450);check(b!=null&&b.arm().equals("skill2b"),"observed second cast");d.completed(b,1500);
        var c=choose(d,g,n,frame(60,25,50,10,20),1950);check(c!=null&&c.arm().equals("skill1"),"reduced defense window; no second recast");d.completed(c,2000);
        var e=choose(d,g,n,frame(55,12,40,8,20),2450);check(e!=null&&e.arm().equals("skill3"),"finisher predicted");d.completed(e,2500);
        check(d.casting(2700)&&choose(d,g,n,frame(55,10,40,8,20),2700)==null,"ultimate windup preserved");
        check(choose(d,g,n,frame(55,10,40,0,20),3300).arm().equals("attack"),"attack while skills cooling");
        var altered=new DyrrothTactics(memory);
        var alternative=choose(altered,g,n,frame(120,40,10,2,7),9000);
        check(alternative!=null&&alternative.arm().equals("skill1"),"adapt rather than force S2 sequence when S2 unavailable");
        var uncertain=new DyrrothTactics(memory);
        var opening=choose(uncertain,g,n,frame(130,40,70,14,7),11000);
        check(opening!=null&&opening.arm().equals("skill2"),"start new encounter");
        uncertain.completed(opening,11050);
        var unchanged=choose(uncertain,g,n,frame(130,40,70,14,7),11450);
        check(unchanged==null||!unchanged.arm().equals("skill2b"),"never infer a second cast solely from gesture");
        var other=new DyrrothTactics(memory);
        var only=frame(80,40,0,2,7);only.add(new Control("TEXT/3",745,415));
        var blocked=choose(other,g,n,only,10000);check(blocked==null||!blocked.arm().equals("skill1"),"OCR cooldown veto");
        check(memory.read("hero/dyrroth/2/high/3/0/start/skill2/dash").visits()>0,"actual observation persistent learning");
        var waste=new DyrrothTactics(memory);
        var strike=choose(waste,g,n,frame(100,40,20,2,7),20000);
        check(strike!=null&&strike.arm().equals("skill1"),"first strike allowed");
        waste.completed(strike,20050);
        choose(waste,g,n,frame(100,40,20,2,7),20850);
        var retry=choose(waste,g,n,frame(100,40,20,2,7),22500);
        check(retry==null||!retry.arm().equals("skill1"),"unconfirmed cast cannot be spammed");
        check(memory.read("hero/dyrroth/1/low/3/0/start/skill1/lead0.08").value()<0
            ||memory.read("hero/dyrroth/1/low/3/0/start/skill1/lead0.22").value()<0,"observed miss penalized");
        var distant=choose(new DyrrothTactics(memory),g,n,frame(200,40,80,14,7),30000);
        check(distant==null||!TargetSafety.skill(distant),"no skills outside range");
        var empty=frame(100,40,80,14,7);empty.removeIf(x->x.label().equals("ENEMY"));
        var blank=OnlinePolicy.State.from(empty,1000);
        waste.observe(empty,blank,31000,true);
        var unsafe=new OnlinePolicy.Choice(new Move("Habilidad genérica",new Control("SKILL 1",745,415),0,0,90),"skill1",blank);
        check(waste.choose(unsafe,empty,blank,31000,g,n)==null,"generic fallback does not cast without target");
        check(memory.read("hero/dyrroth/style/2/start/skill2").visits()>0,"observed initiation trains cross-encounter transition");
        check(memory.read("hero/dyrroth/style/0/skill2/skill2b").visits()>0,"confirmed follow-up trains combo transition");
        var flowing=new DyrrothTactics(memory);
        var poke=choose(flowing,g,n,frame(100,40,10,2,7),40000);
        check(poke!=null&&poke.arm().equals("skill1"),"demonstration-style ranged poke");
        flowing.completed(poke,40050);
        var verifying=frame(100,40,10,0,7);
        var verifyingState=OnlinePolicy.State.from(verifying,1000).tracked(1);
        var strafe=flowing.verificationMovement(verifying,verifyingState,40100);
        check(strafe!=null&&Math.abs(strafe.move().dy())>.9,"strafe while confirming, not stand still");
        flowing.completed(strafe,40110);
        choose(flowing,g,n,frame(99,32,10,0,7),40320);
        check(!flowing.waiting(40320),"early follow-up once hit observed");
        check(memory.read("hero/dyrroth/style/1/start/skill1").visits()>0,"movement never overwrites pending skill outcome");
        var nextStrafe=flowing.verificationMovement(verifying,verifyingState,40400);
        check(nextStrafe!=null&&nextStrafe.move().dy()*strafe.move().dy()>.9,"coherent heading across observations");
        // Red secondary resource is explicitly read, not an enemy.
        var bars=BattleRegressionProbe.scene(58,false);check(get(bars,"HUD/RAGE_PERCENT")!=null&&get(bars,"ENEMY")==null,"rage bar semantics");
        System.out.println("Dyrroth: adaptive S2 double cast, defense window, S1, predictive S3, windup, cooldown, attack and persistent outcome OK");
        if(args.length>0){
            var img=javax.imageio.ImageIO.read(new java.io.File(args[0]));
            var scaled=new java.awt.image.BufferedImage(768,346,java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics=scaled.createGraphics();graphics.drawImage(img,0,0,768,346,null);graphics.dispose();
            var px=scaled.getRGB(0,0,768,346,null,0,768);var slots=DyrrothVision.scan(px,768,346,1536,692);
            System.out.println("Actual screenshot slots "+slots);
            check(get(slots,"HUD/DYRROTH_SLOT/1")!=null&&get(slots,"HUD/DYRROTH_SLOT/2")!=null&&get(slots,"HUD/DYRROTH_SLOT/3")!=null,"three observed skill discs");
            check(get(slots,"HUD/DYRROTH_READY/1")==null&&get(slots,"HUD/DYRROTH_READY/2")==null&&get(slots,"HUD/DYRROTH_READY/3")==null,"dim unavailable skills");
            var battle=BattleVision.scan(px,768,346,1536,692);
            System.out.println("Actual screenshot battle "+battle);
            var rage=get(battle,"HUD/RAGE_PERCENT");
            check(rage!=null&&rage.barWidth()>70,"segmented rage detected accurately enough for empowered threshold");
            var self=get(battle,"PLAYER");
            check(battle.stream().noneMatch(x->x.label().equals("ENEMY")&&Math.abs(x.x()-self.x())<80&&Math.abs(x.y()-self.y())<20),"rage never tagged as enemy");
        }
    }
}
