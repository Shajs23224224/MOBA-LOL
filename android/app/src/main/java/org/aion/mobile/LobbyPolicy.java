package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Observed-text lobby controller, separate from combat and its reward stream.
 * Never guesses coordinates, taps an arbitrary hero, or interprets a generic OK as match acceptance.
 */
final class LobbyPolicy {
    enum Mode {
        CLASSIC("Clásico","CLASICO","CLASSIC","MODO CLASICO","CLASSIC MODE"),
        RANKED("Clasificatoria","CLASIFICATORIA","CLASIFICADO","RANKED","RANKED MATCH","MODO CLASIFICATORIA","RANK"),
        BRAWL("Pelea / Brawl","PELEA","BRAWL","MODO PELEA"),
        AI("VS IA","VS IA","VS AI","VS. IA","VS. AI","VS A.I.","VS INTELIGENCIA ARTIFICIAL","CONTRA IA","AI TRAINING"),
        TRAINING("Entrenamiento","ENTRENAMIENTO","TRAINING","PRACTICE","PRACTICA","MODO ENTRENAMIENTO"),
        CUSTOM("Personalizado","PERSONALIZADO","CUSTOM","CUSTOM MODE","MODO PERSONALIZADO"),
        MANUAL("Solo partida actual");
        final String title;final String[] labels;
        Mode(String title,String... labels){this.title=title;this.labels=labels;}
        static Mode read(String key){try{return valueOf(key);}catch(Exception ex){return CLASSIC;}}
    }
    private final Mode mode;private final boolean repeat;
    private String note="Esperando menú",last="",candidate="";
    private Control candidateControl;private long candidateAt,lastAt=-10000,queuedAt=-100000;
    private boolean played,finished,heroTapped,filterTapped,lockWasVisible,modeVerified,dyrrothConfirmed;
    private long heroAt;
    LobbyPolicy(Mode mode,boolean repeat){this.mode=mode;this.repeat=repeat;}
    String status(){return mode.title+" · Dyrroth · "+note;}
    private static final String[] START={"INICIAR PARTIDA","BUSCAR PARTIDA","START MATCH","FIND MATCH","START GAME","MATCH UP","MATCHUP","INICIAR","START","COMENZAR"};
    private static final String[] ACCEPT_MATCH={"ACEPTAR PARTIDA","ACCEPT MATCH","MATCH FOUND ACCEPT","ACEPTAR ENCUENTRO"};
    private static final String[] FOUND={"PARTIDA ENCONTRADA","MATCH FOUND","ENCUENTRO ENCONTRADO","CONFIRMAR PARTIDA","CONFIRM MATCH","MATCH SUCCESSFUL","EMPAREJAMIENTO EXITOSO"};
    private static final String[] LOCK={"FIJAR CAMPEON","CONFIRMAR CAMPEON","LOCK IN","CONFIRM HERO","CONFIRMAR HEROE","FIJAR HEROE","BLOQUEAR HEROE","CONFIRMAR SELECCION"};
    private static final String[] DRAFT={"SELECCIONA HEROE","SELECCIONAR HEROE","SELECCION DE HEROE","SELECCION DE HEROES","SELECT HERO","CHOOSE HERO","HERO SELECTION","PICK HERO","ELIGE TU HEROE","ELIGE HEROE","TU TURNO DE ELEGIR","YOUR TURN TO PICK","PICK PHASE","FASE DE SELECCION"};
    private static final String[] BAN={"FASE DE VETO","BAN PHASE","TU TURNO DE BANEAR","PROHIBE UN HEROE","BAN A HERO","YOUR TURN TO BAN","PROHIBIR HEROE","BAN HERO"};
    private static final String[] QUEUE={"BUSCANDO PARTIDA","BUSCANDO JUGADORES","MATCHMAKING","MATCHING","SEARCHING FOR MATCH","SEARCHING FOR PLAYERS","EMPAREJANDO","EN COLA","QUEUE"};
    private static final String[] END={"VICTORIA","VICTORY","DERROTA","DEFEAT","RESULTADO DE PARTIDA","MATCH RESULT"};
    private static final String[] EXIT={"VOLVER AL LOBBY","RETURN TO LOBBY","REGRESAR AL LOBBY","BACK TO LOBBY","VOLVER AL MENU","REGRESAR AL MENU","RETURN TO MAIN MENU","CONTINUAR","CONTINUE"};
    private static final String[] REPLAY={"VOLVER A JUGAR","JUGAR DE NUEVO","PLAY AGAIN"};
    private static final String[] MODE_MENU={"MODO DE JUEGO","MODOS DE JUEGO","GAME MODE","GAME MODES","CAMBIAR MODO","CHANGE MODE","SELECT MODE","SELECCIONAR MODO"};
    private static final String[] HOME={"EVENTOS","EVENTS","TIENDA","SHOP","HEROES","CLASIFICACION","LEADERBOARD","PREPARACION","PREPARATION"};
    private static boolean has(List<Control> c,String... names){return get(c,names)!=null;}
    // Accessibility and OCR can both report the same button. Merge only nearby duplicates.
    private static Control unique(List<Control> c,int w,int h,String... labels){
        Control found=null;
        for(Control x:c)if(x.x()>0&&x.y()>0&&x.x()<w&&x.y()<h&&Arrays.asList(labels).contains(x.label())){
            if(found!=null&&Math.hypot(found.x()-x.x(),found.y()-x.y())>Math.max(18,w*.045))return null;
            found=x;
        }
        return found;
    }
    static boolean strongMenu(List<Control> c){
        return has(c,ACCEPT_MATCH)||has(c,FOUND)||has(c,DRAFT)||has(c,BAN)||has(c,LOCK)||has(c,QUEUE)||has(c,END)||has(c,REPLAY)
            ||has(c,START)&&Arrays.stream(Mode.values()).anyMatch(m->has(c,m.labels));
    }
    boolean gameplay(List<Control> c){
        if(strongMenu(c))return false;
        boolean stick=has(c,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO"),atk=has(c,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK");
        boolean player=has(c,"PLAYER","JUGADOR");
        boolean map=has(c,"MAP_ALLY_STRUCTURE")&&has(c,"MAP_ENEMY_STRUCTURE");
        return (stick||atk)&&map || stick&&atk&&player || played&&!finished&&(stick||atk)&&(player||stick&&atk);
    }
    static void clearFalseHud(List<Control> c){
        c.removeIf(x->x.label().matches("JOYSTICK|MOVEMENT JOYSTICK|MOVIMIENTO|ATTACK|ATACAR|ATAQUE BASICO|BASIC ATTACK"));
    }
    boolean dyrrothConfirmed(){return dyrrothConfirmed;}
    boolean inPlay(){return played&&!finished;}
    void observeMatch(){played=true;finished=false;heroTapped=filterTapped=false;queuedAt=-100000;candidate="";note="En partida";}
    private Move waitFor(String reason){note=reason;candidate="";return null;}
    private Move propose(String action,Control c,long now,int w){
        if(c==null)return waitFor("Botón no confirmado: "+action);
        String key=action+" / "+c.label();
        if(last.equals(key)&&now-lastAt<1800)return waitFor("Esperando respuesta: "+action);
        if(!key.equals(candidate)||candidateControl==null||Math.hypot(c.x()-candidateControl.x(),c.y()-candidateControl.y())>Math.max(18,w*.035)||now-candidateAt>3500){
            candidate=key;candidateControl=c;candidateAt=now;note="Verificando: "+action;return null;
        }
        if(now-candidateAt<80)return null;
        note=action;return new Move(action,c,0,0,90);
    }
    void completed(Move m,long now){
        last=m.name()+" / "+m.control().label();lastAt=now;candidate="";
        if(m.name().equals("Buscar partida")||m.name().equals("Repetir modo confirmado")){queuedAt=now;modeVerified=true;finished=played=false;heroTapped=filterTapped=dyrrothConfirmed=false;}
        if(m.name().equals("Aceptar partida")){queuedAt=now;heroTapped=filterTapped=dyrrothConfirmed=false;}
        if(m.name().equals("Seleccionar Dyrroth")){heroTapped=true;heroAt=now;}
        if(m.name().equals("Filtrar combatientes"))filterTapped=true;
        if(m.name().equals("Confirmar Dyrroth")){dyrrothConfirmed=true;heroTapped=false;note="Dyrroth confirmado; esperando partida";}
        if(m.name().equals("Volver al menú")){played=false;finished=false;heroTapped=filterTapped=dyrrothConfirmed=false;}
    }
    Move plan(List<Control> c,long now,int w,int h){
        if(mode==Mode.MANUAL)return waitFor("Solo partida actual · sin pulsar menús");
        if((has(c,END)||has(c,REPLAY))&&now-queuedAt>12000)finished=true;
        if(finished){
            if(!repeat)return waitFor("Partida terminada · repetición desactivada");
            // Return to choose the configured mode rather than an unverified repeat.
            Control back=unique(c,w,h,EXIT);
            if(back!=null)return propose("Volver al menú",back,now,w);
            Control replay=unique(c,w,h,REPLAY);if(modeVerified&&replay!=null)return propose("Repetir modo confirmado",replay,now,w);
            return waitFor("Partida terminada · esperando volver al menú");
        }
        if(played&&!strongMenu(c))return waitFor("Esperando HUD de partida");
        if(played&&strongMenu(c))played=false;
        Control accept=unique(c,w,h,ACCEPT_MATCH);
        if(accept==null&&(has(c,FOUND)||now-queuedAt<90000&&has(c,"RECHAZAR","DECLINE","REJECT","RECHAZAR PARTIDA")&&!has(c,DRAFT)&&!has(c,BAN)&&!has(c,LOCK)))
            accept=unique(c,w,h,"ACEPTAR","ACCEPT");
        if(accept!=null)return propose("Aceptar partida",accept,now,w);
        if(has(c,BAN))return waitFor("Fase de veto · no se selecciona ni veta a Dyrroth");
        Control lock=unique(c,w,h,LOCK);
        boolean draft=has(c,DRAFT)||lock!=null||has(c,"DYRROTH SELECCIONADO","DYRROTH SELECTED","SELECTED DYRROTH","SELECTED/DYRROTH");
        if(draft&&lock==null)lock=unique(c,w,h,"CONFIRMAR","CONFIRM");
        if(draft){
            if(has(c,"DYRROTH BANEADO","DYRROTH BANNED","DYRROTH NO DISPONIBLE","DYRROTH UNAVAILABLE"))return waitFor("Dyrroth no disponible");
            Control explicit=unique(c,w,h,"SELECTED/DYRROTH","DYRROTH SELECCIONADO","DYRROTH SELECTED","SELECTED DYRROTH","HEROE SELECCIONADO: DYRROTH");
            List<Control> heroes=new ArrayList<>();for(Control x:c)if("DYRROTH".equals(x.label())&&x.x()>0&&x.x()<w&&x.y()>0&&x.y()<h)heroes.add(x);
            Control hero=unique(c,w,h,"DYRROTH");
            boolean preview=false;
            if(heroTapped&&now-heroAt<30000&&lock!=null){
                // Two spatially distinct occurrences, roster and preview, corroborate the selected hero.
                for(Control a:heroes)for(Control b:heroes)if(a.x()<w*.56&&b.x()>w*.57&&Math.hypot(a.x()-b.x(),a.y()-b.y())>w*.14)preview=true;
                if(!lockWasVisible&&hero!=null)preview=true; // confirmation button appeared after the observed tap
            }
            if(lock!=null&&(explicit!=null||preview))return propose("Confirmar Dyrroth",lock,now,w);
            if(heroTapped&&now-heroAt<3500)return waitFor("Esperando confirmación de Dyrroth");
            if(explicit!=null){dyrrothConfirmed=true;return waitFor("Dyrroth seleccionado · esperando inicio");}
            if(hero!=null){
                lockWasVisible=lock!=null;
                return propose("Seleccionar Dyrroth",hero,now,w);
            }
            if(!filterTapped){
                Control filter=unique(c,w,h,"COMBATIENTE","COMBATIENTES","LUCHADOR","FIGHTER","FIGHTERS");
                if(filter!=null)return propose("Filtrar combatientes",filter,now,w);
            }
            return waitFor("Dyrroth no visible o no disponible · no se elige otro héroe");
        }
        if(has(c,QUEUE)||now-queuedAt<12000)return waitFor("Esperando emparejamiento");
        int modes=0;Mode visible=null;for(Mode m:Mode.values())if(has(c,m.labels)){modes++;visible=m;}
        Control desired=unique(c,w,h,mode.labels),start=unique(c,w,h,START);
        boolean selected=false;for(String label:mode.labels)if(has(c,"SELECTED/"+label,"MODO ACTUAL: "+label,"CURRENT MODE: "+label))selected=true;
        if(selected&&start!=null)return propose("Buscar partida",start,now,w);
        if(modes>=2){
            return propose("Elegir "+mode.title,desired,now,w);
        }
        if(modes==1&&visible==mode&&start!=null)return propose("Buscar partida",start,now,w);
        Control switcher=unique(c,w,h,MODE_MENU);
        if(switcher!=null)return propose("Abrir modos de juego",switcher,now,w);
        if(modes==1&&visible!=mode){
            Control other=unique(c,w,h,visible.labels);
            return propose("Abrir selector de modo",other,now,w);
        }
        if(desired!=null)return propose("Abrir "+mode.title,desired,now,w);
        int home=0;for(String label:HOME)if(has(c,label))home++;
        Control play=unique(c,w,h,"JUGAR","PLAY","BATTLE");
        if(home>=2&&play!=null)return propose("Abrir menú de partida",play,now,w);
        return waitFor("Esperando modo "+mode.title+" visible y controles del menú");
    }
}
