package org.aion.mobile;
import java.util.*;
import java.io.*;
import java.util.zip.CRC32;
import static org.aion.mobile.MatchPolicy.*;
final class CombatPredictionProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static ArrayList<Control> frame(int bar,int ready,int id){
        var f=new ArrayList<>(DyrrothProbe.frame(70,bar,80,ready,7));
        f.add(new Control("TRACK/VELOCITY",0,140,95));
        f.add(new Control("HUD/PING_MS",0,0,100));return f;
    }
    static OnlinePolicy.Choice choice(OnlinePolicy.State s,String arm,float x,float y){
        return new OnlinePolicy.Choice(new Move("test",new Control("SKILL 1",745,415),x,y,180),arm,s);
    }
    public static void main(String[] args)throws Exception{
        var b=new AdaptiveBrain();var p=b.combatPrediction;var f=frame(40,14,1);var s=OnlinePolicy.State.from(f,1000).tracked(1);
        p.frame(f,s,1000);double[] pos=p.projection(s,p.lead(0));float n=(float)Math.hypot(pos[0],pos[1]);
        var aimed=choice(s,"skill1",(float)pos[0]/n,(float)pos[1]/n);var straight=choice(s,"skill1",1,0);
        check(p.geometry(aimed)>p.geometry(straight),"trajectory lead improves aim");
        p.committed(aimed,1050);var after=frame(30,12,1);
        p.frame(after,OnlinePolicy.State.from(after,1000).tracked(1),1400);
        check(p.samples()==1,"verified hit creates exactly one training sample");
        p.frame(after,OnlinePolicy.State.from(after,1000).tracked(1),1450);check(p.samples()==1,"no duplicate reward");
        p.frame(f,s,2000);p.committed(aimed,2050);p.frame(after,OnlinePolicy.State.from(after,1000).tracked(2),2400);
        check(p.samples()==1,"changed identity cannot train previous target");
        p.frame(f,s,3000);p.committed(aimed,3050);p.frame(f,s,4000);check(p.samples()==1,"unconfirmed cast cannot be labeled miss");
        var miss=frame(40,12,1);p.frame(f,s,5000);p.committed(aimed,5050);p.frame(miss,OnlinePolicy.State.from(miss,1000).tracked(1),6000);
        check(p.samples()==2,"confirmed cooldown without damage is miss");
        var x=p.features(aimed);var y=x.clone();y[0]=0;y[3]=1;
        for(int i=0;i<250;i++){p.learn(0,x,new float[]{1,.50f,.01f},1,.30);p.learn(3,y,new float[]{0,0,.4f},1,Double.NaN);}
        var good=p.forward(x,new float[CombatPredictor.H]);var bad=p.forward(y,new float[CombatPredictor.H]);
        check(good[0]>.85&&bad[0]<.15&&good[1]>bad[1]&&good[2]<bad[2],"neural outcomes discriminate actions");
        var restored=new AdaptiveBrain();check(restored.restore(b.snapshot())&&restored.combatPrediction.samples()==502,"persistent predictor checkpoint");
        check(Math.abs(restored.combatPrediction.forward(x,new float[CombatPredictor.H])[0]-good[0])<1e-6,"weights restored");
        // Rebuild an authentic 0.40 payload and validate migration.
        byte[] old=Arrays.copyOf(b.snapshot(),b.snapshot().length-8-p.serializedBytes()-b.learning.serializedBytes()-b.performance.serializedBytes());
        old[3]=0x34;CRC32 crc=new CRC32();crc.update(old);
        var bytes=new ByteArrayOutputStream();bytes.write(old);new DataOutputStream(bytes).writeLong(crc.getValue());
        var migrated=new AdaptiveBrain();check(migrated.restore(bytes.toByteArray())&&migrated.combatPrediction.samples()==0,"0.40 checkpoint migration");
        // Exercise the wired hero selector, not just the independent model.
        var memory=new OnlinePolicyProbe.Memory();var hero=new DyrrothTactics(memory);hero.predictor=new CombatPredictor();
        var generic=new CombatTactics(memory);var net=new CombatNetwork();var attackFrame=frame(40,2,1);
        var state=OnlinePolicy.State.from(attackFrame,1000).tracked(1);
        generic.track(attackFrame,1000,9000);generic.timing.observe(attackFrame,state,9000);
        hero.observe(attackFrame,state,9000,true);
        var selected=hero.choose(null,attackFrame,state,9000,generic,net);
        check(selected!=null&&selected.arm().equals("skill1")&&selected.move().dy()>.10,"hero uses trajectory-directed skill");
        hero.completed(selected,9050);var actual=frame(25,0,1);hero.observe(actual,OnlinePolicy.State.from(actual,1000).tracked(1),9400,true);
        check(hero.predictor.samples()==1,"hero completion feeds neural learning");
        var lateral=EvasionForecast.evaluate(.07,0,-.20,0,.008,0,1,false,true,.055,.60);
        var forward=EvasionForecast.evaluate(.07,0,-.20,0,.008,1,0,false,true,.055,.60);
        check(lateral.clearance()>forward.clearance(),"crossing projectile path is unsafe despite endpoint");
        var late=EvasionForecast.evaluate(.07,0,-.20,0,.008,0,1,false,true,.26,.60);
        check(late.clearance()<lateral.clearance(),"latency reduces escape margin");
        var walk=EvasionForecast.evaluate(0,0,0,0,.09,1,0,false,false,.1,.85);
        var dash=EvasionForecast.evaluate(0,0,0,0,.09,1,0,true,false,.1,.85);
        check(dash.exitTime()<walk.exitTime(),"dash exits large area sooner");
        long begin=System.nanoTime();for(int i=0;i<1000;i++)p.bonus(aimed,false,false,true,true);
        System.out.printf(Locale.ROOT,"Combat predictor: %d weights, hit probabilities %.3f/%.3f, %d controlled samples, %.3f ms/score; trajectory/latency/identity/persistence OK%n",p.weights.length,good[0],bad[0],p.samples(),(System.nanoTime()-begin)/1e6/1000);
    }
}
