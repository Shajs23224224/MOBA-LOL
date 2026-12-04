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
    private Scene baseline;
    private OnlinePolicy.Choice sceneAction;
    private int sceneVerified;

    // Compare separated patches of terrain around the hero. Subtract camera
    // translation using the hero's screen position in both observations.
    record Scene(int[] pixels, int width, int height, int playerX, int playerY) {
        private int luma(int x, int y) {
            int color = pixels[y * width + x];
            return (3 * (color >> 16 & 255) + 6 * (color >> 8 & 255) + (color & 255)) / 10;
        }

        private int patchShift(Scene next, int cx, int cy) {
            int best = Integer.MAX_VALUE, second = Integer.MAX_VALUE, shift = -1;
            for (int y = -32; y <= 32; y += 2) {
                for (int x = -32; x <= 32; x += 2) {
                    int error = 0;
                    for (int row = -6; row <= 6; row += 3)
                        for (int col = -6; col <= 6; col += 3)
                            error += Math.abs(luma(cx + col, cy + row) - next.luma(cx + col + x, cy + row + y));
                    if (error < best) {
                        second = best;
                        best = error;
                        shift = (y + 32) * 65 + x + 32;
                    } else second = Math.min(second, error);
                }
            }
            return best <= 325 && second - best >= 50 ? shift : -1;
        }

        // Require agreement in three separate patches and a measured direction
        // consistent with the command. Ambiguous texture and cuts are unknown.
        int result(Scene next, float dx, float dy) {
            if (next == null || width != next.width || height != next.height || height < 120 || width < 200) return 0;
            int[] shifts = new int[4];
            for (int i = 0; i < shifts.length; i++)
                shifts[i] = patchShift(next, width * (i % 2 == 0 ? 34 : 66) / 100,
                    height * (i < 2 ? 36 : 64) / 100);
            for (int shift : shifts) {
                if (shift < 0) continue;
                int sx = shift % 65, sy = shift / 65, votes = 0;
                for (int other : shifts)
                    if (other >= 0 && Math.hypot(other % 65 - sx, other / 65 - sy) <= 3) votes++;
                if (votes < 3) continue;
                double x = next.playerX - playerX - (sx - 32);
                double y = next.playerY - playerY - (sy - 32);
                double length = Math.hypot(x, y);
                if (length <= 2) return -1;
                return length >= 5 && length <= 48 && x * dx + y * dy >= .75 * length ? 1 : 0;
            }
            return 0;
        }
    }

    void trackScene(Scene scene, OnlinePolicy.Choice action) {
        baseline = scene;
        sceneAction = action;
    }

    OnlinePolicy.Choice observeScene(Scene next, Control map, long captured) {
        if (!awaiting || baseline == null || captured <= started || captured > expires) return null;
        if (before != null && map != null) return null;
        int result = baseline.result(next, dx, dy);
        if (result == 0) return null;
        awaiting = false;
        if (result < 0) { stationary++; return null; }
        verified++;
        sceneVerified++;
        return sceneAction;
    }
    void reset(){state=State.IDLE;id=started=expires=completedId=0;sent=accepted=completed=failed=verified=stationary=0;before=null;baseline=null;sceneAction=null;sceneVerified=0;awaiting=false;}
    void begin(long ticket,long now,int duration,boolean wasHeld,boolean steering,Control map,float x,float y){
        id=ticket;started=now;expires=now+duration+1200;before=map;dx=x;dy=y;
        baseline=null;sceneAction=null;awaiting=false;sent++;
        state=!wasHeld?State.ACTIVATING:steering?State.STEERING:State.MAINTAINING;
    }
    void accepted(long ticket){if(ticket==id)accepted++;}
    int verified(){return verified;}
    int stationary(){return stationary;}
    String summary(){return "Órdenes "+sent+" · Android "+accepted+" · fin "+completed+" · avance "+verified+" (terreno "+sceneVerified+")";}
    void moving(long ticket){if(ticket==id)state=State.MOVING;}
    void complete(long ticket,boolean held){
        if(ticket!=id||completedId==ticket)return;
        completedId=ticket;completed++;awaiting=before!=null||baseline!=null;
        state=held?State.MAINTAINING:State.IDLE;
    }
    void observe(Control map,long captured){
        if(!awaiting||before==null||map==null||captured<=started||captured>expires)return;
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
