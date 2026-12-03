package org.aion.mobile;
import java.io.*;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Contextual ensemble and bounded counterfactual rollouts. Trained only by verified
 * OnlinePolicy outcomes. Comparisons are empirical conditional estimates, not proof of causation. */
final class WorldReasoner {
    static final int STATE=24,ACTIONS=LearnedDynamics.ACTIONS,H=32,IN=STATE+ACTIONS+3,OUT=STATE+1;
    static final int PARAMS=(IN+1)*H+(H+1)*OUT,BUCKETS=64;
    private final float[][] weights=new float[2][PARAMS];
    private final int[] counts=new int[ACTIONS],contextN=new int[BUCKETS*ACTIONS];
    private final float[] means=new float[BUCKETS*ACTIONS],m2=new float[BUCKETS*ACTIONS],errors=new float[ACTIONS];
    SpatialWorld spatial=new SpatialWorld();
    private Frame current,executed;
    private OnlinePolicy.Choice actual;
    private int samples,plans;
    private record Frame(OnlinePolicy.State state,float[] data,long time){}
    record Forecast(float[] next,float reward,float uncertainty){}
    record Contrast(float difference,float confidence){}
    WorldReasoner(){Random r=new Random(39040);for(float[] w:weights)for(int i=0;i<(IN+1)*H;i++)w[i]=(r.nextFloat()-.5f)*.18f;}
    int samples(){return samples;}int plans(){return plans;}
    String status(){return "Mundo "+samples+" experiencias · "+spatial.knownCells()+" celdas · "+plans+" planes";}
    private static float clamp(float x){return Math.max(0,Math.min(1,x));}
    private static float unit(double v){return (float)Math.max(0,Math.min(1,v));}
    static float[] features(OnlinePolicy.State s,List<Control> controls){
        float[] x=Arrays.copyOf(LearnedDynamics.state(s),STATE);
        Control health=get(controls,"HUD/HP_PERCENT"),rage=get(controls,"HUD/RAGE_PERCENT"),time=get(controls,"HUD/TIME");
        x[10]=health==null?x[1]:unit(health.barWidth()/100.);
        x[11]=rage==null?.5f:unit(rage.barWidth()/100.);
        for(int i=1;i<=3;i++)x[11+i]=get(controls,"HUD/DYRROTH_READY/"+i,"SKILL "+i,"HABILIDAD "+i)==null?0:1;
        int enemies=0,allies=0;boolean cover=false,tower=false,threat=false;
        for(Control c:controls){
            if(s.player()!=null&&!c.label().startsWith("MAP_")&&Math.hypot(c.x()-s.player().x(),c.y()-s.player().y())<s.screenWidth()*.23){
                if(TargetSafety.visibleHostile(c,controls,s.screenWidth())){if(TargetSafety.turret(c.label()))tower=true;else enemies++;}
                if(TargetSafety.ally(c.label())){allies++;if(c.label().contains("MINION"))cover=true;}
            }
            if(c.label().contains("THREAT")||c.label().contains("PROJECTILE"))threat=true;
            if(s.map()!=null&&Math.hypot(c.x()-s.map().x(),c.y()-s.map().y())<145){
                if(TargetSafety.mapStructure(c))tower=true;
                if(c.label().equals("MAP_ALLY_WAVE"))cover=true;
            }
        }
        x[15]=unit(enemies/4.);x[16]=unit(allies/4.);x[17]=cover?1:0;x[18]=tower?1:0;x[19]=threat?1:0;
        x[20]=s.map()==null?.5f:unit(s.map().x()/1000.);x[21]=s.map()==null?.5f:unit(s.map().y()/1000.);
        x[22]=s.map()==null?0:1;x[23]=time==null?0:unit(time.barWidth()/1200.);return x;
    }
    void frame(List<Control> controls,OnlinePolicy.State s,long now){
        spatial.frame(controls,s,now);
        current=inMatch(s.stage())?new Frame(s,features(s,controls),now):null;
        if(current==null){executed=null;actual=null;}
    }
    void completed(OnlinePolicy.Choice c,long now){
        spatial.completed(c,now);
        executed=current!=null&&current.state==c.before()&&now-current.time<=2000?current:null;actual=executed==null?null:c;
    }
    void learn(OnlinePolicy.Choice c,OnlinePolicy.State after,float reward){
        if(executed==null||current==null||actual!=c||current.state!=after||current.time-executed.time>2500)return;
        observe(executed.data,LearnedDynamics.action(c),ContinuousSAC.motor(c.move()),current.data,reward);
        executed=null;actual=null;
    }
    static int bucket(float[] s){
        return (s[6]>.5?1:0)|(s[10]<.35?2:0)|(s[7]>.5&&s[0]<.40?4:0)|(s[17]>.5?8:0)|(s[18]>.5||s[19]>.5?16:0)|(s[12]+s[13]+s[14]>=1?32:0);
    }
    private static float[] input(float[] s,int action,float[] motor){
        float[] x=Arrays.copyOf(s,IN);x[STATE+action]=1;System.arraycopy(motor,0,x,STATE+ACTIONS,3);return x;
    }
    private static float[] forward(float[] w,float[] x,float[] h){
        int off=(IN+1)*H;
        for(int j=0;j<H;j++){int b=j*(IN+1);float z=w[b+IN];for(int i=0;i<IN;i++)z+=w[b+i]*x[i];h[j]=(float)Math.tanh(z);}
        float[] y=new float[OUT];
        for(int k=0;k<OUT;k++){int b=off+k*(H+1);float z=w[b+H];for(int j=0;j<H;j++)z+=w[b+j]*h[j];y[k]=(float)Math.tanh(z);}return y;
    }
    private static void fit(float[] w,float[] x,float[] s,float[] t,float reward){
        float[] h=new float[H],y=forward(w,x,h),back=new float[H];int off=(IN+1)*H;
        for(int k=0;k<OUT;k++){
            float target=k==STATE?reward:t[k]-s[k];
            float d=.025f*(target-y[k])*(1-y[k]*y[k]);int b=off+k*(H+1);
            for(int j=0;j<H;j++){back[j]+=d*w[b+j];w[b+j]+=d*h[j];}w[b+H]+=d;
        }
        for(int j=0;j<H;j++){int b=j*(IN+1);float d=back[j]*(1-h[j]*h[j]);for(int i=0;i<IN;i++)w[b+i]+=d*x[i];w[b+IN]+=d;}
    }
    Forecast predict(float[] s,int a,float[] motor){
        float[] x=input(s,a,motor),p=forward(weights[0],x,new float[H]),q=forward(weights[1],x,new float[H]),next=new float[STATE];float spread=0;
        for(int j=0;j<STATE;j++){next[j]=clamp(s[j]+(p[j]+q[j])*.5f);spread+=Math.abs(p[j]-q[j]);}
        float uncertainty=unit(spread/STATE+Math.abs(p[STATE]-q[STATE])*.5+errors[a]*.45+3./(counts[a]+3));
        return new Forecast(next,(p[STATE]+q[STATE])*.5f,uncertainty);
    }
    void observe(float[] s,int a,float[] motor,float[] t,float reward){
        if(s.length!=STATE||t.length!=STATE||motor.length!=3||a<0||a>=ACTIONS||!Float.isFinite(reward))return;
        var forecast=predict(s,a,motor);float e=Math.abs(forecast.reward-reward);
        int k=bucket(s)*ACTIONS+a;int n=contextN[k]=Math.min(1000000,contextN[k]+1);
        float delta=reward-means[k];means[k]+=delta/n;m2[k]=Math.max(0,Math.min(4,m2[k]+(delta*(reward-means[k])-m2[k])/n));
        errors[a]+=(Math.min(2,e)-errors[a])/(Math.min(20,counts[a])+1);
        float[] x=input(s,a,motor);
        // Alternating deterministic bootstrap omissions preserve diversity.
        fit(weights[0],x,s,t,reward);if((counts[a]+a*3)%4!=0)fit(weights[1],x,s,t,reward);
        counts[a]=Math.min(1000000,counts[a]+1);samples=Math.min(1000000,samples+1);
    }
    Contrast contrast(float[] s,int a,int b){
        int k=bucket(s)*ACTIONS+a,l=bucket(s)*ACTIONS+b;
        int n=Math.min(contextN[k],contextN[l]);if(n<4)return new Contrast(0,0);
        float confidence=(float)(n/(n+8.)/(1+Math.sqrt(m2[k]+m2[l])));
        return new Contrast(means[k]-means[l],confidence);
    }
    private static boolean feasible(float[] s,int a,int used){
        if(a>=2&&a<=7){
            if(s[6]<.5||s[0]>.62)return false;
            if(a==3&&s[12]<.4||a==4&&s[13]<.4||a==5&&s[14]<.4)return false;
            if(a>=3&&(used&(1<<a))!=0)return false;
        }
        if(a==14&&s[3]<.4&&s[6]<.5)return false;
        return true;
    }
    private float rollout(float[] s,List<OnlinePolicy.Choice> actions,int depth,int used){
        if(depth<=0)return 0;
        float best=0;int considered=0,mask=0;
        // Search only variants currently available and empirically supported; do not invent later skills.
        for(var c:actions){
            int a=LearnedDynamics.action(c);if(counts[a]<5||contextN[bucket(s)*ACTIONS+a]<3||!feasible(s,a,used))continue;
            if((mask&(1<<a))!=0||considered>=4)continue;mask|=1<<a;
            var p=predict(s,a,ContinuousSAC.motor(c.move()));
            float q=p.reward-.45f*p.uncertainty-1.0f*Math.max(0,s[10]-p.next[10]);
            if(depth>1&&considered<3)q+=.70f*rollout(p.next,actions,depth-1,used|1<<a);
            considered++;best=Math.max(best,q);
        }
        return best;
    }
    double[] bonuses(List<OnlinePolicy.Choice> choices){
        double[] out=new double[choices.size()];if(current==null||choices.isEmpty()||current.state!=choices.get(0).before()||samples<12)return out;
        float[] s=current.data;List<OnlinePolicy.Choice> legal=new ArrayList<>();
        for(var c:choices)if(AdaptiveBrain.supports(c)&&counts[LearnedDynamics.action(c)]>=5)legal.add(c);
        if(legal.isEmpty())return out;plans=Math.min(1000000,plans+1);
        for(int i=0;i<choices.size();i++){
            var c=choices.get(i);if(!legal.contains(c))continue;int a=LearnedDynamics.action(c),n=contextN[bucket(s)*ACTIONS+a];if(n<3)continue;
            var p=predict(s,a,ContinuousSAC.motor(c.move()));
            float confidence=(float)(n/(n+8.))*(1-p.uncertainty);
            double contrast=0;for(var other:legal){int b=LearnedDynamics.action(other);if(a==b)continue;Contrast v=contrast(s,a,b);contrast+=v.difference*v.confidence/Math.max(1,legal.size()-1);}
            double q=p.reward-.45*p.uncertainty-1.2*Math.max(0,s[10]-p.next[10])+.70*rollout(p.next,legal,2,1<<a);
            out[i]=Math.max(-.65,Math.min(.65,confidence*.45*q+.20*contrast));
        }
        return out;
    }
    void write(DataOutputStream out)throws IOException{
        out.writeInt(samples);out.writeInt(plans);
        for(float[] w:weights)AdaptiveBrain.write(out,w);
        for(int i=0;i<ACTIONS;i++){out.writeInt(counts[i]);out.writeFloat(errors[i]);}
        for(int i=0;i<contextN.length;i++){out.writeInt(contextN[i]);out.writeFloat(means[i]);out.writeFloat(m2[i]);}
        spatial.write(out);
    }
    static WorldReasoner read(DataInputStream in)throws IOException{
        var w=new WorldReasoner();w.samples=SpatialWorld.count(in);w.plans=SpatialWorld.count(in);
        for(float[] a:w.weights)AdaptiveBrain.read(in,a);
        for(int i=0;i<ACTIONS;i++){w.counts[i]=SpatialWorld.count(in);w.errors[i]=SpatialWorld.range(in,0,2);}
        for(int i=0;i<w.contextN.length;i++){w.contextN[i]=SpatialWorld.count(in);w.means[i]=SpatialWorld.range(in,-1.001f,1.001f);w.m2[i]=SpatialWorld.range(in,0,4);}
        w.spatial=SpatialWorld.read(in);return w;
    }
}
