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
    WorldReasoner world=new WorldReasoner();
    CombatPredictor combatPrediction=new CombatPredictor();
    LearningSupervisor learning=new LearningSupervisor();
    PerformanceLedger performance=new PerformanceLedger();
    AdaptiveBrain(){combatPrediction.metrics=performance;}
    private final Random random=new Random(7003);
    private record Provenance(OnlinePolicy.State before,String arm,boolean[] mask,int action,float log){}
    private Provenance proposed,executed;
    int decisions,searches;
    private static final int MAGIC=0x41425237;
    OnlinePolicy.Choice select(List<OnlinePolicy.Choice> choices,double[] scores){
        proposed=null;double[] contextual=world.bonuses(choices);for(int i=0;i<scores.length;i++)scores[i]+=contextual[i];int best=0;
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
        if(n>=2 && s[1]>.30f && decisions%learning.explorationInterval()==0){
            // On-policy sample; record exact likelihood and allowed action set.
            double u=random.nextDouble();int a=-1;
            for(int k=0;k<p.length;k++)if(mask[k]){a=k;u-=p[k];if(u<=0)break;}
            var c=choices.get(pick[a]);proposed=new Provenance(c.before(),c.arm(),mask.clone(),a,(float)Math.log(Math.max(1e-8,p[a])));
            return learning.trust()>.50?sac.refine(c):c;
        }
        int[] visits=dynamics.search(s,mask,p,actor,64);searches++;
        for(int i=0;i<choices.size();i++){
            var c=choices.get(i);if(!supports(c))continue;
            int a=LearnedDynamics.action(c);scores[i]+=learning.trust()*(.35*visits[a]/64.0)+.30*council.score(s,a);
        }
        for(int i=0;i<choices.size();i++)if(scores[i]>scores[best])best=i;
        return learning.trust()>.50?sac.refine(choices.get(best)):choices.get(best);
    }
    // Non-sampling planning bonus for hero-specific legal candidates. It never invents new actions.
    double[] tacticalBonuses(List<OnlinePolicy.Choice> choices){
        double[] bonus=world.bonuses(choices);if(choices.isEmpty()||dynamics.samples()<24)return bonus;
        float[] s=LearnedDynamics.state(choices.get(0).before());boolean[] legal=new boolean[LearnedDynamics.ACTIONS];
        for(var c:choices)if(supports(c))legal[LearnedDynamics.action(c)]=true;
        int legalCount=0;for(boolean permitted:legal)if(permitted)legalCount++;
        if(legalCount==0)return bonus;
        // Bounded combat PUCT; each new observation replans. Identical action
        // classes share their predicted transition rather than rerunning it for
        // each aim variant.
        int budget=legalCount==1?8:24;
        int[] visits=dynamics.search(s,legal,actor.probabilities(s,legal),actor,budget);searches++;
        double[] byAction=new double[legal.length];
        for(int a=0;a<legal.length;a++){
            if(!legal[a]||dynamics.counts[a]<3)continue;
            var predicted=dynamics.predict(s,a);float confidence=dynamics.counts[a]/(dynamics.counts[a]+12f);
            double trade=(s[2]-predicted.next()[2])-(s[1]-predicted.next()[1])*1.5;
            byAction[a]=learning.trust()*confidence*(.32*visits[a]/budget+.28*predicted.reward()+.4*trade+.25*council.score(s,a));
        }
        for(int i=0;i<choices.size();i++)if(supports(choices.get(i)))bonus[i]+=byAction[LearnedDynamics.action(choices.get(i))];
        return bonus;
    }
    static boolean movement(OnlinePolicy.Choice c){return c.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK")||c.arm().equals("skill2travel")||c.arm().equals("skill2dodge")||c.arm().equals("skill2escape");}
    static boolean supports(OnlinePolicy.Choice c){return CombatNetwork.supports(c)||c.before().structure()!=null&&TargetSafety.offensive(c)&&c.arm().startsWith("tower/")||movement(c)&&c.before().player()!=null&&(c.before().goal()!=null||c.before().map()!=null||c.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK"));}
    void completed(OnlinePolicy.Choice c){
        executed=proposed!=null && proposed.before==c.before() && proposed.arm.equals(c.arm())?proposed:null;
        proposed=null;
        if(MatchPolicy.inMatch(c.before().stage())){
            memory.add(SessionMemory.Kind.TACTIC,c.arm(),c.move().dx(),c.move().dy(),c.move().duration());
            memory.add(SessionMemory.Kind.MOTOR,c.arm(),ContinuousSAC.motor(c.move()));
            if(c.move().name().contains("Compra"))memory.add(SessionMemory.Kind.ECONOMY,"purchase");
        }
    }
    boolean observe(OnlinePolicy.Choice c,OnlinePolicy.State next,double reward){
        float[] s=LearnedDynamics.state(c.before()),t=LearnedDynamics.state(next);
        int a=LearnedDynamics.action(c);float r=(float)reward;
        world.learn(c,next,r);
        // Intrinsic prediction-error reward: only visible, confirmed forward movement gets novelty.
        // The externally observed outcome still dominates.
        if(c.arm().startsWith("move") && reward>0){
            var prediction=dynamics.predict(s,a);double error=0;
            for(int j=0;j<t.length;j++)error+=Math.abs(t[j]-prediction.next()[j]);
            float novelty=(float)Math.min(.15,error/t.length*.5);
            r=LearnedDynamics.clip(r+novelty,-1,1);
        }
        var forecast=dynamics.predict(s,a);float error=0;for(int k=0;k<t.length;k++)error+=Math.abs(t[k]-forecast.next()[k]);
        memory.add(SessionMemory.Kind.PREDICTION,c.arm(),forecast.reward(),r);
        memory.add(SessionMemory.Kind.UNCERTAINTY,c.arm(),error/t.length,Math.abs(r-forecast.reward()));
        memory.add(SessionMemory.Kind.REWARD,c.arm(),r);
        boolean promoted=learning.observe(dynamics,s,a,t,(float)reward);actor.valueUpdate(s,t,r);council.train(s,a,t,r);
        if(executed!=null&&executed.before==c.before()&&executed.arm.equals(c.arm())){
            actor.add(new ClippedActor.Sample(s,executed.mask,executed.action,executed.log,r,t));
        }
        executed=null;
        float[] motor=ContinuousSAC.motor(c.move());boolean move=movement(c);
        if(move)sac.train(s,motor,r,t);
        float[] data=new float[2*LearnedDynamics.STATE+6];
        System.arraycopy(s,0,data,0,s.length);System.arraycopy(t,0,data,s.length,t.length);
        int i=2*s.length;data[i]=a;data[i+1]=r;data[i+2]=move?1:0;System.arraycopy(motor,0,data,i+3,3);
        memory.add(SessionMemory.Kind.EPISODE,c.arm(),data);
        // Small bounded replay batch, sampled across prior contexts; PPO is never replayed.
        for(int j=0;j<2;j++){var past=memory.sample(SessionMemory.Kind.EPISODE,random);
        if(past!=null&&memory.size(SessionMemory.Kind.EPISODE)>=12)replay(past.data());}
        if(learning.verified()%16==0||promoted)memory.add(SessionMemory.Kind.CHECKPOINT,"model",dynamics.samples(),sac.updates,actor.batches,council.activeRoles());
        return promoted;
    }
    private void replay(float[] d){
        int n=LearnedDynamics.STATE;if(d.length!=2*n+6)return;int a=(int)d[2*n];
        if(a<0||a>=LearnedDynamics.ACTIONS)return;
        float[] s=Arrays.copyOfRange(d,0,n),t=Arrays.copyOfRange(d,n,2*n);float reward=d[2*n+1];
        council.train(s,a,t,reward);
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
            council.write(out);memory.write(out);world.write(out);combatPrediction.write(out);learning.write(out);performance.write(out);out.flush();
            byte[] body=bytes.toByteArray();CRC32 crc=new CRC32();crc.update(body);out.writeLong(crc.getValue());out.flush();return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    boolean restore(byte[] bytes){
        if(bytes.length<12||bytes.length>8_000_000)return false;
        CRC32 crc=new CRC32();crc.update(bytes,0,bytes.length-8);
        try{
            var check=new DataInputStream(new ByteArrayInputStream(bytes,bytes.length-8,8));
            if(check.readLong()!=crc.getValue())return false;
            var in=new DataInputStream(new ByteArrayInputStream(bytes,0,bytes.length-8));
            int format=in.readInt();boolean legacy=format==0x41425231;boolean old=legacy||format==0x41425232;boolean previous=format==0x41425233;boolean v4=format==0x41425234;boolean v5=format==0x41425235;boolean v6=format==0x41425236;if(format!=MAGIC&&!old&&!previous&&!v4&&!v5&&!v6)return false;
            var d=new LearnedDynamics();var p=new ClippedActor();var sc=new ContinuousSAC();var co=new RoleCouncil();
            if(old)ModelCapacity.readExpanded(in,d.w,18,LearnedDynamics.INPUT,legacy?24:48,LearnedDynamics.HIDDEN,LearnedDynamics.OUTPUT);else read(in,d.w);for(int i=0;i<(old?8:d.counts.length);i++){d.counts[i]=in.readInt();if(d.counts[i]<0||d.counts[i]>1000000)return false;}
            if(old){ModelCapacity.readRows(in,p.actor,8,legacy?11:ClippedActor.D,ClippedActor.D);if(legacy)ModelCapacity.readRows(in,p.critic,1,11,ClippedActor.D);else read(in,p.critic);}else{read(in,p.actor);read(in,p.critic);}p.batches=in.readInt();if(p.batches<0)return false;
            if(legacy){ModelCapacity.readRows(in,sc.actor,ContinuousSAC.A*2,11,ContinuousSAC.D);for(float[] w:new float[][]{sc.q1,sc.q2,sc.t1,sc.t2})ModelCapacity.readWidened(in,w,ContinuousSAC.IN,16,ContinuousSAC.H,1);}else{read(in,sc.actor);read(in,sc.q1);read(in,sc.q2);read(in,sc.t1);read(in,sc.t2);}sc.updates=in.readInt();if(sc.updates<0)return false;
            co.read(in,legacy);SessionMemory mem=SessionMemory.read(in,legacy);WorldReasoner nextWorld=(format==MAGIC||v4||v5||v6)?WorldReasoner.read(in):new WorldReasoner();CombatPredictor nextCombat=(format==MAGIC||v5||v6)?CombatPredictor.read(in,v5):new CombatPredictor();LearningSupervisor nextLearning=format==MAGIC?LearningSupervisor.read(in):new LearningSupervisor();PerformanceLedger nextPerformance=format==MAGIC?PerformanceLedger.read(in):new PerformanceLedger();if(in.read()!=-1)return false;
            dynamics=d;actor=p;sac=sc;council=co;memory=mem;world=nextWorld;combatPrediction=nextCombat;learning=nextLearning;performance=nextPerformance;combatPrediction.metrics=performance;return true;
        }catch(IOException|RuntimeException e){return false;}
    }
}
