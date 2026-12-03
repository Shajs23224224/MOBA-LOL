package org.aion.mobile;
import java.io.*;
import java.util.*;

/** Lightweight online neural appearance head. Learns only from external pseudo-labels, never its predictions. */
final class OnlineVision {
    static final int INPUT=8*8*3,HIDDEN=48,MAX=192,VAL=64;
    private static final int MAGIC=0x41564e32;
    private final ArrayList<Sample> replay=new ArrayList<>(), validation=new ArrayList<>();
    private final Random random=new Random(73);
    private float[] weights=new float[(INPUT+1)*HIDDEN+HIDDEN+1];
    private int samples,accepted,attempts;
    private long lastBlock=Long.MIN_VALUE;
    private record Sample(float[] x,int label,long hash){}
    record Metrics(double loss,double allyRecall,double hostileRecall,int ally,int hostile){
        double balanced(){return (allyRecall+hostileRecall)/2;}
    }
    OnlineVision(){for(int i=0;i<weights.length;i++)weights[i]=(random.nextFloat()-.5f)*.08f;}
    int samples(){return samples;} int accepted(){return accepted;} int attempts(){return attempts;}
    int validationSize(){return validation.size();}
    boolean ready(){return accepted>0&&eligible(metrics(weights));}
    private static boolean valid(float[] x){if(x.length!=INPUT)return false;for(float v:x)if(!Float.isFinite(v)||v<0||v>1)return false;return true;}
    private static boolean nearDuplicate(float[] a,float[] b){double sum=0;for(int i=0;i<a.length;i++){sum+=Math.abs(a[i]-b[i]);if(sum>a.length*.018)return false;}return true;}
    private static long fingerprint(float[] x){long h=0xcbf29ce484222325L;for(float value:x){h^=Math.round(value*15);h*=0x100000001b3L;}return h;}
    /** Distinct temporal blocks are reserved for validation, independently of predictions. */
    boolean observe(float[] x,int label,long block){
        if(!valid(x)||label<0||label>1)return false;
        long hash=fingerprint(x);
        for(var list:List.of(replay,validation))for(var s:list)if(s.hash==hash||nearDuplicate(s.x,x))return false;
        ArrayList<Sample> destination=Math.floorMod(block,5)==4?validation:replay;
        int limit=destination==validation?VAL:MAX,count=0,index=-1;
        for(int i=0;i<destination.size();i++)if(destination.get(i).label==label){if(index<0)index=i;count++;}
        if(count>=limit)destination.remove(index);
        destination.add(new Sample(x.clone(),label,hash));samples++;
        return true;
    }
    private static double sigmoid(double z){return 1/(1+Math.exp(-Math.max(-30,Math.min(30,z))));}
    private static float[] hidden(float[] w,float[] x){
        float[] h=new float[HIDDEN];
        for(int j=0;j<HIDDEN;j++){int at=j*(INPUT+1);double a=w[at+INPUT];for(int i=0;i<INPUT;i++)a+=w[at+i]*x[i];h[j]=(float)Math.tanh(a);}
        return h;
    }
    private static double probability(float[] w,float[] x){
        float[] h=hidden(w,x);int o=(INPUT+1)*HIDDEN;double z=w[o+HIDDEN];for(int j=0;j<HIDDEN;j++)z+=w[o+j]*h[j];return sigmoid(z);
    }
    double hostile(float[] x){return valid(x)?probability(weights,x):.5;}
    private static void step(float[] w,Sample s){
        float[] h=hidden(w,s.x);int offset=(INPUT+1)*HIDDEN;double z=w[offset+HIDDEN];
        for(int j=0;j<HIDDEN;j++)z+=w[offset+j]*h[j];
        double delta=sigmoid(z)-s.label,rate=.018;
        for(int j=0;j<HIDDEN;j++){double d=delta*w[offset+j]*(1-h[j]*h[j]);int at=j*(INPUT+1);
            for(int i=0;i<INPUT;i++)w[at+i]-=rate*(d*s.x[i]+.0003*w[at+i]);
            w[at+INPUT]-=rate*d;w[offset+j]-=rate*(delta*h[j]+.0003*w[offset+j]);}
        w[offset+HIDDEN]-=rate*delta;
    }
    Metrics metrics(){return metrics(weights);}
    private Metrics metrics(float[] w){
        int a=0,b=0,correctA=0,correctB=0;double loss=0;
        for(var s:validation){double p=probability(w,s.x);if(s.label==0){a++;if(p<.5)correctA++;}else{b++;if(p>=.5)correctB++;}
            loss-=Math.log(Math.max(1e-8,s.label==1?p:1-p));}
        return new Metrics(loss/Math.max(1,validation.size()),correctA/(double)Math.max(1,a),correctB/(double)Math.max(1,b),a,b);
    }
    private static boolean eligible(Metrics m){return m.ally>=8&&m.hostile>=8&&m.allyRecall>=.8&&m.hostileRecall>=.8;}
    /** Small balanced replay batch. New parameters are committed only after held-out checks. */
    boolean train(long block){
        if(block==lastBlock)return false;lastBlock=block;
        ArrayList<Sample> a=new ArrayList<>(),b=new ArrayList<>();
        for(var s:replay)(s.label==0?a:b).add(s);
        Metrics baseline=metrics();if(a.size()<16||b.size()<16||baseline.ally<8||baseline.hostile<8)return false;
        attempts++;float[] candidate=weights.clone();
        for(int i=0;i<192;i++){var bank=i%2==0?a:b;step(candidate,bank.get(random.nextInt(bank.size())));}
        Metrics next=metrics(candidate);
        if(eligible(next)&&next.loss+0.0001<baseline.loss&&next.balanced()+.0001>=baseline.balanced()
            &&next.allyRecall+.0001>=baseline.allyRecall&&next.hostileRecall+.0001>=baseline.hostileRecall){
            weights=candidate;accepted++;return true;
        }return false;
    }
    byte[] snapshot()throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);out.writeInt(samples);out.writeInt(accepted);out.writeInt(attempts);
            for(float v:weights)out.writeFloat(v);
            for(var list:List.of(replay,validation)){out.writeInt(list.size());for(var s:list){out.writeByte(s.label);for(float v:s.x)out.writeFloat(v);}}
        }return bytes.toByteArray();
    }
    static OnlineVision restore(byte[] bytes)throws IOException{
        OnlineVision model=new OnlineVision();
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            int magic=in.readInt();boolean legacy=magic==0x41564e31;if(magic!=MAGIC&&!legacy)throw new IOException("vision version");
            model.samples=in.readInt();model.accepted=in.readInt();model.attempts=in.readInt();
            if(model.samples<0||model.accepted<0||model.attempts<model.accepted)throw new IOException("vision counts");
            float[] weights=legacy?new float[(INPUT+1)*24+25]:model.weights;
            for(int i=0;i<weights.length;i++){float v=in.readFloat();if(!Float.isFinite(v)||Math.abs(v)>20)throw new IOException("vision weights");weights[i]=v;}
            if(legacy)ModelCapacity.widen(weights,model.weights,INPUT,24,HIDDEN,1);
            for(var list:List.of(model.replay,model.validation)){int limit=list==model.replay?MAX:VAL,n=in.readInt();if(n<0||n>2*limit)throw new IOException("vision size");
                int[] counts=new int[2];
                for(int i=0;i<n;i++){int label=in.readUnsignedByte();float[] x=new float[INPUT];for(int j=0;j<INPUT;j++)x[j]=in.readFloat();
                    if(label>1||!valid(x)||++counts[label]>limit)throw new IOException("vision sample");
                    list.add(new Sample(x,label,fingerprint(x)));}
            }
            if(in.read()!=-1)throw new IOException("vision trailing data");
        }return model;
    }
}
