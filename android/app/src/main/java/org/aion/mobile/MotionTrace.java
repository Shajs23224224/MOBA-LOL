package org.aion.mobile;

import static org.aion.mobile.MatchPolicy.*;

/** Main-thread motor execution ledger. Dispatch acceptance is not motion proof.
 * Map displacement is a separate observation; missing/teleport-like data is unknown. */
final class MotionTrace {
    enum State { IDLE, ACTIVATING, MOVING, STEERING, MAINTAINING, RELEASING, RECOVERING, FAILED }
    private State state=State.IDLE;
    private long id,started,expires,completedId;
    private int sent,accepted,completed,failed,verified,stationary;
    private Control before;
    private float dx,dy;
    private boolean awaiting;
    void reset(){state=State.IDLE;id=started=expires=completedId=0;sent=accepted=completed=failed=verified=stationary=0;before=null;awaiting=false;}
    void begin(long ticket,long now,int duration,boolean wasHeld,boolean steering,Control map,float x,float y){
        id=ticket;started=now;expires=now+duration+1200;before=map;dx=x;dy=y;
        awaiting=false;sent++;
        state=!wasHeld?State.ACTIVATING:steering?State.STEERING:State.MAINTAINING;
    }
    void accepted(long ticket){if(ticket==id)accepted++;}
    int verified(){return verified;}
    int stationary(){return stationary;}
    String summary(){return "Órdenes "+sent+" · Android "+accepted+" · fin "+completed+" · avance "+verified;}
    void moving(long ticket){if(ticket==id)state=State.MOVING;}
    void complete(long ticket,boolean held){
        if(ticket!=id||completedId==ticket)return;
        completedId=ticket;completed++;awaiting=before!=null;
        state=held?State.MAINTAINING:State.IDLE;
    }
    void observe(Control map,long captured){
        if(!awaiting||map==null||captured<=started||captured>expires)return;
        awaiting=false;
        double x=map.x()-before.x(),y=map.y()-before.y(),length=Math.hypot(x,y);
        if(length>=130)return;
        if(length>=7&&x*dx+y*dy>3)verified++;
        else if(length<7)stationary++;
    }
    void releasing(){state=State.RELEASING;}
    void idle(){state=State.IDLE;}
    void failed(){failed++;state=State.FAILED;awaiting=false;}
    String status(){return "Motor "+state+" #"+id+" · gestos "+completed+"/"+accepted+"/"+sent+" · avance observado "+verified+" · sin avance "+stationary+" · fallos "+failed;}
}
