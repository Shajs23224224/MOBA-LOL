package org.aion.mobile;
import java.util.*;
public class OnlineVisionProbe {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static float[] sample(Random rng,int label){float[] x=new float[OnlineVision.INPUT];
        for(int i=0;i<x.length;i++)x[i]=(float)(.2+rng.nextDouble()*.22+(i%3==label? .48:0));return x;}
    public static void main(String[] args)throws Exception{
        OnlineVision v=new OnlineVision();Random rng=new Random(32);
        var one=sample(rng,0);check(v.observe(one,0,0),"record");check(!v.observe(one,0,4),"train/validation duplicate rejected");
        for(int i=0;i<80;i++){v.observe(sample(rng,0),0,0);v.observe(sample(rng,1),1,0);}
        check(!v.train(1),"no validation no promotion");
        for(int i=0;i<24;i++){v.observe(sample(rng,0),0,4);v.observe(sample(rng,1),1,4);}
        double pre=v.metrics().loss();for(int i=2;i<22;i++)v.train(i);
        check(v.accepted()>0&&v.ready(),"validated model");
        check(v.metrics().loss()<pre*.5,"loss improvement");
        int correct=0;for(int i=0;i<100;i++){int y=i%2;if((v.hostile(sample(rng,y))>=.5?1:0)==y)correct++;}
        check(correct>=95,"unseen examples");
        byte[] snapshot=v.snapshot();OnlineVision r=OnlineVision.restore(snapshot);
        check(r.samples()==v.samples()&&r.accepted()==v.accepted()&&Math.abs(v.hostile(one)-r.hostile(one))<1e-9,"restore");
        try{OnlineVision.restore(Arrays.copyOf(snapshot,snapshot.length-5));throw new AssertionError("corrupt accepted");}catch(java.io.IOException expected){}
        check(!TargetSafety.explicitEnemy("LEARNED/HOSTILE_APPEARANCE"),"unverified learning not target");
        System.out.printf(Locale.ROOT,"vision fixture validation loss %.4f -> %.4f, unseen %d/100, promotions %d, checkpoint %d bytes%n",pre,v.metrics().loss(),correct,v.accepted(),snapshot.length);
    }
}
