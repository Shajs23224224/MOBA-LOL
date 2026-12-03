package org.aion.mobile;
import java.util.*;
import java.io.*;
import java.util.zip.CRC32;
import static org.aion.mobile.MatchPolicy.*;
final class ContinualLearningProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static byte[] old(AdaptiveBrain b)throws Exception{
        byte[] old=Arrays.copyOf(b.snapshot(),b.snapshot().length-8-b.learning.serializedBytes()-b.performance.serializedBytes());old[3]=0x36;
        CRC32 crc=new CRC32();crc.update(old);var out=new ByteArrayOutputStream();out.write(old);new DataOutputStream(out).writeLong(crc.getValue());return out.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        var b=new AdaptiveBrain();var learn=b.learning;var model=b.dynamics;float[] s=AdaptiveBrainProbe.s(),next=s.clone();next[2]=.3f;
        for(int i=0;i<LearningSupervisor.WARMUP;i++)learn.observe(model,s,2,next,.40f);
        check(model.samples()==12,"bounded warm-up");
        float[] before=model.w.clone();
        for(int i=0;i<LearningSupervisor.TRAIN;i++)learn.observe(model,s,2,next,.85f);
        check(learn.evaluating()&&Arrays.equals(model.w,before),"challenger cannot silently replace model while learning");
        int replay=learn.replaySize();
        for(int i=0;i<LearningSupervisor.VALIDATE-1;i++)learn.observe(model,s,2,next,.85f);
        check(learn.heldout()==23&&learn.replaySize()==replay&&Arrays.equals(model.w,before),"validation data excluded and champion remains frozen");
        var restored=new AdaptiveBrain();check(restored.restore(b.snapshot())&&restored.learning.evaluating(),"candidate and evaluation survive restart");
        check(restored.learning.observe(restored.dynamics,s,2,next,.85f),"promote candidate only after fresh validation");
        check(restored.learning.promotions()==1&&restored.learning.lastNew()<restored.learning.lastOld()&&restored.dynamics.predict(s,2).reward()>model.predict(s,2).reward(),"promotion improves measured prediction");
        var reject=new AdaptiveBrain();for(int i=0;i<12;i++)reject.learning.observe(reject.dynamics,s,2,s,-.7f);
        for(int i=0;i<32;i++)reject.learning.observe(reject.dynamics,s,2,next,.85f);
        float[] previous=reject.dynamics.w.clone();
        for(int i=0;i<24;i++)reject.learning.observe(reject.dynamics,s,2,s,-.7f);
        check(reject.learning.rejections()==1&&Arrays.equals(previous,reject.dynamics.w),"reject degraded or unsafe candidate");
        check(reject.learning.explorationInterval()>=8,"poor observed results reduce exploration");
        // Real production hook: comparable outcome versus changed target.
        var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());var f=OnlinePolicyProbe.fight(30,28);
        var state=OnlinePolicy.State.from(f,1000).tracked(1);
        var a=new OnlinePolicy.Choice(new Move("Ataque",get(f,"ATTACK"),0,0,80),"attack",state);
        learner.completed(a,1000);var good=OnlinePolicy.State.from(OnlinePolicyProbe.fight(30,18),1000).tracked(1);
        learner.observe(good,1400);check(learner.brain.learning.verified()==1&&learner.brain.performance.verified()==1,"actual verified transition reaches evaluator");
        learner.completed(a,2000);learner.observe(good.tracked(2),2400);check(learner.brain.performance.discardedCount()==1&&learner.brain.learning.verified()==1,"changed target not learned");
        var metrics=learner.brain.performance;metrics.failed();metrics.latency(200);
        metrics.frame(f,state);metrics.result(true);metrics.result(true);check(metrics.matches()==1&&metrics.wins()==1,"confirmed result once only");
        metrics.combatOutcome(0,true,.2,.01,.8,1);
        var saved=new AdaptiveBrain();check(saved.restore(learner.brain.snapshot())&&saved.performance.wins()==1&&saved.performance.combatSamples()==1&&saved.performance.failedCount()==1,"performance persists");
        var migrated=new AdaptiveBrain();check(migrated.restore(old(restored))&&migrated.dynamics.samples()==restored.dynamics.samples()&&migrated.learning.verified()==0,"0.41.1 migration");
        var text=ScreenSemantics.interpret(List.of(new ScreenSemantics.Line("KDA: 3/2/5",760,8,900,30)),1000,500);
        check(get(text,"HUD/KILLS").barWidth()==3&&get(text,"HUD/DEATHS").barWidth()==2&&get(text,"HUD/ASSISTS").barWidth()==5,"KDA OCR");
        System.out.printf(Locale.ROOT,"Continual learning: heldout=%d, loss %.4f -> %.4f; promotion=%d, rejection=%d; independent evaluation, replay isolation and legacy persistence OK%n",restored.learning.heldout(),restored.learning.lastOld(),restored.learning.lastNew(),restored.learning.promotions(),reject.learning.rejections());
    }
}
