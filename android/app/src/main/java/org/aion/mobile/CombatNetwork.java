package org.aion.mobile;

import java.nio.ByteBuffer;
import java.util.Random;

/** Bounded reward regressor shared across visible combat actions. */
final class CombatNetwork {
    static final int INPUT=16,HIDDEN=64,PARAMETERS=(INPUT+1)*HIDDEN+HIDDEN+1;
    private static final int OUT=(INPUT+1)*HIDDEN;
    final float[] weights=new float[PARAMETERS];
    private int updates;
    CombatNetwork(){
        Random random=new Random(184);
        for(int i=0;i<OUT;i++)weights[i]=(random.nextFloat()-.5f)*.4f;
    }
    static boolean supports(OnlinePolicy.Choice a){
        String k=a.arm();
        return a.before().enemy()!=null && (k.startsWith("move")||k.equals("attack")||k.startsWith("skill")||k.startsWith("aim/")||k.startsWith("cast/"));
    }
    private float[] features(OnlinePolicy.Choice a){
        var s=a.before();var m=a.move();var e=s.enemy();var p=s.player();
        float[] x=new float[INPUT];
        x[0]=(float)Math.max(0,Math.min(1,s.distance()*3));x[1]=p==null?0:p.barWidth()/48f;
        x[2]=e==null?0:e.barWidth()/48f;x[3]=s.objective()==null?0:1;
        x[4]=m.dx();x[5]=m.dy();x[6]=m.duration()/600f;
        x[7]=a.arm().equals("attack")?1:0;x[8]=a.arm().startsWith("move")?1:0;
        x[9]=a.arm().startsWith("skill")?1:0;x[10]=a.arm().startsWith("cast")?1:0;
        x[11]=a.arm().startsWith("aim")?1:0;
        x[12]=(float)m.control().x()/s.screenWidth();x[13]=(float)m.control().y()/s.screenWidth();
        if(e!=null&&p!=null){x[14]=(float)(e.x()-p.x())/s.screenWidth();x[15]=(float)(e.y()-p.y())/s.screenWidth();}
        return x;
    }
    private float forward(float[] x,float[] hidden){
        float sum=weights[PARAMETERS-1];
        for(int j=0;j<HIDDEN;j++){
            int base=j*(INPUT+1);float v=weights[base+INPUT];
            for(int i=0;i<INPUT;i++)v+=weights[base+i]*x[i];
            hidden[j]=(float)Math.tanh(v);sum+=weights[OUT+j]*hidden[j];
        }
        return (float)Math.tanh(sum);
    }
    float predict(OnlinePolicy.Choice a){return forward(features(a),new float[HIDDEN]);}
    void train(OnlinePolicy.Choice a,double reward){
        float[] x=features(a),h=new float[HIDDEN];float y=forward(x,h);
        float step=(float)(.025*(reward-y)*(1-y*y));
        for(int j=0;j<HIDDEN;j++){
            float grad=step*weights[OUT+j]*(1-h[j]*h[j]);int base=j*(INPUT+1);
            for(int i=0;i<INPUT;i++)weights[base+i]+=grad*x[i];
            weights[base+INPUT]+=grad;weights[OUT+j]+=step*h[j];
        }
        weights[PARAMETERS-1]+=step;updates++;
    }
    byte[] encode(){ByteBuffer b=ByteBuffer.allocate(4*(PARAMETERS+1));b.putInt(updates);for(float w:weights)b.putFloat(w);return b.array();}
    void restore(byte[] saved){
        int old=(INPUT+1)*32+32+1;
        if(saved.length!=4*(PARAMETERS+1)&&saved.length!=4*(old+1))return;
        ByteBuffer b=ByteBuffer.wrap(saved);int n=b.getInt();float[] next=new float[saved.length/4-1];
        for(int i=0;i<next.length;i++){next[i]=b.getFloat();if(!Float.isFinite(next[i]))return;}
        if(n<0)return;
        if(next.length==PARAMETERS)System.arraycopy(next,0,weights,0,PARAMETERS);
        else ModelCapacity.widen(next,weights,INPUT,32,HIDDEN,1);updates=n;
    }
}
