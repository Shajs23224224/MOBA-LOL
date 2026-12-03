package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class Recovery423Probe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var op=new OperationWatchdog();
        long a=op.begin();check(op.finish(a),"expiry owns pending ticket");
        long b=op.begin();check(!op.finish(a)&&op.current(b),"late callback cannot disturb new cycle");
        check(op.finish(b)&&!op.finish(b),"completion exactly once");
        long c=op.begin();op.cancel();check(!op.finish(c),"stop invalidates callback");
        int w=768,h=346;int[] p=new int[w*h];Arrays.fill(p,0xff497452);
        BattleRegressionProbe.rect(p,w,350,131,410,136,0xff191919);
        BattleRegressionProbe.rect(p,w,351,132,409,135,0xff54d634);
        // Red decoration under the hero and a double-line kill message.
        BattleRegressionProbe.rect(p,w,367,181,395,184,0xffce2925);
        BattleRegressionProbe.rect(p,w,270,62,490,63,0xffec2424);
        BattleRegressionProbe.rect(p,w,270,85,490,86,0xffec2424);
        BattleRegressionProbe.rect(p,w,370,65,421,70,0xff191919);
        BattleRegressionProbe.rect(p,w,371,66,420,69,0xffcf2727);
        BattleRegressionProbe.rect(p,w,530,130,570,137,0xff191919);
        BattleRegressionProbe.rect(p,w,531,132,569,135,0xffe92424);
        var vision=BattleVision.scan(p,w,h,w,h);
        var enemies=vision.stream().filter(x->x.label().equals("ENEMY")).toList();
        check(enemies.size()==1&&enemies.get(0).x()>520,"reject banner and armor, retain actual rival: "+enemies);
        var frame=new ArrayList<>(List.of(new Control("PLAYER",778,267,28),new Control("HUD/HP_PERCENT",778,267,100),new Control("JOYSTICK",302,542),new Control("ATTACK",1280,570),new Control("MAP_SELF",175,887,240),new Control("MAP_ALLY_CORE",185,831),new Control("MAP_ENEMY_CORE",822,157)));
        for(int k=0;k<16;k++)frame.add(new Control("PATH/"+k,(int)(Math.cos(k*Math.PI/8)*1000),(int)(Math.sin(k*Math.PI/8)*1000),25));
        var lobby=new LobbyPolicy(LobbyPolicy.Mode.values()[0],false);
        frame.add(new Control("HUD/LOBBY_GOLD",1200,540));
        check(lobby.useBattleVision(frame),"visible battlefield bypasses slow menu OCR on first frame");
        frame.add(new Control("HUD/MODE_SELECTOR",600,300));
        check(!lobby.useBattleVision(frame),"selector retains menu OCR");
        frame.removeIf(x->x.label().equals("HUD/MODE_SELECTOR")||x.label().equals("HUD/LOBBY_GOLD"));
        var s=OnlinePolicy.State.from(frame,1536);
        var step=new Navigation().steer(null,frame,s);
        check(step!=null&&step.move().dx()>.3&&step.move().dy()<-.3&&step.move().duration()>=520,"healthy base exit prioritizes front");
        check(!TargetSafety.mayAttack(frame,s),"no offensive touch without target");
        System.out.println("0.42.3: stale callback isolation, banner/armor rejection, healthy base recovery OK");
    }
}
