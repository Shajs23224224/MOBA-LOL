package org.aion.mobile;
import java.util.*;
import java.io.*;
import java.util.zip.CRC32;
import static org.aion.mobile.MatchPolicy.*;
final class CombatExpansionProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static byte[] legacy(AdaptiveBrain b, float[] old,int count)throws Exception{
        byte[] prefix=Arrays.copyOf(b.snapshot(),b.snapshot().length-8-b.combatPrediction.serializedBytes()-b.learning.serializedBytes()-b.performance.serializedBytes());prefix[3]=0x35;
        var bytes=new ByteArrayOutputStream();bytes.write(prefix);var out=new DataOutputStream(bytes);
        AdaptiveBrain.write(out,old);for(int i=0;i<5;i++)out.writeInt(i==0?count:0);AdaptiveBrain.write(out,new float[]{.18f,.25f,.20f,.55f,.20f});out.flush();
        CRC32 crc=new CRC32();crc.update(bytes.toByteArray());out.writeLong(crc.getValue());out.flush();return bytes.toByteArray();
    }
    static float[] oldForward(float[] w,float[] f){
        float[] h=new float[32],o=new float[3];for(int j=0;j<32;j++){double z=w[j*25+24];for(int i=0;i<24;i++)z+=w[j*25+i]*f[i];h[j]=(float)Math.tanh(z);}
        for(int j=0;j<3;j++){double v=w[800+j*33+32];for(int i=0;i<32;i++)v+=w[800+j*33+i]*h[i];o[j]=(float)(1/(1+Math.exp(-v)));}return o;
    }
    public static void main(String[] args)throws Exception{
        var b=new AdaptiveBrain();var p=b.combatPrediction;check(p.weights.length>=8990,"at least ten times the predictor capacity");check(p.leads(0).length==40&&CombatPredictor.HYPOTHESES==10,"tenfold aim search");
        var f=CombatPredictionProbe.frame(40,14,1);var s=OnlinePolicy.State.from(f,1000).tracked(1);p.frame(f,s,1000);
        var aim=CombatPredictionProbe.choice(s,"skill1",.94f,.34f);var x=p.features(aim);
        float[] old=new float[899];Random r=new Random(2);for(int i=0;i<old.length;i++)old[i]=(r.nextFloat()-.5f)*.2f;
        var migrated=new AdaptiveBrain();check(migrated.restore(legacy(b,old,10)),"0.41.0 migration");check(migrated.combatPrediction.samples()==10,"old counters retained");
        float[] oldP=oldForward(old,x),newP=migrated.combatPrediction.forward(x,new float[CombatPredictor.H]);
        for(int i=0;i<3;i++)check(Math.abs(oldP[i]-newP[i])<1e-6,"old inference preserved exactly");
        for(int i=0;i<80;i++)p.learn(0,x,new float[]{1,.30f,.02f},1,.25);
        var z=x.clone();z[0]=0;z[3]=1;
        for(int i=0;i<80;i++)p.learn(3,z,new float[]{0,.02f,.35f},1,Double.NaN);
        check(p.replaySize()==64,"balanced bounded replay");
        var saved=new AdaptiveBrain();check(saved.restore(b.snapshot())&&saved.combatPrediction.replaySize()==64&&saved.combatPrediction.samples()==160,"experience replay persists");
        // A new hostile pressure observation makes mobility reservation and withdrawal more valuable.
        var dash=CombatPredictionProbe.choice(s,"skill2",1,0);
        var ult=CombatPredictionProbe.choice(s,"skill3",1,0);
        var reset=new OnlinePolicy.Choice(new Move("Dyrroth · retirada táctica",get(f,"JOYSTICK"),-1,0,380),"move320",s);
        var seq=new CombatSequence();var list=List.of(dash,ult,reset,aim);
        double[] safe=seq.rank(list,p,false,false,27);check(seq.evaluated>40,"real four-step search");
        var dangerous=new ArrayList<>(f);dangerous.removeIf(c->c.label().equals("HUD/HP_PERCENT"));dangerous.add(new Control("HUD/HP_PERCENT",450,250,25));dangerous.add(new Control("ENEMY TURRET",520,250,100));dangerous.add(new Control("THREAT/AREA",450,250,90));
        p.frame(dangerous,s,1400);double[] risk=seq.rank(list,p,false,false,27);
        check(risk[2]-risk[0]>safe[2]-safe[0],"danger shifts ranking toward disengagement");
        var tracker=new TargetTracker();var crowd=CombatPredictionProbe.frame(40,14,1);
        crowd.add(0,new Control("ENEMY",680,250,40));crowd.add(new Control("VISION/BAR_CENTER",520,250,30));
        var focus=tracker.track(crowd,OnlinePolicy.State.from(crowd,1000),2000,true,false);
        check(focus.enemy().x()==520,"prioritize reachable enemy instead of first red bar");
        var crowd2=CombatPredictionProbe.frame(40,14,1);crowd2.add(0,new Control("ENEMY",680,250,40));crowd2.add(new Control("VISION/BAR_CENTER",680,250,5));
        var retained=tracker.track(crowd2,OnlinePolicy.State.from(crowd2,1000),2200,true,true);
        check(retained.targetId()==focus.targetId(),"preserve target during active combo");
        check(DodgeTactics.HEADINGS*EvasionForecast.SAMPLES*3>=32*25*10,"evasion samples expanded tenfold");
        var nominal=EvasionForecast.evaluate(.07,0,-.20,0,.008,0,1,false,true,.055,.6);
        var robust=EvasionForecast.robust(.07,0,-.20,0,.008,0,1,false,true,.055,.6);
        check(robust.clearance()<=nominal.clearance(),"uncertain trajectory not optimistic");
        long t=System.nanoTime();for(int i=0;i<100;i++)seq.rank(list,p,false,false,27);
        System.out.printf(Locale.ROOT,"Combat expansion: %d weights (%.2fx), %d replay examples, %d branches, %.3f ms/plan JVM fixture, robust evasion %d headings x %d samples x 3 scenarios%n",p.weights.length,p.weights.length/899.,p.replaySize(),seq.evaluated,(System.nanoTime()-t)/1e6/100,DodgeTactics.HEADINGS,EvasionForecast.SAMPLES);
    }
}
