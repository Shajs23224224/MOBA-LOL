package org.aion.mobile;
import java.util.*;

/** Small neural world model, fitted exclusively to matched observations after completed actions.
 * Its predictions are estimates, never substituted for a real observation.
 */
final class LearnedDynamics {
    static final int STATE=10, ACTIONS=16, INPUT=STATE+ACTIONS, HIDDEN=48, OUTPUT=STATE+1;
    static final int N=(INPUT+1)*HIDDEN+(HIDDEN+1)*OUTPUT;
    final float[] w=new float[N];
    final int[] counts=new int[ACTIONS];
    private final int out=(INPUT+1)*HIDDEN;
    LearnedDynamics(){
        Random r=new Random(447);
        for(int i=0;i<out;i++)w[i]=(r.nextFloat()-.5f)*.32f;
    }
    static float clip(float f,float a,float b){return Math.max(a,Math.min(b,f));}
    static int action(OnlinePolicy.Choice c){
        String a=c.arm();
        if(a.equals("moveBack")||a.equals("tower/retreat")||a.equals("macro/REPLEGARSE"))return 8;
        if(a.equals("moveKiteL"))return 9;
        if(a.equals("moveKiteR"))return 10;
        if(a.startsWith("siege/")&&AdaptiveBrain.movement(c))return 11;
        if(a.equals("hunt")||a.equals("explore")||a.startsWith("macro/")&&AdaptiveBrain.movement(c))return 12;
        if(a.startsWith("dodge/"))return 13;
        if(a.startsWith("tower/")||a.startsWith("siege/")||a.startsWith("macro/"))return 14;
        if(a.equals("skill2travel")||a.equals("skill2dodge")||a.equals("skill2escape"))return 15;
        if(a.equals("move320"))return 0;
        if(a.startsWith("move"))return 1;
        if(a.equals("attack"))return 2;
        if(a.equals("skill1"))return 3;
        if(a.startsWith("skill2"))return 4;
        if(a.startsWith("skill"))return 5;
        if(a.startsWith("aim"))return 6;
        return 7;
    }
    static float hp(MatchPolicy.Control c){return c==null||c.barWidth()<0?0:clip(c.barWidth()/48f,0,1);}
    static float[] state(OnlinePolicy.State s){
        return new float[]{clip((float)s.distance()*3,0,1),hp(s.player()),hp(s.enemy()),
            s.objective()==null&&s.structure()==null?0:1,s.player()!=null && s.player().barWidth()>0?1:0,
            s.enemy()!=null && s.enemy().barWidth()>0?1:0,s.enemy()!=null?1:0,s.distance()>=0?1:0,
            s.goal()==null&&s.map()!=null?clip(s.map().x()/1000f,0,1):s.player()==null||s.goal()==null?.5f:clip(.5f+(s.goal().x()-s.player().x())/(float)s.screenWidth(),0,1),
            s.goal()==null&&s.map()!=null?clip(s.map().y()/1000f,0,1):s.player()==null||s.goal()==null?.5f:clip(.5f+(s.goal().y()-s.player().y())/(float)s.screenWidth(),0,1)};
    }
    private float[] features(float[] s,int a){float[] x=Arrays.copyOf(s,INPUT);x[STATE+a]=1;return x;}
    private float[] forward(float[] x,float[] h){
        for(int j=0;j<HIDDEN;j++){
            int b=j*(INPUT+1);float z=w[b+INPUT];
            for(int i=0;i<INPUT;i++)z+=w[b+i]*x[i];h[j]=(float)Math.tanh(z);
        }
        float[] y=new float[OUTPUT];
        for(int k=0;k<OUTPUT;k++){
            int b=out+k*(HIDDEN+1);float z=w[b+HIDDEN];
            for(int j=0;j<HIDDEN;j++)z+=w[b+j]*h[j];y[k]=(float)Math.tanh(z);
        }
        return y;
    }
    record Prediction(float[] next,float reward){}
    Prediction predict(float[] s,int a){
        float[] y=forward(features(s,a),new float[HIDDEN]),next=new float[STATE];
        for(int i=0;i<STATE;i++)next[i]=clip(s[i]+y[i],0,1);
        return new Prediction(next,y[STATE]);
    }
    void train(float[] s,int a,float[] next,float reward){
        float[] x=features(s,a),h=new float[HIDDEN],y=forward(x,h),back=new float[HIDDEN];
        for(int k=0;k<OUTPUT;k++){
            float target=k==STATE?reward:next[k]-s[k];
            float delta=.025f*(target-y[k])*(1-y[k]*y[k]);int b=out+k*(HIDDEN+1);
            for(int j=0;j<HIDDEN;j++){back[j]+=delta*w[b+j];w[b+j]+=delta*h[j];}
            w[b+HIDDEN]+=delta;
        }
        for(int j=0;j<HIDDEN;j++){
            float delta=back[j]*(1-h[j]*h[j]);int b=j*(INPUT+1);
            for(int i=0;i<INPUT;i++)w[b+i]+=delta*x[i];w[b+INPUT]+=delta;
        }
    }
    void observe(float[] s,int a,float[] next,float reward){train(s,a,next,reward);counts[a]=Math.min(1000000,counts[a]+1);}
    int samples(){int sum=0;for(int n:counts)sum+=n;return sum;}
    /** PUCT: expand learned transitions, discount rewards, and backpropagate leaf value. */
    int[] search(float[] s,boolean[] legal,float[] prior,ClippedActor actor,int iterations){
        Node root=new Node(s,0);root.expand(legal,prior,counts);
        for(int i=0;i<iterations;i++)rollout(root,legal,actor,0);
        int[] result=new int[ACTIONS];
        for(int a=0;a<ACTIONS;a++)if(root.child[a]!=null)result[a]=root.child[a].visits;
        return result;
    }
    private static final class Node{
        final float[] s;final float reward;final Node[] child=new Node[ACTIONS];final float[] prior=new float[ACTIONS];
        int visits;float sum;boolean expanded;
        Node(float[] s,float r){this.s=s;reward=r;}
        void expand(boolean[] legal,float[] p,int[] counts){
            for(int a=0;a<ACTIONS;a++)
                if(a<legal.length&&a<p.length&&legal[a]&&counts[a]>=3 && !(s[7]>.5f && s[0]>.60f && a>=2&&a<=7) && !(s[6]<.5f && a>=2&&a<=7))prior[a]=Math.max(.001f,p[a]);
            expanded=true;
        }
        float value(){return visits==0?0:sum/visits;}
    }
    private float rollout(Node n,boolean[] legal,ClippedActor actor,int depth){
        if(depth>=6){float v=actor.value(n.s);n.visits++;n.sum+=v;return v;}
        if(!n.expanded)n.expand(legal,actor.probabilities(n.s,legal),counts);
        int best=-1;double score=-Double.MAX_VALUE;
        for(int a=0;a<ACTIONS;a++)if(n.prior[a]>0){
            Node c=n.child[a];int visits=c==null?0:c.visits;
            double v=c==null?0:c.reward+.85*c.value();
            double u=v+1.4*n.prior[a]*Math.sqrt(n.visits+1)/(1+visits);
            if(u>score){score=u;best=a;}
        }
        if(best<0){float v=actor.value(n.s);n.visits++;n.sum+=v;return v;}
        Node c=n.child[best];
        if(c==null){Prediction p=predict(n.s,best);c=new Node(p.next,p.reward);n.child[best]=c;}
        float v;
        if(c.visits==0){v=actor.value(c.s);c.visits++;c.sum+=v;}
        else v=rollout(c,legal,actor,depth+1);
        float result=c.reward+.85f*v;n.visits++;n.sum+=result;return result;
    }
}
