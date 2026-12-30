package mx.ataraxia.gato;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Conecta al gato con la PC, pide los permisos en cadena y abre el modo mesa. */
public class Principal extends Activity {
    private static final int NOTIFICACIONES = 1, BATERIA = 2;
    private FrameLayout vista;
    private LinearLayout conexion;
    private String codigoDelEnlace = "";

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        ScrollView s = new ScrollView(this);
        s.addView(l);
        s.setClipToPadding(false);
        s.setPadding(dp(16), dp(16), dp(16), dp(16));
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
        conexion = new LinearLayout(this);
        conexion.setOrientation(LinearLayout.VERTICAL);
        l.addView(conexion);

        l.addView(texto("Mira cada estado:", 16));
        for (final Estado e : Estado.values()) accion(l, e.nombre, new Runnable() { @Override public void run() { Gato.cambia(Principal.this, e, null, null); } });
        leeEnlace(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        leeEnlace(i);
        pintaConexion();
    }

    private void leeEnlace(Intent i) {
        Uri u = i.getData();
        String c = u == null || u.getLastPathSegment() == null ? null : Codigo.limpia(u.getLastPathSegment());
        if (c == null) return;
        codigoDelEnlace = c;
        i.setData(null);
    }

    private void pintaConexion() {
        conexion.removeAllViews();
        if (Conexion.codigo(this) != null && codigoDelEnlace.isEmpty()) {
            conexion.addView(texto(Conexion.conectado(this) ? "Conectado con tu PC." : "Buscando a tu PC. Si no conecta, revisa el internet del teléfono.", 16));
            resalta(accion(conexion, "Modo mesa", new Runnable() { @Override public void run() { startActivity(new Intent(Principal.this, Mesa.class)); } }));
            conexion.addView(texto("En un teléfono plegable, ciérralo y toca «Modo mesa» en el widget de la pantalla externa.", 14));
            accion(conexion, "Poner el widget", new Runnable() { @Override public void run() { fija(); } });
            accion(conexion, "Desconectar", new Runnable() { @Override public void run() { Conexion.desconecta(Principal.this); pintaConexion(); } });
            return;
        }
        conexion.addView(texto(codigoDelEnlace.isEmpty()
            ? "Abre el instalador del gato en tu PC y escribe el código que muestra."
            : "Toca Conectar y acepta los permisos: son para que el gato te avise aunque el teléfono esté en reposo.", 16));
        final EditText campo = new EditText(this);
        campo.setHint("Código de tu PC");
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        campo.setTextSize(22);
        campo.setMinHeight(dp(52));
        campo.setText(codigoDelEnlace);
        campo.setSelection(codigoDelEnlace.length());
        conexion.addView(campo);
        resalta(accion(conexion, "Conectar", new Runnable() { @Override public void run() {
            String c = Codigo.limpia(campo.getText().toString());
            if (c == null) { campo.setError("Son 12 letras y números. Revisa que esté completo."); return; }
            codigoDelEnlace = "";
            Conexion.conecta(Principal.this, c);
            pintaConexion();
            pideNotificaciones();
        } }));
    }

    // Android muestra cada permiso por separado; aquí van uno tras otro, sin más toques en la app
    private void pideNotificaciones() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, NOTIFICACIONES);
        else pideBateria();
    }

    @Override public void onRequestPermissionsResult(int que, String[] permisos, int[] r) {
        if (que == NOTIFICACIONES) pideBateria();
    }

    private void pideBateria() {
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) { fijaSiFalta(); return; }
        try { startActivityForResult(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())), BATERIA); }
        catch (ActivityNotFoundException e) { fijaSiFalta(); }
    }

    @Override protected void onActivityResult(int que, int r, Intent i) {
        if (que == BATERIA) fijaSiFalta();
    }

    private void fijaSiFalta() {
        if (AppWidgetManager.getInstance(this).getAppWidgetIds(new ComponentName(this, Widget.class)).length == 0) fija();
    }

    private void fija() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(new ComponentName(this, Widget.class), null, null)) return;
        Toast.makeText(this, "Mantén presionada la pantalla de inicio, entra a Widgets y busca Gato de código", Toast.LENGTH_LONG).show();
    }

    private Button accion(LinearLayout l, String t, final Runnable r) {
        Button x = boton(t);
        x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        l.addView(x);
        return x;
    }

    private void resalta(Button x) {
        x.setBackgroundTintList(ColorStateList.valueOf(0xffff9ec4));
        x.setTextColor(0xff16131e);
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener cambios = new SharedPreferences.OnSharedPreferenceChangeListener() {
        @Override public void onSharedPreferenceChanged(SharedPreferences p, String k) {
            if ("conectado".equals(k)) pintaConexion();
            if ("vez".equals(k)) dibuja();
        }
    };

    @Override protected void onPause() { super.onPause(); Gato.datos(this).unregisterOnSharedPreferenceChangeListener(cambios); }

    @Override protected void onResume() {
        super.onResume();
        Gato.datos(this).registerOnSharedPreferenceChangeListener(cambios);
        Conexion.arranca(this);
        pintaConexion();
        dibuja();
    }

    private void dibuja() {
        vista.removeAllViews();
        vista.addView(Gato.vista(this, Gato.TIRA, false, null).apply(getApplicationContext(), vista));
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
