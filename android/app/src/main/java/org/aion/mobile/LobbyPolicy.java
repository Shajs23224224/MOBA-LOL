package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Observed-text lobby controller, separate from combat and its reward stream.
 * Never guesses coordinates, taps an arbitrary hero, or interprets a generic OK as match acceptance.
 */
final class LobbyPolicy {
    enum Mode {
        CLASSIC("Clásico","CLASICO","CLASICA","CLASSIC","MODO CLASICO","MODO CLASICA","CLASSIC MODE"),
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
    private long heroAt,entrySentAt=-100000,lockSentAt=-100000;
    private boolean enteredRequestedMode;
    private int rosterSwipes,startAttempts;
    static final String SEARCH_ROSTER="Buscar a Dyrroth en la lista";
    private enum Phase { HOME, ROOM, QUEUE, DRAFT, LOCK_PENDING, LOCKED, LOADING, MATCH, RESULTS }
    private Phase phase=Phase.HOME;
    LobbyPolicy(Mode mode,boolean repeat){this.mode=mode;this.repeat=repeat;}
    String status(){return mode.title+" · Dyrroth · "+note;}
    private static final String[] START={"INICIAR PARTIDA","BUSCAR PARTIDA","START MATCH","FIND MATCH","START GAME","MATCH UP","MATCHUP","INICIAR","START","COMENZAR","COMENZAR JUEGO","COMENZAR EL JUEGO","COMENZAR JUEG0","COMENZAR A JUGAR","COMENZAR PARTIDA","COMENZARJUEGO","COMENZAR EL JUEG0"};
    private static final String[] ENTRY={"ENTRAR","ENTER","JOIN","ENTRAR A LA PARTIDA","ENTRAR EN LA PARTIDA","ENTRAR A PARTIDA","ENTRAR AL JUEGO","ENTRAR AHORA","ENTER MATCH","JOIN MATCH","EN TRAR","ENTR4R","ENTRA R"};
    private static final String[] ACCEPT_MATCH={"ACEPTAR PARTIDA","ACCEPT MATCH","MATCH FOUND ACCEPT","ACEPTAR ENCUENTRO"};
    private static final String[] FOUND={"PARTIDA ENCONTRADA","MATCH FOUND","ENCUENTRO ENCONTRADO","CONFIRMAR PARTIDA","CONFIRM MATCH","MATCH SUCCESSFUL","EMPAREJAMIENTO EXITOSO"};
    private static final String[] LOCK={"FIJAR CAMPEON","CONFIRMAR CAMPEON","LOCK IN","CONFIRM HERO","CONFIRMAR HEROE","FIJAR HEROE","BLOQUEAR HEROE","CONFIRMAR SELECCION","FIJAR"};
    private static final String[] DRAFT={"SELECCIONA HEROE","SELECCIONAR HEROE","SELECCION DE HEROE","SELECCION DE HEROES","SELECT HERO","CHOOSE HERO","HERO SELECTION","PICK HERO","ELIGE TU HEROE","ELIGE HEROE","ELIGE UN HEROE","TU TURNO DE ELEGIR","YOUR TURN TO PICK","PICK PHASE","FASE DE SELECCION"};
    private static final String[] BAN={"FASE DE VETO","BAN PHASE","TU TURNO DE BANEAR","PROHIBE UN HEROE","BAN A HERO","YOUR TURN TO BAN","PROHIBIR HEROE","BAN HERO"};
    private static final String[] QUEUE={"HUD/QUEUE_SCREEN","VOLVER A SALA","VOLVER A LA SALA","RETURN TO ROOM","BUSCANDO PARTIDA","BUSCANDO JUGADORES","MATCHMAKING","MATCHING","SEARCHING FOR MATCH","SEARCHING FOR PLAYERS","EMPAREJANDO","EN COLA","QUEUE"};
    private static final String[] END={"VICTORIA","VICTORY","DERROTA","DEFEAT","RESULTADO DE PARTIDA","MATCH RESULT"};
    private static final String[] EXIT={"VOLVER AL LOBBY","RETURN TO LOBBY","REGRESAR AL LOBBY","BACK TO LOBBY","VOLVER AL MENU","REGRESAR AL MENU","RETURN TO MAIN MENU","CONTINUAR","CONTINUE"};
    private static final String[] REPLAY={"VOLVER A JUGAR","JUGAR DE NUEVO","PLAY AGAIN"};
    private static final String[] MODE_MENU={"MODO DE JUEGO","MODOS DE JUEGO","GAME MODE","GAME MODES","CAMBIAR MODO","CHANGE MODE","SELECT MODE","SELECCIONAR MODO","MODO","MODE"};
    private static final String[] HOME={"EVENTOS","EVENTS","TIENDA","SHOP","HEROES","CLASIFICACION","LEADERBOARD","PREPARACION","PREPARATION","INVENTARIO","INVENTORY"};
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
    private static boolean words(List<Control> c,String... snippets){
        for(Control x:c)if(!x.label().startsWith("HUD/")&&!x.label().startsWith("MAP_"))
            for(String s:snippets)if(x.label().contains(s))return true;
        return false;
    }
    private static boolean home(List<Control> c){
        if(has(c,"HUD/HOME_SCREEN"))return true;
        int count=0;for(String[] group:new String[][]{{"TIENDA","SHOP"},{"PREPARACI","PREPARATION"},{"HEROES"},{"INVENTARIO","INVENTORY"}})
            if(words(c,group))count++;
        return count>=2;
    }
    private static boolean continuePrompt(String label){
        return label.matches(".*\\b(CLIC|CLICK|TAP|TOCA|TOQUE|PULSA|PULSE|TOUCH|PRESS|PRESIONA|PRESIONE)\\b.*\\b(CONTINUAR|CONTINUE|PROSEGUIR)\\b.*")
            &&label.length()<100;
    }
    private static Control prompt(List<Control> c,int w,int h){
        Control found=null;
        for(Control x:c)if(x.x()>0&&x.y()>0&&x.x()<w&&x.y()<h&&continuePrompt(x.label())){
            if(found!=null&&Math.hypot(found.x()-x.x(),found.y()-x.y())>w*.10)return null;
            found=x;
        }return found;
    }
    static boolean noticeTitle(String text) {
        // Titles can contain a subtitle, punctuation or a campaign name.
        String t=text.replaceAll("^[¡!¿? :]+","").trim();
        return t.matches("(ANUNCIO(S)?|AVISO(S)?|MENSAJE(S)?( DEL SISTEMA)?|NOTIFICACION(ES)?( DEL SISTEMA)?|INVITACION(ES)?( DE EQUIPO)?|RECOMPENSA(S)? DEL EVENTO|NOVEDADES|PROMOCION(ES)?|OFERTA (ESPECIAL|LIMITADA)|NOTICIAS|EVENTO(S)? (ESPECIAL(ES)?|LIMITADO(S)?|DE TEMPORADA)|NUEVO EVENTO|RECOMPENSA(S)? (DIARIA(S)?|DE INICIO DE SESION)|INICIO DE SESION DIARIO|BIENVENID[OA][S]?|REGISTRO DIARIO|ACTUALIZACION (DISPONIBLE|DEL JUEGO)|ANNOUNCEMENT(S)?|NOTICE(S)?|MESSAGE(S)?|SYSTEM MESSAGE|NOTIFICATION(S)?|SPECIAL OFFER|DAILY REWARD|LOGIN REWARD)([ :!].*)?");
    }

