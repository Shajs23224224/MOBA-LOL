package org.aion.mobile;
import java.io.*;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Empirical session evaluation. No inferred victory, kill or KDA from disappearance. */
final class PerformanceLedger {
    private final int[] actions=new int[LearnedDynamics.ACTIONS],valid=new int[LearnedDynamics.ACTIONS];
    private final double[] reward=new double[LearnedDynamics.ACTIONS];
    private record Match(boolean win,int actions,int verified,int kills,int deaths,int assists,int seconds,float reward){}
    private final ArrayDeque<Match> matches=new ArrayDeque<>();
    private int total,verified,discarded,failed,wins,losses;
    private int currentActions,currentVerified,kills=-1,deaths=-1,assists=-1,seconds=-1;
    private double currentReward;private boolean active;
    private int[] pendingKda={-1,-1,-1};private int kdaStreak;
    private double latency;private int latencyN;
    private final int[] combatN=new int[5];private final double[] hits=new double[5],damage=new double[5],loss=new double[5],brier=new double[5],qualitySum=new double[5];
    void frame(List<Control> controls,OnlinePolicy.State s){
        if(!inMatch(s.stage()))return;
        if(!active){active=true;currentActions=currentVerified=0;currentReward=0;kills=deaths=assists=seconds=-1;kdaStreak=0;Arrays.fill(pendingKda,-1);}
        int k=number(controls,"HUD/KILLS"),d=number(controls,"HUD/DEATHS"),a=number(controls,"HUD/ASSISTS");
        if(k>=0&&d>=0&&a>=0&&k>=kills&&d>=deaths&&a>=assists){
            int[] next={k,d,a};if(Arrays.equals(pendingKda,next))kdaStreak++;else{kdaStreak=1;pendingKda=next;}
            if(kdaStreak>=2){kills=k;deaths=d;assists=a;}
        }
        int t=number(controls,"HUD/TIME");if(t>=0&&t<=7200)seconds=Math.max(seconds,t);
    }
    private static int number(List<Control> c,String label){Control v=get(c,label);return v==null?-1:v.barWidth();}
    void completed(OnlinePolicy.Choice c){if(!inMatch(c.before().stage()))return;if(!active)active=true;int a=LearnedDynamics.action(c);actions[a]++;total++;currentActions++;}
    void verified(OnlinePolicy.Choice c,double r){if(!inMatch(c.before().stage()))return;int a=LearnedDynamics.action(c);valid[a]++;reward[a]+=r;verified++;currentVerified++;currentReward+=r;}
    void discarded(){discarded++;}
    void failed(){failed++;}
    void latency(long ms){if(ms<0||ms>10000)return;latencyN++;latency+=(ms-latency)/Math.min(100,latencyN);}
    void combatOutcome(int a,boolean hit,double d,double l,double predicted,double quality){
        if(a<0||a>=5||quality<0||quality>1)return;combatN[a]++;qualitySum[a]+=quality;hits[a]+=hit?quality:0;damage[a]+=quality*d;loss[a]+=quality*l;double e=(hit?1:0)-predicted;brier[a]+=quality*e*e;
    }
    int combatSamples(){return Arrays.stream(combatN).sum();}
    String combatDetail(){
        StringBuilder b=new StringBuilder("Combate observado (ponderado):");
        String[] names={"S1","S2","S2 segunda","S3","Básico"};
        for(int i=0;i<5;i++)if(combatN[i]>0){double n=Math.max(.001,qualitySum[i]);b.append(String.format(Locale.ROOT,"\n%s: %d muestras · impacto %.0f%% · daño %.2f · pérdida %.2f · error %.3f",names[i],combatN[i],100*hits[i]/n,damage[i]/n,loss[i]/n,brier[i]/n));}
        return combatSamples()==0?b+" sin evidencia":b.toString();
    }
    void result(boolean won){
        if(!active||currentActions==0)return;
        if(won)wins++;else losses++;
        if(matches.size()==32)matches.removeFirst();
        matches.addLast(new Match(won,currentActions,currentVerified,kills,deaths,assists,seconds,(float)(currentReward/Math.max(1,currentVerified))));
        abandon();
    }
    void abandon(){active=false;currentActions=currentVerified=0;currentReward=0;kills=deaths=assists=seconds=-1;kdaStreak=0;Arrays.fill(pendingKda,-1);}
    int matches(){return wins+losses;}int wins(){return wins;}int verified(){return verified;}int discardedCount(){return discarded;}
    int actions(){return total;}int failedCount(){return failed;}int recentMatches(){return matches.size();}
    String detail(){
        double sum=0;for(double r:reward)sum+=r;
        String win=matches()==0?"sin resultados confirmados":String.format(Locale.ROOT,"%dV / %dD (%.1f%%)",wins,losses,100.*wins/matches());
        String kda=kills<0?"no confirmado":kills+"/"+deaths+"/"+assists;
        String last="";
        if(!matches.isEmpty()){Match m=matches.peekLast();last=(m.win?" · última: victoria":" · última: derrota")+(m.kills<0?"":" · K/D/A "+m.kills+"/"+m.deaths+"/"+m.assists)+(m.seconds<0?"":" · "+m.seconds/60+" min");}
        return String.format(Locale.ROOT,"Rendimiento observado: %s%s\nGestos completados: %d · resultados verificados: %d · descartados: %d · fallos: %d\nRecompensa media: %.2f · K/D/A visible: %s · antigüedad de captura al actuar: %s",win,last,total,verified,discarded,failed,sum/Math.max(1,verified),kda,latencyN==0?"sin datos":String.format(Locale.ROOT,"%.0f ms",latency));
    }
    String categoryDetail(){
        String[] labels={"Movilidad/rotación","Combate ofensivo","Evasión","Objetivos"};
        int[] n=new int[4];double[] sum=new double[4];
        for(int a=0;a<actions.length;a++){int g=a>=2&&a<=7?1:a==13||a==15?2:a==14?3:0;n[g]+=valid[a];sum[g]+=reward[a];}
        StringBuilder b=new StringBuilder("Resultados por contexto:");
        for(int i=0;i<n.length;i++)if(n[i]>0)b.append(String.format(Locale.ROOT,"\n%s: %d observaciones · recompensa %.2f",labels[i],n[i],sum[i]/n[i]));
        return b.toString();
    }
    int serializedBytes(){try{var b=new ByteArrayOutputStream();write(new DataOutputStream(b));return b.size();}catch(IOException e){throw new IllegalStateException(e);}}
    void write(DataOutputStream out)throws IOException{
        for(int i:new int[]{total,verified,discarded,failed,wins,losses,latencyN})out.writeInt(i);out.writeDouble(latency);
        for(int i=0;i<actions.length;i++){out.writeInt(actions[i]);out.writeInt(valid[i]);out.writeDouble(reward[i]);}
        for(int i=0;i<5;i++){out.writeInt(combatN[i]);out.writeDouble(hits[i]);out.writeDouble(damage[i]);out.writeDouble(loss[i]);out.writeDouble(brier[i]);out.writeDouble(qualitySum[i]);}
        out.writeInt(matches.size());for(Match m:matches){out.writeBoolean(m.win);out.writeInt(m.actions);out.writeInt(m.verified);out.writeInt(m.kills);out.writeInt(m.deaths);out.writeInt(m.assists);out.writeInt(m.seconds);out.writeFloat(m.reward);}
        // Incomplete matches cannot be turned into a victory after process restart.
    }
    private static int count(DataInputStream in)throws IOException{int n=in.readInt();if(n<0)throw new IOException("counter");return n;}
    static PerformanceLedger read(DataInputStream in)throws IOException{
        var p=new PerformanceLedger();p.total=count(in);p.verified=count(in);p.discarded=count(in);p.failed=count(in);p.wins=count(in);p.losses=count(in);p.latencyN=count(in);p.latency=in.readDouble();if(!Double.isFinite(p.latency)||p.latency<0||p.latency>10000)throw new IOException("latency");
        for(int i=0;i<p.actions.length;i++){p.actions[i]=count(in);p.valid[i]=count(in);p.reward[i]=in.readDouble();if(!Double.isFinite(p.reward[i])||Math.abs(p.reward[i])>p.valid[i]+.001)throw new IOException("reward");}
        for(int i=0;i<5;i++){p.combatN[i]=count(in);p.hits[i]=in.readDouble();p.damage[i]=in.readDouble();p.loss[i]=in.readDouble();p.brier[i]=in.readDouble();p.qualitySum[i]=in.readDouble();for(double v:new double[]{p.hits[i],p.damage[i],p.loss[i],p.brier[i],p.qualitySum[i]})if(!Double.isFinite(v)||v<0||v>p.combatN[i]+.001)throw new IOException("combat metric");}
        int n=count(in);if(n>32)throw new IOException("matches");for(int i=0;i<n;i++){boolean w=in.readBoolean();int a=count(in),v=count(in),k=in.readInt(),d=in.readInt(),as=in.readInt(),s=in.readInt();float r=AdaptiveBrain.readWeight(in);if(k< -1||d< -1||as< -1||s< -1||Math.abs(r)>1)throw new IOException("match");p.matches.add(new Match(w,a,v,k,d,as,s,r));}
        return p;
    }
}
