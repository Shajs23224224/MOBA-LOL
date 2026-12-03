package org.aion.mobile;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.CRC32;

/** Legacy layout fixtures exercise the actual migration path, not a model initialized from scratch. */
final class CapacityProbe {
    static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    static void zero(DataOutputStream o,int n)throws IOException{for(int i=0;i<n;i++)o.writeFloat(0);}
    static void net(DataOutputStream o,int in,int hidden,int out)throws IOException{zero(o,(in+1)*hidden+(hidden+1)*out);}
    static byte[] legacy()throws IOException{
        var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeInt(0x41425231);
        // Old dynamics: constant reward logit .4; all state deltas zero.
        zero(out,(18+1)*24+25*11-1);out.writeFloat(.4f);
        for(int i=0;i<8;i++)out.writeInt(i==2?27:0);
        // Old actor: only attack has positive bias.
        for(int i=0;i<88;i++)out.writeFloat(i==2*11+10?1:0);
        zero(out,11);out.writeInt(3);zero(out,66);
        for(int i=0;i<4;i++)net(out,13,16,1);out.writeInt(42);
        for(int i=0;i<101;i++){net(out,10,8,8);net(out,8,8,10);}
        for(int i=0;i<160;i++){out.writeInt(i==2?4:0);net(out,18,8,1);net(out,18,8,1);net(out,18,8,10);net(out,18,8,1);}
        for(int i=0;i<12;i++){out.writeInt(i==0?1:0);if(i==0){out.writeUTF("legacy HUD");out.writeInt(1);out.writeFloat(.5f);}}
        out.flush();CRC32 crc=new CRC32();crc.update(bytes.toByteArray());out.writeLong(crc.getValue());return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        check(RoleCouncil.ROLES==320&&RoleCouncil.ENCODERS==202&&TacticalExperts.COUNT==256&&SessionMemory.Kind.values().length==24,"doubled specialists");
        check(CombatNetwork.HIDDEN==64&&LearnedDynamics.HIDDEN==48&&OnlineVision.HIDDEN==48&&ContinuousSAC.H==32&&ClippedActor.D==22&&ContinuousSAC.D==22,"expanded hidden and features");
        check(Policy.newCombatPolicy().snapshot().length==8*Policy.PARAMETERS,"two tactical banks");
        var brain=new AdaptiveBrain();check(brain.restore(legacy()),"legacy brain migration");
        float[] s=AdaptiveBrainProbe.s();boolean[] legal=new boolean[8];legal[2]=legal[3]=true;
        check(Math.abs(brain.dynamics.predict(s,2).reward()-Math.tanh(.4))<1e-6,"old reward preserved");
        check(brain.actor.probabilities(s,legal)[2]>.7&&brain.actor.batches==3&&brain.sac.updates==42,"old RL preserved");
        check(brain.dynamics.samples()==27&&brain.council.activeRoles()==1&&brain.memory.size(SessionMemory.Kind.OBSERVATION)==1,"old experience preserved");
        var fresh=new AdaptiveBrain();check(fresh.restore(brain.snapshot()),"current migrated checkpoint");
        int n=(CombatNetwork.INPUT+1)*32+33;ByteBuffer buf=ByteBuffer.allocate(4*(n+1));buf.putInt(20);for(int i=0;i<n;i++)buf.putFloat(i==n-1?.4f:0);
        var model=new CombatNetwork();model.restore(buf.array());var controls=OnlinePolicyProbe.fight(30,28);var st=OnlinePolicy.State.from(controls,1000);var choice=new OnlinePolicy.Choice(new MatchPolicy().decide(controls,0),"attack",st);
        check(Math.abs(model.predict(choice)-Math.tanh(.4))<1e-6,"old combat model preserved");
        var vision=new ByteArrayOutputStream();var o=new DataOutputStream(vision);o.writeInt(0x41564e31);o.writeInt(0);o.writeInt(0);o.writeInt(0);zero(o,(OnlineVision.INPUT+1)*24+24);o.writeFloat(1);o.writeInt(0);o.writeInt(0);
        check(Math.abs(OnlineVision.restore(vision.toByteArray()).hostile(new float[OnlineVision.INPUT])-1/(1+Math.exp(-1)))<1e-7,"old vision preserved");
        var e=new TacticalExperts();var old=ByteBuffer.allocate(4*(1+128+128*TacticalExperts.STRIDE));old.putInt(0x54455831);for(int i=0;i<128;i++)old.putInt(10);for(int i=0;i<128*TacticalExperts.STRIDE;i++)old.putFloat(i%TacticalExperts.STRIDE==TacticalExperts.STRIDE-1?.4f:0);e.restore(old.array());
        check(Math.abs(e.predict(choice)-Math.tanh(.4))<1e-6,"old expert output preserved");
        for(int i=0;i<60;i++)e.train(choice,.8);check(e.predict(choice)>.6,"both specialist banks learn");
        for(int i=0;i<600;i++)brain.memory.add(SessionMemory.Kind.EPISODE,"replay",i);
        check(brain.memory.size(SessionMemory.Kind.EPISODE)==512,"replay bound");
        System.out.println("Capacity: 320 roles, 202 autoencoders, 256 experts, 24 memory types; legacy checkpoints and training verified");
    }
}
