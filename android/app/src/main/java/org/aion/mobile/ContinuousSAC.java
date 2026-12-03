package org.aion.mobile;
import java.util.*;

/** Compact continuous SAC: tanh-Gaussian actor, two nonlinear critics, delayed targets,
 * entropy regularization and off-policy replay. Only observed movement transitions train it.
 */
final class ContinuousSAC {
    static final int D=2*(LearnedDynamics.STATE+1),A=3,IN=LearnedDynamics.STATE+A,H=32,N=H*(IN+1)+H+1;
    final float[] actor=new float[D*A*2],q1=new float[N],q2=new float[N],t1=new float[N],t2=new float[N];
    int updates;
    private final Random random=new Random(412);
    static final float ALPHA=.08f, GAMMA=.85f;
    ContinuousSAC(){
        for(int i=0;i<H*(IN+1);i++){q1[i]=(random.nextFloat()-.5f)*.32f;q2[i]=(random.nextFloat()-.5f)*.32f;}
        System.arraycopy(q1,0,t1,0,N);System.arraycopy(q2,0,t2,0,N);
        for(int a=0;a<A;a++)actor[(a+A)*D+LearnedDynamics.STATE]=-1.1f;
    }
    private static float f(float[] s,int i){return ModelCapacity.feature(s,i);}
    private record Draw(float[] a,float[] epsilon,float[] sigma,float log){}
    private Draw sample(float[] s,boolean deterministic){
        float[] action=new float[A],eps=new float[A],sigma=new float[A];float log=0;
        for(int a=0;a<A;a++){
            float mu=0,ls=0;for(int i=0;i<D;i++){mu+=actor[a*D+i]*f(s,i);ls+=actor[(a+A)*D+i]*f(s,i);}
            ls=LearnedDynamics.clip(ls,-3,.5f);sigma[a]=(float)Math.exp(ls);
            eps[a]=deterministic?0:(float)random.nextGaussian();
            action[a]=(float)Math.tanh(mu+sigma[a]*eps[a]);
            log+=(float)(-.5*eps[a]*eps[a]-ls-.91893853-Math.log(Math.max(1e-6,1-action[a]*action[a])));
        }
        return new Draw(action,eps,sigma,log);
    }
    private float[] in(float[] s,float[] action){float[] x=Arrays.copyOf(s,IN);System.arraycopy(action,0,x,LearnedDynamics.STATE,A);return x;}
    private float eval(float[] w,float[] x,float[] h){
        float y=w[N-1];
        for(int j=0;j<H;j++){
            int b=j*(IN+1);float v=w[b+IN];for(int i=0;i<IN;i++)v+=w[b+i]*x[i];
            h[j]=(float)Math.tanh(v);y+=w[H*(IN+1)+j]*h[j];
        }return y;
    }
    private float value(float[] w,float[] x){return eval(w,x,new float[H]);}
    private void fit(float[] w,float[] x,float target){
        float[] h=new float[H];float y=eval(w,x,h),d=.007f*LearnedDynamics.clip(target-y,-2,2);
        int out=H*(IN+1);
        for(int j=0;j<H;j++){
            float back=d*w[out+j]*(1-h[j]*h[j]);int b=j*(IN+1);
            for(int i=0;i<IN;i++)w[b+i]+=back*x[i];
            w[b+IN]+=back;w[out+j]+=d*h[j];
        }w[N-1]+=d;
    }
    private float[] actionGradient(float[] w,float[] x){
        float[] h=new float[H],g=new float[A];eval(w,x,h);int out=H*(IN+1);
        for(int a=0;a<A;a++)for(int j=0;j<H;j++)
            g[a]+=w[out+j]*(1-h[j]*h[j])*w[j*(IN+1)+LearnedDynamics.STATE+a];
        return g;
    }
    void train(float[] s,float[] a,float reward,float[] next){
        Draw future=sample(next,false);float[] nx=in(next,future.a);
        float target=LearnedDynamics.clip(reward+GAMMA*(Math.min(value(t1,nx),value(t2,nx))-ALPHA*future.log),-3,3);
        float[] x=in(s,a);fit(q1,x,target);fit(q2,x,target);
        Draw d=sample(s,false);float[] ax=in(s,d.a);
        float[] grad=actionGradient(value(q1,ax)<value(q2,ax)?q1:q2,ax);
        for(int j=0;j<A;j++){
            float dz=ALPHA*2*d.a[j]-grad[j]*(1-d.a[j]*d.a[j]);
            float dl=dz*d.sigma[j]*d.epsilon[j]-ALPHA;
            for(int i=0;i<D;i++){
                actor[j*D+i]-=.003f*LearnedDynamics.clip(dz,-2,2)*f(s,i);
                actor[(j+A)*D+i]-=.003f*LearnedDynamics.clip(dl,-2,2)*f(s,i);
                actor[(j+A)*D+i]=LearnedDynamics.clip(actor[(j+A)*D+i],-2,2);
            }
        }
        for(int i=0;i<N;i++){t1[i]+=.02f*(q1[i]-t1[i]);t2[i]+=.02f*(q2[i]-t2[i]);}
        updates++;
    }
    static float[] motor(MatchPolicy.Move m){
        return new float[]{m.dx(),m.dy(),LearnedDynamics.clip((m.duration()-470)/150f,-1,1)};
    }
    float[] recommendation(float[] s){return sample(s,true).a;}
    OnlinePolicy.Choice refine(OnlinePolicy.Choice c){
        if(updates<40 || !c.arm().startsWith("move"))return c;
        float[] a=recommendation(LearnedDynamics.state(c.before()));var m=c.move();
        float norm=(float)Math.hypot(a[0],a[1]);float dx=m.dx(),dy=m.dy();
        if(norm>.1 && (dx*a[0]+dy*a[1])/norm>.65){
            dx=.8f*dx+.2f*a[0]/norm;dy=.8f*dy+.2f*a[1]/norm;
        }
        int duration=Math.max(320,Math.min(620,Math.round(.75f*m.duration()+.25f*(470+150*a[2]))));
        return new OnlinePolicy.Choice(new MatchPolicy.Move(m.name(),m.control(),dx,dy,duration),c.arm(),c.before());
    }
}
