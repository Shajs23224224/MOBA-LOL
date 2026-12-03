package org.aion.mobile;
import java.io.*;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Contextual impact model: geometry is usable before training; neural estimates
 * are blended only after comparable, post-gesture observations. */
final class CombatPredictor {
    static final int D=40,H=320,O=3,A=5,OLD_D=24,OLD_H=32,AIM_PROPOSALS=40,HYPOTHESES=10;
    final float[] weights=new float[H*(D+1)+O*(H+1)];
    final int[] samples=new int[A];
    final float[] impact={.18f,.25f,.20f,.55f,.20f};
    private record Trial(OnlinePolicy.State state,int action,float[] input,int health,int targetHealth,int bar,long time,boolean applied){}
    private Trial trial;
    PerformanceLedger metrics;
    private record Example(float[] input,float[] target,float quality){}
    private final List<ArrayDeque<Example>> replay=new ArrayList<>();
    private int replayTurn;
    private int threatCount,mapEnemies,readyMask;
    private double towerRisk,allyWave,healthTrend,enemyTrend,velocityError;
    private double vx,vy,confidence,ping=.09,ax,ay;
    private int health=-1,targetHealth=-1,rage=-1,allies,hostiles;
    private boolean danger,tracked;
    private OnlinePolicy.State last;
    private long frameTime;
    CombatPredictor(){Random r=new Random(4101);for(int i=0;i<weights.length;i++)weights[i]=(r.nextFloat()-.5f)*.14f;for(int i=0;i<A;i++)replay.add(new ArrayDeque<>());}
    int replaySize(){return replay.stream().mapToInt(ArrayDeque::size).sum();}
    int serializedBytes(){return 4*(weights.length+2*A+1+A+replaySize()*(D+O+1));}
    static double bound(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    static int action(String arm){return switch(arm){case "skill1"->0;case "skill2"->1;case "skill2b"->2;case "skill3"->3;case "attack"->4;default->-1;};}
    static int hp(List<Control> c,String label){Control v=get(c,label);return v==null?-1:(int)bound(v.barWidth(),0,100);}
    static int enemyHealth(List<Control> c,OnlinePolicy.State s){
        if(s.enemy()==null)return -1;Control best=null;double d=s.screenWidth()*.035;
        for(Control v:c)if(v.label().equals("VISION/BAR_CENTER")){double x=Math.hypot(v.x()-s.enemy().x(),v.y()-s.enemy().y());if(x<d){best=v;d=x;}}
        return best==null?-1:(int)bound(best.barWidth(),0,100);
    }
    void frame(List<Control> controls,OnlinePolicy.State s,long now){
        if(!inMatch(s.stage())||s.player()==null){trial=null;last=null;tracked=false;confidence=0;return;}
        int oldHealth=health,oldTarget=targetHealth;health=hp(controls,"HUD/HP_PERCENT");rage=hp(controls,"HUD/RAGE_PERCENT");targetHealth=enemyHealth(controls,s);
        Control p=get(controls,"HUD/PING_MS");if(p!=null&&p.barWidth()>0)ping=bound(p.barWidth()/1000.,.02,.35);
        allies=hostiles=threatCount=mapEnemies=readyMask=0;danger=false;towerRisk=allyWave=0;
        for(Control v:controls){double d=Math.hypot(v.x()-s.player().x(),v.y()-s.player().y())/s.screenWidth();
            if(d<.19){if(v.label().equals("ALLY"))allies++;if(v.label().equals("ENEMY"))hostiles++;if(v.label().startsWith("THREAT/")&&!v.label().endsWith("ORIGIN")){danger=true;threatCount++;}}
            if(v.label().matches("ENEMY TURRET|ENEMY TOWER|ENEMY CORE|ENEMY NEXUS|TORRE ENEMIGA|NEXO ENEMIGO"))towerRisk=Math.max(towerRisk,bound(1-d/.22,0,1));
            if(v.label().equals("MAP_ENEMY_HERO"))mapEnemies++;
            if(s.map()!=null&&v.label().equals("MAP_ALLY_WAVE"))allyWave=Math.max(allyWave,bound(1-Math.hypot(s.map().x()-v.x(),s.map().y()-v.y())/140.,0,1));
            for(int i=1;i<=3;i++)if(v.label().equals("HUD/DYRROTH_READY/"+i))readyMask|=1<<(i-1);
        }
        Control v=get(controls,"TRACK/VELOCITY");boolean same=last!=null&&OnlinePolicy.sameTarget(last,s);
        tracked=v!=null&&v.barWidth()>=70&&s.targetId()>0;
        double nx=tracked?bound(v.x()/1000.,-.45,.45):0,ny=tracked?bound(v.y()/1000.,-.45,.45):0;
        double dt=(now-frameTime)/1000.;
        healthTrend=oldHealth>=0&&health>=0&&dt>=.05&&dt<=.8?bound((health-oldHealth)/100./dt,-1,1):0;
        enemyTrend=same&&oldTarget>=0&&targetHealth>=0&&dt>=.05&&dt<=.8?bound((targetHealth-oldTarget)/100./dt,-1,1):0;
        if(tracked&&same&&dt>=.05&&dt<=.8){velocityError=.65*velocityError+.35*Math.hypot(nx-vx,ny-vy);ax=bound((nx-vx)/dt,-.45,.45);ay=bound((ny-vy)/dt,-.45,.45);}else{ax=ay=velocityError=0;}
        vx=nx;vy=ny;confidence=tracked?bound(v.barWidth()/100.,.7,1):.30;last=s;frameTime=now;
        if(trial==null)return;
        Trial t=trial;long age=now-t.time;
        if(age<0||age>1800){trial=null;return;}
        boolean match=OnlinePolicy.sameTarget(t.state,s);
        boolean kill=t.state.kills()>=0&&s.kills()>t.state.kills()&&t.state.targetId()>0&&(match||s.enemy()==null)&&t.input[16]<=.25f;
        int slot=t.action==0?1:t.action==3?3:t.action<3?2:0;
        boolean applied=t.applied||slot==0||get(controls,"HUD/DYRROTH_SLOT/"+slot)!=null&&get(controls,"HUD/DYRROTH_READY/"+slot)==null||t.action==1&&match&&t.state.distance()-s.distance()>.016;
        if(applied!=t.applied)trial=new Trial(t.state,t.action,t.input,t.health,t.targetHealth,t.bar,t.time,true);
        if(!match&&!kill){trial=null;return;}
        if(age<120||t.action==3&&age<350)return;
        double damage=kill?1:t.targetHealth>=0&&targetHealth>=0?bound((t.targetHealth-targetHealth)/100.,0,1):
            t.bar>0&&s.enemy()!=null?bound((t.bar-s.enemy().barWidth())/Math.max(12.,t.bar),0,1):0;
        boolean hit=kill||damage>=.035;
        long deadline=t.action==3?1250:850;
        if(!hit&&age<deadline)return;
        // Do not label an unconfirmed gesture as a missed cast. No fabricated health targets.
        if(!applied&&!kill||t.health<0||health<0||(!kill&&(t.bar<=0||s.enemy()==null||s.enemy().barWidth()<=0))){trial=null;return;}
        float loss=(float)bound((t.health-health)/100.,0,1);
        float quality=allies>0||t.input[15]>0?.30f:1f;
        if(metrics!=null)metrics.combatOutcome(t.action,hit,damage,loss,forward(t.input,new float[H])[0],quality);
        learn(t.action,t.input,new float[]{hit?1:0,(float)damage,loss},quality,hit?age/1000.:Double.NaN);
        trial=null;
    }
    void committed(OnlinePolicy.Choice c,long now){
        int a=action(c.arm());if(a<0){if(c.arm().startsWith("skill")||c.arm().startsWith("dodge/"))trial=null;return;}if(c.before().enemy()==null)return;
        // Never attribute a delayed result to a following action.
        trial=new Trial(c.before(),a,features(c),health,targetHealth,c.before().enemy().barWidth(),now,a==4);
    }
    int samples(){int n=0;for(int v:samples)n+=v;return n;}
    double lead(int a){return bound(impact[a]+ping*.5,.10,.90);}
    double[] leads(int a){
        double t=lead(a),lo=Math.max(.04,t-.28),hi=Math.min(1.1,t+.40);double[] out=new double[AIM_PROPOSALS];out[0]=t;
        for(int i=1;i<out.length;i++)out[i]=lo+(hi-lo)*(i-1)/(out.length-2);return out;
    }
    double range(int a,boolean empowered){return switch(a){case 0->empowered?.16:.13;case 1->.18;case 2->.16;case 3->.125;default->.105;};}
    double[] projection(OnlinePolicy.State s,double t){
        double x=(s.enemy().x()-s.player().x())/(double)s.screenWidth(),y=(s.enemy().y()-s.player().y())/(double)s.screenWidth();
        return new double[]{x+vx*t+ax*t*t*.25,y+vy*t+ay*t*t*.25};
    }
    double geometry(OnlinePolicy.Choice c){
        int a=action(c.arm());if(a<0)return 0;double t=lead(a),r=range(a,rage>=50);
        double[] p=projection(c.before(),t);double x=c.move().dx(),y=c.move().dy();
        double spread=.006+(1-confidence)*.022+velocityError*t*.35+Math.hypot(ax,ay)*t*t*.14;
        double tolerance=a==3?.036:.027,total=0,worst=1;
        // Multiple opponent deviations rather than a single certain trajectory.
        for(int i=0;i<HYPOTHESES;i++){
            double angle=(i-1)*Math.PI/4,scale=i==0?0:i==9?1.6:1;
            double px=p[0]+Math.cos(angle)*spread*scale,py=p[1]+Math.sin(angle)*spread*scale;
            double d=Math.hypot(px,py),err=0;
            if(a==0||a==1||a==3){err=Math.abs(px*y-py*x);if(px*x+py*y<0)err+=d;}
            double g=bound(1-(Math.max(0,d-r)*13+Math.max(0,err-tolerance*.4)*19),0,1);
            total+=g;worst=Math.min(worst,g);
        }
        return .80*total/HYPOTHESES+.20*worst;
    }
    float[] features(OnlinePolicy.Choice c){
        int a=action(c.arm());float[] f=new float[D];if(a<0)return f;
        f[a]=1;f[5]=(float)bound(c.before().distance()*5,0,1);f[6]=(float)vx;f[7]=(float)vy;f[8]=(float)ax;f[9]=(float)ay;f[10]=(float)confidence;
        f[11]=(float)ping;f[12]=health<0?.5f:health/100f;f[13]=targetHealth<0?.5f:targetHealth/100f;f[14]=rage<0?.5f:rage/100f;
        f[15]=Math.min(4,allies)/4f;f[16]=Math.min(4,hostiles)/4f;f[17]=danger?1:0;f[18]=(float)geometry(c);
        f[19]=c.move().dx();f[20]=c.move().dy();f[21]=health<0?0:1;f[22]=targetHealth<0?0:1;f[23]=(float)lead(a);
        float rx=(c.before().enemy().x()-c.before().player().x())/(float)c.before().screenWidth(),ry=(c.before().enemy().y()-c.before().player().y())/(float)c.before().screenWidth();
        f[24]=rx;f[25]=ry;f[26]=(float)Math.hypot(vx,vy);f[27]=(float)Math.hypot(ax,ay);
        f[28]=(float)bound((rx*vx+ry*vy)/Math.max(.01,Math.hypot(rx,ry)),-1,1);
        f[29]=(float)healthTrend;f[30]=(float)enemyTrend;f[31]=(float)bound(threatCount/4.,0,1);
        f[32]=(float)towerRisk;f[33]=(float)allyWave;f[34]=(float)bound(mapEnemies/5.,0,1);
        f[35]=(readyMask&1)!=0?1:0;f[36]=(readyMask&2)!=0?1:0;f[37]=(readyMask&4)!=0?1:0;
        f[38]=(float)bound(velocityError,0,1);f[39]=(float)bound(Math.hypot(rx+vx*.5,ry+vy*.5)*5,0,1);return f;
    }
    private static float sigmoid(double x){return (float)(1/(1+Math.exp(-bound(x,-20,20))));}
    float[] forward(float[] x,float[] h){
        for(int j=0;j<H;j++){int k=j*(D+1);double v=weights[k+D];for(int i=0;i<D;i++)v+=weights[k+i]*x[i];h[j]=(float)Math.tanh(v);}
        float[] out=new float[O];int base=H*(D+1);
        for(int o=0;o<O;o++){int k=base+o*(H+1);double v=weights[k+H];for(int j=0;j<H;j++)v+=weights[k+j]*h[j];out[o]=sigmoid(v);}return out;
    }
    private void train(float[] x,float[] y,float quality){
        float[] h=new float[H],p=forward(x,h),grad=new float[H];int base=H*(D+1);float rate=.018f*quality;
        for(int o=0;o<O;o++){int k=base+o*(H+1);float e=y[o]-p[o];for(int j=0;j<H;j++){grad[j]+=e*weights[k+j];weights[k+j]+=rate*e*h[j];}weights[k+H]+=rate*e;}
        for(int j=0;j<H;j++){int k=j*(D+1);float g=grad[j]*(1-h[j]*h[j]);for(int i=0;i<D;i++)weights[k+i]+=rate*g*x[i];weights[k+D]+=rate*g;}
    }
    void learn(int a,float[] x,float[] y,float quality,double delay){
        train(x,y,quality);
        var bank=replay.get(a);if(bank.size()>=32)bank.removeFirst();bank.addLast(new Example(x.clone(),y.clone(),quality));
        // Balanced rehearsal of actual observations only; prior abilities cannot be displaced by S1 spam.
        for(int step=0;step<A;step++){int k=replayTurn;replayTurn=(replayTurn+1)%A;var past=replay.get(k);if(past.isEmpty())continue;
            int index=(samples[a]+step)%past.size();var iterator=past.iterator();while(index-->0)iterator.next();Example e=iterator.next();train(e.input,e.target,e.quality*.38f);break;}
        samples[a]=Math.min(1000000,samples[a]+1);if(Double.isFinite(delay))impact[a]=(float)bound(impact[a]+.12*quality*(delay-impact[a]),.10,.95);
    }
    double bonus(OnlinePolicy.Choice c,boolean debuff,boolean recast,boolean s1,boolean s3){
        int a=action(c.arm());if(a<0)return 0;double g=geometry(c);double score=(g-.80)*2.0;
        if(a==3){score-=1.25*(1-g);if(targetHealth>=0&&targetHealth<=35)score+=.55*g;else if(targetHealth>75&&!debuff)score-=.9;}
        if(a==1&&danger)score-=.85; // preserve mobility when an incoming effect is visible
        if(a==2){double follow=(s1?.45:0)+(s3?.45:0);score+=follow*g;}
        if(a==1&&!debuff&&!recast)score+=.32*g*((s1?1:0)+(s3?1:0)); // two-step opening
        double trust=bound((samples[a]-4)/35.,0,.85);
        if(trust>0){float[] p=forward(features(c),new float[H]);score+=trust*(1.25*(p[0]-.5)+1.8*p[1]-2.4*p[2]);}
        return score;
    }
    double pressure(){return bound((hostiles-allies-1)*.16+threatCount*.13+towerRisk*.7+(health<0?0:Math.max(0,.45-health/100.))*1.2-Math.min(0,healthTrend)*.30,0,1);}
    double[] context(OnlinePolicy.State s){double[] p=projection(s,.35);double radial=(p[0]*vx+p[1]*vy)/Math.max(.01,Math.hypot(p[0],p[1]));return new double[]{s.distance(),radial,health<0?.65:health/100.,targetHealth<0?.7:targetHealth/100.,pressure(),rage<0?.25:rage/100.,confidence,towerRisk};}
    double[] outcomes(OnlinePolicy.Choice c){
        int a=action(c.arm());if(a<0)return new double[]{0,0,0};
        double g=geometry(c),trust=bound((samples[a]-4)/35.,0,.85);float[] p=trust>0?forward(features(c),new float[H]):null;
        double base=switch(a){case 0->.12;case 1->.05;case 2->.17;case 3->.27;default->.065;};
        return new double[]{g*(1-trust)+(p==null?0:p[0]*trust),base*g*(1-trust)+(p==null?0:p[1]*trust),pressure()*.09*(1-trust)+(p==null?0:p[2]*trust)};
    }
    boolean finish(){return targetHealth>=0&&targetHealth<=45;}
    void write(DataOutputStream out)throws IOException{
        AdaptiveBrain.write(out,weights);for(int n:samples)out.writeInt(n);AdaptiveBrain.write(out,impact);
        out.writeInt(replayTurn);for(var bank:replay){out.writeInt(bank.size());for(var e:bank){AdaptiveBrain.write(out,e.input);AdaptiveBrain.write(out,e.target);out.writeFloat(e.quality);}}
    }
    static CombatPredictor read(DataInputStream in,boolean legacy)throws IOException{
        CombatPredictor p=new CombatPredictor();
        if(legacy){
            // Widen the old network without changing its existing outputs, then learn new features.
            float[] old=new float[OLD_H*(OLD_D+1)+O*(OLD_H+1)];AdaptiveBrain.read(in,old);
            Arrays.fill(p.weights,H*(D+1),p.weights.length,0);
            for(int j=0;j<OLD_H;j++){int dest=j*(D+1),src=j*(OLD_D+1);Arrays.fill(p.weights,dest,dest+D+1,0);System.arraycopy(old,src,p.weights,dest,OLD_D);p.weights[dest+D]=old[src+OLD_D];}
            for(int o=0;o<O;o++){int dest=H*(D+1)+o*(H+1),src=OLD_H*(OLD_D+1)+o*(OLD_H+1);System.arraycopy(old,src,p.weights,dest,OLD_H);p.weights[dest+H]=old[src+OLD_H];}
        }else AdaptiveBrain.read(in,p.weights);
        for(int i=0;i<A;i++){p.samples[i]=in.readInt();if(p.samples[i]<0||p.samples[i]>1000000)throw new IOException("samples");}AdaptiveBrain.read(in,p.impact);for(float t:p.impact)if(t<.10||t>.95)throw new IOException("impact");
        if(!legacy){p.replayTurn=in.readInt();if(p.replayTurn<0)throw new IOException("replay turn");for(var bank:p.replay){int n=in.readInt();if(n<0||n>32)throw new IOException("replay size");for(int i=0;i<n;i++){float[] x=new float[D],y=new float[O];AdaptiveBrain.read(in,x);AdaptiveBrain.read(in,y);float q=AdaptiveBrain.readWeight(in);if(q<0||q>1)throw new IOException("quality");bank.add(new Example(x,y,q));}}}
        return p;
    }
}
