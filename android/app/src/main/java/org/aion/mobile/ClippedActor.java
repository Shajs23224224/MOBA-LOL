package org.aion.mobile;
import java.util.*;

/** Discrete masked PPO. Only actions sampled by this actor are eligible for its on-policy updates. */
final class ClippedActor {
    static final int D=2*(LearnedDynamics.STATE+1),K=LearnedDynamics.ACTIONS;
    final float[] actor=new float[D*K],critic=new float[D];
    int batches;
    record Sample(float[] state,boolean[] legal,int action,float oldLog,float reward,float[] next){}
    final ArrayList<Sample> batch=new ArrayList<>();
    private static float feature(float[] x,int i){return ModelCapacity.feature(x,i);}
    float value(float[] state){
        float v=0;for(int i=0;i<D;i++)v+=critic[i]*feature(state,i);
        return LearnedDynamics.clip(v,-3,3);
    }
    float[] probabilities(float[] s,boolean[] allowed){
        float[] p=new float[K];float max=-Float.MAX_VALUE;
        for(int a=0;a<K;a++)if(a<allowed.length&&allowed[a]){
            for(int i=0;i<D;i++)p[a]+=actor[a*D+i]*feature(s,i);max=Math.max(max,p[a]);
        }
        float total=0;for(int a=0;a<K;a++)if(a<allowed.length&&allowed[a]){p[a]=(float)Math.exp(p[a]-max);total+=p[a];}
        if(total>0)for(int a=0;a<K;a++)if(a<allowed.length&&allowed[a])p[a]/=total;
        return p;
    }
    void add(Sample x){batch.add(x);if(batch.size()>=24)update();}
    void update(){
        if(batch.isEmpty())return;
        int n=batch.size();float[] adv=new float[n],target=new float[n];
        for(int i=0;i<n;i++){
            Sample t=batch.get(i);
            target[i]=LearnedDynamics.clip(t.reward+.85f*value(t.next),-3,3);
            adv[i]=LearnedDynamics.clip(target[i]-value(t.state),-2,2);
        }
        // Clipped likelihood ratio; oldLog is the actual probability at sampling time.
        for(int epoch=0;epoch<8;epoch++)for(int k=0;k<n;k++){
            Sample t=batch.get(k);float[] p=probabilities(t.state,t.legal);
            double ratio=Math.exp(Math.log(Math.max(1e-8,p[t.action]))-t.oldLog);
            boolean clipped=(adv[k]>=0 && ratio>1.2)||(adv[k]<0 && ratio<.8);
            if(!clipped)for(int a=0;a<K;a++)if(a<t.legal.length&&t.legal[a]){
                float g=(float)(.007*ratio*adv[k]*((a==t.action?1:0)-p[a]));
                for(int i=0;i<D;i++)actor[a*D+i]+=g*feature(t.state,i);
            }
            float error=target[k]-value(t.state);
            for(int i=0;i<D;i++)critic[i]+=.012f*error*feature(t.state,i);
        }
        batch.clear();batches++;
    }
    // Fit value from any valid real transition; never treat it as PPO action provenance.
    void valueUpdate(float[] s,float[] next,float reward){
        float delta=LearnedDynamics.clip(reward+.85f*value(next)-value(s),-2,2);
        for(int i=0;i<D;i++)critic[i]+=.006f*delta*feature(s,i);
    }
}
