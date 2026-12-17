package org.aion.mobile;

import android.app.Activity;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

/** Local end-to-end diagnostic, measuring actual MotionEvents delivered by Android. */
public final class GestureTestActivity extends Activity {
    private Pad pad;
    private TextView result;
    private Button finite,continued;
    private boolean testing;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(20,24,20,20);
        TextView title=new TextView(this);title.setText("DIAGNÓSTICO TÁCTIL AION\nNo toques la pantalla durante la prueba. Se comprueba un contacto sostenido real en esta pantalla, no en el juego.");root.addView(title);
        finite=new Button(this);finite.setText("1 · Probar gesto sostenido 1 s");root.addView(finite);
        continued=new Button(this);continued.setText("2 · Probar continuación 500 + 500 ms");root.addView(continued);
        result=new TextView(this);result.setTextIsSelectable(true);root.addView(result);
        pad=new Pad();root.addView(pad,new LinearLayout.LayoutParams(-1,0,1));
        finite.setOnClickListener(v->run(false));continued.setOnClickListener(v->run(true));
        setContentView(root);
    }
    @Override protected void onResume(){
        super.onResume();
        if(!testing&&result.length()==0){
            result.setText(AgentService.instance==null?"AION no está conectado. Revisa Accesibilidad.":
                "Servicio conectado. Pulsa la prueba 1 y después la prueba 2.");
        }
    }
    private void run(boolean continuous){
        if(testing)return;
        if(AgentService.instance==null){result.setText("AION no está conectado a Accesibilidad.");return;}
        if(AgentService.running()){result.setText("Detén primero la sesión de juego.");return;}
        testing=true;finite.setEnabled(false);continued.setEnabled(false);pad.reset();result.setText("Enviando contacto… no toques la pantalla.");
        pad.postDelayed(()->{
            if(!hasWindowFocus()||isFinishing()||AgentService.instance==null||pad.getWidth()<100||pad.getHeight()<100){finishTest("Prueba no iniciada: foco, servicio o área insuficiente");return;}
            int[] location=new int[2];pad.getLocationOnScreen(location);
            AgentService.instance.diagnosticGesture(location[0]+pad.getWidth()*.25f,location[1]+pad.getHeight()*.5f,pad.getWidth()*.45f,continuous,
                message->pad.postDelayed(()->finishTest(message),100));
        },200);
    }
    private void finishTest(String message){
        testing=false;finite.setEnabled(true);continued.setEnabled(true);
        boolean pass=pad.down==1&&pad.up==1&&pad.cancel==0&&pad.moves>0&&pad.elapsed>=850&&pad.distance>=pad.getWidth()*.3;
        result.setText((pass?"APROBADO: contacto real sostenido":"NO APROBADO: contacto incompleto")+"\n"+message+
            "\nDOWN "+pad.down+" · MOVE "+pad.moves+" · UP "+pad.up+" · CANCEL "+pad.cancel+
            "\nDuración "+pad.elapsed+" ms · avance "+Math.round(pad.distance)+" px");
    }
    private final class Pad extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        int down,up,cancel,moves;long started,elapsed;float x,y,distance,startX,startY;
        Pad(){super(GestureTestActivity.this);setBackgroundColor(0xff172433);}
        void reset(){down=up=cancel=moves=0;started=elapsed=0;x=y=distance=0;invalidate();}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!testing)return true;
            x=e.getX();y=e.getY();
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:down++;started=e.getEventTime();startX=x;startY=y;break;
                case MotionEvent.ACTION_MOVE:moves++;break;
                case MotionEvent.ACTION_UP:up++;elapsed=e.getEventTime()-started;break;
                case MotionEvent.ACTION_CANCEL:cancel++;elapsed=e.getEventTime()-started;break;
                default:break;
            }
            distance=Math.max(distance,(float)Math.hypot(x-startX,y-startY));invalidate();return true;
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            paint.setColor(0xff80c7ef);paint.setStrokeWidth(5);c.drawLine(getWidth()*.25f,getHeight()*.5f,getWidth()*.7f,getHeight()*.5f,paint);
            paint.setColor(0xffbce8ff);c.drawCircle(getWidth()*.25f,getHeight()*.5f,14,paint);c.drawCircle(getWidth()*.7f,getHeight()*.5f,14,paint);
            if(down>0){paint.setColor(0xffffd166);c.drawCircle(x,y,25,paint);}
        }
    }
}
