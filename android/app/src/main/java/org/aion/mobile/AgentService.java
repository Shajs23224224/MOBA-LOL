package org.aion.mobile;

import android.accessibilityservice.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.Display;
import android.view.accessibility.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.objects.*;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.*;

public class AgentService extends AccessibilityService {
    static AgentService instance;
    static volatile String status="Servicio en espera.";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final MatchPolicy policy=new MatchPolicy();
    private LobbyPolicy lobby=new LobbyPolicy(LobbyPolicy.Mode.MANUAL,false);
    private OnlinePolicy learner;
    private MatchStrategy strategy;
    private Navigation navigation;
    private CuriousExplorer explorer;
    private SkillUpgrade upgrades;
    private final MapTracker mapTracker=new MapTracker();
    private MiniMapVision.HudReader mapReader=new MiniMapVision.HudReader();
    private final java.util.concurrent.ExecutorService hudWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private HudActionPolicy hudActions=new HudActionPolicy();
    private final java.util.concurrent.atomic.AtomicBoolean hudInFlight=new java.util.concurrent.atomic.AtomicBoolean();
    private long sessionStarted;
    private List<MatchPolicy.Control> actionFrame=List.of();
    private final TargetTracker targetTracker=new TargetTracker();
    private final CombatBalance balance=new CombatBalance();
    private int gestureFailures;private boolean compatibleGestures;
    private final GestureBackend gestureBackend=new GestureBackend();
    private String motorReason="Esperando HUD";
    private final OperationWatchdog operations=new OperationWatchdog();
    private long watch(String name,long timeout){
        long id=operations.begin();int session=generation;
        ui.postDelayed(()->{
            if(session!=generation||!operations.finish(id)||target.isEmpty())return;
            if(name.equals("gesto menú")){failedLobbyGesture(session);}
            else if(name.equals("gesto")){failedGesture(session);}
            else {releaseStick();motorReason=name+" sin respuesta";report("Recuperando ciclo: "+name+" sin respuesta");later(120);}
        },timeout);
        return id;
    }
    private boolean done(long id,int session){return session==generation&&operations.finish(id);}

