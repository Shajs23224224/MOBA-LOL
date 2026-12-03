package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class AdaptiveBrainProbe{
    static void check(boolean c,String msg){if(!c)throw new AssertionError(msg);}
    static float[] s(){return new float[]{.28f,.8f,.6f,1,1,1,1,1,.6f,.5f};}
    public static void main(String[] args){
        var brain=new AdaptiveBrain();float[] s=s(),next=s.clone();next[2]=.4f;
        // Fixed transition fixtures validate optimization; never claim actual gameplay.
        for(int i=0;i<200;i++){
            brain.dynamics.observe(s,2,next,.8f);brain.dynamics.observe(s,3,s,-.6f);
            brain.council.train(s,2,next,.8f);
        }
        var plus=brain.dynamics.predict(s,2);var minus=brain.dynamics.predict(s,3);
        check(plus.reward()>.6&&minus.reward()<-.4,"world model distinguishes consequences");
        check(Math.abs(plus.next()[2]-.4)<.12,"world model predicts state");
        boolean[] legal=new boolean[8];legal[2]=legal[3]=true;
        int[] visits=brain.dynamics.search(s,legal,brain.actor.probabilities(s,legal),brain.actor,64);
        check(visits[2]>visits[3] && visits[2]+visits[3]==64,"MCTS visit distribution");
        float before=brain.actor.probabilities(s,legal)[2];
        for(int i=0;i<48;i++){
            float log=(float)Math.log(brain.actor.probabilities(s,legal)[2]);
            brain.actor.add(new ClippedActor.Sample(s,legal,2,log,.8f,next));
        }
        float after=brain.actor.probabilities(s,legal)[2];
        check(after>before&&brain.actor.batches==4,"clipped PPO increases favorable action");
        var sac=brain.sac;float[] start=sac.recommendation(s);
        for(int i=0;i<100;i++)sac.train(s,new float[]{1,0,.5f},.6f,next);
        float[] learned=sac.recommendation(s);
        check(sac.updates==100&&!Arrays.equals(start,learned),"SAC actor trained");
        for(float x:learned)check(Float.isFinite(x)&&Math.abs(x)<=1,"SAC bounded motor");
        check(brain.council.activeRoles()==2 && brain.council.score(s,2)>0,"routed agents specialize");
        for(var kind:SessionMemory.Kind.values())brain.memory.add(kind,"test",.25f);
        var bytes=brain.snapshot();var restored=new AdaptiveBrain();
        check(restored.restore(bytes),"persistent snapshot");check(restored.dynamics.predict(s,2).reward()==plus.reward(),"restore dynamics");
        check(restored.actor.probabilities(s,legal)[2]==after,"restore PPO");
        check(Arrays.equals(restored.sac.recommendation(s),learned),"restore SAC");
        check(restored.council.score(s,2)==brain.council.score(s,2),"restore roles");
        for(var kind:SessionMemory.Kind.values())check(restored.memory.size(kind)==1,"restore memory "+kind);
        bytes[12]^=1;check(!restored.restore(bytes),"checksum");
        var controls=OnlinePolicyProbe.fight(30,28);var state=OnlinePolicy.State.from(controls,1000);
        var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());
        var action=learner.choose(new MatchPolicy().decide(controls,0),controls,state);
        learner.completed(action,1000);learner.observe(OnlinePolicy.State.from(OnlinePolicyProbe.fight(30,18),1000),1400);
        check(learner.brain.dynamics.samples()==1&&learner.brain.memory.size(SessionMemory.Kind.EPISODE)==1,"actual online feedback connected");
        System.out.printf(Locale.ROOT,"world good=%.4f bad=%.4f; PUCT=%d/%d; PPO %.4f->%.4f; SAC updates=%d; roles=%d; memory=%d; checkpoint=%d bytes%n",plus.reward(),minus.reward(),visits[2],visits[3],before,after,sac.updates,RoleCouncil.ROLES,SessionMemory.Kind.values().length,bytes.length);
    }
}
