package org.aion.mobile;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import static org.aion.mobile.MatchPolicy.*;

final class WorldReasoningProbe {
    static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
    static List<Control> map(int x,int y,boolean self,boolean terrain){
        var f=ObjectiveLearningProbe.frame(x,y,self,true);
        if(terrain)for(int gy=0;gy<18;gy++)for(int gx=0;gx<18;gx++)
            f.add(new Control("MAP_TERRAIN",(gx*1000+500)/18,(gy*1000+500)/18,gx==7?95:12));
        return f;
    }
    static OnlinePolicy.Choice move(OnlinePolicy.State s,float dx,float dy){return new OnlinePolicy.Choice(new Move("Andar",new Control("JOYSTICK",150,420),dx,dy,480),"siege/route",s);}
    static byte[] previous(AdaptiveBrain b)throws IOException{
        var buffer=new ByteArrayOutputStream();var out=new DataOutputStream(buffer);out.writeInt(0x41425233);
        AdaptiveBrain.write(out,b.dynamics.w);for(int n:b.dynamics.counts)out.writeInt(n);
        AdaptiveBrain.write(out,b.actor.actor);AdaptiveBrain.write(out,b.actor.critic);out.writeInt(b.actor.batches);
        for(float[] w:new float[][]{b.sac.actor,b.sac.q1,b.sac.q2,b.sac.t1,b.sac.t2})AdaptiveBrain.write(out,w);
        out.writeInt(b.sac.updates);b.council.write(out);b.memory.write(out);out.flush();
        CRC32 crc=new CRC32();crc.update(buffer.toByteArray());out.writeLong(crc.getValue());out.flush();return buffer.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        var learner=new OnlinePolicy(new OnlinePolicyProbe.Memory());var world=learner.brain.world;
        var f=map(350,650,true,true);var s=OnlinePolicy.State.from(f,1000);world.frame(f,s,1000);
        world.frame(f,s,2000);check(world.spatial.knownCells()==324,"terrain memory has observations from two frames");
        check(world.spatial.terrainCost(7,45,false)>60,"wall retained from observation");
        var choice=move(s,1,0);learner.completed(choice,2100);
        var after=map(350,650,true,false);var next=OnlinePolicy.State.from(after,1000);world.frame(after,next,2500);learner.observe(next,2500);
        check(world.samples()==1&&world.spatial.transitions()==1,"actual validated transition reaches both models");
        for(int i=0;i<5;i++){
            long now=3000+i*1000;world.frame(f,s,now);choice=move(s,1,0);learner.completed(choice,now+100);
            after=map(350,650,true,false);next=OnlinePolicy.State.from(after,1000);world.frame(after,next,now+500);learner.observe(next,now+500);
        }
        int east=MapOrientation.heading(1,0);check(world.spatial.edgeSamples(s.map(),east)==6&&world.spatial.edgePenalty(s.map(),east)>3,"learned obstruction increases route cost");
        var routeControls=new ArrayList<Control>(f);
        routeControls.add(new Control("PATH/0",1000,0,30));routeControls.add(new Control("PATH/1",924,383,30));
        var nav=new Navigation();nav.world=world.spatial;var rerouted=nav.steer(move(s,1,0),routeControls,s);
        check(rerouted.move().dy()>.20,"observed obstacle memory affects real steering");
        int old=world.spatial.transitions();world.frame(f,s,9000);learner.completed(move(s,0,-1),9100);
        var blind=map(0,0,false,false);blind.add(new Control("MAP_SELF_HINT",350,620));world.frame(blind,OnlinePolicy.State.from(blind,1000),9500);
        check(world.spatial.transitions()==old,"no empirical edge from predicted location");
        // Independent controlled benchmark for the contextual predictor, not game performance.
        var w=new WorldReasoner();var fight=new ArrayList<Control>(OnlinePolicyProbe.fight(40,35));fight.add(new Control("HUD/HP_PERCENT",400,200,80));fight.add(new Control("JOYSTICK",150,420));
        var combat=OnlinePolicy.State.from(fight,1000);float[] x=WorldReasoner.features(combat,fight);
        var attack=new OnlinePolicy.Choice(new Move("Ataque",get(fight,"ATTACK"),0,0,80),"attack",combat);
        var skill=new OnlinePolicy.Choice(new Move("Habilidad",new Control("SKILL 1",770,390),0,0,90),"skill1",combat);
        float[] good=x.clone(),bad=x.clone();good[2]=.15f;bad[10]=.35f;
        for(int i=0;i<240;i++){w.observe(x,2,ContinuousSAC.motor(attack.move()),good,.75f);w.observe(x,3,ContinuousSAC.motor(skill.move()),bad,-.65f);}
        var p=w.predict(x,2,ContinuousSAC.motor(attack.move()));var q=w.predict(x,3,ContinuousSAC.motor(skill.move()));
        check(p.reward()>.35&&q.reward()<-.35&&p.uncertainty()<.4,"ensemble separates action outcomes");
        var contrast=w.contrast(x,2,3);check(contrast.difference()>1.3&&contrast.confidence()>.7,"matched-context contrast");
        var unfamiliar=x.clone();unfamiliar[10]=.10f;check(w.contrast(unfamiliar,2,3).confidence()==0,"unseen context is not causal evidence");
        w.frame(fight,combat,1000);double[] bonuses=w.bonuses(List.of(attack,skill));
        check(bonuses[0]>bonuses[1]&&w.plans()==1,"contextual planning changes real candidate ranking");
        var brain=new AdaptiveBrain();brain.world=w;
        check(brain.select(List.of(attack,skill),new double[]{0,0}).arm().equals("attack"),"world model is wired into actual policy selection");
        var restored=new AdaptiveBrain();check(restored.restore(brain.snapshot())&&restored.world.samples()==480,"new world persisted");
        check(Math.abs(restored.world.predict(x,2,ContinuousSAC.motor(attack.move())).reward()-p.reward())<1e-6,"prediction restored");
        var spatialRestored=new AdaptiveBrain();check(spatialRestored.restore(learner.brain.snapshot()),"spatial checkpoint");
        spatialRestored.world.frame(f,s,10000);check(spatialRestored.world.spatial.knownCells()==324&&spatialRestored.world.spatial.edgeSamples(s.map(),east)==6,"spatial evidence persisted");
        var legacy=new AdaptiveBrain();legacy.dynamics.observe(AdaptiveBrainProbe.s(),2,AdaptiveBrainProbe.s(),.7f);
        var migrated=new AdaptiveBrain();check(migrated.restore(previous(legacy))&&migrated.dynamics.samples()==1&&migrated.world.samples()==0,"0.39 migration preserves prior brain");
        long begin=System.nanoTime();for(int i=0;i<200;i++)w.bonuses(List.of(attack,skill));
        System.out.printf(Locale.ROOT,"World: %d features, %d ensemble weights, forecast %.3f/%.3f, contrast %.2f, %d cells, %d confirmed edges, %.3f ms/plan JVM fixture%n",WorldReasoner.STATE,2*WorldReasoner.PARAMS,p.reward(),q.reward(),contrast.difference(),world.spatial.knownCells(),world.spatial.transitions(),(System.nanoTime()-begin)/1e6/200);
    }
}
