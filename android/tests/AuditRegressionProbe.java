package org.aion.mobile;
import java.util.*;
import java.io.*;
import java.util.zip.CRC32;
import static org.aion.mobile.MatchPolicy.*;
final class AuditRegressionProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static List<Control> fight(int x,int hp,int kills){
        var c=new ArrayList<Control>(List.of(new Control("PLAYER",400,200,48),new Control("JOYSTICK",150,400),new Control("ATTACK",850,400)));
        if(x>0)c.add(new Control("ENEMY",x,200,hp));
        if(kills>=0)c.add(new Control("HUD/KILLS",810,20,kills));
        return c;
    }
    static OnlinePolicy.Choice attack(OnlinePolicy.State s){return new OnlinePolicy.Choice(new Move("Ataque",new Control("ATTACK",850,400),0,0,80),"attack",s);}
    static byte[] previousSnapshot(AdaptiveBrain b)throws IOException{
        var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeInt(0x41425232);
        for(int j=0;j<48;j++){int row=j*(LearnedDynamics.INPUT+1);for(int i=0;i<18;i++)out.writeFloat(b.dynamics.w[row+i]);out.writeFloat(b.dynamics.w[row+LearnedDynamics.INPUT]);}
        for(int i=(LearnedDynamics.INPUT+1)*48;i<b.dynamics.w.length;i++)out.writeFloat(b.dynamics.w[i]);
        for(int i=0;i<8;i++)out.writeInt(b.dynamics.counts[i]);
        for(int i=0;i<8*ClippedActor.D;i++)out.writeFloat(b.actor.actor[i]);
        AdaptiveBrain.write(out,b.actor.critic);out.writeInt(b.actor.batches);
        for(float[] a:new float[][]{b.sac.actor,b.sac.q1,b.sac.q2,b.sac.t1,b.sac.t2})AdaptiveBrain.write(out,a);out.writeInt(b.sac.updates);
        b.council.write(out);b.memory.write(out);out.flush();CRC32 crc=new CRC32();crc.update(bytes.toByteArray());out.writeLong(crc.getValue());out.flush();return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());var tracker=new TargetTracker();
        var f=fight(450,40,0);var s=tracker.track(f,OnlinePolicy.State.from(f,1000),1000);
        learner.completed(attack(s),1100);
        var other=fight(520,10,0);var changed=tracker.track(other,OnlinePolicy.State.from(other,1000),1400);
        check(s.targetId()!=changed.targetId(),"different enemy must get another identity");
        learner.observe(changed,1400);check(learner.brain.dynamics.samples()==0,"no false damage reward");
        learner.completed(attack(changed),1500);
        var lost=fight(0,0,0);learner.observe(tracker.track(lost,OnlinePolicy.State.from(lost,1000),1800),1800);
        check(learner.brain.dynamics.samples()==0&&learner.brain.memory.size(SessionMemory.Kind.OUTCOME)==1,"occlusion is not a kill");
        f=fight(450,25,0);s=tracker.track(f,OnlinePolicy.State.from(f,1000),2100);learner.completed(attack(s),2200);
        var killed=fight(0,0,1);learner.observe(tracker.track(killed,OnlinePolicy.State.from(killed,1000),2500),2500);
        check(learner.brain.dynamics.samples()==1,"verified kill becomes real reward");
        var route=ObjectiveLearningProbe.frame(100,900,true,true);var rs=OnlinePolicy.State.from(route,1000);
        learner.siege.observe(route,rs,3000);learner.towers.observe(route,rs,3000);
        var move=learner.siege.plan(route,rs,learner.towers,3000);check(move!=null,"route planned");
        learner.completed(move,3100);var next=ObjectiveLearningProbe.frame(140,860,true,true);var ns=OnlinePolicy.State.from(next,1000);
        learner.siege.observe(next,ns,3500);learner.observe(ns,3500);
        check(learner.brain.dynamics.counts[11]==1,"real map navigation trains world model");
        var ids=new HashSet<Integer>();
        for(String a:List.of("move510","moveBack","moveKiteL","moveKiteR","siege/route","hunt","dodge/lateral")){
            ids.add(LearnedDynamics.action(new OnlinePolicy.Choice(move.move(),a,rs)));
        }
        check(ids.size()==7,"directional action families are distinct");
        var tower=new Control("ENEMY TURRET",520,240,45);var minion=new Control("ALLY MINION",530,245,12);
        var scene=new ArrayList<>(route);scene.add(tower);scene.add(minion);
        TargetSafety.sanitize(scene,1000);check(TargetSafety.hostileStructure(tower,scene,1000),"allied minion does not veto enemy turret");
        var allied=new Control("ALLY TURRET",522,242,45);scene.add(allied);check(!TargetSafety.hostileStructure(tower,scene,1000),"conflicting tower team veto remains");
        var lobby=new LobbyPolicy(LobbyPolicy.Mode.MANUAL,false);
        check(lobby.gameplay(List.of(new Control("PLAYER",450,250,48),new Control("JOYSTICK",150,400),new Control("MAP_ALLY_CORE",120,880),new Control("MAP_ENEMY_CORE",880,120))),"core plus player/joystick recognized");
        check(!LobbyPolicy.strongMenu(List.of(new Control("DEFEAT",400,100))),"isolated result word is not lobby");
        var restored=new AdaptiveBrain();check(restored.restore(learner.brain.snapshot())&&restored.dynamics.counts[11]==1,"new checkpoint round trip");
        var legacy=new AdaptiveBrain();var features=AdaptiveBrainProbe.s();legacy.dynamics.observe(features,2,features,.5f);
        var migrated=new AdaptiveBrain();check(migrated.restore(previousSnapshot(legacy)),"0.37 snapshot migration");
        check(migrated.dynamics.samples()==1&&migrated.dynamics.counts[2]==1&&Math.abs(legacy.dynamics.predict(features,2).reward()-migrated.dynamics.predict(features,2).reward())<1e-6,"0.37 predictions and counts retained");
        System.out.println("Audit regression: identity, occlusion, verified kill, neural navigation, distinct actions, tower ally/minion separation, lobby context and checkpoint OK");
    }
}
