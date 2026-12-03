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
    // Single-stroke fallback: travel quickly to the displaced position and
    // remain close to it for the remainder of the gesture (not a slow drag).
    static float[][] holdTail(float x,float y,float dx,float dy,int duration){
        float distance=(float)Math.hypot(dx,dy);
        if(distance<1||duration<=85)return new float[0][2];
        float px=-dy/distance*4,py=dx/distance*4;
        int count=Math.min(120,Math.max(2,(int)(distance*(duration/65f-1)/8)));
        float[][] tail=new float[count+1][2];
        for(int i=0;i<count;i++){float sign=i%2==0?1:-1;tail[i][0]=x+px*sign;tail[i][1]=y+py*sign;}
        tail[count][0]=x;tail[count][1]=y;
        return tail;
    }
    void reset(){active=false;x=y=0;}
}