    static Control dismissControl(List<Control> controls, int width, int height) {
        Control fixed=unique(controls,width,height,"HUD/PROFILE_CLOSE");
        if(fixed!=null)return fixed;
        Control explicit=unique(controls,width,height,"CERRAR ANUNCIO","CERRAR AVISO","CERRAR MENSAJE","CERRAR VENTANA","CERRAR VENTANA EMERGENTE","BOTON CERRAR","CLOSE BUTTON",
            "CERRAR POPUP","CLOSE AD","CLOSE ANNOUNCEMENT","CLOSE POPUP","DISMISS MESSAGE");
        if(explicit!=null)return explicit;
        boolean notice=controls.stream().anyMatch(c->noticeTitle(c.label())&&c.y()>0&&c.y()<height*.72);
        boolean protectedScreen=has(controls,"HUD/ROOM_SCREEN","HUD/HOME_SCREEN")||liveHud(controls)||draft(controls)||acceptance(controls)||result(controls)
            ||loading(controls)||selector(controls)||has(controls,BAN)||has(controls,QUEUE);
        Control confirmed=unique(controls,width,height,"HUD/MODAL_CLOSE_X");
        // Two scale-independent observations of a cross AND rectangular panel
        // can override spurious gameplay detections, never genuine flow dialogs.
        boolean essential=has(controls,"HUD/ROOM_SCREEN","HUD/HOME_SCREEN")||draft(controls)||acceptance(controls)||result(controls)
            ||loading(controls)||selector(controls)||has(controls,BAN)||has(controls,QUEUE);
        if(confirmed!=null&&(!essential||notice))return confirmed;
        Control panel=unique(controls,width,height,"HUD/PANEL_CLOSE_X");
        if(panel!=null&&!protectedScreen)return panel;
        Control close=unique(controls,width,height,"CERRAR","CLOSE","DESCARTAR","DISMISS");
        // A literal Close is actionable in a menu, but never substitute it for
        // the real Enter, hero selection, result or an active combat HUD.
        if(close!=null&&(notice||!protectedScreen))return close;
        if(!notice){
            // OCR and image geometry both locate the same X on a non-game screen.
            Control glyph=unique(controls,width,height,"X","×","✕","✖");
            Control visual=unique(controls,width,height,"HUD/CLOSE_X");
            if(!protectedScreen&&glyph!=null&&visual!=null
                &&Math.hypot(glyph.x()-visual.x(),glyph.y()-visual.y())<Math.max(12,width*.025))return visual;
            return null;
        }
        if(panel!=null)return panel;
        close=unique(controls,width,height,"X","×","✕","✖","HUD/CLOSE_X");
        if(close!=null)return close;
        close=unique(controls,width,height,"ATRAS","REGRESAR","VOLVER","BACK","RETURN","OMITIR","SKIP","AHORA NO","NOT NOW","MAS TARDE","LATER");
        if(close!=null)return close;
        if(words(controls,"ATRAS PARA CERRAR","BACK TO CLOSE"))return new Control("SYSTEM_BACK",0,0);
        return null;
    }

    static boolean needsNoticeOcr(List<Control> controls, boolean cachedNotice){
        boolean explicit=controls.stream().anyMatch(c->noticeTitle(c.label()));
        if(explicit)return true;
        // A single X in a live battlefield is not evidence of a dialog.
        // The regular asynchronous battlefield OCR still observes announcements.
        return cachedNotice && has(controls,"HUD/PANEL_CLOSE_X","HUD/MODAL_CLOSE_X","HUD/CLOSE_X");
    }

