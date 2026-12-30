package mx.ataraxia.gato;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Pantalla de prueba: vista previa, botones de estado y acceso para poner el widget. */
public class Principal extends Activity {
    private FrameLayout vista;
    private LinearLayout conexion;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        ScrollView s = new ScrollView(this);
        s.addView(l);
        s.setClipToPadding(false);
        s.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                v.setPadding(dp(16) + i.getSystemWindowInsetLeft(), dp(16) + i.getSystemWindowInsetTop(), dp(16) + i.getSystemWindowInsetRight(), dp(16) + i.getSystemWindowInsetBottom());
                return i;
            }
        });
        setContentView(s);

        l.addView(texto("Gato de código", 26));
        vista = new FrameLayout(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(96));
        p.setMargins(0, dp(12), 0, dp(12));
        l.addView(vista, p);

        Button poner = boton("Poner en la pantalla de inicio");
        poner.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { fija(); } });
        l.addView(poner);
        conexion = new LinearLayout(this);
        conexion.setOrientation(LinearLayout.VERTICAL);
        l.addView(conexion);

        l.addView(texto("Prueba cada estado:", 16));
        for (final Estado e : Estado.values()) {
            Button x = boton(e.nombre);
            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { muestra(e); } });
            l.addView(x);
        }
    }

    /** Los pasos para conectar con Claude Code; solo se ve el que toca. */
    private void pintaConexion() {
        conexion.removeAllViews();
        final String enlace = Push.enlace(this);
        conexion.addView(texto("Claude Code", 20));
        if (enlace != null) {
            conexion.addView(texto("Este celular ya puede recibir avisos. En tu compu, corre el comando dentro de la carpeta del instalador.", 14));
            final String comando = "node instalar.js \"" + enlace + "\"";
            accion("Copiar comando para la compu", new Runnable() { @Override public void run() {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Comando del gato", comando));
                avisa("Copiado. Funciona como contraseña: no lo publiques.");
            } });
            accion("Mandármelo a la compu", new Runnable() { @Override public void run() {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, comando), "Mandar comando"));
            } });
            accion("Desconectar", new Runnable() { @Override public void run() { Push.desconecta(Principal.this); pintaConexion(); } });
        } else if (!Push.hayNtfy(this)) {
            conexion.addView(texto("Los avisos llegan por ntfy, una app gratis y de código abierto. Instálala, ábrela una vez y regresa.", 14));
            accion("1. Instalar ntfy", new Runnable() { @Override public void run() {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + Push.NTFY))); }
                catch (ActivityNotFoundException e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + Push.NTFY))); }
            } });
        } else {
            String error = Gato.datos(this).getString("error", null);
            conexion.addView(texto(error != null ? error : "ntfy está listo. Falta crear el enlace de este celular.", 14));
            accion("2. Conectar", new Runnable() { @Override public void run() { Push.conecta(Principal.this); avisa("Conectando…"); } });
            accion("Abrir ntfy", new Runnable() { @Override public void run() {
                Intent i = getPackageManager().getLaunchIntentForPackage(Push.NTFY);
                if (i != null) startActivity(i);
            } });
        }
    }

    private void accion(String t, final Runnable r) {
        Button x = boton(t);
        x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        conexion.addView(x);
    }

    private void avisa(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    // cuando llega el enlace o un aviso con la app abierta
    private final SharedPreferences.OnSharedPreferenceChangeListener cambios = new SharedPreferences.OnSharedPreferenceChangeListener() {
        @Override public void onSharedPreferenceChanged(SharedPreferences p, String k) {
            if ("enlace".equals(k) || "error".equals(k)) pintaConexion();
            if ("vez".equals(k)) dibuja();
        }
    };

    @Override protected void onPause() { super.onPause(); Gato.datos(this).unregisterOnSharedPreferenceChangeListener(cambios); }

    @Override protected void onResume() { super.onResume(); Gato.datos(this).registerOnSharedPreferenceChangeListener(cambios); pintaConexion(); dibuja(); }

    private void dibuja() {
        vista.removeAllViews();
        vista.addView(Gato.vista(this, Gato.TIRA, null).apply(getApplicationContext(), vista));
    }

    private void muestra(Estado e) {
        Gato.cambia(this, e, null, null); // el oyente de cambios redibuja la vista previa
    }

    // requestPinAppWidget es de Android 8; se llama por reflexión porque se compila con un SDK anterior
    private void fija() {
        try {
            Object ok = AppWidgetManager.class.getMethod("requestPinAppWidget", ComponentName.class, Bundle.class, PendingIntent.class)
                .invoke(AppWidgetManager.getInstance(this), new ComponentName(this, Widget.class), null, null);
            if (Boolean.TRUE.equals(ok)) return;
        } catch (Exception ignorada) { /* se explica abajo cómo hacerlo a mano */ }
        avisa("Mantén presionada la pantalla de inicio, entra a Widgets y busca Gato de código");
    }

    private TextView texto(String t, int sp) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(0xffffffff);
        v.setPadding(0, dp(8), 0, dp(8));
        return v;
    }

    private Button boton(String t) {
        Button v = new Button(this);
        v.setText(t); v.setAllCaps(false); v.setTextSize(16); v.setGravity(Gravity.CENTER); v.setMinHeight(dp(52));
        return v;
    }
}
