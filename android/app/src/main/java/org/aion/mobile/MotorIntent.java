package org.aion.mobile;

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
        x=dx;y=dy;active=true;
        return new Command(x,y,Math.max(320,Math.min(620,duration)));
    }
    Command reactive(float dx,float dy,int duration){
        float len=(float)Math.hypot(dx,dy);if(len>1){dx/=len;dy/=len;}
        x=dx;y=dy;active=true;return new Command(x,y,Math.max(120,Math.min(300,duration)));
    }
    void reset(){active=false;x=y=0;}
}
