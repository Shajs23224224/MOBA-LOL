package org.aion.mobile;

import android.accessibilityservice.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.Display;
import android.view.accessibility.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.*;

public class AgentService extends AccessibilityService {
    static AgentService instance;
    static String status="Servicio en espera.";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final MatchPolicy policy=new MatchPolicy();
    private final Runnable tick=this::observe;
    private String target="";
    private int generation;
    private TextRecognizer ocr;
    private boolean entered;
    private String lastObservation="";
    private android.widget.TextView badge;
    private void report(String message){
        status=message;lastObservation=message;
        if(badge!=null)badge.setText("Detener AION · "+message);
    }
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
    @Override protected void onServiceConnected(){ instance=this; status="Accesibilidad lista."; }
    void begin(String pkg){
        stop("Abriendo cliente autorizado…");
        target=pkg; lastObservation=""; entered=false; policy.reset(); later(350);
    }
    void stop(String reason){ generation++; target="";ui.removeCallbacks(tick);
        if(badge!=null){getSystemService(android.view.WindowManager.class).removeViewImmediate(badge);badge=null;}
        status=reason+(lastObservation.isEmpty()?"":" Última observación: "+lastObservation); }
    @Override public void onInterrupt(){stop("Android interrumpió la sesión.");}
    @Override public void onDestroy(){stop("Servicio desconectado.");instance=null;if(ocr!=null)ocr.close();super.onDestroy();}
    private void later(long ms){ui.removeCallbacks(tick);ui.postDelayed(tick,ms);}
    private boolean matches(AccessibilityNodeInfo n){return n!=null && target.contentEquals(n.getPackageName()==null?"":n.getPackageName());}
    private boolean focused(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        try{return matches(root);}finally{if(root!=null)root.recycle();}
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!target.isEmpty() && entered && e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !focused())
            stop("Sesión detenida al salir del cliente.");
    }
    private void collect(AccessibilityNodeInfo n,List<MatchPolicy.Control> out,int depth,int[] budget){
        if(n==null || depth>22 || --budget[0]<0 || !matches(n))return;
        if(n.isVisibleToUser() && n.isEnabled()){
            Rect r=new Rect();n.getBoundsInScreen(r);
            if(!r.isEmpty()) for(CharSequence s:new CharSequence[]{n.getText(),n.getContentDescription()})
                if(s!=null && s.length()<70)out.add(new MatchPolicy.Control(MatchPolicy.normalize(s.toString()),r.centerX(),r.centerY()));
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
            if(!matches(root)){ if(entered)stop("El cliente perdió el foco.");else later(600); return; }
            entered=true;showBadge();
            collect(root,controls,0,new int[]{350});
        }finally{if(root!=null)root.recycle();}
        MatchPolicy.Move move=policy.decide(controls,SystemClock.uptimeMillis());
        if(move!=null){act(move);return;}
        if(Build.VERSION.SDK_INT>=30)frame(controls);
        else {status="Esperando controles accesibles. La visión requiere Android 11 o superior.";later(900);}
    }
    @android.annotation.TargetApi(30)
    private void frame(List<MatchPolicy.Control> controls){
        final int session=generation;
        takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
            public void onFailure(int code){
                if(session!=generation)return; report("Captura no disponible ("+code+")");later(1200);
            }
            public void onSuccess(ScreenshotResult result){
                Bitmap copy;
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    if(session!=generation || !focused()){if(session==generation)stop("Cliente fuera de foco.");return;}
                    Bitmap raw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(raw==null){later(900);return;}
                    try{copy=raw.copy(Bitmap.Config.ARGB_8888,false);}finally{raw.recycle();}
                }
                HudVision.add(copy,controls);
                MatchPolicy.Move visual=policy.decide(controls,SystemClock.uptimeMillis());
                if(visual!=null){copy.recycle();act(visual);return;}
                if(ocr==null)ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                ocr.process(InputImage.fromBitmap(copy,0)).addOnCompleteListener(task->{
                    copy.recycle();
                    if(session!=generation)return;
                    if(task.isSuccessful()) {
                        for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                            Rect r=line.getBoundingBox();if(r!=null)controls.add(new MatchPolicy.Control(
                                MatchPolicy.normalize(line.getText()),r.centerX(),r.centerY()));
                        }
                        MatchPolicy.Move move=policy.decide(controls,SystemClock.uptimeMillis());
                        if(move!=null){act(move);return;}
                        report("Esperando control · "+controls.size()+" señales");
                    }else status="OCR no disponible. Reintentando.";
                    later(750);
                });
            }
        });
    }
    private void act(MatchPolicy.Move m){
        if(target.isEmpty() || !focused()){stop("Cliente fuera de foco.");return;}
        final int session=generation;
        float x=m.control().x(),y=m.control().y();
        Path path=new Path();path.moveTo(x,y);
        float radius=Math.min(getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels)*.07f;
        if(m.dx()!=0 || m.dy()!=0)path.lineTo(x+m.dx()*radius,y+m.dy()*radius);
        GestureDescription gesture=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,m.duration())).build();
        report(m.name());
        boolean sent=dispatchGesture(gesture,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){
                if(session!=generation)return;
                policy.completed(m,SystemClock.uptimeMillis());
                later(m.name().equals("Regresar a base")?8500:550);
            }
            @Override public void onCancelled(GestureDescription g){if(session==generation){status="Gesto cancelado.";later(750);}}
        },ui);
        if(!sent){status="Android rechazó el gesto.";later(900);}
    }
}
