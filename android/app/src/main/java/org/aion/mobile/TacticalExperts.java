package org.aion.mobile;

import java.nio.ByteBuffer;
import java.util.Random;

/** Sparse, trainable mixture of 256 compact contextual reward experts.
 * Experts are routed by observed distance, health pressure and action family.
 * A neighboring context expert transfers experience while the primary specializes.
 * Each expert owns an independent two-layer nonlinear model. No external weights claimed.
 */
final class TacticalExperts {
    static final int COUNT=256, INPUT=12, HIDDEN=8, STRIDE=(INPUT+1)*HIDDEN+HIDDEN+1;
    static final int PARAMETERS=COUNT*STRIDE;
    private final float[] w=new float[PARAMETERS];
    private final int[] visits=new int[COUNT];
    private static final int FORMAT=0x54455832;
    TacticalExperts(){
        Random rng=new Random(286);
        for(int e=0;e<COUNT;e++)for(int i=0;i<(INPUT+1)*HIDDEN;i++)w[e*STRIDE+i]=(rng.nextFloat()-.5f)*.24f;
    }
    private int family(OnlinePolicy.Choice c){
        String a=c.arm();
        if(a.equals("move320"))return 0;
        if(a.startsWith("move"))return 1;
        if(a.equals("attack"))return 2;
        if(a.equals("skill1"))return 3;
        if(a.startsWith("skill2"))return 4;
        if(a.startsWith("skill"))return 5;
        if(a.startsWith("aim"))return 6;
        return 7;
    }
    private float hp(MatchPolicy.Control c){return c==null||c.barWidth()<0?0:Math.min(1,c.barWidth()/48f);}
    private int route(OnlinePolicy.Choice c){
        var s=c.before();
        int range=s.distance()<0?0:s.distance()<.075?1:s.distance()<.16?2:3;
        int pressure=s.player()==null||s.player().barWidth()<0?0:s.player().barWidth()<18?1:s.player().barWidth()<32?2:3;
        return (family(c)*4+range)*4+pressure; // 0..127
    }
    private int secondary(OnlinePolicy.Choice c){
        var s=c.before();
        int range=s.distance()<0?0:s.distance()<.075?1:s.distance()<.16?2:3;
        int hp=s.enemy()==null||s.enemy().barWidth()<0?0:s.enemy().barWidth()<18?1:s.enemy().barWidth()<32?2:3;
        return 128+(family(c)*4+range)*4+hp;
    }
    private float[] feature(OnlinePolicy.Choice c){
        var s=c.before(); var m=c.move();
        return new float[]{(float)Math.max(0,Math.min(1,s.distance()*4)),hp(s.player()),hp(s.enemy()),
            m.dx(),m.dy(),Math.min(1,m.duration()/600f),s.objective()==null?0:1,
            s.player()==null||s.player().barWidth()<0?0:1,s.enemy()==null||s.enemy().barWidth()<0?0:1,
            family(c)/7f,(float)m.control().x()/s.screenWidth(),(float)m.control().y()/s.screenWidth()};
    }
    private float forward(int e,float[] x,float[] h){
        int base=e*STRIDE,out=base+(INPUT+1)*HIDDEN;
        float sum=w[out+HIDDEN];
        for(int j=0;j<HIDDEN;j++){
            int off=base+j*(INPUT+1);float v=w[off+INPUT];
            for(int i=0;i<INPUT;i++)v+=w[off+i]*x[i];
            h[j]=(float)Math.tanh(v);sum+=w[out+j]*h[j];
        }
        return (float)Math.tanh(sum);
    }
    float predict(OnlinePolicy.Choice c){
        int e=route(c),neighbor=e^1;float[] x=feature(c),h=new float[HIDDEN];
        int q=secondary(c);
        float primary=.75f*forward(e,x,h)+.25f*forward(neighbor,x,h);
        float secondary=.75f*forward(q,x,h)+.25f*forward(q^1,x,h);
        float mix=.5f*visits[q]/(visits[q]+8f);return (1-mix)*primary+mix*secondary;
    }
    private void trainExpert(int e,float[] x,double reward,float lr){
        float[] h=new float[HIDDEN];float y=forward(e,x,h);
        float gradient=(float)(lr*(reward-y)*(1-y*y));
        int base=e*STRIDE,out=base+(INPUT+1)*HIDDEN;
        for(int j=0;j<HIDDEN;j++){
            float back=gradient*w[out+j]*(1-h[j]*h[j]);int off=base+j*(INPUT+1);
            for(int i=0;i<INPUT;i++)w[off+i]+=back*x[i];
            w[off+INPUT]+=back;w[out+j]+=gradient*h[j];
        }
        w[out+HIDDEN]+=gradient;visits[e]=Math.min(1000000,visits[e]+1);
    }
    void train(OnlinePolicy.Choice c,double reward){
        if(!Double.isFinite(reward))return;
        reward=Math.max(-1,Math.min(1,reward));
        float[] x=feature(c);int e=route(c);trainExpert(e,x,reward,.038f);trainExpert(e^1,x,reward,.012f);
        int q=secondary(c);trainExpert(q,x,reward,.038f);trainExpert(q^1,x,reward,.012f);
    }
    byte[] snapshot(){
        var b=ByteBuffer.allocate(4*(1+COUNT+PARAMETERS));b.putInt(FORMAT);
        for(int n:visits)b.putInt(n);for(float f:w)b.putFloat(f);return b.array();
    }
    void restore(byte[] bytes){
        var b=ByteBuffer.wrap(bytes);if(bytes.length<4)return;int magic=b.getInt();
        int count=magic==FORMAT?COUNT:magic==0x54455831?128:0;
        if(count==0||bytes.length!=4*(1+count+count*STRIDE))return;
        int[] n=new int[count];float[] a=new float[count*STRIDE];
        for(int i=0;i<n.length;i++){n[i]=b.getInt();if(n[i]<0||n[i]>1000000)return;}
        for(int i=0;i<a.length;i++){a[i]=b.getFloat();if(!Float.isFinite(a[i])||Math.abs(a[i])>100)return;}
        System.arraycopy(n,0,visits,0,count);System.arraycopy(a,0,w,0,a.length);
    }
}
