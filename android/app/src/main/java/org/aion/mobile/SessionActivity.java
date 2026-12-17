package org.aion.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.*;
import java.util.*;
import static org.aion.mobile.SessionActivation.*;

public class SessionActivity extends Activity {
    private final Handler handler = new Handler();
    private TextView target, connection, status, perception, evaluation;
    private final SessionActivation activation=new SessionActivation();
    private boolean returningFromSettings;
    private String serviceLabel;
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
            Access access=readAccess();
            if(activation.waiting())advance(activation.poll(access,SystemClock.uptimeMillis()),access);
            renderActivation(access);
            handler.postDelayed(this, 500);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        returningFromSettings=saved!=null&&saved.getBoolean("activation_settings");
        serviceLabel=getApplicationInfo().loadLabel(getPackageManager())+" · Control del cliente";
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
        choose.setOnClickListener(v -> {activation.cancel();choose();});
        Button settings = new Button(this);
        box.addView(settings);
        settings.setText("Abrir accesibilidad de Android");
        settings.setOnClickListener(v -> openSettings(false));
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
        connection=new TextView(this);
        connection.setTextSize(16);
        connection.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        connection.setPadding(8,8,8,8);
        box.addView(connection);
        start = new Button(this);
        box.addView(start);
        start.setOnClickListener(v -> {
            if(AgentService.running())AgentService.instance.stop("Sesión detenida.");
            else if(activation.waiting())activation.cancel();
            else requestActivation(false);
            renderActivation(readAccess());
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
    private Access readAccess(){
        AgentService service=AgentService.instance;
        if(service!=null){
            try{
                AccessibilityServiceInfo info=service.getServiceInfo();
                if(info==null)return Access.DISCONNECTED;
                int caps=info.getCapabilities();
                return SessionActivation.access(true,true,
                    (caps&AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)!=0,
                    (caps&AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)!=0,
                    Build.VERSION.SDK_INT<30||(caps&AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT)!=0);
            }catch(RuntimeException unavailable){return Access.DISCONNECTED;}
        }
        // Read only to distinguish the Settings switch from the live Android binding.
        // Do not consider AION TEST or another accessibility provider sufficient.
        try{
            String enabled=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            ComponentName own=new ComponentName(this,AgentService.class);
            boolean listed=SessionActivation.listed(enabled,own.flattenToString(),own.flattenToShortString());
            return SessionActivation.access(listed,false,false,false,false);
        }catch(SecurityException unavailable){return Access.DISCONNECTED;}
    }
    private void renderActivation(Access access){
        boolean running=AgentService.running(),waiting=activation.waiting();
        String label=waiting?"Esperando la conexión de Android…":switch(access){
            case READY -> running?"AION está activo":"Accesibilidad conectada · Listo para iniciar";
            case OFF -> "Falta activar AION en Accesibilidad";
            case DISCONNECTED -> "Android aún no ha conectado el servicio de AION";
            case INCOMPLETE -> "Conexión incompleta · Revisa Accesibilidad";
        };
        if(!label.contentEquals(connection.getText())){
            connection.setTextColor(access==Access.READY?0xff80e6c0:0xffffcf75);
            connection.setText(label);
        }
        modes.setEnabled(!running&&!waiting);repeat.setEnabled(!running&&!waiting);
        String action=running?"DETENER":waiting?"CANCELAR ESPERA":"ACTIVAR INTELIGENCIA ARTIFICIAL";
        if(!action.contentEquals(start.getText()))start.setText(action);
    }
    private void openSettings(boolean resumeActivation){
        activation.cancel();
        returningFromSettings=resumeActivation;
        try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(RuntimeException e){
            returningFromSettings=false;
            showError("Abre Ajustes → Accesibilidad → Aplicaciones instaladas y selecciona "+serviceLabel+".");
        }
    }
    private void requestActivation(boolean fromSettings){
        if(AgentService.running())return;
        if(importing){showError("Espera a que termine la importación del modelo.");return;}
        if(pkg().isEmpty()){choose();return;}
        Access access=readAccess();
        advance(activation.request(access,SystemClock.uptimeMillis(),fromSettings),access);
    }
    private void advance(Step step,Access access){
        if(step==Step.NONE||step==Step.WAIT||isFinishing()||isDestroyed()||AgentService.running())return;
        if(step==Step.CONFIRM){confirmSession();return;}
        String instructions="En Accesibilidad, abre Aplicaciones instaladas o Servicios instalados y selecciona «"+serviceLabel+"». ";
        instructions+=step==Step.SETTINGS?"Actívalo y vuelve a AION.":"Si está activado, apágalo y vuelve a encenderlo. Luego regresa a AION.";
        String title=step==Step.SETTINGS?"Activa el servicio de AION":access==Access.INCOMPLETE?
            "Faltan funciones de accesibilidad":"Android no conectó el servicio";
        new AlertDialog.Builder(this).setTitle(title)
            .setMessage(instructions+"\n\nEste acceso permite observar la pantalla y enviar gestos. AION te pedirá confirmar la sesión antes de empezar.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Abrir accesibilidad",(d,w)->openSettings(true)).show();
    }
    private void showError(String message){
        AgentService.status=message;
        new AlertDialog.Builder(this).setTitle("No se pudo iniciar AION").setMessage(message)
            .setPositiveButton("Entendido",null).show();
    }
    private void confirmSession(){
        String client=pkg();
        Intent game=getPackageManager().getLaunchIntentForPackage(client);
        if(game==null){showError("El cliente seleccionado ya no está disponible. Pulsa Elegir cliente autorizado.");return;}
        LobbyPolicy.Mode mode=LobbyPolicy.Mode.values()[modes.getSelectedItemPosition()];
        boolean again=repeat.isChecked();
        new AlertDialog.Builder(this).setTitle("Confirmar sesión")
            .setMessage(client+"\n"+mode.title+" · Dyrroth\n\nActiva AION solo en un cliente propio o en un entorno donde el operador permita explícitamente el control y aprendizaje automatizados. No lo uses en partidas públicas sin ese permiso.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Tengo autorización",(d,w)->{
                AgentService service=AgentService.instance;
                Access access=readAccess();
                if(service==null||access!=Access.READY){advance(Step.RECONNECT,access);return;}
                if(AgentService.running())return;
                if(importing||!client.equals(pkg())){showError("La configuración cambió. Vuelve a iniciar la sesión.");return;}
                try{
                    service.begin(client,mode,again);
                    startActivity(game);
                }catch(RuntimeException e){
                    if(AgentService.running())service.stop("Inicio interrumpido.");
                    showError("No se pudo iniciar la sesión con "+client+" ("+e.getClass().getSimpleName()+").");
                }
            }).show();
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
    @Override protected void onSaveInstanceState(Bundle out){
        out.putBoolean("activation_settings",returningFromSettings);
        super.onSaveInstanceState(out);
    }
    @Override protected void onResume() {
        super.onResume();
        if(returningFromSettings){
            returningFromSettings=false;
            requestActivation(true);
        }
        handler.removeCallbacks(refresh);handler.post(refresh);
    }
    @Override protected void onPause() {
        handler.removeCallbacks(refresh);activation.cancel();super.onPause();
    }
}
