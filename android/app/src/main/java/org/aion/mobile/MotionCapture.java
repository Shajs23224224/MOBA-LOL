package org.aion.mobile;

/** Timing policy for an independent, single-slot movement screenshot pipeline.
 * The motor and capture have distinct watchdogs; no overlapping touch dispatch. */
final class MotionCapture {
    private int requested,used,failed;
    static long requestDelay(int duration,long started,long previousRequest){
        // Finish the screenshot close to the end of an ongoing, movement-only stroke.
        // Android's screenshot throttle is respected even when the movement is short.
        long delay=Math.max(duration-135L,Math.max(0,350-(started-previousRequest)));
        return duration>=350&&delay<=duration-50L?delay:-1;
    }
    static boolean usable(long captured,long now){
        return captured>0&&now>=captured&&now-captured<=350;
    }
    void requested(){requested++;}
    void consumed(){used++;}
    void failed(){failed++;}
    void reset(){requested=used=failed=0;}
    String status(){return "Captura paralela "+used+"/"+requested+" · fallos "+failed;}
}
