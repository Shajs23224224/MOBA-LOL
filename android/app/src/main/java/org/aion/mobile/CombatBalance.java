package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Active encounter scheduler. The former 50/50 balance remains telemetry only.
 * Safety and visible threats override exploration; only completed actions count.
 */
final class CombatBalance {
    private record Entry(boolean combat,int ms,boolean hit){}
    private final ArrayDeque<Entry> recent=new ArrayDeque<>();
    private int combatMs,exploreMs,offensiveCount;
    private long recallAfter;
    boolean hunt(){return combatMs<=exploreMs;}
    int combatPercent(){return combatMs+exploreMs==0?50:Math.round(100f*combatMs/(combatMs+exploreMs));}
    int offensiveCount(){return offensiveCount;}
    void reset(){recent.clear();combatMs=exploreMs=offensiveCount=0;recallAfter=0;}
    void completed(OnlinePolicy.Choice c){
        if(!inMatch(c.before().stage())||(c.arm().equals("fixed")||c.arm().equals("upgrade")))return;
        boolean combat=!c.arm().equals("explore")&&!(c.arm().equals("macro/ROTAR")&&c.before().enemy()==null);
        if(!combat&&!c.move().control().label().matches("JOYSTICK|MOVEMENT JOYSTICK|MOVIMIENTO"))return;
        int ms=Math.max(100,Math.min(620,c.move().duration()));
        boolean offensive=TargetSafety.offensive(c);
        if(offensive)offensiveCount++;
        recent.addLast(new Entry(combat,ms,offensive));
        if(combat)combatMs+=ms;else exploreMs+=ms;
        while(recent.size()>60){var old=recent.removeFirst();if(old.combat)combatMs-=old.ms;else exploreMs-=old.ms;}
    }
    String label(){int c=combatPercent();return "Combate "+c+"% · Explorar "+(100-c)+"% · ataques "+offensiveCount;}
    OnlinePolicy.Choice choose(OnlinePolicy.Choice micro,OnlinePolicy.Choice macro,List<Control> controls,
                              OnlinePolicy.State s,CombatTactics tactics,CuriousExplorer explorer,long now){
        if(!inMatch(s.stage())){reset();return macro;}
        if(micro!=null&&micro.arm().equals("fixed")&&micro.move().name().equals("Compra recomendada")&&s.enemy()==null)return micro;
        if(s.enemy()==null&&tactics.retreat(now)&&!tactics.threatened(now)&&now>=recallAfter&&get(controls,"HUD/CONTROL/RECALL")==null){
            Control recall=get(controls,"RECALL","REGRESAR A BASE","RETIRADA");
            if(recall!=null){recallAfter=now+10000;return new OnlinePolicy.Choice(new Move("Regresar a base",recall,0,0,80),"fixed",s);}
        }
        if(s.enemy()!=null){
            // Never wander away for curiosity when a visible opponent can be engaged.
            if(tactics.retreat(now))return micro!=null?micro:macro;
            var engaged=tactics.engage(micro,controls,s,now);
            if(engaged!=null)return engaged;
            if(macro!=null&&!macro.arm().startsWith("macro/REPLEGARSE"))return tactics.engage(macro,controls,s,now);
        }
        if(get(controls,"MAP_ENEMY_HERO")==null&&get(controls,"ENEMY TURRET","TORRE ENEMIGA","ENEMY TOWER","ENEMY MINION","SUBDITO ENEMIGO","MINION ENEMIGO")!=null&&macro!=null)return macro;
        boolean hunt=true; // Exploration serves contact; the old ratio is telemetry, not a quota.
        var plan=explorer.plan(controls,s,now,hunt);
        return plan!=null?plan:macro;
    }
}
