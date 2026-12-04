package org.aion.mobile;

/** Explicit backend selection. A successful callback is not proof of movement. */
final class GestureBackend {
    enum Mode { FINITE_PROBE, CONTINUOUS, FINITE_RECOVERY }
    private Mode mode=Mode.FINITE_PROBE;
    private int failures,stationary,finiteSamples;
    Mode mode(){return mode;}
    boolean continuous(){return mode==Mode.CONTINUOUS;}
    void reset(){mode=Mode.FINITE_PROBE;failures=stationary=finiteSamples=0;}
    void completed(){if(!continuous())finiteSamples++;}
    void result(boolean displaced){
        if(displaced){
            stationary=0;
            // Promote only after observable movement. A continuation failure can
            // be device-specific, so allow a new attempt after three good finite segments.
            if(!continuous()&&(mode==Mode.FINITE_PROBE||finiteSamples>=3)){
                mode=Mode.CONTINUOUS;finiteSamples=0;
            }
        }else{
            stationary++;
            if(stationary>=2){
                mode=Mode.FINITE_RECOVERY;finiteSamples=0;
            }
        }
    }
    void failure(){failures++;stationary=0;finiteSamples=0;mode=Mode.FINITE_RECOVERY;}
    /** Keep one ACTION_DOWN through an extended gesture. Only in a safe
     * corridor extend the first/recovery stroke; reactive motions remain brief. */
    int duration(int planned,boolean safe,boolean reactive){
        return duration(planned,safe,reactive,false);
    }
    int duration(int planned,boolean safe,boolean reactive,boolean combat){
        if(reactive)return Math.max(120,Math.min(300,planned));
        // Reassess a moving enemy sooner without shortening safe exploration
        // or lifting an already continued pointer.
        if(combat&&continuous())return Math.max(320,Math.min(420,planned));
        if(safe&&!continuous())return Math.max(950,Math.min(1350,planned));
        return Math.max(320,Math.min(continuous()?700:850,planned));
    }
    float radius(float normal){
        // After repeated completed but stationary gestures try a shorter offset;
        // this remains inside the visually identified analog ring.
        return mode==Mode.FINITE_RECOVERY&&stationary>=2?normal*.76f:normal;
    }
    String status(){return mode+" · fallos "+failures+" · quieto "+stationary;}
}
