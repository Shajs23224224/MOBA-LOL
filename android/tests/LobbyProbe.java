package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class LobbyProbe {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static List<Control> screen(String... names){
        ArrayList<Control> c=new ArrayList<>();for(int i=0;i<names.length;i++)c.add(new Control(normalize(names[i]),120+i*135,150+i*24));return c;
    }
    static Move action(LobbyPolicy l,List<Control> c,long t,String expected){
        check(l.plan(c,t,1000,500)==null,"first observation "+expected);
        var a=l.plan(c,t+400,1000,500);check(a!=null&&a.name().equals(expected),"expected "+expected+", got "+a+" status "+l.status());
        l.completed(a,t+450);return a;
    }
    public static void main(String[] args){
        LobbyPolicy l=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
        check(l.plan(screen("Aceptar","OK"),1000,1000,500)==null,"generic accept forbidden");
        action(l,screen("Clásico","Iniciar"),2000,"Abrir selector de modo");
        var mode=action(l,screen("Clásico","Clasificatoria","Pelea"),4000,"Elegir Clasificatoria");
        check(mode.control().label().equals("CLASIFICATORIA"),"correct mode selected");
        action(l,screen("Clasificatoria","Iniciar"),6000,"Buscar partida");
        check(l.plan(screen("Buscando partida"),7000,1000,500)==null,"no duplicate queue");
        action(l,screen("Partida encontrada","Aceptar"),8000,"Aceptar partida");
        check(l.plan(screen("Fase de veto","Dyrroth","Confirmar héroe"),11000,1000,500)==null,"never ban Dyrroth");
        action(l,screen("Seleccionar héroe","Dyrroth","Confirmar héroe"),13000,"Seleccionar Dyrroth");
        check(l.plan(screen("Seleccionar héroe","Dyrroth","Confirmar héroe"),14000,1000,500)==null,"not lock without visual confirmation");
        action(l,screen("Seleccionar héroe","Dyrroth seleccionado","Confirmar héroe"),15000,"Confirmar Dyrroth");
        check(!l.gameplay(screen("Seleccionar héroe","Joystick","Attack","Player")),"draft overrides false HUD");
        var hud=screen("Joystick","Attack","Player");hud.add(new Control("MAP_ALLY_STRUCTURE",100,800));hud.add(new Control("MAP_ENEMY_STRUCTURE",800,100));check(l.gameplay(hud),"confirmed gameplay");
        l.observeMatch();
        action(l,screen("Victoria","Continuar"),18000,"Volver al menú");
        var solo=new LobbyPolicy(LobbyPolicy.Mode.MANUAL,false);
        check(solo.plan(screen("Aceptar partida"),5000,1000,500)==null,"manual mode never automates queue");
        var absent=new LobbyPolicy(LobbyPolicy.Mode.CLASSIC,false);
        action(absent,screen("Seleccionar héroe","Combatiente","Miya"),1000,"Filtrar combatientes");
        check(absent.plan(screen("Seleccionar héroe","Miya","Confirmar héroe"),4000,1000,500)==null,"never choose another hero");
        check(absent.plan(screen("Victoria","Continuar"),6000,1000,500)==null,"repeat disabled");
        for(var m:LobbyPolicy.Mode.values())check(LobbyPolicy.Mode.read(m.name())==m,"persisted mode");
        System.out.println("Mode selection, confirmed queue, contextual acceptance, two-frame Dyrroth selection, draft veto safety, gameplay and replay OK");
    }
}