    Move dismiss(Control control,long now,int width) {
        // The calibrated X already has independent diagonal and dim-overlay
        // evidence from this frame. No second slow OCR capture is necessary.
        if(control.label().equals("HUD/PROFILE_CLOSE")){
            if(last.equals("Cerrar aviso / Cerrar aviso")&&now-lastAt<900)return waitFor("Verificando cierre");
            note="Cerrar anuncio por X calibrada";return new Move("Cerrar aviso",control,0,0,90);
        }
        return propose("Cerrar aviso",control,now,width);
    }
    private static boolean result(List<Control> c){
        return has(c,END)&&(has(c,EXIT)||has(c,"HUD/LOBBY_BLUE","HUD/LOBBY_GOLD","COMPARTIR","SHARE")||words(c,"SUPERVIVENCIA","SURVIVAL","PUNTOS DE ASCENSO"))||has(c,REPLAY)||words(c,"PUNTOS DE ASCENSO","PUNTOS DE PROTECCI","DE PROTECCI","REMONTADA EPICA","PUNTOS DE VICTORIA")
            ||has(c,"COMPARTIR","SHARE")&&has(c,EXIT)
            ||words(c,"SUPERVIVENCIA","SURVIVAL")&&words(c,"DANO RECIBIDO","DAMAGE TAKEN","PELEA EN EQUIPO","TEAM FIGHT");
    }
    private static boolean loading(List<Control> c){
        int percents=0;
        for(Control x:c)if(!x.label().startsWith("HUD/")&&x.label().matches(".*[0-9]{1,3}\\s*%.*"))percents++;
        return percents>=4||percents>=2&&words(c,"CONSEJO:","TIP:")||has(c,"CARGANDO PARTIDA","LOADING MATCH");
    }
    private static boolean draft(List<Control> c){
        return has(c,"HUD/DRAFT_SCREEN")||has(c,DRAFT)||has(c,LOCK)||has(c,"DESBLOQUEAR","UNLOCK","DYRROTH SELECCIONADO","SELECTED/DYRROTH")
            ||words(c,"APARIENCIAS","SKINS")&&(has(c,"DYRROTH","HEROE","HERO")||words(c,"TIEMPO","TIME","CONFIGURACION DE BATALLA"));
    }
    private static boolean acceptance(List<Control> c){
        return has(c,"HUD/ENTRY_SCREEN")||has(c,FOUND)||has(c,ACCEPT_MATCH)||words(c,"VEZ EN LA BATALLA","DESCARGAR RECURSOS ADICIONALES","DESCARGAS CONTINUAR")
            ||c.stream().anyMatch(x->x.label().matches("^[0-9]{1,2}\\s*/\\s*10$"));
    }
    static boolean selector(List<Control> c){
        if(has(c,"HUD/MODE_SELECTOR"))return true;
        if(home(c)||draft(c)||acceptance(c)||has(c,START)||loading(c)||result(c))return false;
        int modes=0;for(Mode m:Mode.values())if(has(c,m.labels))modes++;
        return modes>=2||modes>=1&&words(c,"CARA A CARA","VISION GENERAL DEL CAMPO","TUTORIAL");
    }
    static boolean strongMenu(List<Control> c){
        return has(c,"HUD/PROFILE_CLOSE","HUD/ROOM_SCREEN")||has(c,"HUD/ROOM_CARDS")&&has(c,"HUD/LOBBY_GOLD")||selector(c)||acceptance(c)||draft(c)||has(c,BAN)||has(c,QUEUE)||result(c)||loading(c)||home(c)||c.stream().anyMatch(x->continuePrompt(x.label()))
            ||has(c,"COMENZAR JUEGO","COMENZAR EL JUEGO","COMENZARJUEGO","COMENZAR JUEG0","COMENZAR PARTIDA","START GAME")
            ||has(c,START)&&Arrays.stream(Mode.values()).anyMatch(m->has(c,m.labels));
    }
    /** Independent battlefield evidence when the minimap classifier is incomplete.
     * A portrait or a pair of circular decorations during loading is not enough. */
    static boolean liveHud(List<Control> c){
        if(!has(c,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO")
            ||!has(c,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK")
            ||!has(c,"PLAYER","JUGADOR"))return false;
        if(has(c,"HUD/FIXED_PROFILE"))return true;
        boolean map=has(c,"MAP_SELF")&&(has(c,"MAP_ALLY_STRUCTURE","MAP_ALLY_CORE")||has(c,"MAP_ENEMY_STRUCTURE","MAP_ENEMY_CORE"));
        long corridors=c.stream().filter(x->x.label().startsWith("PATH/")).count();
        Control hp=get(c,"HUD/HP_PERCENT");
        int slots=0;for(int i=1;i<=3;i++)if(has(c,"HUD/DYRROTH_SLOT/"+i))slots++;
        return map || corridors>=8&&(hp!=null&&hp.barWidth()>0||slots>=2) || localHud(c);
    }
    /** Independent current visual evidence: a living hero and the ordered skill
     * arc, separate from minimap and terrain classification. */
    static boolean localHud(List<Control> c){
        Control p=get(c,"PLAYER","JUGADOR"), hp=get(c,"HUD/HP_PERCENT"),
            atk=get(c,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK");
        if(p==null||hp==null||hp.barWidth()<=0||hp.barWidth()>100||atk==null
            ||p.x()<=0||p.y()<=0||atk.x()<=p.x()||atk.y()<=p.y()
            ||Math.hypot(hp.x()-p.x(),hp.y()-p.y())>Math.max(12,(atk.x()-p.x())*.16))return false;
        Control previous=null;int slots=0;
        for(int i=1;i<=3;i++){
            Control slot=get(c,"HUD/DYRROTH_SLOT/"+i);
            if(slot==null)continue;
            if(slot.x()<=p.x()||slot.y()<=0||slot.y()>=atk.y()+Math.max(18,(atk.y()-p.y())*.30)
                ||Math.hypot(slot.x()-atk.x(),slot.y()-atk.y())<18
                ||previous!=null&&(slot.x()<=previous.x()||slot.y()>=previous.y()))return false;
            previous=slot;slots++;
        }
        return slots>=2;
    }
    boolean gameplay(List<Control> c){
        if(strongMenu(c)||((phase==Phase.QUEUE||phase==Phase.DRAFT)&&has(c,ENTRY)))return false;
        if(has(c,"HUD/FIXED_PROFILE")&&liveHud(c))return true;
        boolean stick=has(c,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO"),atk=has(c,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK");
        boolean player=has(c,"PLAYER","JUGADOR");
        boolean map=has(c,"MAP_ALLY_STRUCTURE","MAP_ALLY_CORE")&&has(c,"MAP_ENEMY_STRUCTURE","MAP_ENEMY_CORE");
        boolean world=(stick||atk)&&map;
        // A loading/selection screen can look like combat to the HUD detector.
        if(phase==Phase.DRAFT||lockPending()||phase==Phase.LOCKED||phase==Phase.LOADING||phase==Phase.QUEUE||phase==Phase.RESULTS)
            return world&&player||phase!=Phase.QUEUE&&liveHud(c);
        return world||stick&&atk&&player||played&&!finished&&(stick||atk)&&(player||stick&&atk);
    }
    boolean useBattleVision(List<Control> controls){
        if(!gameplay(controls)||has(controls,"HUD/MODE_SELECTOR")||phase==Phase.QUEUE&&!has(controls,"HUD/FIXED_PROFILE"))return false;
        boolean terrain=controls.stream().filter(c->c.label().startsWith("PATH/")).count()>=8;
        boolean battlefield=has(controls,"PLAYER","JUGADOR")&&(has(controls,"MAP_SELF")||terrain)
            &&has(controls,"JOYSTICK","MOVEMENT JOYSTICK","MOVIMIENTO")
            &&has(controls,"ATTACK","ATACAR","ATAQUE BASICO","BASIC ATTACK");
        return liveHud(controls)||battlefield||inPlay()&&!has(controls,"HUD/LOBBY_GOLD","HUD/LOBBY_BLUE");
    }
    static void clearFalseHud(List<Control> c){
        c.removeIf(x->x.label().matches("JOYSTICK|MOVEMENT JOYSTICK|MOVIMIENTO|ATTACK|ATACAR|ATAQUE BASICO|BASIC ATTACK"));
    }
    boolean dyrrothConfirmed(){return dyrrothConfirmed;}
    boolean lockPending(){return phase==Phase.LOCK_PENDING;}
    boolean inPlay(){return played&&!finished;}
    void discardCandidate(){candidate="";candidateControl=null;}
    void observeMatch(){
        if(lockPending())dyrrothConfirmed=true;
        startAttempts=0;phase=Phase.MATCH;played=true;finished=false;heroTapped=filterTapped=false;queuedAt=-100000;candidate="";note="En partida";
    }
    private Move waitFor(String reason){note=reason;candidate="";return null;}
    private Move propose(String action,Control c,long now,int w){
        if(c==null)return waitFor("Botón no confirmado: "+action);
        String key=action+" / "+(action.equals("Buscar partida")||action.equals("Aceptar partida")||action.equals("Cerrar aviso")?action:c.label());
        if(last.equals(key)&&now-lastAt<(action.equals(SEARCH_ROSTER)?450:action.equals("Cerrar aviso")?900:1800))return waitFor("Esperando respuesta: "+action);
        if(!key.equals(candidate)||candidateControl==null||Math.hypot(c.x()-candidateControl.x(),c.y()-candidateControl.y())>Math.max(18,w*.035)||now-candidateAt>6500){
            candidate=key;candidateControl=c;candidateAt=now;note="Verificando: "+action;return null;
        }
        if(now-candidateAt<80)return null;
        note=action;return new Move(action,c,0,0,90);
    }
    void completed(Move m,long now){
        last=m.name()+" / "+(m.name().equals("Buscar partida")||m.name().equals("Aceptar partida")||m.name().equals("Cerrar aviso")?m.name():m.control().label());lastAt=now;candidate="";
        if(m.name().equals("Abrir "+mode.title)||m.name().equals("Elegir "+mode.title))
            {enteredRequestedMode=true;startAttempts=0;}
        if(m.name().equals("Abrir modos de juego")||m.name().equals("Abrir selector de modo")||m.name().equals("Volver al menú"))
            enteredRequestedMode=false;
        if(m.name().equals(SEARCH_ROSTER))rosterSwipes++;
        if(m.name().equals("Aceptar partida")||m.name().equals("Buscar partida")||m.name().equals("Volver al menú"))
            rosterSwipes=0;
        if(m.name().equals("Buscar partida")||m.name().equals("Repetir modo confirmado")){
            if(m.name().equals("Buscar partida"))startAttempts++;else startAttempts=0;
            phase=Phase.QUEUE;queuedAt=now;entrySentAt=-100000;modeVerified=true;finished=played=false;heroTapped=filterTapped=dyrrothConfirmed=false;
        }
        if(m.name().equals("Aceptar partida")){startAttempts=0;phase=Phase.DRAFT;queuedAt=now;entrySentAt=now;heroTapped=filterTapped=dyrrothConfirmed=false;}
        if(m.name().equals("Seleccionar Dyrroth")){phase=Phase.DRAFT;heroTapped=true;heroAt=now;}
        if(m.name().equals("Filtrar combatientes"))filterTapped=true;
        // Android completed a stroke. The client must still acknowledge the pick.
        if(m.name().equals("Confirmar Dyrroth")){
            phase=Phase.LOCK_PENDING;lockSentAt=now;dyrrothConfirmed=false;
            note="Fijar enviado · comprobando respuesta";
        }
        if(m.name().equals("Volver al menú")){phase=Phase.RESULTS;played=false;finished=true;heroTapped=filterTapped=dyrrothConfirmed=false;}
    }
    private static Control region(List<Control> c,int w,int h,double l,double r,double t,double b,String... labels){
        List<Control> list=new ArrayList<>();
        for(Control x:c)if(x.x()>=w*l&&x.x()<=w*r&&x.y()>=h*t&&x.y()<=h*b)list.add(x);
        return unique(list,w,h,labels);
    }
    private static Control gold(List<Control> c,int w,int h,double l,double r,double t,double b){
        return region(c,w,h,l,r,t,b,"HUD/LOBBY_GOLD");
    }
    private static Control first(Control a,Control b){return a==null?b:a;}
    boolean awaitingEntry(long now){
        return phase==Phase.QUEUE&&now-queuedAt<300000
            ||phase==Phase.DRAFT&&now-entrySentAt<30000&&!heroTapped;
    }
    /** Match-found dialogs may cover the center or lower third, depending on
     * aspect ratio and client version. Never authorize an uncontextualized Enter. */
    Control entryControl(List<Control> c,long now,int w,int h){
        if(mode==Mode.MANUAL||draft(c)||loading(c)||result(c)||has(c,BAN)
            ||dismissControl(c,w,h)!=null||!(awaitingEntry(now)||acceptance(c)))return null;
        if(has(c,"HUD/ROOM_SCREEN")||roomEvidence(c)){
            if(!acceptance(c))return null;
            return region(c,w,h,.30,.70,.20,.96,ENTRY);
        }
        return region(c,w,h,.12,.88,.20,.98,ENTRY);
    }
    private static Control startButton(List<Control> c,int w,int h){
        List<Control> normalized=new ArrayList<>(c);
        for(Control x:c){
            String trimmed=x.label().replaceAll("^[^A-Z0-9]+|[^A-Z0-9]+$","");
            if(!trimmed.equals(x.label())&&Arrays.asList(START).contains(trimmed))normalized.add(new Control(trimmed,x.x(),x.y(),x.barWidth()));
        }
        Control exact=region(normalized,w,h,.10,.98,.45,.99,"COMENZAR JUEGO","COMENZAR EL JUEGO",
            "COMENZAR PARTIDA","COMENZAR JUEG0","COMENZARJUEGO","COMENZAR EL JUEG0","COMENZAR A JUGAR","INICIAR PARTIDA","START GAME","START MATCH");
        if(exact!=null)return exact;
        Control verb=region(c,w,h,.10,.98,.45,.99,"COMENZAR");
        Control game=region(c,w,h,.10,.98,.45,.99,"JUEGO","JUEG0");
        if(verb!=null&&game!=null&&Math.abs(verb.x()-game.x())<=w*.10&&Math.abs(verb.y()-game.y())<=h*.055)
            return new Control("COMENZAR JUEGO",(verb.x()+game.x())/2,(verb.y()+game.y())/2);
        return null;
    }
    private static boolean roomEvidence(List<Control> c){
        return has(c,"HUD/ROOM_CARDS")||words(c,"NO HAY AMIGOS EN LINEA","NO FRIENDS ONLINE","LISTA DE LA SALA","SALA DE RECLUTAMIENTO","RECRUITMENT LIST","VINCULA TU CUENTA DE FACEBOOK","VINCULAR FACEBOOK");
    }
    private static boolean modeHeader(List<Control> c,Mode m,int h){
        for(Control x:c)if(x.y()>0&&x.y()<h*.19)
            for(String name:m.labels)
                if(x.label().replaceAll("^[^A-Z0-9]+|[^A-Z0-9]+$","").matches(java.util.regex.Pattern.quote(name)+"( (5V5|5 VS 5|FLEXIBLE( 5V5)?|MATCH|MODE))?"))return true;
        return false;
    }
    boolean needsRoomHeader(List<Control> c,int w,int h){
        if(mode==Mode.MANUAL||!has(c,"HUD/ROOM_CARDS")||gold(c,w,h,.25,.54,.73,.93)==null
            ||dismissControl(c,w,h)!=null||queueVisible(c)||acceptance(c)||draft(c)||loading(c)||result(c))return false;
        for(Mode m:Mode.values())if(modeHeader(c,m,h))return false;
        return !has(c,"HUD/ROOM_SCREEN")||!enteredRequestedMode;
    }
    private Control roomStart(List<Control> c,int w,int h){
        if(selector(c)||!expectedRoom(c,h)||queueVisible(c)||acceptance(c)||draft(c)||loading(c)||result(c)
            ||has(c,BAN)||dismissControl(c,w,h)!=null)return null;
        if(has(c,"HUD/ROOM_SCREEN"))
            return region(c,w,h,.30,.45,.78,.89,"HUD/PROFILE_START");
        Control explicit=startButton(c,w,h);
        if(explicit!=null&&(!roomEvidence(c)||TouchGeometry.startZone(explicit.x(),explicit.y(),w,h)))return explicit;
        // Actual room header + independent room layout + actual measured gold button.
        // Do not rely on the stylized black text being recognized by OCR.
        if(!roomEvidence(c)||!modeHeader(c,mode,h)||liveHud(c))return null;
        Control button=gold(c,w,h,.30,.45,.78,.89);
        return button!=null&&button.barWidth()>=w*.115&&button.barWidth()<=w*.25?button:null;
    }
    private static boolean modeVisible(List<Control> controls,Mode mode,int h){
        if(has(controls,mode.labels)||modeHeader(controls,mode,h))return true;
        for(Control c:controls)if(c.y()>0&&c.y()<h*.20)
            for(String name:mode.labels)
                if(c.label().matches(java.util.regex.Pattern.quote(name)+" (5V5|5 VS 5|FLEXIBLE( 5V5)?|MATCH|MODE)"))return true;
        return false;
    }
    private boolean expectedRoom(List<Control> c,int h){
        int visible=0;boolean desired=false;
        for(Mode m:Mode.values())if(has(c,"HUD/ROOM_SCREEN")?modeHeader(c,m,h):modeVisible(c,m,h)){visible++;desired|=m==mode;}
        return visible==1&&desired||visible==0&&enteredRequestedMode;
    }
    private static boolean queueVisible(List<Control> c){
        return has(c,QUEUE)||words(c,"BUSCANDO PARTIDA","BUSCANDO JUGADORES","EMPAREJANDO","SEARCHING FOR MATCH","MATCHMAKING")
            ||has(c,"CANCELAR BUSQUEDA","CANCEL MATCHMAKING","RECHAZAR","DECLINE","REJECT","RECHAZAR PARTIDA");
    }
    private boolean retryStart(List<Control> c,long now,int w,int h){
        return phase==Phase.QUEUE&&now-queuedAt>=5000&&(startAttempts<3||roomEvidence(c)&&now-queuedAt>=15000)&&
            !queueVisible(c)&&!acceptance(c)&&!draft(c)&&!loading(c)&&!result(c)&&!has(c,BAN)
            &&dismissControl(c,w,h)==null&&entryControl(c,now,w,h)==null&&expectedRoom(c,h)
            &&roomStart(c,w,h)!=null;
    }
    // A verified current selector layout provides both exact card centres,
    // independent of OCR. Never select Coliseo or a different mode as fallback.
    private static boolean fixedSelector(List<Control> c){
        return has(c,"HUD/MODE_SELECTOR")&&has(c,"HUD/PROFILE_RANKED")&&has(c,"HUD/PROFILE_CLASSIC");
    }
    private Control fixedModeCard(List<Control> c,int w,int h){
        if(!fixedSelector(c)||draft(c)||loading(c)||result(c)||acceptance(c)||has(c,BAN)||queueVisible(c)
            ||dismissControl(c,w,h)!=null||has(c,"HUD/FIXED_PROFILE"))return null;
        return mode==Mode.RANKED?unique(c,w,h,"HUD/PROFILE_RANKED"):
            mode==Mode.CLASSIC?unique(c,w,h,"HUD/PROFILE_CLASSIC"):null;
    }
    boolean fixedModeReady(List<Control> c,int w,int h){return fixedModeCard(c,w,h)!=null;}
    static String visiblePhase(List<Control> c){
        if(has(c,"HUD/ENTRY_SCREEN"))return has(c,"HUD/PROFILE_ENTRY")?"ENTRAR":"ESPERANDO";
        if(has(c,"HUD/QUEUE_SCREEN"))return "EN COLA";
        if(has(c,"HUD/ROOM_SCREEN"))return "SALA";
        if(has(c,"HUD/HOME_SCREEN"))return "INICIO";
        if(has(c,"HUD/DRAFT_SCREEN")){
            if(has(c,"HUD/DYRROTH_DIM"))return "OCUPADO";
            if(has(c,"HUD/PROFILE_LOCK","HUD/DYRROTH_RING"))return "VISTA PREVIA";
            return has(c,"HUD/DYRROTH_PORTRAIT")?"DYRROTH":"BUSCANDO";
        }
        return "";
    }
    boolean needsHomeLabel(List<Control> c){
        return mode!=Mode.MANUAL&&has(c,"HUD/HOME_GOLD")&&!has(c,"HUD/HOME_RANKED")&&!queueVisible(c);
    }
    boolean priorityMenu(List<Control> c,long now,int w,int h){
        if(mode==Mode.MANUAL||draft(c)||loading(c)||result(c)||has(c,BAN)||dismissControl(c,w,h)!=null)return false;
        return has(c,"HUD/ENTRY_SCREEN","HUD/HOME_SCREEN","HUD/QUEUE_SCREEN")||fixedModeReady(c,w,h)||entryControl(c,now,w,h)!=null||retryStart(c,now,w,h)
            ||phase!=Phase.QUEUE&&roomStart(c,w,h)!=null;
    }
    boolean refineEntry(List<Control> c,long now,int w,int h){
        return visiblePhase(c).isEmpty()&&awaitingEntry(now)&&!retryStart(c,now,w,h)&&!draft(c)&&!loading(c)&&!result(c)&&!has(c,BAN)
            &&dismissControl(c,w,h)==null&&entryControl(c,now,w,h)==null
            &&unique(c,w,h,ACCEPT_MATCH)==null;
    }
    /** Exact text plus independent screen context; ambiguous/partial OCR still
     * goes through the existing crop path and every tap still needs two frames. */
    static boolean fastMenu(List<Control> c,int w,int h){
        if(result(c)||loading(c)||dismissControl(c,w,h)!=null)return false;
        if(acceptance(c))return unique(c,w,h,ACCEPT_MATCH)!=null
            ||region(c,w,h,.30,.70,.71,.99,"ENTRAR","ENTER","JOIN","ACEPTAR","ACCEPT")!=null;
        if(draft(c))return unique(c,w,h,LOCK)!=null &&
            (region(c,w,h,.73,.99,.10,.85,"DYRROTH")!=null
             ||region(c,w,h,.15,.65,0,.24,"DYRROTH")!=null
             ||has(c,"SELECTED/DYRROTH"));
        if(selector(c))return fixedSelector(c)||has(c,Mode.CLASSIC.labels)&&has(c,Mode.RANKED.labels);
        if(home(c))return region(c,w,h,.76,.99,.80,.99,Mode.CLASSIC.labels)!=null
            ||region(c,w,h,.76,.99,.80,.99,Mode.RANKED.labels)!=null
            ||unique(c,w,h,MODE_MENU)!=null;
        return region(c,w,h,.10,.98,.57,.96,"COMENZAR JUEGO","COMENZAR EL JUEGO","COMENZAR PARTIDA","INICIAR PARTIDA","START GAME","START MATCH")!=null
            && (has(c,Mode.CLASSIC.labels)||has(c,Mode.RANKED.labels));
    }
    static boolean fixedDraftName(List<Control> c,int w,int h){
        return has(c,"HUD/DRAFT_SCREEN")&&c.stream().anyMatch(x->x.x()>w*.23&&x.x()<w*.42&&x.y()>0&&x.y()<h*.115&&x.label().matches("DYRROTH( COMBATIENTE)?"));
    }
    static boolean draftNeedsText(List<Control> c,int w,int h){
        if(has(c,"HUD/ROSTER_PICK"))
            return !has(c,"HUD/DYRROTH_PORTRAIT","HUD/DYRROTH_RING","HUD/DYRROTH_DIM");
        return !has(c,"HUD/DYRROTH_RING","HUD/DYRROTH_TITLE")&&!fixedDraftName(c,w,h);
    }
    private Move scrollRoster(long now,int w,int h){
        if(rosterSwipes>=12)return waitFor("Esperando a Dyrroth en la lista de héroes");
        // Reverse after six swipes in case we started midway down the list.
        boolean lowerRows=rosterSwipes<6;
        Control origin=new Control("HERO_LIST",Math.round(w*.84f),Math.round(h*(lowerRows?.69f:.31f)));
        if(propose(SEARCH_ROSTER,origin,now,w)==null)return null;
        return new Move(SEARCH_ROSTER,origin,0,lowerRows?-.38f:.38f,420);
    }
    private Move tapLock(Control lock,long now){
        // Every retry is derived from a fresh gold button, even if it moved.
        if(lockPending()&&now-lockSentAt<1000)return waitFor("Verificando Fijar");
        note=lockPending()?"Reintentando Fijar":"Fijar Dyrroth";
        return new Move("Confirmar Dyrroth",lock,0,0,lockPending()?150:110);
    }
    private Move visualDraft(List<Control> c,long now,int w,int h){
        if(has(c,BAN)||loading(c)||result(c)||acceptance(c)||dismissControl(c,w,h)!=null
            ||has(c,"DESBLOQUEAR","UNLOCK","HUD/FIXED_PROFILE")||phase==Phase.LOADING||phase==Phase.LOCKED)
            return waitFor("Esperando turno de selección");
        if(has(c,"DYRROTH BANEADO","DYRROTH BANNED","DYRROTH NO DISPONIBLE","DYRROTH UNAVAILABLE","HUD/DYRROTH_DIM"))
            return waitFor("Dyrroth no disponible");
        if(has(c,"HUD/ROSTER_PICK")){
            // A grey button never authorizes a lock, including during the
            // animation after a completed Android gesture.
            if(lockPending()||has(c,"HUD/PROFILE_LOCK","HUD/DYRROTH_RING")
                ||heroTapped&&now-heroAt<1500)return waitFor("Esperando vista previa de Dyrroth");
            phase=Phase.DRAFT;
            Control face=region(c,w,h,.80,.95,.10,.83,"HUD/DYRROTH_PORTRAIT");
            if(face!=null){
                lockWasVisible=true;
                return propose("Seleccionar Dyrroth",face,now,w);
            }
            if(has(c,"HUD/DYRROTH_PORTRAIT","DYRROTH"))return waitFor("Verificando retrato de Dyrroth");
            return scrollRoster(now,w,h);
        }
        // A name underneath a roster tile is never proof of the preview.
        // Require the matching highlighted portrait or the separate title.
        Control lock=region(c,w,h,.80,.95,.88,.99,"HUD/PROFILE_LOCK");
        if(lock==null||draftNeedsText(c,w,h))return waitFor("Verificando héroe y Fijar");
        return tapLock(lock,now);
    }
    Move plan(List<Control> c,long now,int w,int h){
        Move candidate=planObserved(c,now,w,h);
        if(candidate!=null&&TouchGeometry.socialConflict(candidate,c,w,h))
            return waitFor("Control social superpuesto · verificando pantalla");
        return candidate;
    }
    private Move planObserved(List<Control> c,long now,int w,int h){
        if(mode==Mode.MANUAL)return waitFor("Solo partida actual · sin pulsar menús");
        if(lockPending()&&has(c,"DESBLOQUEAR","UNLOCK")){
            phase=Phase.LOCKED;dyrrothConfirmed=true;heroTapped=false;
            return waitFor("Dyrroth fijado · esperando carga");
        }
        if(has(c,"HUD/ENTRY_SCREEN")){
            if(has(c,BAN)||draft(c)||loading(c)||result(c))return waitFor("Verificando cambio de pantalla");
            if(dismissControl(c,w,h)!=null)return waitFor("Aviso sobre confirmación");
            Control enter=unique(c,w,h,"HUD/PROFILE_ENTRY");
            if(enter==null)return waitFor("Entrada confirmada · esperando jugadores");
            if(last.equals("Aceptar partida / Aceptar partida")&&now-lastAt<900)return waitFor("Verificando entrada");
            note="Entrar · confirmación visual";
            return new Move("Aceptar partida",enter,0,0,90);
        }
        // A blue Volver a Sala is a queue indicator, never a play button.
        // This also handles attaching mid-search without a prior start gesture.
        if(has(c,"HUD/QUEUE_SCREEN")||queueVisible(c)&&home(c)&&!acceptance(c)&&!draft(c)&&!result(c)){
            if(phase!=Phase.QUEUE){phase=Phase.QUEUE;queuedAt=now;}
            return waitFor("En cola · esperando Entrar");
        }
        if(has(c,"HUD/HOME_SCREEN")){
            if(dismissControl(c,w,h)!=null||acceptance(c)||draft(c)||loading(c)||result(c)
                ||has(c,BAN)||has(c,"HUD/ROOM_SCREEN","HUD/MODE_SELECTOR","HUD/FIXED_PROFILE"))
                return waitFor("Verificando cambio de pantalla");
            if((finished||played)&&!repeat)return waitFor("Partida terminada · repetición desactivada");
            // A brief gold flash on the way out of the room is not a cancellation.
            if(phase==Phase.QUEUE&&now-queuedAt<5000)return waitFor("Comprobando búsqueda");
            phase=Phase.HOME;queuedAt=-100000;played=finished=false;
            Control tile=region(c,w,h,.81,.97,.86,.98,"HUD/HOME_GOLD");
            boolean ranked=has(c,"HUD/HOME_RANKED"),selected=mode==Mode.RANKED&&ranked;
            boolean conflict=ranked&&mode!=Mode.RANKED;
            for(Mode m:Mode.values())if(region(c,w,h,.81,.97,.86,.98,m.labels)!=null){
                if(m!=mode)conflict=true;
                else selected=true;
            }
            if(selected&&!conflict&&tile!=null)
                return propose("Abrir "+mode.title,tile,now,w);
            return propose("Abrir modos de juego",region(c,w,h,.68,.75,.84,.99,"HUD/PROFILE_MODE"),now,w);
        }
        // The verified current room is an exclusive state: no generic OCR
        // actions, no social buttons, and no fallback to stale queue text.
        if(has(c,"HUD/ROOM_SCREEN")){
            if(dismissControl(c,w,h)!=null)return waitFor("Aviso sobre sala");
            Control entry=entryControl(c,now,w,h);
            if(entry!=null)return propose("Aceptar partida",entry,now,w);
            if(acceptance(c)||draft(c)||loading(c)||result(c)||has(c,BAN))return waitFor("Esperando transición de sala");
            if(queueVisible(c))return waitFor("Emparejando · buscando Entrar");
            if(finished&&!repeat)return waitFor("Partida terminada · repetición desactivada");
            Control start=roomStart(c,w,h);
            if(start==null)return waitFor(expectedRoom(c,h)?"Esperando Comenzar Juego activo":"Verificando modo de sala");
            if(phase==Phase.QUEUE&&now-queuedAt<300000&&!retryStart(c,now,w,h))
                return waitFor("Emparejando · buscando Entrar");
            phase=Phase.ROOM;played=finished=false;
            return propose("Buscar partida",start,now,w);
        }
        if(has(c,"HUD/DRAFT_SCREEN"))return visualDraft(c,now,w,h);
        boolean isHome=home(c),isResult=result(c)||(played||finished)&&words(c,"COMPARTIR","SHARE")&&gold(c,w,h,.67,.99,.79,.99)!=null,isLoad=loading(c),isDraft=draft(c),isAccept=acceptance(c);
        boolean isSelector=!isHome&&!isDraft&&!isAccept&&!isLoad&&!isResult&&selector(c);
        boolean room=has(c,START)||roomEvidence(c)||words(c,"CLASIFICATORIA FLEXIBLE","JUEGA 2 PARTIDA");
        // Prioritize the queued entry dialog even when the lobby remains visible
        // behind it. A successful gesture is not proof the dialog disappeared:
        // two new observations allow bounded retries until draft/loading.
        Control confirmedEntry=entryControl(c,now,w,h);
        if(confirmedEntry!=null)return propose("Aceptar partida",confirmedEntry,now,w);
        Control continuation=prompt(c,w,h);
        if(isResult||continuation!=null&&(played||finished)&&!isDraft&&!isAccept&&!isLoad&&!isHome&&!room){
            finished=true;phase=Phase.RESULTS;played=false;
        }
        // Explicit tap-to-continue prompts are actions, not loading indicators.
        if(continuation!=null&&!isHome&&!isDraft&&!isAccept&&!isLoad&&!room&&!isSelector){
            if(finished&&!repeat)return waitFor("Partida terminada · repetición desactivada");
            return propose("Volver al menú",continuation,now,w);
        }
        // Continue every post-match stage, not merely the first victory/defeat screen.
        if(finished&&!isHome&&!room&&!isAccept&&!isDraft&&!isSelector){
            if(!repeat)return waitFor("Partida terminada · repetición desactivada");
            Control back=unique(c,w,h,EXIT);
            if(back==null)back=region(c,w,h,.55,.99,.70,.99,"CONFIRMAR","CONFIRM","OK","ACEPTAR","ACCEPT");
            if(back==null&&isResult&&words(c,"SUPERVIVENCIA","SURVIVAL","DANO RECIBIDO","PELEA EN EQUIPO"))
                back=region(c,w,h,.67,.98,.78,.99,"HUD/LOBBY_BLUE");
            if(back==null&&isResult)back=gold(c,w,h,.67,.99,.79,.99);
            if(back!=null)return propose("Volver al menú",back,now,w);
            Control replay=unique(c,w,h,REPLAY);
            if(modeVerified&&replay!=null)return propose("Repetir modo confirmado",replay,now,w);
            return waitFor("Resultados · esperando Continuar");
        }
        if(finished&&(isHome||room||isSelector)){finished=played=false;phase=isHome?Phase.HOME:Phase.ROOM;queuedAt=-100000;}
        if(isLoad){
            if(lockPending())dyrrothConfirmed=true;
            phase=Phase.LOADING;played=false;return waitFor("Cargando partida · sin gestos");
        }
        if(played&&!strongMenu(c))return waitFor("Esperando HUD de partida");
        if(played&&strongMenu(c))played=false;
        Control accept=unique(c,w,h,ACCEPT_MATCH);
        Control enter=entryControl(c,now,w,h);
        if(accept==null&&(isAccept||now-queuedAt<90000&&has(c,"RECHAZAR","DECLINE","REJECT","RECHAZAR PARTIDA")&&!isDraft&&!has(c,BAN)))
            accept=unique(c,w,h,"ACEPTAR","ACCEPT");
        if(!isDraft&&(isAccept||phase==Phase.QUEUE&&now-queuedAt<300000)){
            accept=first(accept,enter);
            if(accept==null&&isAccept)accept=gold(c,w,h,.30,.70,.77,.96);
        }
        if(accept!=null)return propose("Aceptar partida",accept,now,w);
        if(has(c,BAN))return waitFor("Fase de veto · no se selecciona ni veta a Dyrroth");
        Control lock=unique(c,w,h,LOCK);
        boolean draft=isDraft||lock!=null;
        if(draft&&lock==null)lock=unique(c,w,h,"CONFIRMAR","CONFIRM");
        if(draft){
            if(phase==Phase.LOCKED||phase==Phase.LOADING)
                return waitFor("Héroe fijado · esperando cuenta regresiva y carga");
            if(!lockPending())phase=Phase.DRAFT;
            if(has(c,"DYRROTH BANEADO","DYRROTH BANNED","DYRROTH NO DISPONIBLE","DYRROTH UNAVAILABLE"))return waitFor("Dyrroth no disponible");
            Control explicit=unique(c,w,h,"SELECTED/DYRROTH","DYRROTH SELECCIONADO","DYRROTH SELECTED","SELECTED DYRROTH","HEROE SELECCIONADO: DYRROTH");
            Control preview=region(c,w,h,.15,.65,0,.24,"DYRROTH");
            Control roster=region(c,w,h,.73,.99,.10,.85,"DYRROTH");
            boolean previewConfirmed=explicit!=null||preview!=null&&(roster!=null||heroTapped||lockPending()||has(c,"DESBLOQUEAR","UNLOCK"));
            if(has(c,"DESBLOQUEAR","UNLOCK")){
                phase=Phase.LOCKED;if(previewConfirmed)dyrrothConfirmed=true;
                return waitFor("Héroe fijado · esperando cuenta regresiva y carga");
            }
            Control enabled=gold(c,w,h,.80,.95,.88,.99);
            // OCR can still read Fijar on a disabled grey bar. Cross-check
            // the caption against the active button before using its centre.
            if(lock!=null&&lock.label().equals("FIJAR")&&previewConfirmed){
                if(enabled==null||Math.abs(enabled.x()-lock.x())>w*.055||Math.abs(enabled.y()-lock.y())>h*.045)
                    return waitFor("Esperando Fijar dorado");
                if(lockPending())return tapLock(enabled,now);
                return propose("Confirmar Dyrroth",enabled,now,w);
            }
            if(lockPending())return waitFor("Verificando Fijar");
            if(lock!=null&&previewConfirmed)return propose("Confirmar Dyrroth",lock,now,w);
            // Preserve older client evidence where distinct occurrences are not positioned like this UI.
            Control hero=unique(c,w,h,"DYRROTH");
            boolean alternate=false;
            if(heroTapped&&now-heroAt<30000&&lock!=null&&!lock.label().equals("FIJAR")){
                for(Control a:c)for(Control b:c)if(a.label().equals("DYRROTH")&&b.label().equals("DYRROTH")&&a.x()<w*.56&&b.x()>w*.57&&Math.hypot(a.x()-b.x(),a.y()-b.y())>w*.14)alternate=true;
                if(!lockWasVisible&&hero!=null)alternate=true;
            }
            if(lock!=null&&alternate)return propose("Confirmar Dyrroth",lock,now,w);
            if(heroTapped&&now-heroAt<2800)return waitFor("Esperando confirmación de Dyrroth");
            if(previewConfirmed)return waitFor("Dyrroth seleccionado · esperando Fijar dorado");
            if(roster!=null)hero=first(region(c,w,h,.73,.99,.05,.80,"HUD/DYRROTH_PORTRAIT"),roster);
            if(hero!=null){
                lockWasVisible=lock!=null;
                return propose("Seleccionar Dyrroth",hero,now,w);
            }
            if(!filterTapped){
                Control filter=unique(c,w,h,"COMBATIENTE","COMBATIENTES","LUCHADOR","FIGHTER","FIGHTERS");
                if(filter!=null)return propose("Filtrar combatientes",filter,now,w);
            }
            if(isDraft&&(lock!=null||has(c,DRAFT)))return scrollRoster(now,w,h);
            return waitFor("Esperando a Dyrroth en la lista de héroes");
        }
        Control fixedCard=fixedModeCard(c,w,h);
        if(fixedCard!=null){
            // A freshly seen full selector proves we are no longer queued.
            phase=Phase.HOME;queuedAt=-100000;played=finished=false;
            return propose("Elegir "+mode.title,fixedCard,now,w);
        }
        // An underlying home or mode screen must not overwrite the queue while
        // waiting for the match-found dialog OCR.
        if(phase==Phase.QUEUE&&now-queuedAt<300000){
            if(retryStart(c,now,w,h))return propose("Buscar partida",roomStart(c,w,h),now,w);
            return waitFor("Emparejando · buscando Entrar");
        }
        if(phase==Phase.QUEUE&&now-queuedAt>=300000){startAttempts=0;phase=Phase.ROOM;}
        Control verifiedRoomStart=roomStart(c,w,h);
        if(verifiedRoomStart!=null){phase=Phase.ROOM;return propose("Buscar partida",verifiedRoomStart,now,w);}
        if(isSelector){
            phase=Phase.HOME;queuedAt=-100000;
            // The selector offers modes, so only a confirmed label for the configured mode is actionable.
            Control chosen=region(c,w,h,.40,.99,.25,.99,mode.labels);
            if(chosen==null&& !has(c,"HUD/MODE_SELECTOR"))chosen=unique(c,w,h,mode.labels);
            return propose("Elegir "+mode.title,chosen,now,w);
        }
        if(isHome){phase=Phase.HOME;queuedAt=-100000;}
        else if((lockPending()||phase==Phase.LOCKED||phase==Phase.LOADING||phase==Phase.DRAFT)&&!room)return waitFor("Preparación/carga · esperando HUD real");
        if(has(c,QUEUE)||phase==Phase.QUEUE&&now-queuedAt<12000)return waitFor("Esperando emparejamiento");
        int modes=0;Mode visible=null;for(Mode m:Mode.values())if(has(c,m.labels)||room&&m==Mode.RANKED&&words(c,"CLASIFICATORIA FLEXIBLE")){modes++;visible=m;}
        Control desired=unique(c,w,h,mode.labels),start=unique(c,w,h,START);
        Control switcher=unique(c,w,h,MODE_MENU);
        Control roomStart=startButton(c,w,h);
        boolean expectedRoom=expectedRoom(c,h);
        if(roomStart!=null && expectedRoom&&(!roomEvidence(c)||TouchGeometry.startZone(roomStart.x(),roomStart.y(),w,h))){
            phase=Phase.ROOM;
            return propose("Buscar partida",roomStart,now,w);
        }
        if(isHome){
            Control tile=region(c,w,h,.76,.99,.80,.99,mode.labels);
            if(tile!=null)return propose("Abrir "+mode.title,tile,now,w);
            if(switcher!=null)return propose("Abrir modos de juego",switcher,now,w);
            return waitFor("Inicio · esperando detectar el modo "+mode.title);
        }
        boolean selected=false;for(String label:mode.labels)if(has(c,"SELECTED/"+label,"MODO ACTUAL: "+label,"CURRENT MODE: "+label))selected=true;
        if(room&&start==null&&(selected||modes==1&&visible==mode))start=gold(c,w,h,.30,.45,.78,.89);
        if(start!=null&&roomEvidence(c)&&!TouchGeometry.startZone(start.x(),start.y(),w,h))start=null;
        if(selected&&start!=null){phase=Phase.ROOM;return propose("Buscar partida",start,now,w);}
        if(modes>=2)return propose("Elegir "+mode.title,desired,now,w);
        if(modes==1&&visible==mode&&start!=null){phase=Phase.ROOM;return propose("Buscar partida",start,now,w);}
        if(switcher!=null)return propose("Abrir modos de juego",switcher,now,w);
        if(modes==1&&visible!=mode){
            Control other=unique(c,w,h,visible.labels);
            return propose("Abrir selector de modo",other,now,w);
        }
        if(desired!=null)return propose("Abrir "+mode.title,desired,now,w);
        Control play=unique(c,w,h,"JUGAR","PLAY","BATTLE");
        if(home(c)&&play!=null)return propose("Abrir menú de partida",play,now,w);
        return waitFor("Esperando modo "+mode.title+" visible y controles del menú");
    }
}

