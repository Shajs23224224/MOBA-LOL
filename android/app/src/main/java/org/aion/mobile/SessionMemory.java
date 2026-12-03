package org.aion.mobile;

import java.io.*;
import java.util.*;

/** Twenty-four bounded, typed persistent queues populated from real session evidence.
 * Transition queue supplies replay; other queues preserve audit and context evidence.
 */
final class SessionMemory {
    enum Kind { OBSERVATION, EPISODE, SKILL, TERRAIN, ENTITY, MISSION, TACTIC, ECONOMY, THREAT, OUTCOME, ERROR, CHECKPOINT, ROUTE, EVASION, SIEGE, WAVE, COOLDOWN, TARGET, MOTOR, PREDICTION, UNCERTAINTY, REWARD, POSITION, TEAM }
    static final int LIMIT=64,REPLAY=512;
    record Trace(String label,float[] data){}
    private final EnumMap<Kind,ArrayDeque<Trace>> banks=new EnumMap<>(Kind.class);
    SessionMemory(){for(Kind k:Kind.values())banks.put(k,new ArrayDeque<>());}
    void add(Kind kind,String label,float... data){
        if(label.length()>200||data.length>64)return;
        for(float f:data)if(!Float.isFinite(f))return;
        var b=banks.get(kind);int max=kind==Kind.EPISODE?REPLAY:LIMIT;
        if(b.size()>=max)b.removeFirst();b.addLast(new Trace(label,data.clone()));
    }
    int size(Kind kind){return banks.get(kind).size();}
    Trace sample(Kind kind,Random random){
        var b=banks.get(kind);if(b.isEmpty())return null;
        int i=random.nextInt(b.size());for(Trace t:b)if(i--==0)return t;return null;
    }
    List<Trace> episodes(){return new ArrayList<>(banks.get(Kind.EPISODE));}
    void write(DataOutputStream out)throws IOException{
        for(Kind kind:Kind.values()){
            var b=banks.get(kind);out.writeInt(b.size());
            for(Trace t:b){out.writeUTF(t.label);out.writeInt(t.data.length);for(float f:t.data)out.writeFloat(f);}
        }
    }
    static SessionMemory read(DataInputStream in,boolean legacy)throws IOException{
        var m=new SessionMemory();
        for(Kind kind:Kind.values()){
            if(legacy&&kind.ordinal()>=12)break;
            int n=in.readInt();if(n<0||n>(kind==Kind.EPISODE?REPLAY:LIMIT))throw new IOException("memory count");
            for(int i=0;i<n;i++){
                String label=in.readUTF();int dim=in.readInt();if(label.length()>200||dim<0||dim>64)throw new IOException("memory shape");
                float[] d=new float[dim];for(int j=0;j<dim;j++){d[j]=in.readFloat();if(!Float.isFinite(d[j]))throw new IOException("memory value");}
                m.add(kind,label,d);
            }
        }
        return m;
    }
    void frame(OnlinePolicy.State s,List<MatchPolicy.Control> controls){
        if(!MatchPolicy.inMatch(s.stage()))return;
        add(Kind.OBSERVATION,"HUD",LearnedDynamics.state(s));
        int enemies=0;float[] path=new float[16];boolean havePath=false;
        for(var c:controls){
            if(c.label().equals("ENEMY"))enemies++;
            if(c.label().startsWith("TEXT/"))add(Kind.OBSERVATION,c.label(),c.x(),c.y());
            if(c.label().startsWith("HUD/"))add(Kind.ECONOMY,c.label(),c.barWidth());
            if(c.label().startsWith("LEARNED/")||c.label().startsWith("YOLO/")||c.label().startsWith("VISUAL_OBJECT/"))add(Kind.ENTITY,c.label(),c.x(),c.y(),c.barWidth());
            if(c.label().startsWith("MAP_")&&!c.label().equals("MAP_TERRAIN"))add(Kind.ENTITY,c.label(),c.x()/1000f,c.y()/1000f,c.barWidth());
            if(c.label().startsWith("PATH/")){
                try{int k=Integer.parseInt(c.label().substring(5));if(k>=0&&k<16){path[k]=c.barWidth();havePath=true;}}catch(NumberFormatException ignored){}
            }
            if(c.label().startsWith("PATH/"))add(Kind.ROUTE,c.label(),c.barWidth());
            if(c.label().contains("TOWER")||c.label().contains("TURRET")||c.label().contains("BASE")||c.label().contains("STRUCTURE")||c.label().contains("CORE"))add(Kind.SIEGE,c.label(),c.x(),c.y(),c.barWidth());
            if(c.label().contains("MINION")||c.label().contains("WAVE"))add(Kind.WAVE,c.label(),c.x(),c.y(),c.barWidth());
            if(c.label().contains("ALLY"))add(Kind.TEAM,c.label(),c.x(),c.y(),c.barWidth());
            if(c.label().contains("THREAT")||c.label().contains("PROJECTILE"))add(Kind.EVASION,c.label(),c.x(),c.y(),c.barWidth());
            if(c.label().startsWith("SKILL ")||c.label().startsWith("ICON/"))add(Kind.COOLDOWN,c.label(),c.barWidth());
            if(c.label().startsWith("MISSION/"))add(Kind.MISSION,c.label());
            if(c.label().startsWith("ICON/")||c.label().startsWith("SKILL "))add(Kind.SKILL,c.label(),c.barWidth());
            if(c.label().startsWith("COMPRAR")||c.label().startsWith("BUY "))add(Kind.ECONOMY,c.label());
        }
        if(havePath)add(Kind.TERRAIN,"corridors",path);
        if(s.player()!=null)add(Kind.POSITION,"player",s.player().x()/(float)s.screenWidth(),s.player().y()/(float)s.screenWidth());
        if(s.enemy()!=null)add(Kind.TARGET,"enemy",s.enemy().x()/(float)s.screenWidth(),s.enemy().y()/(float)s.screenWidth(),s.enemy().barWidth());
        if(s.player()!=null)add(Kind.ENTITY,"player",(float)s.player().x()/s.screenWidth(),(float)s.player().y()/s.screenWidth(),s.player().barWidth());
        if(s.enemy()!=null)add(Kind.ENTITY,"enemy",(float)s.enemy().x()/s.screenWidth(),(float)s.enemy().y()/s.screenWidth(),s.enemy().barWidth());
        if(enemies>0)add(Kind.THREAT,"enemies",enemies,LearnedDynamics.hp(s.player()),(float)s.distance());
    }
}
