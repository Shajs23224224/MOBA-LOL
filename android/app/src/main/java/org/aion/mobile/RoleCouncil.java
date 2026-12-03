package org.aion.mobile;
import java.io.*;
import java.util.*;

/** 320 routed roles, 4 separate compact networks each, plus 202 observation autoencoders.
 * Together with TacticalExperts' 256 specialists these are independently trainable compact models.
 * Roles specialize by feasible action family, distance and observed health; no fake evidence.
 */
final class RoleCouncil {
    static final int ROLES=320,ENCODERS=202,LATENT=8,H=8,S=LearnedDynamics.STATE;
    static final int INPUT=S+LATENT;
    static final class Net {
        final int in,out,h; final float[] w;
        private byte[] quantized; private float scale;
        Net(int in,int out,int h,Random r){
            this.in=in;this.out=out;this.h=h;w=new float[(in+1)*h+(h+1)*out];
            for(int i=0;i<(in+1)*h;i++)w[i]=(r.nextFloat()-.5f)*.24f;
        }
        float[] forward(float[] x,float[] hidden){
            int off=(in+1)*h;float[] y=new float[out];
            for(int j=0;j<h;j++){
                int b=j*(in+1);float v=w[b+in];for(int i=0;i<in;i++)v+=w[b+i]*x[i];
                hidden[j]=(float)Math.tanh(v);
            }
            for(int k=0;k<out;k++){
                int b=off+k*(h+1);float v=w[b+h];for(int j=0;j<h;j++)v+=w[b+j]*hidden[j];y[k]=(float)Math.tanh(v);
            }
            return y;
        }
        float[] predict(float[] x){
            if(quantized==null){
                float max=0;for(float f:w)max=Math.max(max,Math.abs(f));
                scale=max==0?1:max/127;quantized=new byte[w.length];
                for(int i=0;i<w.length;i++)quantized[i]=(byte)Math.round(w[i]/scale);
            }
            float[] hidden=new float[h],y=new float[out];int off=(in+1)*h;
            for(int j=0;j<h;j++){
                int b=j*(in+1);float v=quantized[b+in];
                for(int i=0;i<in;i++)v+=quantized[b+i]*x[i];hidden[j]=(float)Math.tanh(v*scale);
            }
            for(int k=0;k<out;k++){
                int b=off+k*(h+1);float v=quantized[b+h];
                for(int j=0;j<h;j++)v+=quantized[b+j]*hidden[j];y[k]=(float)Math.tanh(v*scale);
            }return y;
        }
        float[] fit(float[] x,float[] target,float rate){
            quantized=null;float[] hidden=new float[h],y=forward(x,hidden),back=new float[h],grad=new float[in];int off=(in+1)*h;
            for(int k=0;k<out;k++){
                float d=rate*(target[k]-y[k])*(1-y[k]*y[k]);int b=off+k*(h+1);
                for(int j=0;j<h;j++){back[j]+=d*w[b+j];w[b+j]+=d*hidden[j];}w[b+h]+=d;
            }
            for(int j=0;j<h;j++){
                float d=back[j]*(1-hidden[j]*hidden[j]);int b=j*(in+1);
                for(int i=0;i<in;i++){grad[i]+=d*w[b+i];w[b+i]+=d*x[i];}w[b+in]+=d;
            }return grad;
        }
        void write(DataOutputStream out)throws IOException{for(float f:w)out.writeFloat(f);}
        void read(DataInputStream in)throws IOException{quantized=null;for(int i=0;i<w.length;i++)w[i]=AdaptiveBrain.readWeight(in);}
    }
    private static final class Encoder{
        final Net encode,decode;
        Encoder(Random r){encode=new Net(S,LATENT,H,r);decode=new Net(LATENT,S,H,r);}
        float[] latent(float[] s){return encode.predict(s);}
        void train(float[] s){
            float[] l=latent(s),target=new float[S];for(int i=0;i<S;i++)target[i]=2*s[i]-1;
            float[] d=decode.fit(l,target,.015f),desired=l.clone();
            for(int i=0;i<LATENT;i++)desired[i]=LearnedDynamics.clip(l[i]+d[i],-1,1);
            encode.fit(s,desired,.15f);
        }
        void write(DataOutputStream out)throws IOException{encode.write(out);decode.write(out);}
        void read(DataInputStream in)throws IOException{encode.read(in);decode.read(in);}
    }
    private static final class Role{
        final Net policy,critic,transition,uncertainty;int seen;
        Role(Random r){policy=new Net(INPUT,1,H,r);critic=new Net(INPUT,1,H,r);transition=new Net(INPUT,S,H,r);uncertainty=new Net(INPUT,1,H,r);}
        void write(DataOutputStream out)throws IOException{out.writeInt(seen);policy.write(out);critic.write(out);transition.write(out);uncertainty.write(out);}
        void read(DataInputStream in)throws IOException{seen=in.readInt();if(seen<0||seen>1000000)throw new IOException("role count");policy.read(in);critic.read(in);transition.read(in);uncertainty.read(in);}
    }
    final Role[] roles=new Role[ROLES];final Encoder[] encoders=new Encoder[ENCODERS];
    RoleCouncil(){
        Random r=new Random(3604);for(int i=0;i<ROLES;i++)roles[i]=new Role(r);for(int i=0;i<ENCODERS;i++)encoders[i]=new Encoder(r);
    }
    private static int role(float[] s,int family){
        int range=s[7]<.5?0:Math.min(4,1+(int)(s[0]*4));int hp=s[4]<.5?0:Math.min(3,1+(int)(s[1]*3));
        family=family<8?family:family==14?2:family==15?4:1;
        return family*20+range*4+hp;
    }
    private static int encoder(float[] s){return s[7]<.5||s[4]<.5?100:Math.min(9,(int)(s[0]*10))*10+Math.min(9,(int)(s[1]*10));}
    private static int secondaryRole(float[] s,int family){
        int range=s[7]<.5?0:Math.min(4,1+(int)(s[0]*4));
        int hp=s[5]<.5?0:Math.min(3,1+(int)(s[2]*3));
        family=family<8?family:family==14?2:family==15?4:1;
        return 160+family*20+range*4+hp;
    }
    private static int secondaryEncoder(float[] s){return 101+(s[7]<.5||s[5]<.5?100:Math.min(9,(int)(s[0]*10))*10+Math.min(9,(int)(s[2]*10)));}
    private float[] features(float[] s,int encoder){
        float[] x=Arrays.copyOf(s,INPUT);System.arraycopy(encoders[encoder].latent(s),0,x,S,LATENT);return x;
    }
    private float score(Role r,float[] x){
        if(r.seen<3)return 0;
        float confidence=r.seen/(r.seen+12f);
        return confidence*(.60f*r.critic.predict(x)[0]+.25f*r.policy.predict(x)[0]-.15f*Math.max(0,r.uncertainty.predict(x)[0]));
    }
    float score(float[] s,int family){int i=role(s,family),j=secondaryRole(s,family);float[] x=features(s,encoder(s)),y=features(s,secondaryEncoder(s));
        float a=.8f*score(roles[i],x)+.2f*score(roles[i^1],x),b=.8f*score(roles[j],y)+.2f*score(roles[j^1],y);
        float weight=.5f*roles[j].seen/(roles[j].seen+8f);return (1-weight)*a+weight*b;}
    void train(float[] s,int family,float[] next,float reward){
        float[] x=features(s,encoder(s)),y=features(s,secondaryEncoder(s));int i=role(s,family),j=secondaryRole(s,family);encoders[encoder(s)].train(s);encoders[encoder(next)].train(next);
        encoders[secondaryEncoder(s)].train(s);encoders[secondaryEncoder(next)].train(next);
        train(roles[i],x,s,next,reward,.035f);train(roles[i^1],x,s,next,reward,.010f);
        train(roles[j],y,s,next,reward,.035f);train(roles[j^1],y,s,next,reward,.010f);
    }
    private void train(Role r,float[] x,float[] s,float[] next,float reward,float rate){
        float value=r.critic.predict(x)[0],error=Math.abs(value-reward)/2;
        float[] predicted=r.transition.predict(x),delta=new float[S];
        for(int i=0;i<S;i++){delta[i]=next[i]-s[i];error+=Math.abs(delta[i]-predicted[i])/(2*S);}
        r.policy.fit(x,new float[]{LearnedDynamics.clip(reward-value,-1,1)},rate);
        r.critic.fit(x,new float[]{reward},rate);r.transition.fit(x,delta,rate);
        r.uncertainty.fit(x,new float[]{Math.min(1,error)},rate);
        r.seen=Math.min(1000000,r.seen+1);
    }
    int activeRoles(){int n=0;for(Role r:roles)if(r.seen>0)n++;return n;}
    void write(DataOutputStream out)throws IOException{for(Encoder e:encoders)e.write(out);for(Role r:roles)r.write(out);}
    void read(DataInputStream in,boolean legacy)throws IOException{for(int i=0;i<(legacy?101:ENCODERS);i++)encoders[i].read(in);for(int i=0;i<(legacy?160:ROLES);i++)roles[i].read(in);}
}
