package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class BattleRegressionProbe {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void rect(int[] p,int w,int l,int t,int r,int b,int color){for(int y=t;y<=b;y++)for(int x=l;x<=r;x++)p[y*w+x]=color;}
    static List<Control> scene(int filled,boolean enemy){
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff688b58);
        rect(p,w,354,127,418,135,0xff202020);rect(p,w,355,129,354+filled,133,0xff70e020);
        rect(p,w,355,137,416,139,0xffd02828); // secondary resource below the player
        rect(p,w,542,45,565,49,0xff171717);rect(p,w,543,46,564,48,0xff2298da); // blue friendly
        if(enemy){rect(p,w,640,36,670,41,0xff181818);rect(p,w,641,37,669,40,0xffe93636);}
        var c=BattleVision.scan(p,w,h,1536,692);
        c.add(new Control("JOYSTICK",300,540));c.add(new Control("ATTACK",1300,565));
        c.add(new Control("RECALL",780,630));return c;
    }
    public static void main(String[] args){
        var c=scene(58,false);
        check(get(c,"HUD/HP_PERCENT")!=null&&get(c,"HUD/HP_PERCENT").barWidth()>80,"healthy player");
        check(get(c,"ENEMY")==null,"red resource is not hostile");
        var mem=new OnlinePolicyProbe.Memory();var t=new CombatTactics(mem);
        t.track(c,1536,1000);t.track(c,1536,1700);check(!t.retreat(1700),"healthy not recall");
        var e=scene(58,true);check(get(e,"ENEMY")!=null,"upper right enemy recognized");
        var s=OnlinePolicy.State.from(e,1536);t.track(e,1536,2400);
        var choice=t.engage(null,e,s,2400);check(choice!=null&&choice.move().dx()>0,"pursue distant hostiles");
        var close=new ArrayList<>(c);close.add(new Control("ENEMY",830,290,18));var sc=OnlinePolicy.State.from(close,1536);t.track(close,1536,3000);
        var uncertain=new ArrayList<>(c);
        var player=get(c,"PLAYER");
        uncertain.add(new Control("ENEMY",player.x()+205,player.y(),20));
        var middle=OnlinePolicy.State.from(uncertain,1536).tracked(-1);
        var basic=t.engage(null,uncertain,middle,3000);
        check(basic.arm().equals("attack")&&new ActionGate().permit(basic,uncertain,middle,3000,false,false),"visible hostile bar permits basic despite ambiguous identity");
        check(TargetSafety.basicReach(c,middle)<middle.distance(),"unobserved bar cannot extend basic range");
        var distant=new ArrayList<>(c);
        distant.add(new Control("ENEMY",player.x()+300,player.y(),22));
        var far=OnlinePolicy.State.from(distant,1536).tracked(3);
        var badBasic=new OnlinePolicy.Choice(new Move("Ataque",get(distant,"ATTACK"),0,0,80),"attack",far);
        check(!new ActionGate().permit(badBasic,distant,far,3000,false,false),"tracked rival outside basic reach");
        check(t.engage(badBasic,distant,far,3000).move().dx()>.9,"approach instead of out-of-range basic");
        var gate=new ActionGate();
        gate.observe(distant,far,3000);gate.observe(distant,far,3500);
        check(gate.targetConfirmed(far,3500)&&!gate.targetConfirmed(far.tracked(4),3500)
            &&!gate.targetConfirmed(far,3499),"target proof cannot transfer to another ID or time");
        int[] segmented=new int[768*346];Arrays.fill(segmented,0xff688b58);
        rect(segmented,768,570,115,614,120,0xff181818);
        for(int x=571;x<=610;x+=7)rect(segmented,768,x,116,x+4,119,0xffe93636);
        check(get(BattleVision.scan(segmented,768,346,768,346),"ENEMY")!=null,"segmented hostile track outside center");
        var opener=t.openingAttack(uncertain,middle,3000);
        check(opener!=null&&opener.arm().equals("attack"),"first contact issues a basic before search");

        int[] overlap=new int[768*346];Arrays.fill(overlap,0xff688b58);
        rect(overlap,768,360,130,423,136,0xff171717);
        rect(overlap,768,361,131,417,135,0xff64da24);
        rect(overlap,768,387,152,445,158,0xff191919);
        rect(overlap,768,388,153,428,157,0xffda2727);
        rect(overlap,768,429,153,443,157,0xff414141);
        check(get(BattleVision.scan(overlap,768,346,768,346),"ENEMY")!=null,"framed hostile health track overlapping own avatar");
        var retreat=new OnlinePolicy.Choice(new Move("Retirada",get(close,"JOYSTICK"),-1,0,500),"moveBack",sc);
        check(t.engage(retreat,close,sc,3000).arm().equals("attack"),"counterattack rather than avoid");
        t.completed(opener,3000);
        check(t.openingAttack(uncertain,middle,3100)==null,"opener leaves time for combo");
        var low=scene(13,false);t.track(low,1536,3700);t.track(low,1536,4400);
        check(t.retreat(4400),"confirmed critical health");
        var edge=ExplorationProbe.scene(50,900);var es=OnlinePolicy.State.from(edge,1000);
        var explorer=new CuriousExplorer(mem,new SessionMemory());explorer.observe(edge,es,5000);
        var plan=explorer.plan(edge,es,5000,true);check(plan.move().dx()>0&&plan.move().dy()<0,"exit map edge");
        System.out.println("Battle regression: HP, secondary bar, upper enemy, counterattack, critical retreat, edge escape OK");
    }
}
