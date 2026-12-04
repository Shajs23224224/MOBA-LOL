package org.aion.mobile;
import java.util.*;

/** Bounded receding-horizon planner. Future actions are counterfactual
 * hypotheses only; each executed action must be reauthorized from the screen. */
final class CombatSequence {
    static final int DEPTH=4,APPROACH=5,FLANK=6,RESET=7;
    private record Node(double distance,double radial,double hp,double enemy,double danger,double rage,double confidence,double tower,int mask,boolean debuff,boolean recast,boolean basic,double elapsed){}
    private record Step(Node next,double utility){}
    int evaluated;
    double[] rank(List<OnlinePolicy.Choice> choices,CombatPredictor model,boolean debuff,boolean recast,int ready){
        evaluated=0;double[] out=new double[choices.size()];if(choices.isEmpty())return out;
        double[] c=model.context(choices.get(0).before());
        Node initial=new Node(c[0],c[1],c[2],c[3],c[4],c[5],c[6],c[7],ready,debuff,recast,true,0);
        double[][] forecasts=new double[5][];
        double[][] evaluatedForecasts=new double[choices.size()][];
        for(int i=0;i<choices.size();i++){var ch=choices.get(i);int a=CombatPredictor.action(ch.arm());if(a>=0){double[] v=model.outcomes(ch);evaluatedForecasts[i]=v;if(forecasts[a]==null||v[0]>forecasts[a][0])forecasts[a]=v;}}
        for(int i=0;i<choices.size();i++){
            var ch=choices.get(i);int a=CombatPredictor.action(ch.arm());
            if(a<0)a=ch.move().name().contains("retirada")?RESET:ch.move().name().contains("flanqueo")?FLANK:APPROACH;
            double[] predicted=evaluatedForecasts[i];
            Step root=transition(initial,a,predicted,true);
            if(root==null){out[i]=-.9;continue;}
            // Score only the first action, discounted by the best feasible continuation.
            double future=search(root.next,DEPTH-1,forecasts);
            out[i]=Math.max(-1.2,Math.min(1.4,.72*root.utility+.36*future));
        }
        return out;
    }
    private double search(Node n,int depth,double[][] f){
        if(depth==0||n.hp<=.10||n.enemy<=.015)return 0;
        double best=-.10;
        for(int a=0;a<8;a++){
            Step s=transition(n,a,a<5?f[a]:null,false);if(s==null)continue;
            double value=s.utility+.64*search(s.next,depth-1,f);best=Math.max(best,value);
        }return best;
    }
    private Step transition(Node n,int a,double[] forecast,boolean root){
        if(a<5&&((n.mask&(1<<a))==0||a==2&&!n.recast||a==4&&!n.basic))return null;
        double time=a==3?.63:a==1?.30:a>=5?.38:.29;
        double distance=Math.max(.015,n.distance+n.radial*time);
        double hp=n.hp,enemy=n.enemy,utility=0,pressure=n.danger;
        int mask=n.mask;boolean debuff=n.debuff,recast=n.recast,basic=a!=4;
        double rage=n.rage;
        if(a<5){
            double range=switch(a){case 0->rage>=.5?.16:.13;case 1->.18;case 2->.16;case 3->.125;default->.105;};
            if(distance>range+.035&&!root)return null;
            double g=CombatPredictor.bound(1-Math.max(0,distance-range)*18,0,1);
            double hit=forecast==null?g*(.65+.28*n.confidence):root?forecast[0]:Math.min(g,forecast[0]);
            double base=switch(a){case 0->.12;case 1->.055;case 2->.17;case 3->.25;default->.065;};
            double damage=forecast==null?base*hit:root?forecast[1]:Math.min(base*1.6,forecast[1])*g;
            if(debuff&&a!=2)damage*=1.18;
            if(a==3)damage*=1+.45*(1-enemy);
            if(a==1){
                if(n.tower>.45&&pressure>.45)utility-=.8;
                distance=Math.max(.025,distance-.095*hit);
                mask|=1<<2;recast=true;utility+=.18*hit;
            }
            if(a==2){debuff=true;recast=false;mask&=~(1<<1);utility+=.23*hit;}
            if(a<4)mask&=~(1<<a);
            double loss=forecast==null?pressure*.12*time:Math.max(pressure*.06*time,forecast[2]);
            if(a==3){loss+=pressure*.085;utility-=.35*(1-hit);}
            if(a==1)loss+=pressure*.05;
            enemy=Math.max(0,enemy-damage);hp=Math.max(0,hp-loss);
            utility+=damage*3.8-loss*(hp<.35?6:3.2)+.09*hit;
            if(enemy<=.015&&n.enemy>.015)utility+=.65;
            rage=CombatPredictor.bound(rage+(a==4?.11:a==1?-.20:a==0?-.15:0),0,1);
        }else{
            if(a==APPROACH){distance=Math.max(.035,distance-.055);utility+=Math.min(.32,Math.max(0,n.distance-.075)*3.5);utility-=pressure*.20+n.tower*.30;}
            if(a==FLANK){distance=Math.max(.04,distance-.015);pressure=Math.max(0,pressure-.12);utility+=.09-pressure*.06;}
            if(a==RESET){distance+=.06;pressure=Math.max(0,pressure-.30);utility+=n.danger*.45+(hp<.35?.24:0)-(hp>.7&&n.danger<.3?.35:0);}
            hp=Math.max(0,hp-pressure*.045);
        }
        if(hp<=.10)utility-=1.2;
        evaluated++;
        return new Step(new Node(distance,n.radial,hp,enemy,pressure,rage,n.confidence,n.tower,mask,debuff,recast,basic,n.elapsed+time),utility);
    }
}