    private Runnable saveTactical;
    private android.util.AtomicFile brainFile;
    private final java.util.concurrent.ExecutorService disk=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int lifetime;
    private final Runnable tick=this::observe;
    private String target="";
    private int generation,frameWidth,frameHeight;
    private boolean verifiedRoom;
    private Point displaySize(){
        Point p=new Point();getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRealSize(p);return p;
    }
    private TextRecognizer ocr;
    private long lastRead,missionUntil,lastCapture,lastScreenshotRequest,lastMotionCompleted,visionRecoveryUntil;
    private long captureMs,hudMs,decisionMs;
    // Independent screenshot ticket: never replace a gesture watchdog with a capture.
    private final OperationWatchdog prefetchOps=new OperationWatchdog();
    private final MotionCapture motionCapture=new MotionCapture();
    private MotionTrace.Scene currentScene;
    private final MotionTrace motionTrace=new MotionTrace();
    private Bitmap prefetched;
    private long prefetchedAt,prefetchedRequested;
    private boolean prefetchPending;
    private void clearPrefetch(){
        prefetchOps.cancel();prefetchPending=false;
        if(prefetched!=null){prefetched.recycle();prefetched=null;}
    }
    private int captureRetries;
    private boolean reading, scanning;
    static volatile String teamStatus="Equipos: esperando minimapa y barras de salud.";
    static volatile String visionStatus="OCR listo · YOLO sin modelo importado";
    static volatile String screenText="";
    static volatile String performanceStatus="Sin experiencias verificadas en esta sesión.";
    private List<ScreenSemantics.Line> textLines=Collections.emptyList();
    private List<MatchPolicy.Control> objectSignals=Collections.emptyList();
    private long textAt,objectsAt,lastObjects,lastYolo,visionAt;
    private boolean visionBusy;
    private int visionWidth;
    private List<YoloDecoder.Detection> cachedDetections=List.of();
    private List<MatchPolicy.Control> cachedLearning=List.of();
    private ObjectDetector objects;
    private final java.util.concurrent.ExecutorService vision=java.util.concurrent.Executors.newSingleThreadExecutor();
    private YoloRuntime yolo;
    private final YoloTargetTracker yoloTargets=new YoloTargetTracker();
    private int yoloSession=-1;
    private volatile boolean yoloFailed;
    private VisualLearning visualLearning;
    private android.util.AtomicFile visualFile;
    private int visualSession=-1, savedVisualSamples,savedVisualAttempts;
    private void openVisual(String pkg,int session){
        if(visualSession==session)return;
        saveVisual();
        visualSession=session;
        visualFile=new android.util.AtomicFile(new java.io.File(getFilesDir(),"aion_visual_"+pkg+".bin"));
        OnlineVision model=new OnlineVision();
        try{if(visualFile.getBaseFile().length()<=600_000)model=OnlineVision.restore(visualFile.readFully());}catch(java.io.IOException ignored){}
        visualLearning=new VisualLearning(model);savedVisualSamples=model.samples();savedVisualAttempts=model.attempts();
    }
    private void saveVisual(){
        if(visualLearning==null||visualFile==null||(visualLearning.model().samples()==savedVisualSamples&&visualLearning.model().attempts()==savedVisualAttempts))return;
        java.io.FileOutputStream stream=null;
        try{byte[] bytes=visualLearning.model().snapshot();stream=visualFile.startWrite();stream.write(bytes);visualFile.finishWrite(stream);savedVisualSamples=visualLearning.model().samples();savedVisualAttempts=visualLearning.model().attempts();}
        catch(java.io.IOException e){if(stream!=null)visualFile.failWrite(stream);}
    }
    private void endVisual(){
        saveVisual();visualLearning=null;visualFile=null;visualSession=-1;
        if(yolo!=null){yolo.close();yolo=null;}yoloSession=-1;
    }
    private void scanObjects(Bitmap screen){
        long now=SystemClock.uptimeMillis();
        if(scanning||now-lastObjects<4000)return;
        scanning=true;lastObjects=now;int session=generation;
        int w=Math.min(640,screen.getWidth()-1);
        Bitmap small=Bitmap.createScaledBitmap(screen,w,Math.max(1,screen.getHeight()*w/screen.getWidth()),true);
        float scale=(float)screen.getWidth()/w;
        if(objects==null)objects=ObjectDetection.getClient(new ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE).enableMultipleObjects().build());
        objects.process(InputImage.fromBitmap(small,0)).addOnCompleteListener(task->{
            small.recycle();if(session!=generation)return;scanning=false;
            if(task.isSuccessful()){
                ArrayList<MatchPolicy.Control> seen=new ArrayList<>();
                for(DetectedObject obj:task.getResult()){
                    Rect r=obj.getBoundingBox();
                    seen.add(new MatchPolicy.Control("VISUAL_OBJECT/"+obj.getTrackingId(),Math.round(r.centerX()*scale),Math.round(r.centerY()*scale),Math.round(r.width()*scale)));
                }objectSignals=seen;objectsAt=now;
            }
        });
    }
    private void processVision(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        long now=SystemClock.uptimeMillis();
        if(MatchPolicy.get(controls,"HUD/FIXED_PROFILE")==null&&now-textAt<850)controls.addAll(ScreenSemantics.interpret(textLines,copy.getWidth(),copy.getHeight()));
        if(now-objectsAt<650)controls.addAll(objectSignals);
        java.io.File file=new java.io.File(getFilesDir(),YoloRuntime.FILE);
        final List<MatchPolicy.Control> raw=new ArrayList<>(controls);
        if(now-visionAt<=450&&visionWidth==copy.getWidth()){
            VisualFusion.fuse(controls,cachedDetections,visionWidth);
            VisualLearning.apply(controls,cachedLearning,visionWidth);
        }
        // Issue the current decision before optional OCR/generic object inference.
        // The frame remains owned here until the optional worker takes it.
        decide(controls);
        if(session!=generation||learner==null||SystemClock.uptimeMillis()<visionRecoveryUntil){copy.recycle();return;}
        boolean startupDone=lastMotionCompleted>0||MatchPolicy.get(controls,"ENEMY","ENEMY HERO")!=null;
        if(startupDone){
            try{readMission(copy);}catch(RuntimeException ignored){}
            if(held==null)try{scanObjects(copy);}catch(RuntimeException ignored){}
        }
        if(visionBusy||learner.dodge.urgent()||now-lastYolo<800||!startupDone){copy.recycle();return;}
        visionBusy=true;final int captureWidth=copy.getWidth();final long captured=lastCapture;
        lastYolo=now;final String pkg=target;final boolean runYolo=file.isFile()&&!yoloFailed;
        vision.execute(()->{
            List<YoloDecoder.Detection> detections=Collections.emptyList();
            List<MatchPolicy.Control> signals=Collections.emptyList();
            String diagnostic=runYolo?"YOLO pendiente":"YOLO sin pesos activos";
            boolean failure=false;
            long start=SystemClock.uptimeMillis();
            try{
                if(runYolo)try{
                    if(yoloSession!=session){
                        if(yolo!=null)yolo.close();yolo=null;yoloSession=session;
                        yolo=YoloRuntime.open(new java.io.FileInputStream(file));
                    }
                    detections=yolo.detect(copy);
                    diagnostic="YOLO activo · "+detections.size()+" detecciones";
                }catch(Exception|LinkageError|OutOfMemoryError error){
                    diagnostic="YOLO no disponible: "+error.getClass().getSimpleName();failure=true;
                    if(yolo!=null){yolo.close();yolo=null;}
                }
                openVisual(pkg,session);
                signals=visualLearning.observe(copy,raw,detections,now);
                OnlineVision model=visualLearning.model();
                if(model.samples()-savedVisualSamples>=8||model.attempts()!=savedVisualAttempts)saveVisual();
                diagnostic+=" · Aprendizaje visual: "+model.samples()+" ejemplos, "+model.accepted()+"/"+model.attempts()+" mejoras, "+model.validationSize()+" validación";
                if(model.ready())diagnostic+=" · concordancia "+Math.round(model.metrics().balanced()*100)+"%";
            }catch(RuntimeException|OutOfMemoryError error){
                diagnostic+=" · aprendizaje pausado: "+error.getClass().getSimpleName();
            }finally{copy.recycle();}
            final var result=detections;final var learned=signals;
            final String note=diagnostic+" · "+(SystemClock.uptimeMillis()-start)+" ms";
            final boolean failed=failure;
            ui.post(()->{
                if(session!=generation)return;
                visionStatus=note;if(failed)yoloFailed=true;
                visionBusy=false;visionAt=captured;visionWidth=captureWidth;cachedDetections=result;cachedLearning=learned;
            });
        });
    }
    private String mission="";
    private int enemies;
    private long recallWatchUntil;
    private Rect towerLabel;
    private long towerSeen;
    private String towerTeam="";
    private String objective(String text){
        String t=MatchPolicy.normalize(text);
        if(t.matches(".*(DESTRU|DERRIB|DEMOL|DESTROY|TAKE DOWN).*") && t.matches(".*(TORRE|TURRET|TOWER|BASE|NEXO|NEXUS).*"))return "ASEDIAR";
        if(t.matches(".*(DEFIEN|PROTEG|DEFEND|PROTECT).*") && t.matches(".*(BASE|TORRE|TOWER|TURRET).*"))return "DEFENDER";
        if(t.matches(".*(ELIMIN|DERROTA|KILL|DEFEAT).*") && t.matches(".*(HERO|ENEM).*"))return "COMBATIR";
        return "";
    }
    private void readMission(Bitmap screen){
        long now=SystemClock.uptimeMillis();
        if(reading || now-lastRead<2100)return;
        reading=true;lastRead=now;
        int session=generation;
        Bitmap banner=Bitmap.createScaledBitmap(screen,Math.min(896,screen.getWidth()-1),Math.max(1,screen.getHeight()*Math.min(896,screen.getWidth()-1)/screen.getWidth()),true);
        float scale=(float)screen.getWidth()/banner.getWidth();
        if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        ocr.process(InputImage.fromBitmap(banner,0)).addOnCompleteListener(task->{
            banner.recycle();
            if(session!=generation)return;
            reading=false;
            if(task.isSuccessful()){
            ArrayList<ScreenSemantics.Line> detected=new ArrayList<>();
            for(Text.TextBlock block:task.getResult().getTextBlocks()){
                String goal=objective(block.getText().replace('\n',' '));
                if(!goal.isEmpty()){mission=goal;missionUntil=SystemClock.uptimeMillis()+60000;}
                for(Text.Line line:block.getLines()){
                    Rect r=line.getBoundingBox();String label=MatchPolicy.normalize(line.getText());
                    if(r!=null)detected.add(new ScreenSemantics.Line(line.getText(),Math.round(r.left*scale),Math.round(r.top*scale),Math.round(r.right*scale),Math.round(r.bottom*scale)));
                    if(r!=null && TargetSafety.turret(label) && label.length()<30){
                        towerLabel=new Rect(Math.round(r.left*scale),Math.round(r.top*scale),Math.round(r.right*scale),Math.round(r.bottom*scale));
                        towerSeen=now;towerTeam=TargetSafety.ally(label)?"ALLY":TargetSafety.explicitEnemy(label)?"ENEMY":"UNKNOWN";
                    }
                }
            }
            textLines=detected;textAt=now;screenText=ScreenSemantics.summary(detected);
            }
        });
    }
    private boolean entered;
    private long focusLostAt = -1;
    private String lastObservation="";
    private android.widget.TextView badge;
    private long lastAssessment;
    private void report(String message){
        if(learner!=null){message+=" · Ajustes "+learner.updates+" (total "+lifetime+") · "+learner.brain.learning.status()+" · roles "+learner.brain.council.activeRoles()+"/"+RoleCouncil.ROLES+" · "+learner.brain.world.status();
            if(SystemClock.uptimeMillis()-lastAssessment>=1000){performanceStatus=assessment();lastAssessment=SystemClock.uptimeMillis();}}
        status=message+" · "+motionTrace.summary()+" · "+motorReason;lastObservation=status;
        if(badge!=null){
            String detail=motorReason.startsWith("Fase ")?motorReason.substring(5):
                motorReason.startsWith("Menú: Aceptar partida")?"ENTRAR":
                motorReason.startsWith("Menú: Buscar partida")?"COMENZAR":
                motorReason.startsWith("Menú: Seleccionar Dyrroth")?"DYRROTH":
                motorReason.startsWith("Menú: Confirmar Dyrroth")?"FIJAR":
                motorReason.startsWith("Menú: "+LobbyPolicy.SEARCH_ROSTER)?"BUSCANDO":
                motorReason.startsWith("Android aceptó")?"GESTO":motorReason.startsWith("Menú:")?"MENÚ":
                motorReason.startsWith("Bloqueado")?"BLOQUEADO":motorReason.startsWith("Error")?"ERROR":"VISIÓN";
            badge.setText("Detener AION · "+detail);
        }
    }
    private String assessment(){return learner.brain.learning.detail()+"\n"+learner.brain.performance.detail()+"\n"+learner.brain.performance.combatDetail()+"\n"+learner.brain.performance.categoryDetail();}
    private void showBadge(){
        if(badge!=null)return;
        android.widget.TextView view=new android.widget.TextView(this);
        view.setText("Detener AION"); view.setTextColor(0xffffffff);
        view.setBackgroundColor(0xd8222932);view.setTextSize(11);view.setPadding(8,4,8,4);
        view.setOnClickListener(v->stop("Sesión detenida."));
        android.view.WindowManager.LayoutParams params=new android.view.WindowManager.LayoutParams(
            -2,-2,android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT);
        params.gravity=android.view.Gravity.TOP|android.view.Gravity.CENTER_HORIZONTAL;
        getSystemService(android.view.WindowManager.class).addView(view,params);
        badge=view;
    }
    static boolean running(){ return instance!=null && !instance.target.isEmpty(); }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        instance=this;
        status="Accesibilidad conectada.";
    }
    @Override public boolean onUnbind(android.content.Intent intent){
        if(instance==this){
            instance=null;
            if(!target.isEmpty())stop("Accesibilidad desconectada. Sesión detenida.");
            else status="Accesibilidad desconectada.";
        }
        return super.onUnbind(intent);
    }
    void begin(String pkg,LobbyPolicy.Mode mode,boolean repeat){
        stop("Abriendo cliente autorizado…");
        lobby=new LobbyPolicy(mode,repeat);
        android.content.SharedPreferences prefs=getSharedPreferences("online_v1_"+pkg,MODE_PRIVATE);
        lifetime=prefs.getInt("total",0);
        OnlinePolicy.Memory memory=new OnlinePolicy.Memory(){
            public OnlinePolicy.Estimate read(String key){
                return new OnlinePolicy.Estimate(prefs.getInt(key+".n",0),prefs.getFloat(key+".q",0));
            }
            public void update(String key,OnlinePolicy.Estimate estimate){
                prefs.edit().putInt(key+".n",estimate.visits()).putFloat(key+".q",estimate.value())
                    .putInt("total",++lifetime).apply();
            }
        };
        learner=new OnlinePolicy(memory);
        brainFile=new android.util.AtomicFile(new java.io.File(getFilesDir(),"aion_brain_"+pkg+".bin"));
        try{if(brainFile.getBaseFile().length()<=8_000_000)learner.brain.restore(brainFile.readFully());}catch(java.io.IOException ignored){}
        learner.dyrroth.predictor=learner.brain.combatPrediction;performanceStatus=assessment();
        String saved=prefs.getString("combat_net_v1","");
        if(!saved.isEmpty())try{learner.combat.restore(android.util.Base64.decode(saved,2));}catch(IllegalArgumentException ignored){}
        String weights=prefs.getString("tactical_v1","");
        if(!weights.isEmpty())try{learner.tactical.resume(android.util.Base64.decode(weights,2));}catch(IllegalArgumentException ignored){}
        String experts=prefs.getString("experts_v1","");
        if(!experts.isEmpty())try{learner.experts.restore(android.util.Base64.decode(experts,2));}catch(IllegalArgumentException ignored){}
        saveTactical=()->prefs.edit().putString("tactical_v1",android.util.Base64.encodeToString(learner.tactical.snapshot(),2))
            .putString("experts_v1",android.util.Base64.encodeToString(learner.experts.snapshot(),2))
            .putString("combat_net_v1",android.util.Base64.encodeToString(learner.combat.encode(),2)).apply();
        learner.forceCheckpoint=()->{if(saveTactical!=null)saveTactical.run();saveBrain();};
        learner.checkpoint=()->{if(learner.neuralUpdates%16==0){saveTactical.run();saveBrain();}};
        strategy=new MatchStrategy(memory);navigation=new Navigation(memory);navigation.world=learner.brain.world.spatial;learner.siege.world=learner.brain.world.spatial;upgrades=new SkillUpgrade(memory);mapTracker.reset();explorer=new CuriousExplorer(memory,learner.brain.memory);gestureFailures=0;operations.cancel();compatibleGestures=false;gestureBackend.reset();motorReason="Esperando HUD";balance.reset();motionCapture.reset();motionTrace.reset();
        reading=false;scanning=false;textLines=Collections.emptyList();objectSignals=Collections.emptyList();screenText="";textAt=0;objectsAt=0;lastRead=0;lastObjects=0;lastYolo=0;yoloFailed=false;
        visionStatus=new java.io.File(getFilesDir(),YoloRuntime.FILE).isFile()?"YOLO pendiente de inferencia":"OCR + aprendizaje visual activo · YOLO sin modelo importado";
        targetTracker.reset();mapTracker.reset();mapReader=new MiniMapVision.HudReader();hudActions=new HudActionPolicy();actionFrame=List.of();yoloTargets.reset();visionBusy=false;visionAt=0;cachedDetections=List.of();cachedLearning=List.of();towerLabel=null;towerTeam="";mission="";missionUntil=0;lastCapture=0;lastScreenshotRequest=0;lastMotionCompleted=0;visionRecoveryUntil=0;captureMs=hudMs=decisionMs=0;captureRetries=0;currentScene=null;frameWidth=frameHeight=0;recallWatchUntil=0;target=pkg;sessionStarted=SystemClock.uptimeMillis(); lastObservation=""; entered=false; focusLostAt=-1; policy.reset(); later(350);
    }
    private void saveBrain(){
        if(learner==null||brainFile==null)return;
        final byte[] bytes=learner.brain.snapshot();
        final android.util.AtomicFile file=brainFile;final String summary=assessment(),client=target;
        disk.execute(()->{
            java.io.FileOutputStream stream=null;
            try{stream=file.startWrite();stream.write(bytes);file.finishWrite(stream);if(!client.isEmpty())getSharedPreferences("online_v1_"+client,MODE_PRIVATE).edit().putString("evaluation_summary",summary).apply();}
            catch(java.io.IOException error){if(stream!=null)file.failWrite(stream);}
        });
    }
    void stop(String reason){ generation++;operations.cancel();clearPrefetch();releaseStick();saveBrain();vision.execute(this::endVisual); if(saveTactical!=null && learner!=null && learner.neuralUpdates>0)saveTactical.run();saveTactical=null; learner=null; target="";ui.removeCallbacks(tick);
        if(badge!=null){getSystemService(android.view.WindowManager.class).removeViewImmediate(badge);badge=null;}
        status=reason+" · "+motionTrace.summary()+" · "+motorReason+(lastObservation.isEmpty()?"":" Última observación: "+lastObservation); }
    @Override public void onInterrupt(){stop("Android interrumpió la sesión.");}
    @Override public void onDestroy(){
        if(instance==this)instance=null;
        if(!target.isEmpty())stop("Servicio desconectado.");
        if(ocr!=null)ocr.close();if(objects!=null)objects.close();
        vision.shutdown();hudWorker.shutdown();disk.shutdown();super.onDestroy();
    }
    private void later(long ms){ui.removeCallbacks(tick);ui.postDelayed(tick,ms);}
    private boolean matches(AccessibilityNodeInfo n){return n!=null && target.contentEquals(n.getPackageName()==null?"":n.getPackageName());}
    boolean canGesture(){
        var info=getServiceInfo();
        return info!=null&&(info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)!=0;
    }
    private boolean diagnosticForeground(){
        if(!target.isEmpty()||!canGesture())return false;
        AccessibilityNodeInfo n=getRootInActiveWindow();
        try{return n!=null&&getPackageName().contentEquals(n.getPackageName()==null?"":n.getPackageName());}
        finally{if(n!=null)n.recycle();}
    }
    private boolean diagnosticBusy;
    void diagnosticGesture(float x,float y,float distance,boolean continuous,java.util.function.Consumer<String> done){
        if(diagnosticBusy||!diagnosticForeground()){done.accept("Sin foco propio, servicio no autorizado o prueba ocupada");return;}
        diagnosticBusy=true;
        final boolean[] finished={false};
        java.util.function.Consumer<String> finish=message->{
            if(finished[0])return;finished[0]=true;diagnosticBusy=false;done.accept(message);
        };
        int duration=continuous?500:1000;
        Path p=new Path();p.moveTo(x,y);p.lineTo(x+distance,y);
        for(float[] point:MotorIntent.holdTail(x+distance,y,distance,0,duration))p.lineTo(point[0],point[1]);
        try{
            var first=new GestureDescription.StrokeDescription(p,0,duration,continuous);
            boolean accepted=dispatchGesture(new GestureDescription.Builder().addStroke(first).build(),new GestureResultCallback(){
                @Override public void onCancelled(GestureDescription g){finish.accept("Android canceló el contacto inicial");}
                @Override public void onCompleted(GestureDescription g){
                    if(finished[0])return;
                    if(!continuous){finish.accept("Android completó el gesto finito");return;}
                    if(!diagnosticForeground()){finish.accept("Prueba interrumpida: foco perdido");return;}
                    try{
                        Path still=new Path();still.moveTo(x+distance,y);
                        var second=first.continueStroke(still,0,500,false);
                        boolean accepted2=dispatchGesture(new GestureDescription.Builder().addStroke(second).build(),new GestureResultCallback(){
                            @Override public void onCompleted(GestureDescription g){finish.accept("Android completó la continuación");}
                            @Override public void onCancelled(GestureDescription g){finish.accept("Android canceló la continuación");}
                        },ui);
                        if(!accepted2)finish.accept("Android rechazó la continuación");
                    }catch(RuntimeException e){finish.accept("Continuación: "+e.getClass().getSimpleName());}
                }
            },ui);
            if(!accepted)finish.accept("Android rechazó el primer despacho");
            ui.postDelayed(()->finish.accept("Sin callback de Android tras 3 segundos"),3000);
        }catch(RuntimeException e){finish.accept("Error: "+e.getClass().getSimpleName());}
    }
    private boolean focused(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        try{return matches(root);}finally{if(root!=null)root.recycle();}
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!target.isEmpty() && entered && e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !focused())
            awaitClientFocus();
    }
    private void awaitClientFocus(){
        if(target.isEmpty())return;
        long now=SystemClock.uptimeMillis();
        if(focusLostAt<0){
            focusLostAt=now;
            operations.cancel();
            clearPrefetch();
            releaseStick();
            motor.reset();
        }
        if(now-focusLostAt>=1200){
            stop("El cliente perdió el foco.");
            return;
        }
        // Recovery always starts with a new frame, with no out-of-focus touches.
        report("Esperando que Android devuelva el foco a MLBB");
        later(120);
    }
    private void collect(AccessibilityNodeInfo n,List<MatchPolicy.Control> out,int depth,int[] budget){
        if(n==null || depth>22 || --budget[0]<0 || !matches(n))return;
        if(n.isVisibleToUser() && n.isEnabled()){
            Rect r=new Rect();n.getBoundsInScreen(r);
            if(!r.isEmpty()) for(CharSequence s:new CharSequence[]{n.getText(),n.getContentDescription()})
                if(s!=null && s.length()<70){
                    String label=MatchPolicy.normalize(s.toString());
                    out.add(new MatchPolicy.Control(label,r.centerX(),r.centerY()));
                    if(n.isSelected()||n.isCheckable()&&n.isChecked())out.add(new MatchPolicy.Control("SELECTED/"+label,r.centerX(),r.centerY()));
                }
        }
        for(int i=0;i<n.getChildCount() && budget[0]>0;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null)try{collect(child,out,depth+1,budget);}finally{child.recycle();}
        }
    }
    private void observe(){
        if(target.isEmpty())return;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        List<MatchPolicy.Control> controls=new ArrayList<>();
        try{
            if(!matches(root)){ if(entered)awaitClientFocus();else later(600); return; }
            focusLostAt=-1;
            entered=true;showBadge();
            collect(root,controls,0,new int[]{350});
        }finally{if(root!=null)root.recycle();}
        if(Build.VERSION.SDK_INT>=30){
            long now=SystemClock.uptimeMillis();
            if(prefetched!=null){
                Bitmap image=prefetched;prefetched=null;
                if(MotionCapture.usable(prefetchedAt,now)){
                    lastCapture=prefetchedAt;captureMs=now-prefetchedRequested;
                    motionCapture.consumed();processFrame(image,controls,generation);return;
                }
                image.recycle();
            }
            if(prefetchPending){later(30);return;}
            frame(controls);
        }
        else {lastCapture=SystemClock.uptimeMillis();decide(controls);}
    }
    private void decide(List<MatchPolicy.Control> controls){
        int session=generation;long started=SystemClock.uptimeMillis();
        if(learner!=null)learner.deferLearning=true;
        try{decideFrame(controls);}
        catch(RuntimeException err){operations.cancel();releaseStick();report("Recuperando decisión: "+err.getClass().getSimpleName());later(120);}
        finally{if(session==generation&&learner!=null){try{learner.flushLearning();}catch(RuntimeException err){report("Aprendizaje pausado: "+err.getClass().getSimpleName());}finally{decisionMs=SystemClock.uptimeMillis()-started;}}}
    }
    private void decideFrame(List<MatchPolicy.Control> controls){
        verifiedRoom=MatchPolicy.get(controls,"HUD/ROOM_SCREEN")!=null;
        if(!focused()){awaitClientFocus();return;}
        long now=SystemClock.uptimeMillis();
        int width=frameWidth>0?frameWidth:getResources().getDisplayMetrics().widthPixels;
        if(towerLabel!=null && !towerTeam.equals("UNKNOWN") && now-towerSeen<650){
            for(int i=0;i<controls.size();i++){
                MatchPolicy.Control c=controls.get(i);
                if(c.label().equals("ENEMY") && Math.abs(c.x()-towerLabel.centerX())<width*.035
                    && c.y()>=towerLabel.top && c.y()-towerLabel.bottom<width*.04){
                    // A generic tower label plus red pixels is ambiguous; never turn it into an enemy by default.
                    controls.set(i,new MatchPolicy.Control(towerTeam.equals("ENEMY")?"ENEMY TURRET":towerTeam.equals("ALLY")?"ALLY TURRET":"UNKNOWN TURRET",c.x(),c.y(),c.barWidth()));break;
                }
            }
        }
        if(now-visionAt<=1800&&visionWidth==width&&frameWidth>0&&frameHeight>0)
            yoloTargets.fuse(controls,cachedDetections,frameWidth,frameHeight,visionAt,now);
        int displayHeight=frameHeight>0?frameHeight:getResources().getDisplayMetrics().heightPixels;
        MatchPolicy.Control close=LobbyPolicy.dismissControl(controls,width,displayHeight);
        if(close!=null){
            releaseStick();clearPrefetch();
            if(now-lastCapture>3500){later(100);return;}
            MatchPolicy.Move dismiss=lobby.dismiss(close,now,width);
            if(dismiss==null){report(lobby.status());later(180);return;}
            if(close.label().equals("SYSTEM_BACK")){
                if(focused()&&performGlobalAction(GLOBAL_ACTION_BACK))lobby.completed(dismiss,now);
                later(350);
            }else actLobby(dismiss);
            return;
        }
        if(now-lastCapture>2000||now<lastCapture){
            lobby.discardCandidate();requestFreshFrame(now);return;
        }
        String menuPhase=LobbyPolicy.visiblePhase(controls);
        if(!menuPhase.isEmpty()){
            releaseStick();clearPrefetch();
            motorReason="Fase "+menuPhase;
            MatchPolicy.Move entry=lobby.plan(controls,now,width,displayHeight);
            if(entry!=null){actLobby(entry);return;}
            if(MatchPolicy.get(controls,"HUD/DRAFT_SCREEN")!=null){
                if(lobby.lockPending())motorReason="Fase VERIFICANDO";
                else if(lobby.dyrrothConfirmed())motorReason="Fase FIJADO";
            }
            report(lobby.status());later(120);return;
        }
        if(motorReason.startsWith("Fase "))motorReason="Esperando HUD";
        boolean priorityMenu=lobby.priorityMenu(controls,now,width,displayHeight);
        boolean gameplay=!priorityMenu&&lobby.gameplay(controls);
        if(gameplay&&Build.VERSION.SDK_INT>=30&&!MotorIntent.freshForMovement(now-lastCapture)){
            if(held!=null&&!awaitingFreshFrame){
                long grace=MotorIntent.renewalBudget(now,lastMotionCompleted);
                if(grace<=0)releaseStick();
                else {awaitingFreshFrame=true;ui.postDelayed(expireHeldStick,grace);}
            }
            requestFreshFrame(now);return;
        }
        if(gameplay){
            boolean enteringMatch=!lobby.inPlay();
            lobby.observeMatch();
            if(enteringMatch){
                // A new round must not inherit a completion timestamp or old
                // target/joystick displacement from the preceding game.
                lastMotionCompleted=0;recallWatchUntil=0;targetTracker.reset();
                motionTrace.reset();motor.reset();gestureBackend.reset();
            }
        }else LobbyPolicy.clearFalseHud(controls);
        // An explicit, unobstructed menu can be handled before battlefield inference.
        // Preserve post-match accounting and the expanded-map close path.
        if(!gameplay && !lobby.inPlay() && (priorityMenu || LobbyPolicy.fastMenu(controls,width,displayHeight))){
            releaseStick();
            MatchPolicy.Move menu=lobby.plan(controls,now,width,displayHeight);
            if(menu!=null){actLobby(menu);return;}
            report(lobby.status());later(100);return;
        }
        TargetSafety.sanitize(controls,width);
        mapTracker.stabilize(controls,now);
        learner.structures.fuse(controls,width,now);
        int redTowers=0,redBars=0;
        for(MatchPolicy.Control c:controls){
            if(TargetSafety.mapStructure(c))redTowers++;
            if(TargetSafety.visibleHostile(c,controls,width))redBars++;
        }
        MatchPolicy.Control mapSelf=MatchPolicy.get(controls,"MAP_SELF");
        teamStatus="Rivales visibles: "+redBars+" · Torres enemigas (mapa): "+redTowers
            +" · Círculo verde: "+(mapSelf==null?"sin posición confirmada":(mapSelf.x()/10)+"%, "+(mapSelf.y()/10)+"%");
        learner.tactics.track(controls,width,now);
        OnlinePolicy.State state=targetTracker.track(controls,OnlinePolicy.State.from(controls,width),now,true,learner.dyrroth.targetLocked(now));
        OnlinePolicy.Choice visualTravel=null;
        int sceneMotion=0;
        if(gameplay){
            int good=motionTrace.verified(),still=motionTrace.stationary();
            motionTrace.observe(mapSelf,lastCapture);
            int stationaryBeforeScene=motionTrace.stationary();
            visualTravel=motionTrace.observeScene(currentScene,mapSelf,lastCapture);
            sceneMotion=visualTravel!=null?1:motionTrace.stationary()>stationaryBeforeScene?-1:0;
            if(motionTrace.verified()>good)gestureBackend.result(true);
            else if(motionTrace.stationary()>still)gestureBackend.result(false);
            if(!gestureBackend.continuous()&&held!=null){releaseStick();later(80);return;}
        }
        if(gameplay)compatibleGestures=!gestureBackend.continuous();
        long traversable=controls.stream().filter(c->c.label().startsWith("PATH/")&&c.barWidth()>=5).count();
        long corridors=controls.stream().filter(c->c.label().startsWith("PATH/")).count();
        long tiles=controls.stream().filter(c->c.label().equals("MAP_TERRAIN")).count();
        teamStatus+=" · Ciclo captura/HUD/decisión: "+captureMs+"/"+hudMs+"/"+decisionMs+" ms · Reintentos: "+captureRetries+" · Terreno: "+traversable+"/"+corridors+" corredores · mapa "+tiles+"/324 celdas · Seguimiento: "+targetTracker.status()+" · "+motionCapture.status()+" · "+motionTrace.status()+" · "+gestureBackend.status();
        learner.brain.performance.frame(controls,state);
        learner.tactics.timing.observe(controls,state,now);
        learner.dyrroth.observe(controls,state,now,lobby.dyrrothConfirmed());
        learner.towers.observe(controls,state,now);
        navigation.observe(controls,state,sceneMotion);
        learner.gate.observe(controls,state,now);
        learner.dodge.observe(controls,state,now);
        learner.siege.observe(controls,state,now);
        hudActions.observe(controls,state,now);
        teamStatus+=" · "+HudControls.status(controls)+" · "+hudActions.status();
        var health=MatchPolicy.get(controls,"HUD/HP_PERCENT");
        if(gameplay&&(state.player()==null||health!=null&&health.barWidth()==0)){
            releaseStick();motorReason="HUD/personaje sin confirmar";report("Esperando reaparición o HUD confirmado");later(250);return;
        }
        // Healthy startup movement is a fast path. No neural/world search is
        // required to leave a visually confirmed allied spawn on a safe corridor.
        if(gameplay&&lastMotionCompleted==0&&now>=recallWatchUntil&&state.enemy()==null&&!learner.dodge.urgent()
            &&!learner.tactics.defensive(now)&&!learner.tactics.threatened(now)&&!learner.towers.dangerous()){
            var first=navigation.leaveSpawn(controls,state,learner.towers);
            if(first==null)first=navigation.localRecovery(controls,state,learner.towers);
            if(first!=null&&learner.gate.permit(first,controls,state,now,learner.dyrroth.active(),false)){
                act(first,controls,now);return;
            }
        }
        teamStatus+=" · "+learner.siege.encounterStatus(now);
        upgrades.observe(controls,state,now);
        enemies=0;
        for(MatchPolicy.Control c:controls)if(c.label().matches("ENEMY|ENEMY HERO")&&TargetSafety.visibleHostile(c,controls,width))enemies++;
        if(MatchPolicy.inMatch(state.stage()) && now<missionUntil)controls.add(new MatchPolicy.Control("MISSION/"+mission,0,0));
        if(state.stage()>=0 && !MatchPolicy.inMatch(state.stage()))missionUntil=0;
        learner.brain.memory.frame(state,controls);
        learner.brain.world.frame(controls,state,now);
        explorer.observe(controls,state,now);
        strategy.boundary(controls,state,now);
        if(state.stage()>=0 && !MatchPolicy.inMatch(state.stage()))learner.discovery.reset();
        learner.discovery.observe(controls,state,now);
        learner.result(controls,state,now);
        learner.observe(state,now,visualTravel);
        if(!gameplay){
            var closeMap=hudActions.map(controls,state,now,false);
            if(closeMap!=null){act(closeMap,controls,now);return;}
            releaseStick();
            int height=frameHeight>0?frameHeight:getResources().getDisplayMetrics().heightPixels;
            MatchPolicy.Move menu=lobby.plan(controls,now,width,height);
            if(menu!=null){actLobby(menu);return;}
            motorReason=lobby.lockPending()?"Fase VERIFICANDO":
                lobby.dyrrothConfirmed()&&MatchPolicy.get(controls,"DESBLOQUEAR","UNLOCK")!=null?"Fase FIJADO":"Fuera de partida · "+lobby.status();
            report(lobby.status()+" · HUD "+(state.player()==null?"sin héroe":"héroe detectado")+" · minimapa "+(state.map()==null?"sin posición":"visible"));later(120);return;
        }
        if(now<recallWatchUntil&&state.enemy()==null&&!learner.tactics.threatened(now)
                &&!learner.dodge.urgent()&&!learner.towers.dangerous()&&(health==null||health.barWidth()<60)){
            report("Retorno en curso · observando pantalla");later(300);return;
        }
        recallWatchUntil=0;
        // Emergency decisions precede combo planning; no curiosity or upgrades can override a dodge.
        var evasion=learner.dodge.choose(controls,state,now,learner.dyrroth,learner.towers);
        if(evasion!=null&&now-lastCapture<650&&learner.gate.permit(evasion,controls,state,now,learner.dyrroth.active(),evasion.arm().equals("skill2dodge"))){act(evasion,controls,now);return;}
        if(learner.dodge.urgent()){
            var escape=learner.towers.guard(null,controls,state,now);
            if(escape!=null&&escape.arm().equals("tower/retreat")&&learner.gate.permit(escape,controls,state,now,learner.dyrroth.active(),false)){act(escape,controls,now);return;}
            releaseStick();later(90);return;
        }
        var towerExit=learner.towers.guard(null,controls,state,now);
        if(towerExit!=null&&towerExit.arm().equals("tower/retreat")
                &&learner.gate.permit(towerExit,controls,state,now,learner.dyrroth.active(),false)){
            act(towerExit,controls,now);return;
        }
        var recovery=hudActions.recover(controls,state,now,learner.tactics.threatened(now),learner.towers.dangerous(),learner.tactics.retreat(now));
        if(recovery!=null&&now-lastCapture<650&&learner.gate.permit(recovery,controls,state,now,learner.dyrroth.active(),false)){
            act(recovery,controls,now);return;
        }
        // This branch owns the whole decision, including a safe wait. Searching,
        // upgrades, pursuit and ordinary attack fallbacks cannot override it.
        if(learner.tactics.defensive(now)){
            var exit=navigation.withdraw(controls,state,learner.towers);
            if(exit!=null){
                var step=exit.move();
                if(learner.tactics.retreat(now)&&state.enemy()!=null&&state.distance()<.15
                        &&learner.gate.targetConfirmed(state,now)&&now-lastCapture<650
                        &&learner.towers.safeDirection(step.dx(),step.dy(),true)
                        &&controls.stream().anyMatch(p->p.label().startsWith("PATH/")&&p.barWidth()>=10
                            &&p.x()*step.dx()+p.y()*step.dy()>970)){
                    var dash=learner.dyrroth.mobility(state,now,step.dx(),step.dy(),"skill2escape","Dyrroth · escape por ruta segura");
                    if(dash!=null&&learner.gate.permit(dash,controls,state,now,true,true)){
                        act(dash,controls,now);return;
                    }
                }
                if(learner.gate.permit(exit,controls,state,now,learner.dyrroth.active(),false)){
                    act(exit,controls,now);return;
                }
            }
            releaseStick();report("Retirada · esperando recuperación o salida segura");later(120);return;
        }
        var mapInspect=hudActions.map(controls,state,now,!motor.moving()&&!learner.tactics.threatened(now)&&!learner.towers.dangerous());
        if(mapInspect!=null&&now-lastCapture<650){act(mapInspect,controls,now);return;}
        // Execute a ready first hit before model search consumes the frame budget.
        if(!learner.dyrroth.active()&&!learner.towers.dangerous()&&!learner.dyrroth.casting(now)&&!learner.dyrroth.waiting(now)){
            var opening=learner.tactics.openingAttack(controls,state,now);
            if(opening!=null&&learner.gate.permit(opening,controls,state,now,learner.dyrroth.active(),false)){
                act(opening,controls,now);return;
            }
        }
        MatchPolicy.Move baseline=policy.decide(controls,now);
        if(baseline==null&&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)){
            var departure=navigation.leaveSpawn(controls,state,learner.towers);
            if(departure!=null&&learner.gate.permit(departure,controls,state,now,learner.dyrroth.active(),false)){
                act(departure,controls,now);return;
            }
        }
        // The Dyrroth planner already evaluates predictive combat candidates. Avoid a duplicate search.
        OnlinePolicy.Choice micro=state.enemy()==null&&baseline==null&&!learner.tactics.retreat(now)?null:
            learner.dyrroth.active()&&state.enemy()!=null&&!learner.tactics.retreat(now)?
            learner.tactics.engage(null,controls,state,now):learner.choose(baseline,controls,state,now);
        OnlinePolicy.Choice macro=strategy.choose(micro,controls,state,now);
        OnlinePolicy.Choice choice=balance.choose(micro,macro,controls,state,learner.tactics,explorer,now);
        // A confirmed visible rival has priority over lane search: close distance or basic attack now.
        if(state.enemy()!=null&&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)
                &&!learner.towers.dangerous()&&!learner.dodge.urgent()){
            var contact=learner.tactics.engage(choice,controls,state,now);
            if(contact!=null)choice=contact;
        }
        if(!learner.dyrroth.active()&&choice!=null && !choice.arm().equals("fixed") && !choice.arm().startsWith("macro/")
                && state.enemy()!=null && state.distance()>=0 && state.distance()<.12 && !learner.tactics.threatened(now) && !learner.tactics.retreat(now)){
            OnlinePolicy.Choice trial=learner.discovery.probe(controls,state,now);
            if(trial!=null&&learner.tactics.timing.canProbe(trial.move().control(),now)&&(!TargetSafety.offensive(choice)||!learner.tactics.timing.urgent(now)))choice=trial;
        }
        if(learner.dyrroth.active()){
            if(learner.dyrroth.casting(now)){releaseStick();report(learner.dyrroth.status()+" · ejecutando definitiva");later(260);return;}
            choice=learner.dyrroth.choose(choice,controls,state,now,learner.tactics,learner.combat,learner.brain,learner.experts);
            if(choice==null&&learner.dyrroth.waiting(now)&&!learner.tactics.retreat(now)){
                // A pending skill must not stop pursuit when the opponent leaves melee range.
                if(state.enemy()!=null&&state.distance()>.15)choice=learner.tactics.engage(null,controls,state,now);
                else if(state.enemy()!=null){
                    var hold=continueMovement(controls,state,now);
                    if(hold!=null){act(hold,controls,now);return;}
                    choice=learner.dyrroth.verificationMovement(controls,state,now);
                    if(choice==null){releaseStick();report("Dyrroth · verificando efecto");later(90);return;}
                }
            }
        }
        // Once the rival is in sight, ordinary travel yields to closing distance or a ready basic.
        if(state.enemy()!=null&&choice!=null&&!TargetSafety.offensive(choice)
                &&!(learner.dyrroth.active()&&choice.move().name().startsWith("Dyrroth ·"))
                &&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)
                &&choice.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK")
                &&!choice.arm().equals("tower/retreat")&&!choice.arm().equals("moveBack")){
            var contact=learner.tactics.engage(null,controls,state,now);
            if(contact!=null)choice=contact;
        }
        if(TargetSafety.skill(choice)&&!learner.gate.permit(choice,controls,state,now,learner.dyrroth.active(),choice.arm().equals("skill2escape")&&learner.tactics.retreat(now)))choice=null;
        if(choice==null&&state.enemy()!=null&&!learner.tactics.retreat(now))choice=learner.tactics.engage(null,controls,state,now);
        if(state.enemy()==null&&!learner.tactics.retreat(now)){
            var farm=learner.tactics.timing.ready("attack",now)?learner.siege.farm(controls,state,learner.towers,now):null;
            // Do not let routine farming permanently suppress reconnaissance.
            // Retreat, dangerous towers, and confirmed defensive/offensive structures retain priority.
            boolean searchDue=learner.siege.urgentSearch(now)&&!learner.towers.dangerous()
                &&!learner.tactics.threatened(now)&&state.structure()==null
                &&(choice==null||!choice.arm().equals("fixed"));
            if(SiegePlanner.supersedes(choice)||searchDue){
                var route=learner.siege.plan(controls,state,learner.towers,now);
                // A recent opponent on the map has priority over repeatedly farming,
                // and a sighting refreshes before any ordinary lane objective.
                if(route!=null&&learner.siege.searchingRival())choice=route;
                else if(farm!=null&&!searchDue)choice=farm;
                else if(route!=null)choice=route;
                else if(searchDue){
                    var scout=explorer.plan(controls,state,now);
                    if(scout!=null)choice=scout;
                }
            }else if(farm!=null&&choice==null)choice=farm;
        }
        if(TargetSafety.offensive(choice)&&!TargetSafety.mayAttack(controls,state)){
            choice=state.enemy()==null?learner.siege.plan(controls,state,learner.towers,now):null;
            if(choice==null)choice=explorer.plan(controls,state,now);
        }
        choice=learner.towers.guard(choice,controls,state,now);
        var upgrade=upgrades.choose(controls,state,now,learner.tactics.retreat(now)||learner.tactics.threatened(now)||learner.towers.dangerous()||learner.dodge.urgent()||state.enemy()!=null&&state.distance()<.12,learner.dyrroth.active());
        if(upgrade!=null)choice=upgrade;
        choice=navigation.steer(choice,controls,state,learner.towers);
        // Recheck final steering: an obstacle detour must not send us into tower range.
        choice=learner.towers.guard(choice,controls,state,now);
        if(choice!=null&&!learner.gate.permit(choice,controls,state,now,learner.dyrroth.active(),choice.arm().equals("skill2escape")&&learner.tactics.retreat(now))){
            choice=state.enemy()==null?learner.siege.plan(controls,state,learner.towers,now):learner.tactics.engage(null,controls,state,now);
            if(choice==null&&state.enemy()==null)choice=explorer.plan(controls,state,now);
            choice=navigation.steer(choice,controls,state,learner.towers);
            choice=learner.towers.guard(choice,controls,state,now);
            if(choice!=null&&!learner.gate.permit(choice,controls,state,now,learner.dyrroth.active(),false))choice=null;
        }
        var travel=learner.gate.travel(choice,controls,state,now,learner.dyrroth,learner.towers,learner.dodge.urgent()||learner.tactics.threatened(now));
        if(travel!=null&&now-lastCapture<650&&learner.gate.permit(travel,controls,state,now,learner.dyrroth.active(),true)){act(travel,controls,now);return;}
        // A late OCR/model result must not dispatch an offensive touch against a stale frame.
        if(choice!=null&&TargetSafety.offensive(choice)&&now-lastCapture>=650){requestFreshFrame(SystemClock.uptimeMillis());return;}
        if(choice==null&&state.enemy()==null&&!learner.tactics.retreat(now)){
            // First try the independent scout if the main route was rejected by terrain.
            choice=explorer.plan(controls,state,now);
            if(choice==null)choice=learner.siege.plan(controls,state,learner.towers,now);
            choice=navigation.steer(choice,controls,state,learner.towers);
            choice=learner.towers.guard(choice,controls,state,now);
            if(choice!=null&&(TargetSafety.offensive(choice)||!learner.gate.permit(choice,controls,state,now,learner.dyrroth.active(),false)))choice=null;
        }
        if(choice!=null){act(choice,controls,now);return;}
        var continuation=continueMovement(controls,state,now);
        if(continuation!=null){act(continuation,controls,now);return;}
        if(MotorIntent.freshForMovement(SystemClock.uptimeMillis()-lastCapture)&&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)&&!learner.dodge.urgent()){
            var local=navigation.localRecovery(controls,state,learner.towers);
            if(local!=null&&learner.gate.permit(local,controls,state,now,learner.dyrroth.active(),false)){act(local,controls,now);return;}
        }
        String detected=MatchPolicy.inMatch(state.stage())?"MLBB activo":"Esperando controles";
        detected+=" · joystick "+(MatchPolicy.get(controls,"JOYSTICK")==null?"no":"sí");
        detected+=" · ataque "+(MatchPolicy.get(controls,"ATTACK")==null?"no":"sí");
        detected+=" · héroe enemigo "+(state.enemy()==null?"no":"sí")+" · minimapa "+(MatchPolicy.get(controls,"MAP_SELF")==null?"sin posición":"localizado");
        motorReason="Sin orden válida · HUD "+(MatchPolicy.get(controls,"JOYSTICK")==null?"sin stick":"stick");
        report(detected+" · terreno "+traversable+"/"+corridors+" · "+controls.size()+" señales · "+learner.dyrroth.status());
        releaseStick();later(state.enemy()!=null||learner.dodge.urgent()?100:250);
    }
    @android.annotation.TargetApi(30)
    private void frame(List<MatchPolicy.Control> controls){
        final int session=generation;
        long now=SystemClock.uptimeMillis();
        long delay=350-(now-lastScreenshotRequest);
        if(delay>0){later(delay);return;}
        lastScreenshotRequest=now;
        final long requestedAt=now;
        final long operation=watch("captura",1800);
        try{takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
            public void onFailure(int code){
                if(!done(operation,session))return;
                long retryAt=SystemClock.uptimeMillis();captureRetries++;
                // A transient capture throttle is not a reason to lift a valid joystick.
                if(code==ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT&&held!=null&&MotorIntent.renewalBudget(retryAt,lastMotionCompleted)>0){
                    report("Captura limitada · manteniendo dirección");later(200);return;
                }
                releaseStick();motorReason="Error de captura Android "+code;learner.brain.memory.add(SessionMemory.Kind.ERROR,"capture",code);report("Captura no disponible; gesto detenido");later(350);
            }
            public void onSuccess(ScreenshotResult result){
                Bitmap copy;
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    if(!done(operation,session))return;
                    if(!focused()){awaitClientFocus();return;}
                    long captured=result.getTimestamp(), now=SystemClock.uptimeMillis();
                    lastCapture=MotorIntent.captureTime(captured,requestedAt,now);
                    captureMs=now-requestedAt;
                    if(!MotorIntent.freshForMovement(now-lastCapture)){requestFreshFrame(now);return;}
                    Bitmap raw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(raw==null){releaseStick();later(500);return;}
                    try{copy=raw.copy(Bitmap.Config.ARGB_8888,false);}finally{raw.recycle();}
                }catch(RuntimeException|OutOfMemoryError error){captureRetries++;releaseStick();report("Recuperando captura: "+error.getClass().getSimpleName());later(200);return;}
                if(copy==null){releaseStick();later(120);return;}
                processFrame(copy,controls,session);
            }
        });}catch(RuntimeException err){if(done(operation,session)){releaseStick();later(200);}}
    }
    /** Capture while a movement-only gesture is executing. This is intentionally
     * not a second action loop: Android cancels touches on overlapping dispatches. */
    @android.annotation.TargetApi(30)
    private void prefetchMotion(long gestureId,int session,int duration,long started){
        long delay=MotionCapture.requestDelay(duration,started,lastScreenshotRequest);
        if(delay<0)return;
        ui.postDelayed(()->{
            if(session!=generation||!operations.current(gestureId)||!focused()||prefetchPending)return;
            long requested=SystemClock.uptimeMillis();
            if(requested-lastScreenshotRequest<350)return;
            lastScreenshotRequest=requested;
            long ticket=prefetchOps.begin();prefetchPending=true;motionCapture.requested();
            ui.postDelayed(()->{
                if(session==generation&&prefetchOps.finish(ticket)){
                    prefetchPending=false;motionCapture.failed();
                }
            },600);
            try{takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
                @Override public void onFailure(int code){
                    if(session==generation&&prefetchOps.finish(ticket)){prefetchPending=false;motionCapture.failed();}
                }
                @Override public void onSuccess(ScreenshotResult result){
                    try(HardwareBuffer buffer=result.getHardwareBuffer()){
                        if(session!=generation||!prefetchOps.finish(ticket))return;
                        prefetchPending=false;
                        long captured=MotorIntent.captureTime(result.getTimestamp(),requested,SystemClock.uptimeMillis());
                        if(!focused()||!MotionCapture.usable(captured,SystemClock.uptimeMillis())){motionCapture.failed();return;}
                        Bitmap raw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if(raw==null){motionCapture.failed();return;}
                        Bitmap image;
                        try{image=raw.copy(Bitmap.Config.ARGB_8888,false);}finally{raw.recycle();}
                        if(image==null){motionCapture.failed();return;}
                        if(prefetched!=null)prefetched.recycle();
                        prefetched=image;prefetchedAt=captured;prefetchedRequested=requested;
                    }catch(RuntimeException|OutOfMemoryError error){
                        if(session==generation){prefetchPending=false;motionCapture.failed();}
                    }
                }
            });}catch(RuntimeException error){
                if(prefetchOps.finish(ticket)){prefetchPending=false;motionCapture.failed();}
            }
        },delay);
    }
    private void processFrame(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        if(session!=generation){copy.recycle();return;}
        if(!focused()){copy.recycle();awaitClientFocus();return;}
        if(!hudInFlight.compareAndSet(false,true)){copy.recycle();later(80);return;}
        final int width=copy.getWidth(),height=copy.getHeight();
        Point physical=displaySize();
        if(!TouchGeometry.compatible(width,height,physical.x,physical.y)){copy.recycle();hudInFlight.set(false);later(160);return;}
        for(int i=0;i<controls.size();i++){
            var c=controls.get(i);
            controls.set(i,new MatchPolicy.Control(c.label(),Math.round(TouchGeometry.map(c.x(),physical.x,width)),Math.round(TouchGeometry.map(c.y(),physical.y,height)),c.barWidth()));
        }
        final long started=SystemClock.uptimeMillis(),operation=watch("HUD",1500);
        final MiniMapVision.HudReader reader=mapReader;
        final boolean startup=lastMotionCompleted==0||!lobby.inPlay();
        hudWorker.execute(()->{
            boolean ok=true;
            MotionTrace.Scene scene=null;
            try{scene=HudVision.add(copy,controls,reader,startup);}catch(RuntimeException|OutOfMemoryError e){ok=false;}finally{hudInFlight.set(false);}
            final boolean good=ok;
            final MotionTrace.Scene measured=scene;
            ui.post(()->{
                if(!done(operation,session)){copy.recycle();return;}
                if(!good){copy.recycle();releaseStick();motorReason="Error de procesamiento HUD";report("Recuperando visión");later(120);return;}
                currentScene=measured;frameWidth=width;frameHeight=height;hudMs=SystemClock.uptimeMillis()-started;
                handleFrame(copy,controls,session);
            });
        });
    }
    private void handleFrame(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        if(session!=generation){copy.recycle();return;}
        if(!focused()){copy.recycle();awaitClientFocus();return;}
        // During a continued stroke the knob may be displaced or invisible.
        // Preserve its original confirmed centre only with fresh match evidence.
        if(MatchPolicy.get(controls,"HUD/FIXED_PROFILE")==null)
            if(held!=null){Point size=displaySize();MotorIntent.stabilizeAnchor(controls,true,lobby.inPlay(),Math.round(TouchGeometry.map(originX,size.x,frameWidth)),Math.round(TouchGeometry.map(originY,size.y,frameHeight)),frameWidth,frameHeight);}
        if(MatchPolicy.get(controls,"HUD/FIXED_PROFILE")==null&&SystemClock.uptimeMillis()-textAt<650){
            for(ScreenSemantics.Line line:textLines){
                String label=MatchPolicy.normalize(line.text());
                if((label.matches("VICTORIA|VICTORY|DERROTA|DEFEAT")&&line.top()>frameHeight*.07&&line.bottom()<frameHeight*.55)||
                    label.matches(".*(CLIC|CLICK|TAP|TOCA|TOQUE|PULSA|PULSE|TOUCH|PRESS|PRESIONA|PRESIONE).*(CONTINUAR|CONTINUE|PROSEGUIR).*")){
                    controls.add(new MatchPolicy.Control(label,(line.left()+line.right())/2,(line.top()+line.bottom())/2));
                }
            }
        }
        // Resolve verified panels and calibrated menu phases before generic OCR.
        if(LobbyPolicy.dismissControl(controls,frameWidth,frameHeight)!=null){
            copy.recycle();decide(controls);return;
        }
        if(MatchPolicy.get(controls,"HUD/DRAFT_SCREEN")!=null){
            if(!LobbyPolicy.draftNeedsText(controls,frameWidth,frameHeight)){copy.recycle();decide(controls);return;}
            readDraftText(copy,controls,session);return;
        }
        if(MatchPolicy.get(controls,"HUD/ROOM_SCREEN")!=null){
            if(lobby.needsRoomHeader(controls,frameWidth,frameHeight)){
                if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                readRoomHeader(copy,controls,session);return;
            }
            copy.recycle();decide(controls);return;
        }
        if(lobby.needsHomeLabel(controls)){
            if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            readButton(copy,controls,session,MatchPolicy.get(controls,"HUD/HOME_GOLD"));return;
        }
        if(!LobbyPolicy.visiblePhase(controls).isEmpty()||lobby.fixedModeReady(controls,frameWidth,frameHeight)){
            copy.recycle();decide(controls);return;
        }
        boolean cachedNotice=SystemClock.uptimeMillis()-textAt<1500 && textLines.stream().anyMatch(line->
                LobbyPolicy.noticeTitle(MatchPolicy.normalize(line.text())) || MatchPolicy.normalize(line.text()).matches("CERRAR (ANUNCIO|MENSAJE|AVISO)|CLOSE (AD|ANNOUNCEMENT)|DISMISS MESSAGE"));
        boolean possibleNotice=LobbyPolicy.needsNoticeOcr(controls,cachedNotice&&MatchPolicy.get(controls,"HUD/FIXED_PROFILE")==null);
        if(!possibleNotice && lobby.useBattleVision(controls)){
            processVision(copy,controls,session);return;
        }
        readLobby(copy,controls,session);
    }
    private void readLobby(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        final long operation=watch("OCR menú",2500);
        ocr.process(InputImage.fromBitmap(copy,0)).addOnCompleteListener(task->{
            if(!done(operation,session)){copy.recycle();return;}
            if(task.isSuccessful()){
                controls.removeIf(c->c.label().matches("VICTORIA|VICTORY|DERROTA|DEFEAT")||c.label().matches(".*(CLIC|CLICK|TAP|TOCA|TOQUE|PULSA|PULSE|TOUCH|PRESS|PRESIONA|PRESIONE).*(CONTINUAR|CONTINUE|PROSEGUIR).*"));
                screenText=task.getResult().getText();
                for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                    Rect r=line.getBoundingBox();if(r!=null)controls.add(new MatchPolicy.Control(
                        MatchPolicy.normalize(line.getText()),r.centerX(),r.centerY()));
                }
            }
            int w=copy.getWidth(),h=copy.getHeight();
            if(LobbyPolicy.dismissControl(controls,w,h)!=null){copy.recycle();decide(controls);return;}
            MatchPolicy.Control hero=null,gold=null,blue=null;
            for(MatchPolicy.Control c:controls){
                if(c.label().equals("DYRROTH")&&c.x()>w*.73&&c.y()>h*.10&&c.y()<h*.85)hero=c;
                if(c.label().equals("HUD/LOBBY_GOLD")&&(gold==null||c.barWidth()>gold.barWidth()))gold=c;
                if(c.label().equals("HUD/LOBBY_BLUE")&&(blue==null||c.barWidth()>blue.barWidth()))blue=c;
            }
            if(hero!=null){
                int dw=Math.min(768,w),dh=Math.round(dw*h/(float)w);
                Bitmap small=Bitmap.createScaledBitmap(copy,dw,dh,true);int[] pix=new int[dw*dh];
                small.getPixels(pix,0,dw,0,0,dw,dh);
                var portrait=LobbyVision.portrait(pix,dw,dh,w,h,hero);
                if(portrait.label().startsWith("HUD/"))controls.add(portrait);
                if(small!=copy)small.recycle();
            }
            long entryNow=SystemClock.uptimeMillis();
            if(lobby.priorityMenu(controls,entryNow,w,h)){
                copy.recycle();decide(controls);return;
            }
            if(lobby.needsRoomHeader(controls,w,h)){
                readRoomHeader(copy,controls,session);return;
            }
            if(lobby.refineEntry(controls,entryNow,w,h)){
                readEntryDialog(copy,controls,session);return;
            }
            if(lobby.fastMenu(controls,w,h) && !lobby.inPlay()){
                copy.recycle();decide(controls);return;
            }
            if(MatchPolicy.get(controls,"HUD/MODE_SELECTOR")!=null){
                // Full-screen OCR often misses the blue card or reads its accented letters incorrectly.
                readModeCard(copy,controls,session,0);return;
            }
            if(gold==null&&blue!=null)gold=blue;
            if(gold==null){copy.recycle();decide(controls);return;}
            readButton(copy,controls,session,gold);
        });
    }
    // A known home layout with an unfamiliar title only needs this small crop.
    private void readButton(Bitmap copy,List<MatchPolicy.Control> controls,int session,MatchPolicy.Control button){
            int w=copy.getWidth(),h=copy.getHeight();
            int radius=Math.max(12,(int)(button.barWidth()*.44)),halfH=Math.max(9,Math.round(h*.034f));
            int left=Math.max(0,button.x()-radius),right=Math.min(w,button.x()+radius);
            int top=Math.max(0,button.y()-halfH),bottom=Math.min(h,button.y()+halfH);
            Bitmap crop=Bitmap.createBitmap(copy,left,top,right-left,bottom-top);
            int cw=crop.getWidth(),ch=crop.getHeight();int[] pixels=new int[cw*ch];
            crop.getPixels(pixels,0,cw,0,0,cw,ch);
            for(int i=0;i<pixels.length;i++){
                int p=pixels[i],r=p>>16&255,g=p>>8&255,b=p&255;
                int l=(3*r+6*g+b)/10;pixels[i]=l>=145?0xffffffff:0xff000000;
            }
            Bitmap high=Bitmap.createBitmap(pixels,cw,ch,Bitmap.Config.ARGB_8888);
            Bitmap enlarged=Bitmap.createScaledBitmap(high,Math.min(1280,cw*3),ch*3,true);
            high.recycle();if(crop!=copy)crop.recycle();
            final long buttonOp=watch("OCR botón",2200);
            ocr.process(InputImage.fromBitmap(enlarged,0)).addOnCompleteListener(buttonTask->{
                enlarged.recycle();
                if(!done(buttonOp,session)){copy.recycle();return;}
                if(buttonTask.isSuccessful()){
                    for(Text.TextBlock block:buttonTask.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                        String label=MatchPolicy.normalize(line.getText()).replaceAll("^[^A-Z]+|[^A-Z]+$","");
                        if(!label.isEmpty())controls.add(new MatchPolicy.Control(label,button.x(),button.y()));
                    }
                }
                // The adjacent Mode tile has small white text; read separately when visible at the home screen.
                boolean home=controls.stream().anyMatch(c->c.label().contains("INVENTARIO")||c.label().equals("TIENDA"));
                if(home&&MatchPolicy.get(controls,"HUD/PROFILE_MODE")==null&&button.x()>w*.78&&button.y()>h*.80){
                    int cx=button.x()-button.barWidth(),cy=button.y()+Math.round(h*.035f);
                    int l=Math.max(0,cx-(int)(h*.09)),r=Math.min(w,cx+(int)(h*.09)),t=Math.max(0,cy-(int)(h*.055)),b=Math.min(h,cy+(int)(h*.055));
                    if(r>l&&b>t){
                        Bitmap modeCrop=Bitmap.createBitmap(copy,l,t,r-l,b-t);
                        Bitmap big=Bitmap.createScaledBitmap(modeCrop,modeCrop.getWidth()*3,modeCrop.getHeight()*3,true);
                        if(modeCrop!=copy)modeCrop.recycle();copy.recycle();
                        final long modeOp=watch("OCR modo",2200);
                        ocr.process(InputImage.fromBitmap(big,0)).addOnCompleteListener(modeTask->{
                            big.recycle();if(!done(modeOp,session))return;
                            if(modeTask.isSuccessful())for(Text.TextBlock block:modeTask.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                                String label=MatchPolicy.normalize(line.getText()).replaceAll("^[^A-Z]+|[^A-Z]+$","");
                                Rect bounds=line.getBoundingBox();
                                if(bounds!=null&&label.matches("MODO|MODE"))controls.add(new MatchPolicy.Control(label,l+bounds.centerX()/3,t+bounds.centerY()/3));
                            }
                            decide(controls);
                        });return;
                    }
                }
                copy.recycle();decide(controls);
            });
    }
    private void readDraftText(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        // Never mix the list of names with the title of the selected hero.
        boolean roster=MatchPolicy.get(controls,"HUD/ROSTER_PICK")!=null;
        int w=copy.getWidth(),h=copy.getHeight(),l=(int)(w*(roster?.79:.24)),r=(int)(w*(roster?.96:.42));
        int t=roster?(int)(h*.10):0,b=(int)(h*(roster?.875:.085)),scale=roster?2:3;
        Bitmap crop=Bitmap.createBitmap(copy,l,t,r-l,b-t);
        Bitmap big=Bitmap.createScaledBitmap(crop,crop.getWidth()*scale,crop.getHeight()*scale,true);
        if(crop!=copy&&crop!=big)crop.recycle();
        final long op=watch("OCR nombre de héroe",1600);
        ocr.process(InputImage.fromBitmap(big,0)).addOnCompleteListener(task->{
            big.recycle();
            if(!done(op,session)){copy.recycle();return;}
            if(task.isSuccessful())for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                for(Text.Element element:line.getElements()){
                    Rect bounds=element.getBoundingBox();if(bounds==null||!MatchPolicy.normalize(element.getText()).equals("DYRROTH"))continue;
                    MatchPolicy.Control name=new MatchPolicy.Control("DYRROTH",l+bounds.centerX()/scale,t+bounds.centerY()/scale);
                    controls.add(name);
                    if(roster){
                        int dw=Math.min(768,w),dh=Math.round(dw*h/(float)w);
                        Bitmap small=Bitmap.createScaledBitmap(copy,dw,dh,true);
                        int[] pixels=new int[dw*dh];small.getPixels(pixels,0,dw,0,0,dw,dh);
                        if(small!=copy)small.recycle();
                        MatchPolicy.Control face=LobbyVision.portrait(pixels,dw,dh,w,h,name);
                        if(face.label().equals("HUD/DYRROTH_PORTRAIT"))controls.add(face);
                    }
                }
            }
            copy.recycle();decide(controls);
        });
    }
    private void readRoomHeader(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        // The room title may be lost in a busy screenshot. Read only the
        // upper left title, keeping its real coordinates, not a guessed tap.
        int w=copy.getWidth(),h=copy.getHeight();
        int left=(int)(w*.10),right=(int)(w*.37),top=0,bottom=(int)(h*.14);
        Bitmap crop=Bitmap.createBitmap(copy,left,top,right-left,bottom-top);
        int cw=crop.getWidth(),ch=crop.getHeight(),dw=Math.min(1100,cw*3),dh=Math.max(1,Math.round(ch*(dw/(float)cw)));
        Bitmap big=Bitmap.createScaledBitmap(crop,dw,dh,true);
        if(crop!=copy&&crop!=big)crop.recycle();
        if(copy!=big)copy.recycle();
        final long op=watch("OCR título de sala",1800);
        ocr.process(InputImage.fromBitmap(big,0)).addOnCompleteListener(task->{
            big.recycle();if(!done(op,session))return;
            if(task.isSuccessful())for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                Rect r=line.getBoundingBox();if(r==null)continue;
                String label=MatchPolicy.normalize(line.getText()).replaceAll("^[^A-Z0-9]+|[^A-Z0-9]+$","");
                if(!label.isEmpty())controls.add(new MatchPolicy.Control(label,left+Math.round(r.centerX()*cw/(float)dw),top+Math.round(r.centerY()*ch/(float)dh)));
            }
            decide(controls);
        });
    }
    private void readEntryDialog(Bitmap copy,List<MatchPolicy.Control> controls,int session){
        // Preserve real OCR coordinates; never synthesize a tap at the center.
        int w=copy.getWidth(),h=copy.getHeight(),l=(int)(w*.12),r=(int)(w*.88),t=(int)(h*.20),b=(int)(h*.98);
        Bitmap crop=Bitmap.createBitmap(copy,l,t,r-l,b-t);
        int cw=crop.getWidth(),ch=crop.getHeight(),dw=Math.min(1440,cw*2),dh=Math.max(1,Math.round(ch*(dw/(float)cw)));
        Bitmap big=Bitmap.createScaledBitmap(crop,dw,dh,true);
        if(crop!=copy&&crop!=big)crop.recycle();
        if(copy!=big)copy.recycle();
        final long op=watch("OCR Entrar",1800);
        ocr.process(InputImage.fromBitmap(big,0)).addOnCompleteListener(task->{
            big.recycle();if(!done(op,session))return;
            if(task.isSuccessful())for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                Rect bounds=line.getBoundingBox();if(bounds==null)continue;
                String label=MatchPolicy.normalize(line.getText()).replaceAll("^[^A-Z]+|[^A-Z]+$","");
                if(!label.isEmpty())controls.add(new MatchPolicy.Control(label,l+Math.round(bounds.centerX()*cw/(float)dw),t+Math.round(bounds.centerY()*ch/(float)dh)));
            }
            decide(controls);
        });
    }
    private void readModeCard(Bitmap copy,List<MatchPolicy.Control> controls,int session,int index){
        if(session!=generation){copy.recycle();return;}
        if(index>=2){copy.recycle();decide(controls);return;}
        int w=copy.getWidth(),h=copy.getHeight();
        int l=(int)(w*.54),r=(int)(w*.79);
        int t=(int)(h*(index==0?.55:.905)),b=(int)(h*(index==0?.635:.99));
        Bitmap crop=Bitmap.createBitmap(copy,l,t,r-l,b-t);
        Bitmap big=Bitmap.createScaledBitmap(crop,crop.getWidth()*3,crop.getHeight()*3,true);
        if(crop!=copy&&crop!=big)crop.recycle();
        final long cardOp=watch("OCR tarjeta",2200);
        ocr.process(InputImage.fromBitmap(big,0)).addOnCompleteListener(task->{
            big.recycle();
            if(!done(cardOp,session)){copy.recycle();return;}
            if(task.isSuccessful())for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                String label=MatchPolicy.normalize(line.getText()).replaceAll("^[^A-Z]+|[^A-Z]+$","");
                Rect bounds=line.getBoundingBox();
                if(bounds!=null&&!label.isEmpty()){
                    int x=l+bounds.centerX()/3,y=t+bounds.centerY()/3;
                    // Replace nearby full-screen OCR duplicates with the localized reading.
                    controls.removeIf(c->c.label().equals(label)&&Math.hypot(c.x()-x,c.y()-y)<w*.06);
                    controls.add(new MatchPolicy.Control(label,x,y));
                }
            }
            readModeCard(copy,controls,session,index+1);
        });
    }
    private boolean clickObservedClose(AccessibilityNodeInfo node,MatchPolicy.Control target,int depth,int[] budget){
        if(node==null||depth>22||--budget[0]<0||!matches(node))return false;
        if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()){
            Rect bounds=new Rect();node.getBoundsInScreen(bounds);
            if(bounds.contains(target.x(),target.y())&&bounds.width()<frameWidth*.35&&bounds.height()<frameHeight*.45){
                for(CharSequence raw:new CharSequence[]{node.getText(),node.getContentDescription()}){
                    if(raw==null)continue;
                    String label=MatchPolicy.normalize(raw.toString());
                    if(label.matches("X|×|✕|✖|CERRAR( .*)?|CLOSE( .*)?|DESCARTAR|DISMISS( .*)?|AHORA NO|NOT NOW|OMITIR|SKIP|ATRAS|BACK|REGRESAR|VOLVER")
                        &&node.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;
                }
            }
        }
        for(int i=0;i<node.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=node.getChild(i);
            if(child!=null)try{if(clickObservedClose(child,target,depth+1,budget))return true;}finally{child.recycle();}
        }
        return false;
    }
    private void actLobby(MatchPolicy.Move move){
        if(!focused()){awaitClientFocus();return;}
        if(!TouchGeometry.freshMenu(move,SystemClock.uptimeMillis()-lastCapture)){
            lobby.discardCandidate();report("Menú · esperando captura actual");later(80);return;
        }
        final int session=generation;
        Point size=displaySize();
        int fw=frameWidth>0?frameWidth:size.x,fh=frameHeight>0?frameHeight:size.y;
        if(!TouchGeometry.compatible(fw,fh,size.x,size.y)||!TouchGeometry.lobbyAllowed(move,fw,fh,verifiedRoom)){
            motorReason="Bloqueado: gesto fuera de zona "+move.name();report(motorReason);later(180);return;
        }
        if(move.name().equals("Cerrar aviso")&&!move.control().label().equals("HUD/PROFILE_CLOSE")){
            AccessibilityNodeInfo root=getRootInActiveWindow();
            boolean clicked=false;
            try{clicked=clickObservedClose(root,move.control(),0,new int[]{350});}
            finally{if(root!=null)root.recycle();}
            if(clicked){lobby.completed(move,SystemClock.uptimeMillis());motorReason="Panel: clic de accesibilidad enviado";report(lobby.status());later(160);return;}
        }
        if(!canGesture()){motorReason="Servicio sin permiso de gestos";report(motorReason);later(1000);return;}
        float tx=TouchGeometry.map(move.control().x(),fw,size.x),ty=TouchGeometry.map(move.control().y(),fh,size.y);
        // The MLBB start button is the exact center of its calibrated gold rectangle.
        if(move.name().equals("Buscar partida")){
            tx=TouchGeometry.startX(size.x);ty=TouchGeometry.startY(size.y);
        }
        Path path=new Path();path.moveTo(tx,ty);
        if(move.name().equals(LobbyPolicy.SEARCH_ROSTER)){
            path.lineTo(tx,TouchGeometry.map(ty+move.dy()*size.y,size.y,size.y));
        }
        GestureDescription gesture=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,move.duration())).build();
        motorReason="Menú: "+move.name()+" en "+Math.round(tx)+","+Math.round(ty)+" · pantalla "+size.x+"×"+size.y;
        report(lobby.status());
        final long operation=watch("gesto menú",move.duration()+1200L);
        try{
            if(!dispatchGesture(gesture,new GestureResultCallback(){
                @Override public void onCompleted(GestureDescription g){if(done(operation,session)){gestureFailures=0;lobby.completed(move,SystemClock.uptimeMillis());later(120);}}
                @Override public void onCancelled(GestureDescription g){if(done(operation,session))failedLobbyGesture(session);}
            },ui)&&done(operation,session))failedLobbyGesture(session);
        }catch(RuntimeException err){if(done(operation,session))failedLobbyGesture(session);}
    }
    private void failedLobbyGesture(int session){
        if(session!=generation||target.isEmpty())return;
        operations.cancel();clearPrefetch();releaseStick();
        gestureFailures++;
        motorReason="Menú: gesto no completado";
        report(lobby.status()+" · reintentando control de menú");
        later(Math.min(750,120L*(1L<<Math.min(3,gestureFailures))));
    }
    private boolean retainSafe(long now){
        return learner!=null&&MotorIntent.freshForMovement(now-lastCapture)&&!learner.dodge.urgent()
            &&!learner.tactics.defensive(now)&&!learner.towers.dangerous()
            &&learner.towers.safeDirection(motor.headingX(),motor.headingY(),false);
    }
    private OnlinePolicy.Choice continueMovement(List<MatchPolicy.Control> controls,OnlinePolicy.State state,long now){
        if(!retainSafe(now)||learner.tactics.threatened(now))return null;
        var next=motor.continueChoice(controls,state,true);
        if(next==null)return null;
        next=navigation.steer(next,controls,state,learner.towers);
        next=learner.towers.guard(next,controls,state,now);
        return next!=null&&next.move().control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK")
            &&learner.gate.permit(next,controls,state,now,learner.dyrroth.active(),false)?next:null;
    }
    private GestureDescription.StrokeDescription held;
    private float originX,originY,endX,endY;
    private final MotorIntent motor=new MotorIntent();
    private final Runnable expireHeldStick=this::releaseStick;
    private boolean awaitingFreshFrame;
    private void releaseStick(){
        ui.removeCallbacks(expireHeldStick);
        awaitingFreshFrame=false;
        motor.reset();
        if(held==null){motionTrace.idle();return;}
        motionTrace.releasing();
        Path still=new Path();still.moveTo(endX,endY);
        try{var end=held.continueStroke(still,0,1,false);dispatchGesture(new GestureDescription.Builder().addStroke(end).build(),null,ui);}catch(RuntimeException ignored){}finally{held=null;motionTrace.idle();}
    }
    private void finished(OnlinePolicy.Choice choice,int session,boolean stick,boolean carried){
        if(session!=generation)return;
        var m=choice.move();long now=SystemClock.uptimeMillis();
        gestureFailures=0;try{if(m.name().equals("Regresar a base"))recallWatchUntil=now+6500;hudActions.completed(choice,now,actionFrame);actionFrame=List.of();policy.completed(m,now);navigation.completed(carried?new MatchPolicy.Move("Movimiento concurrente",new MatchPolicy.Control("JOYSTICK",Math.round(originX),Math.round(originY)),motor.headingX(),motor.headingY(),m.duration()):m);learner.completed(choice,now);targetTracker.completed(choice,now);upgrades.completed(choice,now);if(!choice.arm().equals("upgrade"))strategy.completed(choice);explorer.completed(choice);balance.completed(choice);}catch(RuntimeException err){report("Recuperando seguimiento: "+err.getClass().getSimpleName());}
        if(stick){gestureBackend.completed();motorReason="Gesto completado desde "+Math.round(originX)+","+Math.round(originY)+"; comprobando avance";}if(stick||carried)lastMotionCompleted=now;
        if(held!=null){ui.removeCallbacks(expireHeldStick);ui.postDelayed(expireHeldStick,Math.max(1,MotorIntent.renewalBudget(now,lastMotionCompleted)));}
        boolean reactive=choice.arm().startsWith("dodge/")||choice.arm().equals("skill2dodge")||choice.arm().equals("tower/retreat")||choice.before().enemy()!=null;
        later(m.name().equals("Regresar a base")?650:prefetched!=null||prefetchPending?0:reactive?40:Math.max(0,(stick?340:380)-(now-lastCapture)));
    }
    private void failedGesture(int session){
        if(session==generation){operations.cancel();clearPrefetch();releaseStick();motionTrace.failed();gestureBackend.failure();compatibleGestures=true;motorReason="Gesto rechazado/cancelado";gestureFailures++;if(learner!=null){learner.brain.memory.add(SessionMemory.Kind.ERROR,"gesture",gestureFailures);learner.brain.performance.failed();}report("Android rechazó gesto; reobservando"+(compatibleGestures?" · modo compatible":""));later(Math.min(750,120L*(1L<<Math.min(3,gestureFailures))));}
    }
    private void requestFreshFrame(long now){
        captureRetries++;clearPrefetch();visionRecoveryUntil=now+1700;
        if(held!=null&&MotorIntent.renewalBudget(now,lastMotionCompleted)<=0)releaseStick();
        motorReason="Captura antigua "+(now-lastCapture)+" ms";
        report("Reobservando HUD sin inferencia opcional · "+motorReason);
        later(Math.max(40,350-(now-lastScreenshotRequest)));
    }
    private void act(OnlinePolicy.Choice choice,List<MatchPolicy.Control> controls,long now){now=SystemClock.uptimeMillis();if(Build.VERSION.SDK_INT>=30&&(!MotorIntent.freshForMovement(now-lastCapture)||(TargetSafety.offensive(choice)||choice.arm().startsWith("hud/"))&&!MotorIntent.freshForAttack(now-lastCapture))){requestFreshFrame(now);return;}if(learner!=null&&MatchPolicy.inMatch(choice.before().stage()))learner.brain.performance.latency(SystemClock.uptimeMillis()-lastCapture);try{actionFrame=choice.arm().startsWith("hud/")?List.copyOf(controls):List.of();sendAction(choice,controls,now);}catch(RuntimeException e){failedGesture(generation);}}
    private void sendAction(OnlinePolicy.Choice choice,List<MatchPolicy.Control> controls,long now){
        ui.removeCallbacks(expireHeldStick);
        awaitingFreshFrame=false;
        MatchPolicy.Move m=choice.move();
        if(target.isEmpty())return;
        if(!focused()){awaitClientFocus();return;}
        if(!canGesture()){motorReason="Servicio sin permiso de gestos";report(motorReason);later(1000);return;}
        final int session=generation;
        Point size=displaySize();
        int sw=size.x,sh=size.y,fw=frameWidth>0?frameWidth:sw,fh=frameHeight>0?frameHeight:sh;
        if(!TouchGeometry.compatible(fw,fh,sw,sh)){releaseStick();motorReason="Bloqueado: orientación de pantalla cambió";report(motorReason);later(150);return;}
        float x=TouchGeometry.map(m.control().x(),fw,sw),y=TouchGeometry.map(m.control().y(),fh,sh);
        boolean stick=m.control().label().matches("JOYSTICK|MOVIMIENTO|MOVEMENT JOYSTICK");
        float radius=Math.min(sw,sh)*(stick?.155f:m.name().startsWith("Dyrroth")?.12f:.07f);
        GestureDescription.Builder builder=new GestureDescription.Builder();
        Path path=new Path();
        final boolean wasHeld=held!=null;
        final float priorX=motor.headingX(),priorY=motor.headingY();
        final boolean carry=!stick&&motor.keepFor(choice,controls,retainSafe(now));
        OnlinePolicy.Choice actual=choice;
        GestureDescription.StrokeDescription stagedStart=null;
        int ramp=0;
        if(stick){
            if(held==null){originX=x;originY=y;endX=x;endY=y;if(!compatibleGestures)motor.reset();}
            boolean reactive=choice.arm().startsWith("dodge/")||choice.arm().equals("tower/retreat")||choice.arm().equals("moveBack");
            boolean detour=m.name().equals("Rodear obstáculo")||choice.arm().equals("nav/recover")||choice.arm().equals("tower/flank");
            boolean clearTravel=choice.before().player()!=null&&choice.before().enemy()==null&&!learner.dodge.urgent()&&!learner.tactics.retreat(now)&&!learner.tactics.threatened(now)&&!learner.towers.nearPerimeter()&&learner.towers.safeDirection(m.dx(),m.dy(),false);
            MotorIntent.Command command=reactive?motor.reactive(m.dx(),m.dy(),m.duration()):choice.before().enemy()!=null&&!detour?motor.pursuit(m.dx(),m.dy(),m.duration()):motor.travel(m.dx(),m.dy(),m.duration(),controls,clearTravel,detour);
            // Smoothing may produce a vector different from the one approved by the tower guard.
            if(!learner.towers.safeDirection(command.x(),command.y(),false)){
                command=motor.command(m.dx(),m.dy(),m.duration(),true);
                if(!learner.towers.safeDirection(command.x(),command.y(),false)){releaseStick();later(40);return;}
            }
            int feedback=gestureBackend.duration(command.durationMs(),clearTravel,reactive,choice.before().enemy()!=null);
            if(m.name().equals("Sondear HUD sin mapa"))feedback=Math.min(420,feedback);
            command=new MotorIntent.Command(command.x(),command.y(),feedback);
            actual=new OnlinePolicy.Choice(new MatchPolicy.Move(m.name(),m.control(),command.x(),command.y(),command.durationMs()),choice.arm(),choice.before());
            radius=gestureBackend.radius(radius);
            float previousX=endX,previousY=endY;
            path.moveTo(endX,endY);
            endX=Math.max(1,Math.min(sw-2,originX+command.x()*radius));endY=Math.max(1,Math.min(sh-2,originY+command.y()*radius));
            path.lineTo(endX,endY);
            // One dispatch per interval: slide rapidly to the chosen analog
            // offset then remain there. First verify a finite stroke; only
            // promote to cross-gesture continuation once movement is observed.
            if(!gestureBackend.continuous()&&held==null&&gestureBackend.stagedProbe()&&clearTravel&&!reactive&&command.durationMs()>=450){
                ramp=gestureBackend.rampDuration(command.durationMs());
                stagedStart=new GestureDescription.StrokeDescription(path,0,ramp,true);
                held=stagedStart;builder.addStroke(stagedStart);
            }else if(!gestureBackend.continuous()){
                if(!gestureBackend.directSwipe())for(float[] point:MotorIntent.holdTail(endX,endY,endX-previousX,endY-previousY,command.durationMs(),gestureBackend.tailAmplitude()))
                    path.lineTo(Math.max(1,Math.min(sw-2,point[0])),Math.max(1,Math.min(sh-2,point[1])));
                held=null;builder.addStroke(new GestureDescription.StrokeDescription(path,0,command.durationMs(),false));
            }else if(held!=null&&Math.hypot(endX-previousX,endY-previousY)<2){
                endX=previousX;endY=previousY;
                Path steady=new Path();steady.moveTo(endX,endY);
                held=held.continueStroke(steady,0,command.durationMs(),true);builder.addStroke(held);
            }else{
                for(float[] point:MotorIntent.holdTail(endX,endY,endX-previousX,endY-previousY,command.durationMs(),gestureBackend.tailAmplitude()))
                    path.lineTo(Math.max(1,Math.min(sw-2,point[0])),Math.max(1,Math.min(sh-2,point[1])));
                held=held==null?new GestureDescription.StrokeDescription(path,0,command.durationMs(),true):held.continueStroke(path,0,command.durationMs(),true);
                builder.addStroke(held);
            }
        }else{
            long tapStart=2;
            if(carry&&held!=null){
                // Continue the SAME joystick contact for the entire simultaneous tap.
                Path steady=new Path();steady.moveTo(endX,endY);
                held=held.continueStroke(steady,0,m.duration()+tapStart,true);
                builder.addStroke(held);
            }else if(carry&&compatibleGestures){
                // Drivers that reject continuations still get a concurrent two-finger
                // gesture. This mode is explicitly not a physically continuous pointer.
                var anchor=MatchPolicy.get(controls,"JOYSTICK","MOVIMIENTO","MOVEMENT JOYSTICK");
                originX=TouchGeometry.map(anchor.x(),fw,sw);originY=TouchGeometry.map(anchor.y(),fh,sh);
                float stickRadius=Math.min(sw,sh)*.155f;
                endX=Math.max(1,Math.min(sw-2,originX+motor.headingX()*stickRadius));
                endY=Math.max(1,Math.min(sh-2,originY+motor.headingY()*stickRadius));
                Path moving=new Path();moving.moveTo(originX,originY);moving.lineTo(endX,endY);
                tapStart=65;
                int duration=Math.max(180,m.duration()+(int)tapStart);
                for(float[] point:MotorIntent.holdTail(endX,endY,endX-originX,endY-originY,duration))
                    moving.lineTo(Math.max(1,Math.min(sw-2,point[0])),Math.max(1,Math.min(sh-2,point[1])));
                builder.addStroke(new GestureDescription.StrokeDescription(moving,0,duration,false));
            }else{
                if(held!=null){
                    Path end=new Path();end.moveTo(endX,endY);
                    builder.addStroke(held.continueStroke(end,0,1,false));held=null;
                }
                motor.reset();
            }
            path.moveTo(x,y);
            if(m.dx()!=0 || m.dy()!=0)path.lineTo(Math.max(1,Math.min(sw-2,x+m.dx()*radius)),Math.max(1,Math.min(sh-2,y+m.dy()*radius)));
            builder.addStroke(new GestureDescription.StrokeDescription(path,tapStart,m.duration()));
        }
        GestureDescription gesture=builder.build();

        final OnlinePolicy.Choice executed=actual;
        final long operation=watch("gesto",executed.move().duration()+1200L);
        if(stick)motionTrace.begin(operation,now,executed.move().duration(),wasHeld,
            Math.hypot(priorX-executed.move().dx(),priorY-executed.move().dy())>.08,
            choice.before().map(),executed.move().dx(),executed.move().dy());
        if(stick)motionTrace.trackScene(currentScene,executed);
        GestureResultCallback terminal=new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){
                if(session!=generation||!operations.current(operation))return;
                if(done(operation,session)){
                    if(stick)motionTrace.complete(operation,held!=null);
                    finished(executed,session,stick,carry);
                }
            }
            @Override public void onCancelled(GestureDescription g){if(done(operation,session))failedGesture(session);}
        };
        final GestureDescription.StrokeDescription first=stagedStart;
        final int remaining=executed.move().duration()-ramp;
        final float tx=endX,ty=endY;
        GestureResultCallback callback=first==null?terminal:new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){
                if(session!=generation||!operations.current(operation))return;
                if(!focused()){awaitClientFocus();return;}
                try{
                    Path steady=new Path();steady.moveTo(tx,ty);
                    var continuation=first.continueStroke(steady,0,remaining,false);
                    held=null;
                    motorReason="Joystick: rampa completada, contacto fijo "+remaining+" ms";
                    if(!dispatchGesture(new GestureDescription.Builder().addStroke(continuation).build(),terminal,ui)
                        &&done(operation,session))failedGesture(session);
                }catch(RuntimeException e){if(done(operation,session))failedGesture(session);}
            }
            @Override public void onCancelled(GestureDescription g){if(done(operation,session))failedGesture(session);}
        };
        boolean sent=dispatchGesture(gesture,callback,ui);
        if(sent&&stick){motionTrace.accepted(operation);motionTrace.moving(operation);motorReason="Android aceptó · origen "+Math.round(originX)+","+Math.round(originY)
                +" → "+Math.round(endX)+","+Math.round(endY)+" · "+executed.move().duration()+" ms · "+gestureBackend.mode()+(first!=null?" · rampa + contacto fijo":"");}
        if(!sent&&done(operation,session))failedGesture(session);
        else if(sent&&stick&&Build.VERSION.SDK_INT>=30)
            prefetchMotion(operation,session,executed.move().duration(),SystemClock.uptimeMillis());
        if(sent)report(m.name()+" · joystick "+(stick||carry?(compatibleGestures?"compatible":"sostenido"):"liberado")+" · "+(stick?actual.move().duration()+" ms · ":"")+"imagen "+(now-lastCapture)+" ms · "+balance.label()+" · curiosidad "+String.format(java.util.Locale.ROOT,"%.2f",explorer.reward)+" · rivales "+enemies+(SystemClock.uptimeMillis()<missionUntil?" · misión "+mission:"")+" · "+strategy.label()+" · "+learner.tactics.timing.status()+" · mejoras "+upgrades.confirmed()+" · "+learner.siege.status()+" · "+learner.siege.encounterStatus(now)+" · "+learner.dodge.status()+" · "+learner.dyrroth.status());
    }
}

