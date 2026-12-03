package org.aion.mobile;

import java.text.Normalizer;
import java.util.*;

final class MatchPolicy {
    record Control(String label, int x, int y, int barWidth) {
        Control(String label,int x,int y){this(label,x,y,-1);}
    }
    record Move(String name, Control control, float dx, float dy, int duration) {}
    private static final String[][] MENU = {
        {"VOLVER A JUGAR","JUGAR DE NUEVO","PLAY AGAIN","CONTINUAR","CONTINUE","OK"},
        {"ACEPTAR PARTIDA","ACCEPT MATCH","MATCH FOUND ACCEPT","ACEPTAR","ACCEPT"},
        {"FIJAR CAMPEON","CONFIRMAR CAMPEON","LOCK IN","CONFIRM"},
        {"CAMPEON RECOMENDADO","RECOMMENDED CHAMPION","HERO RECOMMENDED"},
        {"BUSCAR PARTIDA","FIND MATCH","INICIAR PARTIDA","START MATCH","START GAME","MATCH UP"},
        {"RANKED","CLASIFICATORIA","RANKED MATCH","CLASSIC","CLASICO","CLÁSICO"},
        {"JUGAR","PLAY","BATTLE","5V5"}
    };
    private int turn;
    private String last = "";
    private long lastAt;
    void reset() { turn=0; last=""; lastAt=0; }
    static String normalize(String raw) {
        return Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}","")
            .toUpperCase(Locale.ROOT).replace('_',' ').replaceAll("\\s+"," ").trim();
    }
    static Control get(List<Control> controls,String... labels) {
        for(String label: labels) for(Control c:controls) if(label.equals(c.label)) return c;
        return null;
    }
    static int stage(List<Control> controls) {
        if(get(controls,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK","JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO")!=null)return MENU.length;
        for(int i=0;i<MENU.length;i++)if(get(controls,MENU[i])!=null)return i;
        return -1;
    }
    static boolean inMatch(int stage){return stage==MENU.length;}
    Move decide(List<Control> controls,long now) {
        Control atk=get(controls,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK");
        Control stick=get(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO");
        if(atk==null && stick==null) {
            for(String[] group:MENU) {
                Control c=get(controls,group);
                if(c!=null) {
                    if(c.label.equals(last) && now-lastAt<3500) return null;
                    return new Move(c.label,c,0,0,70);
                }
            }
            return null;
        }
        Control buy=get(controls,"COMPRAR RECOMENDADO","BUY RECOMMENDED","COMPRAR EQUIPO","BUY EQUIPMENT");
        if(buy!=null && turn%8==0) return new Move("Compra recomendada",buy,0,0,70);
        Control low=get(controls,"VIDA BAJA","LOW HEALTH","LOW HP","HP CRITICO","HP CRÍTICO");
        Control recall=get(controls,"RETIRADA","RECALL","REGRESAR A BASE","BASE","REGENERAR");
        if(low!=null && recall!=null && get(controls,"HUD/HP_PERCENT","HUD/HP_UNKNOWN")==null && playerAbsent(controls)) return new Move("Regresar a base",recall,0,0,80);
        Control enemy=get(controls,"ENEMY","ENEMIGO","HEROE ENEMIGO","HÉROE ENEMIGO","ENEMY HERO");
        Control player=get(controls,"PLAYER","JUGADOR");
        Control objective=get(controls,"OBJETIVO","OBJECTIVE","TORTUGA","TURTLE","LORD","ENEMY TURRET","TORRE ENEMIGA","ENEMY TOWER");
        Control goal=enemy!=null?enemy:objective;
        if(stick!=null && player!=null && goal!=null && (enemy==null || atk==null || turn%3==0)) {
            float dx=goal.x-player.x,dy=goal.y-player.y;
            float distance=(float)Math.hypot(dx,dy);
            if(distance>20) return new Move("Acercarse al objetivo",stick,dx/distance,dy/distance,320);
        }
        Control skill=get(controls,"HABILIDAD "+(turn%3+1),"SKILL "+(turn%3+1),"ULTIMATE","ULTRA");
        if(enemy!=null && skill!=null && turn%2==1) return new Move("Usar habilidad",skill,0,0,90);
        return atk==null||enemy==null?null:new Move("Ataque básico",atk,0,0,80);
    }
    private static boolean playerAbsent(List<Control> controls){return get(controls,"PLAYER","JUGADOR")==null;}
    void completed(Move m,long now) { turn++; last=m.control.label; lastAt=now; }
}
