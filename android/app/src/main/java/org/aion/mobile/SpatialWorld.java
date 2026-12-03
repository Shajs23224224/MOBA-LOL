package org.aion.mobile;
import java.io.*;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Persistent evidence grid, distinct from the live objective inventory. No saved landmark
 * means that a tower is alive; only confirmed frames and actual motor outcomes modify it. */
final class SpatialWorld {
    static final int SIDE=18,CELLS=SIDE*SIDE,HEADINGS=16;
    private static final int SLOTS=2*CELLS,EDGES=SLOTS*HEADINGS;
    private final int[] terrainN=new int[SLOTS],landmarks=new int[SLOTS],edgeN=new int[EDGES];
    private final float[] terrain=new float[SLOTS],travel=new float[EDGES],risk=new float[EDGES];
    private int orientation=-1,frameCount,transitions;
    private long lastMap;
    private Control self;
    private int hp=-1;
    private record Trial(Control start,int orientation,int hp,float dx,float dy,long at){}
    private Trial trial;
    static int cell(int x,int y){return Math.max(0,Math.min(SIDE-1,y*SIDE/1000))*SIDE+Math.max(0,Math.min(SIDE-1,x*SIDE/1000));}
    private int slot(int cell){return orientation<0?-1:orientation*CELLS+cell;}
    private int edge(Control p,int heading){int k=slot(cell(p.x(),p.y()));return k<0?-1:k*HEADINGS+Math.floorMod(heading,HEADINGS);}
    int transitions(){return transitions;}
    int knownCells(){int n=0;for(int k:terrainN)if(k>=2)n++;return n;}
    int activeKnownCells(){if(orientation<0)return 0;int n=0;for(int i=0;i<CELLS;i++)if(terrainN[slot(i)]>=2)n++;return n;}
    void frame(List<Control> controls,OnlinePolicy.State state,long now){
        if(!inMatch(state.stage())){resetLive();return;}
        var axis=MapOrientation.infer(controls);
        if(axis!=null){int side=axis.x()>=0?0:1;if(orientation!=side){trial=null;orientation=side;lastMap=0;}}
        Control observed=get(controls,"MAP_SELF"),health=get(controls,"HUD/HP_PERCENT");
        int newHp=health==null?-1:health.barWidth();
        if(trial!=null){
            long age=now-trial.at;
            if(observed!=null&&age>=0&&age<=1800&&trial.orientation==orientation){
                double dx=observed.x()-trial.start.x(),dy=observed.y()-trial.start.y(),dist=Math.hypot(dx,dy);
                if(dist<180){
                    int k=edge(trial.start,MapOrientation.heading(trial.dx,trial.dy));
                    if(k>=0){
                        float movement=(float)Math.max(-1,Math.min(1,(dx*trial.dx+dy*trial.dy)/25.0));
                        if(dist<6)movement=-.8f;
                        float damage=trial.hp>=0&&newHp>=0?Math.min(1,Math.max(0,trial.hp-newHp)/20f):0;
                        float rate=edgeN[k]<4?1f/(edgeN[k]+1):.15f;
                        travel[k]+=rate*(movement-travel[k]);risk[k]+=rate*(damage-risk[k]);
                        edgeN[k]=Math.min(1000000,edgeN[k]+1);transitions=Math.min(1000000,transitions+1);
                    }
                }
                trial=null;
            }else if(age>1800||observed==null)trial=null; // never bridge unverified map gaps
        }
        self=observed;hp=newHp;
        if(orientation<0||now-lastMap<850)return;
        int count=0;for(Control c:controls)if(c.label().equals("MAP_TERRAIN"))count++;
        if(count<100)return;
        lastMap=now;frameCount=Math.min(1000000,frameCount+1);
        boolean[] seen=new boolean[CELLS];
        for(Control c:controls){
            int index=cell(c.x(),c.y()),k=slot(index);
            if(c.label().equals("MAP_TERRAIN")&&!seen[index]&&c.barWidth()>=0&&c.barWidth()<=100){
                seen[index]=true;float rate=terrainN[k]<5?1f/(terrainN[k]+1):.12f;
                terrain[k]+=rate*(c.barWidth()-terrain[k]);terrainN[k]=Math.min(1000000,terrainN[k]+1);
            }
            if(c.label().matches("MAP_(ALLY|ENEMY)_(CORE|STRUCTURE)"))landmarks[k]=Math.min(1000000,landmarks[k]+1);
        }
    }
    void completed(OnlinePolicy.Choice c,long now){
        trial=null;if(!AdaptiveBrain.movement(c)||self==null||c.before().map()==null||orientation<0||!self.equals(c.before().map()))return;
        if(Math.hypot(c.move().dx(),c.move().dy())<.5)return;
        trial=new Trial(self,orientation,hp,c.move().dx(),c.move().dy(),now);
    }
    void resetLive(){orientation=-1;self=null;trial=null;lastMap=0;hp=-1;}
    int terrainCost(int cell,int current,boolean observed){
        int k=slot(cell);if(k<0||terrainN[k]<2)return current;
        double confidence=terrainN[k]/(terrainN[k]+3.);
        return (int)Math.round(observed?current*(1-.35*confidence)+terrain[k]*.35*confidence:45*(1-confidence)+terrain[k]*confidence);
    }
    double edgePenalty(Control p,int heading){
        int k=edge(p,heading);if(k<0||edgeN[k]==0)return 0;
        double confidence=edgeN[k]/(edgeN[k]+3.);
        return confidence*(Math.max(0,-travel[k])*8+5*risk[k]-Math.max(0,travel[k])*1.2);
    }
    int edgeSamples(Control p,int heading){int k=edge(p,heading);return k<0?0:edgeN[k];}
    double objectivePenalty(Control from,Control to){
        double dx=to.x()-from.x(),dy=to.y()-from.y(),n=Math.hypot(dx,dy);if(n<1)return 0;
        int heading=MapOrientation.heading((float)(dx/n),(float)(dy/n));double p=0;
        for(int i=0;i<=3;i++){Control probe=new Control("MAP_ROUTE",(int)(from.x()+dx*i/4),(int)(from.y()+dy*i/4));p+=edgePenalty(probe,heading);}
        return p/4*15;
    }
    void write(DataOutputStream o)throws IOException{
        o.writeInt(frameCount);o.writeInt(transitions);
        for(int i=0;i<SLOTS;i++){o.writeInt(terrainN[i]);o.writeFloat(terrain[i]);o.writeInt(landmarks[i]);}
        for(int i=0;i<EDGES;i++){o.writeInt(edgeN[i]);o.writeFloat(travel[i]);o.writeFloat(risk[i]);}
    }
    static SpatialWorld read(DataInputStream in)throws IOException{
        SpatialWorld m=new SpatialWorld();m.frameCount=count(in);m.transitions=count(in);
        for(int i=0;i<SLOTS;i++){m.terrainN[i]=count(in);m.terrain[i]=range(in,0,100);m.landmarks[i]=count(in);}
        for(int i=0;i<EDGES;i++){m.edgeN[i]=count(in);m.travel[i]=range(in,-1,1);m.risk[i]=range(in,0,1);}
        return m;
    }
    static int count(DataInputStream in)throws IOException{int n=in.readInt();if(n<0||n>1000000)throw new IOException("count");return n;}
    static float range(DataInputStream in,float lo,float hi)throws IOException{float x=in.readFloat();if(!Float.isFinite(x)||x<lo||x>hi)throw new IOException("range");return x;}
}
