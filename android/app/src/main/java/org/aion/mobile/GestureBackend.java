package org.aion.mobile;

/** Explicit backend selection. A successful callback is not proof of movement. */
final class GestureBackend {
    enum Mode { FINITE_PROBE, CONTINUOUS, FINITE_RECOVERY }
    private Mode mode=Mode.FINITE_PROBE;
    private int failures,stationary,unverified,goodSegments,recoveryProfile;
    Mode mode(){return mode;}
    boolean continuous(){return mode==Mode.CONTINUOUS;}
    void reset(){mode=Mode.FINITE_PROBE;failures=stationary=unverified=goodSegments=recoveryProfile=0;}
    void completed(){if(!continuous())unverified++;}
    void result(boolean displaced){
        unverified=0;
        if(displaced){
            stationary=0;
            // Promote only after observable movement. A continuation failure can
            // be device-specific, so allow a new attempt after three good finite segments.
            if(mode==Mode.FINITE_RECOVERY)goodSegments++;
            if(mode==Mode.FINITE_PROBE||goodSegments>=3){
                mode=Mode.CONTINUOUS;goodSegments=0;
            }
        }else{
            goodSegments=0;
            stationary++;
            if(stationary>=2&&stationary%2==0){
                // Keep a working profile while confirming it. A single success
                // must not switch back to the stroke that was just ineffective.
                recoveryProfile=mode==Mode.FINITE_RECOVERY?(recoveryProfile+1)%3:0;
                mode=Mode.FINITE_RECOVERY;
            }
        }
    }
    void failure(){
        failures++;stationary=unverified=goodSegments=0;
        recoveryProfile=profile()==1?0:1;mode=Mode.FINITE_RECOVERY;
    }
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
        if(safe&&!continuous()){
            if(mode==Mode.FINITE_RECOVERY)return switch(profile()){
                case 1 -> 580;
                case 2 -> 800;
                default -> 400;
            };
            return 420;
        }
        return Math.max(320,Math.min(continuous()?700:850,planned));
    }
    /** Cycle distinct finite strokes after observable stationary results or
     * driver cancellations; only real displacement promotes continuation. */
    int profile(){return mode==Mode.FINITE_RECOVERY?recoveryProfile:0;}
    float radius(float normal){
        if(mode!=Mode.FINITE_RECOVERY)return normal;
        return normal*switch(profile()){case 1 -> .94f;case 2 -> .62f;default -> .76f;};
    }
    // Start with a single finite contact; some touch drivers reject an
    // unverified continuation. Try the split probe only after measured
    // stationarity and never after Android has rejected a gesture.
    boolean stagedProbe(){return mode==Mode.FINITE_RECOVERY&&profile()==2&&failures==0;}
    // With neither a reliable map nor a scene match, alternate a direct
    // swipe and a finite hold. Unknown observations never promote the driver.
    boolean directSwipe(){return mode==Mode.FINITE_PROBE?(unverified/2)%2==0:mode==Mode.FINITE_RECOVERY&&profile()==0;}
    int rampDuration(int duration){return Math.max(90,Math.min(140,duration/3));}
    float tailAmplitude(){return mode==Mode.FINITE_RECOVERY&&profile()==1?2f:4f;}
    String status(){return mode+" · perfil "+profile()+" · fallos "+failures+" · quieto "+stationary;}
}

