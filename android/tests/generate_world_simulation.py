from pathlib import Path
import sys
repo=Path(__file__).resolve().parents[2]
# Generate the actual decision method with deterministic Android adapters.
src=(repo/'android/app/src/main/java/org/aion/mobile/AgentService.java').read_text()
def section(a,b):
    return src[src.index(a):src.index(b,src.index(a))]
decide=section('    private void decideFrame(', '    @android.annotation.TargetApi(30)\n    private void frame(')
retain=section('    private boolean retainSafe(', '    private GestureDescription.StrokeDescription held;')
head='''package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class SimulatedAgent {
    static class SystemClock {static long time; static long uptimeMillis(){return time;}}
    static class Build {static class VERSION {static final int SDK_INT=30;}}
    static class Rect {int top,bottom;int centerX(){return 0;}}
    static class Metrics {int widthPixels=1000,heightPixels=500;}
    static class Resources {Metrics getDisplayMetrics(){return new Metrics();}}
    Resources getResources(){return new Resources();}
    static class Handler {void postDelayed(Runnable r,long delay){}}
    final Handler ui=new Handler();
    private boolean focused(){return true;}
    private void awaitClientFocus(){}
    private final int GLOBAL_ACTION_BACK=1;
    private boolean performGlobalAction(int cmd){return true;}
    private final OnlinePolicyProbe.Memory memory=new OnlinePolicyProbe.Memory();
    final OnlinePolicy learner=new OnlinePolicy(memory);
    final LobbyPolicy lobby=new LobbyPolicy(LobbyPolicy.Mode.RANKED,true);
    final Navigation navigation=new Navigation(memory);
    final MatchStrategy strategy=new MatchStrategy(memory);
    final CuriousExplorer explorer=new CuriousExplorer(memory,learner.brain.memory);
    final SkillUpgrade upgrades=new SkillUpgrade(memory);
    final MotorIntent motor=new MotorIntent();
    final MapTracker mapTracker=new MapTracker();
    final HudActionPolicy hudActions=new HudActionPolicy();
    final TargetTracker targetTracker=new TargetTracker();
    final CombatBalance balance=new CombatBalance();
    final MatchPolicy policy=new MatchPolicy();
    final MotionTrace motionTrace=new MotionTrace();
    final MotionCapture motionCapture=new MotionCapture();
    final GestureBackend gestureBackend=new GestureBackend();
    final YoloTargetTracker yoloTargets=new YoloTargetTracker();
    final Runnable expireHeldStick=()->{};
    List<YoloDecoder.Detection> cachedDetections=List.of();
    Rect towerLabel=null; String towerTeam="", mission="", motorReason="", teamStatus="";
    long towerSeen,visionAt,lastCapture,lastMotionCompleted,recallWatchUntil,missionUntil,captureMs,hudMs,decisionMs;
    int visionWidth,frameWidth=1000,frameHeight=500,captureRetries,enemies;
    Object held; boolean awaitingFreshFrame,compatibleGestures,verifiedRoom;
    MotionTrace.Scene currentScene;
    OnlinePolicy.Choice selected; Move menu; String message=""; long delay;long seq;
    SimulatedAgent(){learner.dyrroth.predictor=learner.brain.combatPrediction;navigation.world=learner.brain.world.spatial;learner.siege.world=learner.brain.world.spatial;}
    void report(String s){message=s;}
    void later(long ms){delay=ms;}
    void requestFreshFrame(long now){captureRetries++;report("Reobservando HUD sin inferencia opcional");later(40);}
    void releaseStick(){held=null;motor.reset();}
    int prefetchClears;
    void clearPrefetch(){prefetchClears++;}
    void actLobby(Move m){
        if(!TouchGeometry.freshMenu(m,SystemClock.time-lastCapture)
                ||!TouchGeometry.lobbyAllowed(m,frameWidth,frameHeight,verifiedRoom))return;
        menu=m;lobby.completed(m,SystemClock.time+90);
    }
    void act(OnlinePolicy.Choice c,List<Control> controls,long now){
        if(!MotorIntent.freshForMovement(SystemClock.time-lastCapture)||(TargetSafety.offensive(c)||c.arm().startsWith("hud/"))&&!MotorIntent.freshForAttack(SystemClock.time-lastCapture)){report("stale screenshot");return;}
        selected=c;
        if(isStick(c)){
            // Simulated Android backend; reuse real motor command selection.
            var m=c.move();boolean reactive=c.arm().startsWith("dodge/")||c.arm().equals("tower/retreat")||c.arm().equals("moveBack");
            boolean detour=m.name().equals("Rodear obstáculo")||c.arm().equals("nav/recover")||c.arm().equals("tower/flank");
            boolean clearTravel=c.before().player()!=null&&c.before().enemy()==null&&!learner.dodge.urgent()&&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)&&!learner.towers.nearPerimeter()&&learner.towers.safeDirection(m.dx(),m.dy(),false);
            if(held==null&&!compatibleGestures)motor.reset();
            MotorIntent.Command cmd=reactive?motor.reactive(m.dx(),m.dy(),m.duration()):c.before().enemy()!=null&&!detour?motor.pursuit(m.dx(),m.dy(),m.duration()):motor.travel(m.dx(),m.dy(),m.duration(),controls,clearTravel,detour);
            if(!learner.towers.safeDirection(cmd.x(),cmd.y(),false)){
                cmd=motor.command(m.dx(),m.dy(),m.duration(),true);
                if(!learner.towers.safeDirection(cmd.x(),cmd.y(),false)){selected=null;return;}
            }
            int dur=gestureBackend.duration(cmd.durationMs(),clearTravel,reactive,c.before().enemy()!=null);
            if(m.name().equals("Sondear HUD sin mapa"))dur=Math.min(420,dur);
            selected=new OnlinePolicy.Choice(new Move(m.name(),m.control(),cmd.x(),cmd.y(),dur),c.arm(),c.before());
        }
    }
    static boolean isStick(OnlinePolicy.Choice c){return c!=null&&c.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");}
    void complete(long now,boolean physicallyMoves){
        var c=selected;if(c==null)return;Move m=c.move();
        if(isStick(c)){
            long id=++seq; motionTrace.begin(id,now-m.duration(),m.duration(),held!=null,false,c.before().map(),m.dx(),m.dy());motionTrace.trackScene(currentScene,c);motionTrace.accepted(id);motionTrace.complete(id,gestureBackend.continuous());gestureBackend.completed();lastMotionCompleted=now;
            held=gestureBackend.continuous()?new Object():null;
        }
        if(m.name().equals("Regresar a base"))recallWatchUntil=now+6500;
        hudActions.completed(c,now,actionFrame);
        policy.completed(m,now);navigation.completed(m);learner.completed(c,now);targetTracker.completed(c,now);upgrades.completed(c,now);if(!c.arm().equals("upgrade"))strategy.completed(c);explorer.completed(c);balance.completed(c);
    }
    List<Control> actionFrame;
    OnlinePolicy.Choice frame(List<Control> controls,long t,long age){SystemClock.time=t;lastCapture=t-age;selected=null;menu=null;message="";learner.deferLearning=true;actionFrame=new ArrayList<>(controls);decideFrame(actionFrame);learner.flushLearning();return selected;}
    void lockHero(){lobby.completed(new Move("Buscar partida",new Control("COMENZAR JUEGO",500,420),0,0,90),100);lobby.completed(new Move("Aceptar partida",new Control("ENTRAR",500,340),0,0,90),200);lobby.completed(new Move("Confirmar Dyrroth",new Control("FIJAR",900,420),0,0,90),300);}
'''
out=Path(sys.argv[1]);out.write_text(head+decide+retain+'}\n')

