package org.aion.mobile;
import java.io.*;
import java.util.*;

/** Local continual-learning supervisor. A challenger is trained on verified
 * transitions, frozen, then evaluated on fresh paired observations against
 * the deployed model. Evaluation transitions never enter dynamics replay. */
final class LearningSupervisor {
    static final int WARMUP=12,TRAIN=32,VALIDATE=24,PER_ACTION=32;
    private record Episode(float[] state,int action,float[] next,float reward,float priority){}
    private final List<ArrayDeque<Episode>> banks=new ArrayList<>();
    private LearnedDynamics challenger;
    private int verified,trained,validation,turn,promotions,rejections,heldout;
    private double championLoss,candidateLoss,championUnsafe,candidateUnsafe;
    private final int[] groupN=new int[4],trainedGroups=new int[4];
    private final double[] groupOld=new double[4],groupNew=new double[4];
    private double recentReward,recentError;
    private int recentCount;
    private float lastOld=-1,lastNew=-1;
    LearningSupervisor(){for(int i=0;i<LearnedDynamics.ACTIONS;i++)banks.add(new ArrayDeque<>());}
    int verified(){return verified;}int promotions(){return promotions;}int rejections(){return rejections;}int heldout(){return heldout;}
    int replaySize(){return banks.stream().mapToInt(ArrayDeque::size).sum();}
    boolean evaluating(){return challenger!=null&&trained>=TRAIN;}
    float recentReward(){return (float)recentReward;}
    float lastOld(){return lastOld;}float lastNew(){return lastNew;}
    int explorationInterval(){return recentCount<12?4:recentReward<-.20||recentError>.72?12:recentReward<.05||recentError>.45?8:4;}
    double trust(){return recentCount<12?1:Math.max(.30,Math.min(1,1.12-recentError*.8));}
    String status(){return "Aprendizaje "+verified+" · "+(evaluating()?"validación "+validation+"/"+VALIDATE:"entrenamiento "+trained+"/"+TRAIN)+" · mejoras "+promotions+" · descartes "+rejections;}
    String detail(){return String.format(Locale.ROOT,"%s\nValidaciones independientes: %d · memoria equilibrada: %d\nError previo→candidato: %s · recompensa reciente %.2f · exploración 1/%d",status(),heldout,replaySize(),lastOld<0?"pendiente":String.format(Locale.ROOT,"%.3f → %.3f",lastOld,lastNew),recentReward,explorationInterval());}
    private static void copy(LearnedDynamics src,LearnedDynamics dst){System.arraycopy(src.w,0,dst.w,0,src.w.length);System.arraycopy(src.counts,0,dst.counts,0,src.counts.length);}
    private static int group(int a){return a>=2&&a<=7?0:a==13||a==15?1:a==14?2:3;}
    static double loss(LearnedDynamics.Prediction p,float[] t,float r){
        double sum=0;for(int i=0;i<t.length;i++){double d=p.next()[i]-t[i];sum+=d*d;}
        double e=p.reward()-r;return .65*e*e+.35*sum/t.length;
    }
    private static boolean unsafe(LearnedDynamics.Prediction p,float r){return r<-.35f&&p.reward()>.15f;}
    private void start(LearnedDynamics champion){challenger=new LearnedDynamics();copy(champion,challenger);trained=validation=0;championLoss=candidateLoss=championUnsafe=candidateUnsafe=0;Arrays.fill(groupN,0);Arrays.fill(trainedGroups,0);Arrays.fill(groupOld,0);Arrays.fill(groupNew,0);}
    boolean observe(LearnedDynamics champion,float[] s,int a,float[] t,float r){
        if(a<0||a>=LearnedDynamics.ACTIONS||s.length!=LearnedDynamics.STATE||t.length!=s.length||!Float.isFinite(r)||Math.abs(r)>1)return false;
        for(float v:s)if(!Float.isFinite(v))return false;for(float v:t)if(!Float.isFinite(v))return false;
        verified=Math.min(100000000,verified+1);
        var old=champion.predict(s,a);double error=Math.abs(old.reward()-r);
        recentCount=Math.min(100000000,recentCount+1);double alpha=recentCount<20?1./recentCount:.045;
        recentReward+=alpha*(r-recentReward);recentError+=alpha*(error-recentError);
        if(champion.samples()<WARMUP&&challenger==null){champion.observe(s,a,t,r);remember(s,a,t,r,error);return false;}
        if(challenger==null)start(champion);
        if(!evaluating()){
            challenger.observe(s,a,t,r);remember(s,a,t,r,error);
            // More replay when error increases, but retain a strict per-observation compute budget.
            int budget=recentError>.45?4:2;for(int i=0;i<budget;i++)rehearse();
            trained++;trainedGroups[group(a)]++;return false;
        }
        var candidate=challenger.predict(s,a);double l0=loss(old,t,r),l1=loss(candidate,t,r);
        championLoss+=l0;candidateLoss+=l1;championUnsafe+=unsafe(old,r)?1:0;candidateUnsafe+=unsafe(candidate,r)?1:0;
        int g=group(a);groupN[g]++;groupOld[g]+=l0;groupNew[g]+=l1;validation++;heldout=Math.min(100000000,heldout+1);
        if(validation<VALIDATE)return false;
        lastOld=(float)(championLoss/validation);lastNew=(float)(candidateLoss/validation);
        // Both frozen models have seen exactly the same fresh validation examples.
        boolean better=candidateLoss<championLoss*.95-.0001&&candidateUnsafe<=championUnsafe;
        for(int i=0;i<groupN.length;i++)if(trainedGroups[i]>=4&&groupN[i]<3||groupN[i]>=3&&groupNew[i]>groupOld[i]*1.12+.015*groupN[i])better=false;
        if(better){copy(challenger,champion);promotions++;}else rejections++;
        start(champion);return better;
    }
    private void remember(float[] s,int a,float[] t,float r,double error){
        var bank=banks.get(a);if(bank.size()>=PER_ACTION)bank.removeFirst();bank.addLast(new Episode(s.clone(),a,t.clone(),r,(float)Math.min(2,error+.1+Math.abs(r)*.25)));
    }
    private void rehearse(){
        for(int pass=0;pass<banks.size();pass++){
            int i=turn;turn=(turn+1)%banks.size();var bank=banks.get(i);if(bank.isEmpty())continue;
            // Alternate recent and high-error examples across action types.
            Episode best=bank.peekLast();if((trained&1)==0)for(Episode e:bank)if(e.priority>best.priority)best=e;
            challenger.train(best.state,best.action,best.next,best.reward);return;
        }
    }
    int serializedBytes(){try{var b=new ByteArrayOutputStream();write(new DataOutputStream(b));return b.size();}catch(IOException e){throw new IllegalStateException(e);}}
    void write(DataOutputStream out)throws IOException{
        for(int x:new int[]{verified,trained,validation,turn,promotions,rejections,heldout,recentCount})out.writeInt(x);
        for(double x:new double[]{championLoss,candidateLoss,championUnsafe,candidateUnsafe,recentReward,recentError,lastOld,lastNew})out.writeDouble(x);
        for(int i=0;i<4;i++){out.writeInt(groupN[i]);out.writeInt(trainedGroups[i]);out.writeDouble(groupOld[i]);out.writeDouble(groupNew[i]);}
        out.writeBoolean(challenger!=null);if(challenger!=null){AdaptiveBrain.write(out,challenger.w);for(int c:challenger.counts)out.writeInt(c);}
        for(var bank:banks){out.writeInt(bank.size());for(Episode e:bank){AdaptiveBrain.write(out,e.state);AdaptiveBrain.write(out,e.next);out.writeFloat(e.reward);out.writeFloat(e.priority);}}
    }
    private static int count(DataInputStream in,int max)throws IOException{int v=in.readInt();if(v<0||v>max)throw new IOException("count");return v;}
    private static double value(DataInputStream in)throws IOException{double v=in.readDouble();if(!Double.isFinite(v)||Math.abs(v)>100000000)throw new IOException("value");return v;}
    static LearningSupervisor read(DataInputStream in)throws IOException{
        var m=new LearningSupervisor();m.verified=count(in,100000000);m.trained=count(in,TRAIN);m.validation=count(in,VALIDATE-1);m.turn=count(in,LearnedDynamics.ACTIONS-1);
        m.promotions=count(in,100000000);m.rejections=count(in,100000000);m.heldout=count(in,100000000);m.recentCount=count(in,100000000);
        m.championLoss=value(in);m.candidateLoss=value(in);m.championUnsafe=value(in);m.candidateUnsafe=value(in);m.recentReward=value(in);m.recentError=value(in);m.lastOld=(float)value(in);m.lastNew=(float)value(in);
        for(int i=0;i<4;i++){m.groupN[i]=count(in,VALIDATE);m.trainedGroups[i]=count(in,TRAIN);m.groupOld[i]=value(in);m.groupNew[i]=value(in);}
        if(in.readBoolean()){m.challenger=new LearnedDynamics();AdaptiveBrain.read(in,m.challenger.w);for(int i=0;i<LearnedDynamics.ACTIONS;i++)m.challenger.counts[i]=count(in,1000000);}
        else if(m.trained!=0||m.validation!=0)throw new IOException("candidate absent");
        for(int a=0;a<m.banks.size();a++){int n=count(in,PER_ACTION);for(int i=0;i<n;i++){float[] s=new float[LearnedDynamics.STATE],t=new float[s.length];AdaptiveBrain.read(in,s);AdaptiveBrain.read(in,t);float r=AdaptiveBrain.readWeight(in),p=AdaptiveBrain.readWeight(in);if(Math.abs(r)>1||p<0||p>2)throw new IOException("episode");m.banks.get(a).add(new Episode(s,a,t,r,p));}}
        return m;
    }
}
