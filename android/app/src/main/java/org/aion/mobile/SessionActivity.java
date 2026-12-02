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
    private TextView target, status;
    private Button start;
    private String pkg() { return getPreferences(MODE_PRIVATE).getString("client", ""); }
    private final Runnable refresh = new Runnable() {
        public void run() {
            target.setText("Cliente local: " + (pkg().isEmpty() ? "sin elegir" : pkg()));
            status.setText(AgentService.status);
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
        start = new Button(this);
        box.addView(start);
        start.setOnClickListener(v -> {
            if (AgentService.running()) { AgentService.instance.stop("Sesión detenida."); return; }
            if (pkg().isEmpty()) { choose(); return; }
            if (AgentService.instance == null) { AgentService.status = "Habilita AION en Accesibilidad."; return; }
            Intent game = getPackageManager().getLaunchIntentForPackage(pkg());
            if (game == null) { AgentService.status = "El cliente ya no está disponible."; return; }
            new AlertDialog.Builder(this).setTitle("Sesión autorizada")
                .setMessage("Activa AION solo en un cliente propio o en un entorno donde el operador permita explícitamente el control y aprendizaje automatizados. No lo uses en partidas públicas sin ese permiso.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Tengo autorización",(d,w)->{
                    if(AgentService.instance==null)return;
                    AgentService.instance.begin(pkg());
                    try { startActivity(game); }
                    catch (RuntimeException err) { AgentService.instance.stop("Android no pudo abrir el cliente."); }
                }).show();
        });
        status = new TextView(this);
        box.addView(status);
        TextView help = new TextView(this);
        help.setText("Regresa a esta pantalla para detener la sesión. Puedes salir al inicio del teléfono para interrumpir los gestos. La visión se procesa en el dispositivo.");
        box.addView(help);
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
