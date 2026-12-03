package org.aion.mobile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Portable Phase 8 ActorCritic inference, FP32. No action mapping or execution. */
public final class Policy {
    public static final int PARAMETERS = 34628;
    public static final int BYTES = 8 + PARAMETERS * 4 + 32;
    private final float[] w;
    private Policy secondary;
    static final int COMBAT_PARAMETERS=2*PARAMETERS;
    private Policy(float[] weights) { w = weights; }
    public static Policy load(InputStream input) throws IOException {
        byte[] data = new byte[BYTES];
        int off=0;
        while (off<data.length) {
            int n=input.read(data,off,data.length-off);
            if (n<0) throw new IOException("Truncated policy");
            if (n==0) continue;
            off+=n;
        }
        if (input.read()!=-1) throw new IOException("Unexpected trailing data");
        byte[] hash;
        try { hash=MessageDigest.getInstance("SHA-256").digest(Arrays.copyOf(data,BYTES-32)); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        if (!MessageDigest.isEqual(hash,Arrays.copyOfRange(data,BYTES-32,BYTES))) throw new IOException("Checksum mismatch");
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt()!=0x314e4941 || b.getInt()!=1) throw new IOException("Unsupported policy format");
        float[] weights=new float[PARAMETERS];
        for(int i=0;i<weights.length;i++) {
            weights[i]=b.getFloat();
            if (!Float.isFinite(weights[i]) || Math.abs(weights[i])>100) throw new IOException("Invalid weight");
        }
        return new Policy(weights);
    }
    /** Result layout: three logits, value, then 256 predicted features. */
    public float[] infer(float[] x) {
        if(x.length!=256) throw new IllegalArgumentException("256 features required");
        for(float v:x) if(!Float.isFinite(v)||Math.abs(v)>100) throw new IllegalArgumentException("Invalid feature");
        float[] h=hidden(x);
        return outputs(h);
    }
    private float[] hidden(float[] x){
        float[] a=linear(x,16448,4,256,-1);
        float[] h=linear(x,0,64,256,16384);
        float[] delta=linear(a,17472,64,4,-1);
        for(int i=0;i<64;i++) h[i]=(float)Math.tanh(h[i]+.25f*delta[i]);
        return h;
    }
    private float[] outputs(float[] h){
        float[] logits=linear(h,17728,3,64,17920);
        float[] value=linear(h,17923,1,64,17987);
        float[] prediction=linear(h,17988,256,64,34372);
        float[] out=new float[260];
        System.arraycopy(logits,0,out,0,3); out[3]=value[0];
        System.arraycopy(prediction,0,out,4,256);
        return out;
    }
    static Policy newCombatPolicy(){
        float[] weights=new float[PARAMETERS];
        java.util.Random rnd=new java.util.Random(2038);
        for(int i=0;i<17728;i++)weights[i]=(rnd.nextFloat()-.5f)*.4f;
        Policy result=new Policy(weights);float[] other=new float[PARAMETERS];
        for(int i=0;i<17728;i++)other[i]=(rnd.nextFloat()-.5f)*.4f;
        result.secondary=new Policy(other);return result;
    }
    byte[] snapshot(){
        ByteBuffer b=ByteBuffer.allocate(4*(secondary==null?PARAMETERS:COMBAT_PARAMETERS));
        for(float f:w)b.putFloat(f);if(secondary!=null)for(float f:secondary.w)b.putFloat(f);
        return b.array();
    }
    void resume(byte[] data){
        if(data.length!=4*PARAMETERS&&(secondary==null||data.length!=4*COMBAT_PARAMETERS))return;
        ByteBuffer b=ByteBuffer.wrap(data);
        float[] next=new float[data.length/4];
        for(int i=0;i<next.length;i++){next[i]=b.getFloat();if(!Float.isFinite(next[i]))return;}
        System.arraycopy(next,0,w,0,PARAMETERS);
        if(secondary!=null){if(next.length==COMBAT_PARAMETERS)System.arraycopy(next,PARAMETERS,secondary.w,0,PARAMETERS);else {System.arraycopy(next,0,secondary.w,0,PARAMETERS);java.util.Random r=new java.util.Random(378);for(int i=0;i<17728;i++)secondary.w[i]+=(r.nextFloat()-.5f)*.002f;}}
    }
    private float[] encode(OnlinePolicy.State s,int action){
        float[] x=new float[256];
        double[] obs={Math.max(0,s.distance()),s.player()==null?0:s.player().barWidth()/48.,
            s.enemy()==null?0:s.enemy().barWidth()/48.,s.objective()==null?0:1};
        for(int i=0;i<4;i++)x[i*48+(int)Math.min(47,Math.max(0,obs[i]*47))]=1;
        x[192+action]=1;
        return x;
    }
    static int family(OnlinePolicy.Choice c){return c.arm().startsWith("move")?0:c.arm().equals("attack")?1:2;}
    double preference(OnlinePolicy.Choice c){
        int a=family(c);float[] y=infer(encode(c.before(),a));
        double v=Math.tanh(y[a]+.4*y[3]);return secondary==null?v:.5*(v+secondary.preference(c));
    }
    void experience(OnlinePolicy.Choice c,OnlinePolicy.State after,double reward){
        int a=family(c);float[] h=hidden(encode(c.before(),a)),out=outputs(h);
        adjust(h,17728+a*64,17920+a,reward-out[a]);
        adjust(h,17923,17987,reward-out[3]);
        float[] target=encode(after,a);
        for(int i=0;i<256;i++)adjust(h,17988+i*64,34372+i,target[i]-out[4+i]);
        if(secondary!=null)secondary.experience(c,after,reward);
    }
    private void adjust(float[] h,int offset,int bias,double error){
        float step=(float)(.016*Math.max(-1,Math.min(1,error)));
        for(int j=0;j<64;j++)w[offset+j]+=step*h[j];
        w[bias]+=step;
    }
    private float[] linear(float[] x,int start,int rows,int cols,int bias) {
        float[] y=new float[rows];
        for(int r=0;r<rows;r++) {
            double s=bias<0?0:w[bias+r];
            for(int c=0;c<cols;c++) s+=(double)w[start+r*cols+c]*x[c];
            y[r]=(float)s;
        }
        return y;
    }
}
