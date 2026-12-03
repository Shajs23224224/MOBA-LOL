package org.aion.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

public class SessionActivity extends Activity {
    private final Handler handler = new Handler();
    private TextView target, status, perception, evaluation;
    private volatile boolean importing;
    private Button start;
    private Spinner modes; private Switch repeat;
    private static final int EXPORT=91, IMPORT=92;
    private String exportPackage;
    private String pkg() { return getPreferences(MODE_PRIVATE).getString("client", ""); }
    private final Runnable refresh = new Runnable() {
        public void run() {
            target.setText("Cliente local: " + (pkg().isEmpty() ? "sin elegir" : pkg()));
            status.setText(AgentService.status);
            evaluation.setText(AgentService.running()?AgentService.performanceStatus:getSharedPreferences("online_v1_"+pkg(),MODE_PRIVATE).getString("evaluation_summary","Sin resultados guardados todavía."));
            perception.setText(AgentService.visionStatus+"\n"+AgentService.teamStatus+"\nTexto reconocido (última lectura):\n"+AgentService.screenText);
            modes.setEnabled(!AgentService.running()); repeat.setEnabled(!AgentService.running());
            start.setText(AgentService.running() ? "DETENER" : "ACTIVAR INTELIGENCIA ARTIFICIAL");
            handler.postDelayed(this, 500);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(28,36,28,24);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
        target = new TextView(this);
        box.addView(target);
        Button choose = new Button(this);
        choose.setText("Elegir cliente autorizado");
        box.addView(choose);
        choose.setOnClickListener(v -> choose());
        Button settings = new Button(this);
        box.addView(settings);
        settings.setText("Abrir accesibilidad de Android");
        settings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Button gestureTest=new Button(this);gestureTest.setText("PRUEBA REAL DE GESTOS (ANDROID)");box.addView(gestureTest);
        gestureTest.setOnClickListener(v->{
            if(AgentService.running()){AgentService.status="Detén AION antes de probar los gestos.";return;}
            startActivity(new Intent(this,GestureTestActivity.class));
        });
        TextView modeLabel=new TextView(this);modeLabel.setText("Modo de juego automático");box.addView(modeLabel);
        modes=new Spinner(this);
        LobbyPolicy.Mode[] available=LobbyPolicy.Mode.values();String[] titles=new String[available.length];
        for(int i=0;i<available.length;i++)titles[i]=available[i].title;
        var adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,titles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);modes.setAdapter(adapter);box.addView(modes);
        modes.setSelection(LobbyPolicy.Mode.read(getPreferences(MODE_PRIVATE).getString("mode","CLASSIC")).ordinal());
        modes.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View view,int pos,long id){
                getPreferences(MODE_PRIVATE).edit().putString("mode",available[pos].name()).apply();
            }
            public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        TextView hero=new TextView(this);hero.setText("Héroe preferido: Dyrroth · si no está disponible, AION esperará.");box.addView(hero);
        repeat=new Switch(this);repeat.setText("Buscar otra partida al terminar");repeat.setChecked(getPreferences(MODE_PRIVATE).getBoolean("repeat",true));box.addView(repeat);
        repeat.setOnCheckedChangeListener((v,checked)->getPreferences(MODE_PRIVATE).edit().putBoolean("repeat",checked).apply());
        start = new Button(this);
        box.addView(start);
        start.setOnClickListener(v -> {
            if(importing)return;
            if (AgentService.running()) { AgentService.instance.stop("Sesión detenida."); return; }
            if (pkg().isEmpty()) { choose(); return; }
            if (AgentService.instance == null) { AgentService.status = "Habilita AION en Accesibilidad."; return; }
            Intent game = getPackageManager().getLaunchIntentForPackage(pkg());
            if (game == null) { AgentService.status = "El cliente ya no está disponible."; return; }
            new AlertDialog.Builder(this).setTitle("Sesión autorizada")
                .setMessage("Modo seleccionado: "+available[modes.getSelectedItemPosition()].title+" · Héroe: Dyrroth.\n\nActiva AION solo en un cliente propio o en un entorno donde el operador permita explícitamente el control y aprendizaje automatizados. No lo uses en partidas públicas sin ese permiso.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Tengo autorización",(d,w)->{
                    if(AgentService.instance==null)return;
                    AgentService.instance.begin(pkg(),available[modes.getSelectedItemPosition()],repeat.isChecked());
                    try { startActivity(game); }
                    catch (RuntimeException err) { AgentService.instance.stop("Android no pudo abrir el cliente."); }
                }).show();
        });
        Button export = new Button(this);box.addView(export);export.setText("EXPORTAR EXPERIENCIAS JSONL");
        export.setOnClickListener(v->{
            if(AgentService.running()){AgentService.status="Detén la sesión antes de exportar.";return;}
            if(pkg().isEmpty()){choose();return;}exportPackage=pkg();
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE,"aion-experiences.jsonl");startActivityForResult(i,EXPORT);
        });
        Button model=new Button(this);model.setText("IMPORTAR MODELO YOLO (.ZIP)");box.addView(model);
        model.setOnClickListener(v->{
            if(importing||AgentService.running()){AgentService.status="Detén la sesión y espera la importación.";return;}
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip"),IMPORT);
        });
        status = new TextView(this);
        box.addView(status);
        TextView evaluationTitle=new TextView(this);evaluationTitle.setText("EVALUACIÓN AUTÓNOMA DEL APRENDIZAJE");evaluationTitle.setTextSize(18);box.addView(evaluationTitle);
        evaluation=new TextView(this);evaluation.setTextIsSelectable(true);box.addView(evaluation);
        perception=new TextView(this);box.addView(perception);
        TextView help = new TextView(this);
        help.setText("Elige el juego, activa el servicio AION en Accesibilidad y pulsa ACTIVAR INTELIGENCIA ARTIFICIAL. Mantén el juego en primer plano. En partida, AION usa el joystick para avanzar y busca un objetivo visible antes de atacar. Para interrumpir la sesión, toca Detener AION sobre el juego.");
        box.addView(help);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==IMPORT&&result==RESULT_OK&&data!=null&&data.getData()!=null&&!AgentService.running()&&!importing){
            importing=true;final var uri=data.getData();
            new Thread(()->{
                java.io.File tmp=new java.io.File(getFilesDir(),"aion-yolo.pending");
                try{
                    try(var input=getContentResolver().openInputStream(uri);var out=new java.io.FileOutputStream(tmp)){
                        if(input==null)throw new java.io.IOException("Archivo no disponible");
                        byte[] b=new byte[8192];int n,total=0;
                        while((n=input.read(b))!=-1){total+=n;if(total>YoloRuntime.MAX_MODEL+65536)throw new java.io.IOException("ZIP demasiado grande");out.write(b,0,n);}
                    }
                    try(var model=YoloRuntime.open(new java.io.FileInputStream(tmp))){}
                    java.nio.file.Files.move(tmp.toPath(),new java.io.File(getFilesDir(),YoloRuntime.FILE).toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    AgentService.visionStatus="Modelo YOLO validado e importado";
                }catch(Exception|LinkageError|OutOfMemoryError e){AgentService.status="No se pudo importar YOLO: "+e.getMessage();}
                finally{tmp.delete();importing=false;}
            },"aion-import").start();
            return;
        }
        if(request!=EXPORT||result!=RESULT_OK||data==null||data.getData()==null||exportPackage==null)return;
        final var uri=data.getData();final String p=exportPackage;
        new Thread(()->{
            try{
                var file=new android.util.AtomicFile(new java.io.File(getFilesDir(),"aion_brain_"+p+".bin"));
                if(file.getBaseFile().length()>8_000_000)throw new java.io.IOException("Estado demasiado grande");
                var brain=new AdaptiveBrain();if(!brain.restore(file.readFully()))throw new java.io.IOException("Estado no válido");
                int count=0;
                try(var stream=getContentResolver().openOutputStream(uri,"wt")){
                    if(stream==null)throw new java.io.IOException("No disponible");
                    for(var trace:brain.memory.episodes()){
                        var d=trace.data();int n=LearnedDynamics.STATE;
                        if(d.length!=2*n+6)continue;
                        org.json.JSONObject row=new org.json.JSONObject();
                        org.json.JSONArray from=new org.json.JSONArray(),next=new org.json.JSONArray(),action=new org.json.JSONArray();
                        for(int j=0;j<n;j++){from.put(d[j]);next.put(d[n+j]);}
                        for(int j=0;j<3;j++)action.put(d[2*n+3+j]);
                        row.put("state",from);row.put("next_state",next);row.put("action", (int)d[2*n]);row.put("reward",d[2*n+1]);
                        row.put("is_movement",d[2*n+2]>.5f);row.put("motor",action);row.put("authorized",true);
                        stream.write((row.toString()+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));count++;
                    }
                }
                AgentService.status="Exportadas "+count+" transiciones reales observadas.";
            }catch(Exception e){AgentService.status="No se pudo exportar: "+e.getMessage();}
        },"aion-export").start();
    }
    private void choose() {
        if (AgentService.running()) AgentService.instance.stop("Selección de cliente.");
        List<ResolveInfo> apps = getPackageManager().queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        apps.removeIf(r -> r.activityInfo.packageName.equals(getPackageName()));
        apps.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
        String[] labels = new String[apps.size()];
        for (int i=0;i<labels.length;i++) labels[i]=apps.get(i).loadLabel(getPackageManager())+"\n"+apps.get(i).activityInfo.packageName;
        new AlertDialog.Builder(this).setTitle("Cliente autorizado · Mobile Legends: Bang Bang").setItems(labels, (dlg,i) ->
            getPreferences(MODE_PRIVATE).edit().putString("client",apps.get(i).activityInfo.packageName).apply()).show();
    }
    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
}
