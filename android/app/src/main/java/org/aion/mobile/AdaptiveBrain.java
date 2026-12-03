package org.aion.mobile;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;

/** Orchestrates learned world model, PUCT, PPO, SAC, routed council and replay.
 * All training examples derive from outcomes verified by OnlinePolicy.
 */
final class AdaptiveBrain {
    LearnedDynamics dynamics=new LearnedDynamics();
    ClippedActor actor=new ClippedActor();
    ContinuousSAC sac=new ContinuousSAC();
    RoleCouncil council=new RoleCouncil();
    SessionMemory memory=new SessionMemory();
    private final Random random=new Random(7003);
    private record Provenance(OnlinePolicy.State before,String arm,boolean[] mask,int action,float log){}
    private Provenance proposed,executed;
    int decisions,searches;
    private static final int MAGIC=0x41425231;
    OnlinePolicy.Choice select(List<OnlinePolicy.Choice> choices,double[] scores){
        proposed=null;int best=0;
        for(int i=1;i<choices.size();i++)if(scores[i]>scores[best])best=i;
        var first=choices.get(best);
        if(!MatchPolicy.inMatch(first.before().stage())||dynamics.samples()<24)return first;
        float[] s=LearnedDynamics.state(first.before());boolean[] mask=new boolean[LearnedDynamics.ACTIONS];
        int[] pick=new int[mask.length];Arrays.fill(pick,-1);
        for(int i=0;i<choices.size();i++){
            var c=choices.get(i);if(!supports(c))continue;
            int a=LearnedDynamics.action(c);mask[a]=true;
            if(pick[a]<0||scores[i]>scores[pick[a]])pick[a]=i;
        }
        float[] p=actor.probabilities(s,mask);int n=0;for(boolean b:mask)if(b)n++;
        if(n==0)return first;
        decisions++;
        if(n>=2 && decisions%4==0){
            // On-policy sample; record exact likelihood and allowed action set.
            double u=random.nextDouble();int a=-1;
            for(int k=0;k<p.length;k++)if(mask[k]){a=k;u-=p[k];if(u<=0)break;}
            var c=choices.get(pick[a]);proposed=new Provenance(c.before(),c.arm(),mask.clone(),a,(float)Math.log(Math.max(1e-8,p[a])));
            return sac.refine(c);
        }
        int[] visits=dynamics.search(s,mask,p,actor,32);searches++;
        for(int i=0;i<choices.size();i++){
            var c=choices.get(i);if(!supports(c))continue;
            int a=LearnedDynamics.action(c);scores[i]+=.35*visits[a]/32.0+.30*council.score(s,a);
        }
        for(int i=0;i<choices.size();i++)if(scores[i]>scores[best])best=i;
        return sac.refine(choices.get(best));
    }
    static boolean supports(OnlinePolicy.Choice c){return CombatNetwork.supports(c)||c.arm().startsWith("move")&&c.before().player()!=null&&c.before().goal()!=null;}
    void completed(OnlinePolicy.Choice c){
        executed=proposed!=null && proposed.before==c.before() && proposed.arm.equals(c.arm())?proposed:null;
        proposed=null;
        if(MatchPolicy.inMatch(c.before().stage())){
            memory.add(SessionMemory.Kind.TACTIC,c.arm(),c.move().dx(),c.move().dy(),c.move().duration());
            if(c.move().name().contains("Compra"))memory.add(SessionMemory.Kind.ECONOMY,"purchase");
        }
    }
    void observe(OnlinePolicy.Choice c,OnlinePolicy.State next,double reward){
        float[] s=LearnedDynamics.state(c.before()),t=LearnedDynamics.state(next);
        int a=LearnedDynamics.action(c);float r=(float)reward;
        // Intrinsic prediction-error reward: only visible, confirmed forward movement gets novelty.
        // The externally observed outcome still dominates.
        if(c.arm().startsWith("move") && reward>0){
            var prediction=dynamics.predict(s,a);double error=0;
            for(int j=0;j<t.length;j++)error+=Math.abs(t[j]-prediction.next()[j]);
            float novelty=(float)Math.min(.15,error/t.length*.5);
            r=LearnedDynamics.clip(r+novelty,-1,1);
        }
        dynamics.observe(s,a,t,r);actor.valueUpdate(s,t,r);council.train(s,a,t,r);
        if(executed!=null&&executed.before==c.before()&&executed.arm.equals(c.arm())){
            actor.add(new ClippedActor.Sample(s,executed.mask,executed.action,executed.log,r,t));
        }
        executed=null;
        float[] motor=ContinuousSAC.motor(c.move());boolean move=c.arm().startsWith("move");
        if(move)sac.train(s,motor,r,t);
        float[] data=new float[2*LearnedDynamics.STATE+6];
        System.arraycopy(s,0,data,0,s.length);System.arraycopy(t,0,data,s.length,t.length);
        int i=2*s.length;data[i]=a;data[i+1]=r;data[i+2]=move?1:0;System.arraycopy(motor,0,data,i+3,3);
        memory.add(SessionMemory.Kind.EPISODE,c.arm(),data);
        // Small bounded replay batch, sampled across prior contexts; PPO is never replayed.
        var past=memory.sample(SessionMemory.Kind.EPISODE,random);
        if(past!=null&&memory.size(SessionMemory.Kind.EPISODE)>=12)replay(past.data());
        if(dynamics.samples()%16==0)memory.add(SessionMemory.Kind.CHECKPOINT,"model",dynamics.samples(),sac.updates,actor.batches,council.activeRoles());
    }
    private void replay(float[] d){
        int n=LearnedDynamics.STATE;if(d.length!=2*n+6)return;int a=(int)d[2*n];
        if(a<0||a>=LearnedDynamics.ACTIONS)return;
        float[] s=Arrays.copyOfRange(d,0,n),t=Arrays.copyOfRange(d,n,2*n);float reward=d[2*n+1];
        dynamics.train(s,a,t,reward);council.train(s,a,t,reward);
        if(d[2*n+2]>.5f)sac.train(s,Arrays.copyOfRange(d,2*n+3,2*n+6),reward,t);
    }
    static float readWeight(DataInputStream input)throws IOException{
        float f=input.readFloat();if(!Float.isFinite(f)||Math.abs(f)>1000)throw new IOException("weight");return f;
    }
    static void write(DataOutputStream out,float[] a)throws IOException{for(float x:a)out.writeFloat(x);}
    static void read(DataInputStream in,float[] a)throws IOException{for(int i=0;i<a.length;i++)a[i]=readWeight(in);}
    byte[] snapshot(){
        try{
            var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeInt(MAGIC);
            write(out,dynamics.w);for(int n:dynamics.counts)out.writeInt(n);
            write(out,actor.actor);write(out,actor.critic);out.writeInt(actor.batches);
            write(out,sac.actor);write(out,sac.q1);write(out,sac.q2);write(out,sac.t1);write(out,sac.t2);out.writeInt(sac.updates);
            council.write(out);memory.write(out);out.flush();
            byte[] body=bytes.toByteArray();CRC32 crc=new CRC32();crc.update(body);out.writeLong(crc.getValue());out.flush();return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    boolean restore(byte[] bytes){
        if(bytes.length<12||bytes.length>4_000_000)return false;
        CRC32 crc=new CRC32();crc.update(bytes,0,bytes.length-8);
        try{
            var check=new DataInputStream(new ByteArrayInputStream(bytes,bytes.length-8,8));
            if(check.readLong()!=crc.getValue())return false;
            var in=new DataInputStream(new ByteArrayInputStream(bytes,0,bytes.length-8));
            if(in.readInt()!=MAGIC)return false;
            var d=new LearnedDynamics();var p=new ClippedActor();var sc=new ContinuousSAC();var co=new RoleCouncil();
            read(in,d.w);for(int i=0;i<d.counts.length;i++){d.counts[i]=in.readInt();if(d.counts[i]<0||d.counts[i]>1000000)return false;}
            read(in,p.actor);read(in,p.critic);p.batches=in.readInt();if(p.batches<0)return false;
            read(in,sc.actor);read(in,sc.q1);read(in,sc.q2);read(in,sc.t1);read(in,sc.t2);sc.updates=in.readInt();if(sc.updates<0)return false;
            co.read(in);SessionMemory mem=SessionMemory.read(in);if(in.read()!=-1)return false;
            dynamics=d;actor=p;sac=sc;council=co;memory=mem;return true;
        }catch(IOException|RuntimeException e){return false;}
    }
}
