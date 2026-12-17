package org.aion.mobile;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.View;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;

/** Read-only local research diagnostics; no overlay, accessibility or input injection. */
public class MainActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView status;
    private Button start, modelButton, imageButton, vectorButton;
    private Policy model;
    private float[] features=fixture();
    private String source="vector sintetico";
    private boolean busy;
    private static float[] fixture() {
        float[] x=new float[256]; for(int i=0;i<x.length;i++) x[i]=(i%17-8)/8f; return x;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        LinearLayout layout=new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(24,32,24,32);
        android.widget.ImageView logo=new android.widget.ImageView(this); logo.setImageResource(R.drawable.aion_launcher); logo.setContentDescription("AION"); logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); int size=(int)(120*getResources().getDisplayMetrics().density+.5f); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(size,size); lp.gravity=android.view.Gravity.CENTER_HORIZONTAL; layout.addView(logo,lp);
        TextView title=new TextView(this); title.setText("AION | "+BuildConfig.VERSION_NAME); title.setTextSize(26); layout.addView(title);
        TextView target=new TextView(this); target.setText("Cliente autorizado • sesión local"); layout.addView(target);
        button(layout,"SESIÓN AUTÓNOMA",v->startActivity(new Intent(this,SessionActivity.class)));
        button(layout,"ABRIR MOBILE LEGENDS",v->{if(!busy)openMobileLegends();});
        TextView warning=new TextView(this); warning.setText("En Sesión autónoma, elige un cliente propio o expresamente autorizado para iniciar el control y el aprendizaje local."); layout.addView(warning);
        ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
        TextView detail=new TextView(this); detail.setText("Visión y decisiones locales para Mobile Legends: Bang Bang\nHeap: "+manager.getMemoryClass()+" MB • CPU: "+Runtime.getRuntime().availableProcessors()+" hilos\n1738 módulos compactos especializados: 256 expertos, 320 roles con cuatro redes y 202 autoencoders.\nPPO, SAC, búsqueda PUCT de 64 iteraciones y 24 bancos de memoria; sin pesos profesionales preentrenados."); layout.addView(detail);
        modelButton=button(layout,"Importar pesos .aion",v->pick(1,"application/octet-stream"));
        vectorButton=button(layout,"Importar vector JSON (256)",v->pick(2,"application/json"));
        imageButton=button(layout,"Examinar imagen local",v->pick(3,"image/*"));
        start=button(layout,"INICIAR DIAGNOSTICO",v->runPolicy());
        button(layout,"APRENDIZAJE LOCAL",v->{if(!busy)startActivity(new Intent(this,LabActivity.class));});
        button(layout,"INTEGRACION COGNITIVA",v->{if(!busy){Intent i=new Intent(this,CognitiveActivity.class);i.putExtra("features",features.clone());float[] a=new float[4];if(model!=null){float[] y=model.infer(features);double max=Math.max(y[0],Math.max(y[1],y[2])),sum=0;for(int k=0;k<3;k++){a[k]=(float)Math.exp(y[k]-max);sum+=a[k];}for(int k=0;k<3;k++)a[k]/=sum;a[3]=y[3];}i.putExtra("actor",a);startActivity(i);}});
        status=new TextView(this); status.setTextIsSelectable(true); status.setPadding(0,24,0,0); layout.addView(status);
        status.setText("Importa un modelo .aion exportado por AION. El vector sintetico es solo para diagnostico. No hay pesos entrenados incluidos.\nUltimo resultado: "+getPreferences(MODE_PRIVATE).getString("last","ninguno"));
        scroll.addView(layout); setContentView(scroll); updateButtons();
    }
    private void openMobileLegends() {
        Intent launch=getPackageManager().getLaunchIntentForPackage("com.mobile.legends");
        if(launch==null) {
            status.setText("Mobile Legends: Bang Bang no está instalado. Instala el cliente autorizado y vuelve a intentarlo.");
            return;
        }
        try { startActivity(launch); }
        catch(android.content.ActivityNotFoundException | SecurityException e) { status.setText("No se pudo abrir Mobile Legends: "+e.getMessage()); }
    }
    private Button button(LinearLayout layout,String label,View.OnClickListener listener) {
        Button b=new Button(this); b.setText(label); b.setOnClickListener(listener); layout.addView(b); return b;
    }
    private void updateButtons() {
        start.setEnabled(!busy&&model!=null); modelButton.setEnabled(!busy); vectorButton.setEnabled(!busy); imageButton.setEnabled(!busy);
    }
    private void pick(int request,String type) {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType(type); startActivityForResult(i,request);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||busy) return;
        Uri uri=data.getData(); busy=true; updateButtons();
        worker.execute(()-> {
            try {
                if(request==1) {
                    Policy next;
                    try(InputStream input=getContentResolver().openInputStream(uri)) { if(input==null) throw new IllegalArgumentException("Archivo no disponible"); next=Policy.load(input); }
                    runOnUiThread(()->{ model=next; finishWork("Modelo cargado. Integridad SHA-256 verificada; procedencia y entrenamiento no certificados."); });
                } else if(request==2) {
                    float[] x=readVector(uri);
                    runOnUiThread(()->{ features=x; source="vector importado (compatibilidad no certificada)"; finishWork("Vector cargado. Verifica que corresponda a la representacion del checkpoint."); });
                } else if(request==3) {
                    String report=inspectImage(uri);
                    runOnUiThread(()->finishWork(report));
                } else runOnUiThread(()->finishWork("Solicitud desconocida"));
            } catch(Exception e) { runOnUiThread(()->finishWork("Error: "+e.getMessage())); }
        });
    }
    private float[] readVector(Uri uri) throws Exception {
        try(InputStream in=getContentResolver().openInputStream(uri); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            if(in==null) throw new IllegalArgumentException("Archivo no disponible");
            byte[] buf=new byte[4096]; int n;
            while((n=in.read(buf))!=-1) { if(out.size()+n>65536) throw new IllegalArgumentException("JSON demasiado grande"); out.write(buf,0,n); }
            JSONArray array=new JSONArray(out.toString("UTF-8"));
            if(array.length()!=256) throw new IllegalArgumentException("Se requieren 256 valores");
            float[] x=new float[256]; for(int j=0;j<256;j++) { x[j]=(float)array.getDouble(j); if(!Float.isFinite(x[j])||Math.abs(x[j])>100) throw new IllegalArgumentException("Valor no valido"); } return x;
        }
    }
    private String inspectImage(Uri uri) throws Exception {
        BitmapFactory.Options options=new BitmapFactory.Options(); options.inJustDecodeBounds=true;
        try(InputStream in=getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in,null,options); }
        int width=options.outWidth,height=options.outHeight;
        if(width<=0||height<=0||width>32768||height>32768) throw new IllegalArgumentException("Dimensiones invalidas");
        options.inJustDecodeBounds=false; options.inSampleSize=1;
        while(Math.max(width,height)/options.inSampleSize>512) options.inSampleSize*=2;
        Bitmap bmp;
        try(InputStream in=getContentResolver().openInputStream(uri)) { bmp=BitmapFactory.decodeStream(in,null,options); }
        if(bmp==null) throw new IllegalArgumentException("Imagen no legible");
        try {
            long r=0,g=0,b=0; int count=bmp.getWidth()*bmp.getHeight();
            for(int y=0;y<bmp.getHeight();y++) for(int x=0;x<bmp.getWidth();x++) { int p=bmp.getPixel(x,y); r+=(p>>16)&255; g+=(p>>8)&255; b+=p&255; }
            return "Imagen: "+width+" x "+height+"\nRGB promedio aproximado: "+r/count+", "+g/count+", "+b/count+"\nDiagnostico visual separado. No equivale al vector OpenCV/OCR ni cambia el vector de inferencia.";
        } finally { bmp.recycle(); }
    }
    private void runPolicy() {
        if(model==null||busy) return; busy=true; updateButtons();
        Policy current=model; float[] x=features.clone(); String origin=source;
        worker.execute(()-> {
            try {
                long startTime=System.nanoTime(); float[] y=current.infer(x); double ms=(System.nanoTime()-startTime)/1e6;
                String report=String.format(java.util.Locale.ROOT,"%s\nLogits abstractos: %.5f, %.5f, %.5f\nValor: %.5f\nPrediccion: 256 valores\nInferencia: %.2f ms\nSolo diagnostico; no acciones.",origin,y[0],y[1],y[2],y[3],ms);
                runOnUiThread(()-> { if(!isDestroyed()){getPreferences(MODE_PRIVATE).edit().putString("last",report).apply(); finishWork(report);} });
            } catch(Exception e) { runOnUiThread(()->finishWork("Error: "+e.getMessage())); }
        });
    }
    private void finishWork(String message) { if(isDestroyed()) return; busy=false; status.setText(message); updateButtons(); }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
