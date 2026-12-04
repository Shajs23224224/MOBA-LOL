package org.aion.mobile;

import java.util.List;
import static org.aion.mobile.MatchPolicy.*;

/** Pure controller: stable analog displacement and explicit continuous-contact duration. */
final class MotorIntent {
    record Command(float x,float y,int durationMs){}
    private boolean active;
    private float x,y;
    Command command(float dx,float dy,int duration,boolean detour) {
        if(!Float.isFinite(dx)||!Float.isFinite(dy))throw new IllegalArgumentException("nonfinite direction");
        float length=(float)Math.hypot(dx,dy);
        if(length>1){dx/=length;dy/=length;}
        if(active && !detour && x*dx+y*dy>0.5f){
            dx=.72f*x+.28f*dx;dy=.72f*y+.28f*dy;
        }
        // Keep the contact displaced rather than repeatedly tapping the center.
        float n=(float)Math.hypot(dx,dy);
        if(n>.15f&&n<.92f){dx*=.92f/n;dy*=.92f/n;}
        x=dx;y=dy;active=true;
        return new Command(x,y,Math.max(320,Math.min(620,duration)));
    }
    Command reactive(float dx,float dy,int duration){
        float len=(float)Math.hypot(dx,dy);if(len>1){dx/=len;dy/=len;}
        x=dx;y=dy;active=true;return new Command(x,y,Math.max(120,Math.min(300,duration)));
    }
    Command pursuit(float dx,float dy,int duration){
        return command(dx,dy,Math.max(420,duration),false);
    }
    /** Travel is not a sequence of tiny advances. Only extend a learned direction
     * if the current terrain supports it and health/danger checks passed. */
    Command travel(float dx,float dy,int requested,List<Control> controls,boolean safe,boolean detour){
        Command c=command(dx,dy,requested,detour);
        if(!safe||detour)return c;
        double norm=Math.hypot(c.x,c.y),alignment=-1;int ground=-100;
        if(norm<.15)return c;
        for(Control path:controls)if(path.label().startsWith("PATH/")){
            double a=(path.x()*c.x+path.y()*c.y)/(1000*norm);
            if(a>alignment){alignment=a;ground=path.barWidth();}
        }
        // The direction is full speed; the interval adapts to local evidence.
        int duration=alignment>=.88&&ground>=18?1200:alignment>=.8&&ground>=0?900:Math.max(620,c.durationMs);
        return new Command(c.x,c.y,duration);
    }
    private static boolean liveAnchorEvidence(List<Control> controls,boolean physicallyHeld,boolean knownMatch){
        return physicallyHeld&&knownMatch&&!LobbyPolicy.strongMenu(controls)
            &&get(controls,"ATTACK","ATACAR","BASIC ATTACK","ATAQUE BASICO")!=null
            &&get(controls,"PLAYER","JUGADOR")!=null
            &&(get(controls,"MAP_SELF")!=null||controls.stream().filter(c->c.label().startsWith("PATH/")).count()>=8||LobbyPolicy.localHud(controls));
    }
    static boolean recoverAnchor(List<Control> controls,boolean physicallyHeld,boolean knownMatch){
        return liveAnchorEvidence(controls,physicallyHeld,knownMatch)
            &&get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK")==null;
    }
    /** A moving knob is not a new joystick centre. Only reuse the origin with
     * independent current battlefield evidence and a physically continued stroke. */
    static boolean stabilizeAnchor(List<Control> controls,boolean physicallyHeld,boolean knownMatch,int x,int y,int width,int height){
        if(!liveAnchorEvidence(controls,physicallyHeld,knownMatch)||x<=0||x>=width/2||y<=height/3||y>=height-1)return false;
        controls.removeIf(c->c.label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK"));
        controls.add(new Control("JOYSTICK",x,y));
        return true;
    }
    /** Replanning intervals are not joystick release intervals. Keep the same
     * pointer between shorter observations instead of travelling blindly for 1.2s. */
    static int feedbackInterval(int planned,boolean compatible){
        return Math.min(planned,compatible?850:620);
    }
    /** An old valid timestamp must never become a new one just because it is stale. */
    static long captureTime(long timestamp,long requested,long now){
        return timestamp>0&&timestamp<=now?timestamp:requested;
    }
    static boolean freshForMovement(long age){return age>=0&&age<=1250;}
    static boolean freshForAttack(long age){return age>=0&&age<650;}
    static long renewalBudget(long now,long actionCompleted){return actionCompleted<=0||now<actionCompleted?0:Math.max(0,900-(now-actionCompleted));}
    // Single-stroke fallback: travel quickly to the displaced position and
    // remain close to it for the remainder of the gesture (not a slow drag).
    static float[][] holdTail(float x,float y,float dx,float dy,int duration){
        return holdTail(x,y,dx,dy,duration,4f);
    }
    static float[][] holdTail(float x,float y,float dx,float dy,int duration,float amplitude){
        float distance=(float)Math.hypot(dx,dy);
        if(distance<1||duration<=85)return new float[0][2];
        float px=-dy/distance*amplitude,py=dx/distance*amplitude;
        int count=Math.min(512,Math.max(2,(int)(distance*(duration/65f-1)/(2*amplitude))));
        float[][] tail=new float[count+1][2];
        for(int i=0;i<count;i++){float sign=i%2==0?1:-1;tail[i][0]=x+px*sign;tail[i][1]=y+py*sign;}
        tail[count][0]=x;tail[count][1]=y;
        return tail;
    }
    boolean moving(){return active&&Math.hypot(x,y)>.15;}
    float headingX(){return x;}
    float headingY(){return y;}

    /** A movement decision stays active across observation and brief secondary actions.
     * Every renewal requires live HUD/terrain and the current tactical safety veto.
     * A segment duration is a feedback interval, not a request to lift the finger. */
    boolean canContinue(List<Control> controls,OnlinePolicy.State s,boolean safe,boolean requireTerrain){
        if(!moving()||!safe||!inMatch(s.stage())||s.player()==null
                ||get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK")==null)return false;
        Control hp=get(controls,"HUD/HP_PERCENT");
        if(hp!=null&&hp.barWidth()<=22)return false;
        Control map=get(controls,"MAP_SELF");
        double[] inward=Navigation.inward(map);
        if(Math.hypot(inward[0],inward[1])>.5&&x*inward[0]+y*inward[1]<-.05)return false;
        double bestAlignment=-1;int pathScore=0;
        for(Control c:controls)if(c.label().startsWith("PATH/")){
            double alignment=(c.x()*x+c.y()*y)/(1000*Math.hypot(x,y));
            if(alignment>bestAlignment){bestAlignment=alignment;pathScore=c.barWidth();}
        }
        if(bestAlignment>=.80&&pathScore<-15)return false;
        return !requireTerrain||bestAlignment>=.80&&pathScore>=10;
    }
    private boolean combatHeading(OnlinePolicy.State s,Control enemy){
        if(enemy==null)return true;
        double dx=enemy.x()-s.player().x(),dy=enemy.y()-s.player().y(),n=Math.hypot(dx,dy);
        if(n<1)return false;
        double distance=n/s.screenWidth(),dot=(x*dx+y*dy)/(Math.hypot(x,y)*n);
        // Keep pursuit while entering range, or a lateral/orbiting move while trading.
        // Stop advancing at point blank and do not walk out of effective range.
        return !(distance<.065&&dot>.30)&&!(distance>.10&&dot<-.35);
    }
    boolean keepFor(OnlinePolicy.Choice choice,List<Control> controls,boolean safe){
        var s=choice.before();
        if(!canContinue(controls,s,safe,false))return false;
        String arm=choice.arm();
        if(arm.equals("upgrade")||arm.equals("hud/regen")||arm.equals("hud/revitalize")||choice.move().name().equals("Compra recomendada"))
            return combatHeading(s,s.enemy());
        if(arm.equals("attack")||arm.equals("skill1")){
            return s.enemy()!=null&&TargetSafety.visibleHostile(s.enemy(),controls,s.screenWidth())
                &&combatHeading(s,s.enemy());
        }
        // A dash, ultimate, recall, tower attack or unknown action can change
        // the position or require a stationary cast; never blindly carry it.
        return false;
    }
    OnlinePolicy.Choice continueChoice(List<Control> controls,OnlinePolicy.State s,boolean safe){
        if(!canContinue(controls,s,safe,true)||!combatHeading(s,s.enemy()))return null;
        Control stick=get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
        return new OnlinePolicy.Choice(new Move("Mantener desplazamiento decidido",stick,x,y,460),"nav/continue",s);
    }
    void reset(){active=false;x=y=0;}
}
