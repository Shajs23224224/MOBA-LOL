package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Explicit team identity takes precedence over unlabeled geometry. Unknown structures are not attackable. */
final class TargetSafety {
    static boolean context(String label){return label.startsWith("TRACK/")||label.startsWith("VISION/")||label.startsWith("LEARNED/")||label.startsWith("TEXT/")||label.startsWith("YOLO/")||label.startsWith("YOLO_TRACK/")||label.startsWith("VISUAL_OBJECT/")||label.startsWith("HUD/")||label.startsWith("MISSION/");}
    static boolean ally(String label){return !context(label)&&label.matches(".*(ALLY|ALLIED|ALIAD|AMIG|FRIENDLY|OWN TOWER|OWN TURRET).*");}
    static boolean explicitEnemy(String label){return !context(label)&&!ally(label)&&label.matches(".*(ENEMY|ENEMIG|HOSTILE).*");}
    static boolean turret(String label){return label.matches(".*(TORRE|TOWER|TURRET|NEXUS|NEXO|STRUCTURE|CORE|NUCLEO).*")&&!label.matches(".*(OBSTACLE|OBSTACULO|WALL|MURO|ROCA|ROCK).*");}
    static boolean mapStructure(Control c){return c!=null&&c.label().matches("MAP_ENEMY_(STRUCTURE|CORE)");}
    static boolean hostileStructure(Control c,List<Control> controls,int w){
        return c!=null&&c.label().matches("ENEMY (TURRET|TOWER|NEXUS|CORE|STRUCTURE)|TORRE ENEMIGA|NEXO ENEMIGO|NUCLEO ENEMIGO")&&visibleHostile(c,controls,w);
    }
    static boolean near(Control a,Control b,int width){return Math.abs(a.x()-b.x())<width*.025&&Math.abs(a.y()-b.y())<width*.017;}
    static boolean conflict(Control a,Control b,int width){
        if(turret(a.label())!=turret(b.label())&&(a.label().contains("MINION")||b.label().contains("MINION")||a.label().contains("HERO")||b.label().contains("HERO")))return false;
        return near(a,b,width);
    }
    static boolean visibleHostile(Control c,List<Control> controls,int width){
        if(c==null||c.label().startsWith("MAP_")||!explicitEnemy(c.label())||c.label().matches(".*(WALL|ROCK|OBSTACLE|OBSTACULO|MURO|ROCA).*"))return false;
        for(Control a:controls)if(!a.label().startsWith("MAP_")&&ally(a.label())&&conflict(a,c,width))return false;
        return true;
    }
    static void sanitize(List<Control> controls,int width){
        ArrayList<Control> allies=new ArrayList<>();
        for(Control c:controls)if(!c.label().startsWith("MAP_")&&ally(c.label()))allies.add(c);
        controls.removeIf(c->!c.label().startsWith("MAP_")&&explicitEnemy(c.label())&&allies.stream().anyMatch(a->conflict(a,c,width)));
    }
    static double basicReach(List<Control> controls,OnlinePolicy.State state){
        Control rival=state.enemy();
        if(state.targetId()>=0)return .16;
        boolean visibleBar=rival!=null&&rival.barWidth()>0&&controls.contains(rival)
            &&visibleHostile(rival,controls,state.screenWidth());
        boolean confirmedYolo=rival!=null&&controls.contains(rival)&&visibleHostile(rival,controls,state.screenWidth())
            &&controls.stream().anyMatch(c->c.label().equals("YOLO_TRACK/ENEMY HERO")&&near(c,rival,state.screenWidth()));
        return visibleBar||confirmedYolo?.16:.105;
    }
    static boolean mayAttack(List<Control> controls,OnlinePolicy.State s){
        if(s.player()==null)return false;
        for(Control c:controls)if(visibleHostile(c,controls,s.screenWidth())
                && Math.hypot(c.x()-s.player().x(),c.y()-s.player().y())<s.screenWidth()*.23)return true;
        return false;
    }
    static boolean skill(OnlinePolicy.Choice choice){
        if(choice==null)return false;
        String a=choice.arm(),label=choice.move().control().label();
        return label.matches("HABILIDAD [123]|SKILL [123]|ULTIMATE|ULTRA")||a.startsWith("skill")||a.startsWith("aim/")||a.startsWith("cast/")||a.equals("probe");
    }
    static boolean offensive(OnlinePolicy.Choice choice){
        if(choice==null)return false;
        String label=choice.move().control().label(),a=choice.arm();
        return skill(choice)||label.matches("ATTACK|ATACAR|ATAQUE BASICO|BASIC ATTACK|HABILIDAD [123]|SKILL [123]|ULTIMATE|ULTRA")
            ||a.startsWith("aim/")||a.startsWith("cast/")||a.equals("probe");
    }
}
