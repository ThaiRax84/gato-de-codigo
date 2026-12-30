package mx.ataraxia.gato;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/** Mantiene abierta la conexión con ntfy y pasa cada aviso de la PC al gato. */
public class Conexion extends Service {
    private static final String SERVIDOR = "https://ntfy.sh/", CANAL = "conexion";
    private static final int AVISO = 1, ESPERA_MIN = 2000, ESPERA_MAX = 300000;
    // ntfy manda una señal cada 45 s; si pasan dos sin llegar, la conexión está muerta
    private static final int SILENCIO_MAX = 120000;

    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Object turno = new Object();
    private volatile Thread hilo;
    private volatile HttpURLConnection abierta;
    private int espera = ESPERA_MIN;
    private PowerManager.WakeLock despierto;

    private final ConnectivityManager.NetworkCallback red = new ConnectivityManager.NetworkCallback() {
        private Network actual;
        @Override public void onAvailable(Network n) {
            if (actual != null && !actual.equals(n)) corta(); // cambió de Wi-Fi a datos: la conexión vieja ya no sirve
            actual = n;
            synchronized (turno) { espera = ESPERA_MIN; turno.notifyAll(); }
        }
        @Override public void onLost(Network n) { corta(); }
    };

    static String codigo(Context c) { return Gato.datos(c).getString("codigo", null); }

    static boolean conectado(Context c) { return Gato.datos(c).getBoolean("conectado", false); }

    static void conecta(Context c, String codigo) {
        Gato.datos(c).edit().putString("codigo", codigo).putBoolean("saluda", true).remove("t").commit();
        c.stopService(new Intent(c, Conexion.class));
        arranca(c);
        Gato.pinta(c, null);
    }

    static void arranca(Context c) {
        if (codigo(c) != null) c.startForegroundService(new Intent(c, Conexion.class));
    }

    static void desconecta(Context c) {
        c.stopService(new Intent(c, Conexion.class));
        Gato.datos(c).edit().remove("codigo").remove("saluda").remove("conectado").remove("detalle").commit();
        Gato.cambia(c, Estado.DUERME, null, null);
    }

    @Override public void onCreate() {
        NotificationChannel canal = new NotificationChannel(CANAL, "Conexión con la PC", NotificationManager.IMPORTANCE_MIN);
        canal.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(canal);
        despierto = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gato:aviso");
        despierto.setReferenceCounted(false);
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(red);
    }

    @Override public int onStartCommand(Intent i, int banderas, int id) {
        Notification n = new Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.aviso)
            .setContentTitle("El gato está atento a tu PC")
            .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, Principal.class), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(AVISO, n);
        final String codigo = codigo(this);
        if (codigo == null) { stopSelf(); return START_NOT_STICKY; }
        if (hilo == null) {
            hilo = new Thread("gato") { @Override public void run() { escucha(codigo); } };
            hilo.start();
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        hilo = null;
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(red);
        synchronized (turno) { turno.notifyAll(); }
        corta();
        principal.removeCallbacksAndMessages(null);
        despierto.release();
        marca(false);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private void corta() {
        final HttpURLConnection c = abierta;
        if (c != null) new Thread() { @Override public void run() { c.disconnect(); } }.start();
    }

    private void marca(boolean conectado) { Gato.datos(this).edit().putBoolean("conectado", conectado).apply(); }

    private boolean sigue() { return hilo == Thread.currentThread(); }

    private void escucha(String codigo) {
        while (sigue()) {
            try { lee(codigo); }
            catch (IOException | GeneralSecurityException e) { android.util.Log.w("Gato", "Conexión cortada: " + e); }
            if (!sigue()) return;
            marca(false);
            synchronized (turno) {
                try { turno.wait(espera); } catch (InterruptedException e) { return; }
                espera = Math.min(espera * 2, ESPERA_MAX);
            }
        }
    }

    private void lee(String codigo) throws IOException, GeneralSecurityException {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVIDOR + Codigo.tema(codigo) + "/json?since=latest").openConnection();
        abierta = c;
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(SILENCIO_MAX);
            if (c.getResponseCode() != 200) throw new IOException("ntfy respondió " + c.getResponseCode());
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            for (String l; sigue() && (l = r.readLine()) != null; ) {
                despierto.acquire(5000);
                linea(codigo, l);
            }
        } finally {
            abierta = null;
            c.disconnect();
        }
    }

    private void linea(String codigo, String l) throws IOException, GeneralSecurityException {
        try {
            JSONObject j = new JSONObject(l);
            String que = j.optString("event");
            if (que.equals("open")) {
                synchronized (turno) { espera = ESPERA_MIN; }
                marca(true);
                if (Gato.datos(this).getBoolean("saluda", false)) saluda(codigo);
            } else if (que.equals("message")) {
                mensaje(codigo, j.optString("message"));
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private void mensaje(String codigo, String texto) throws IOException, GeneralSecurityException {
        final Estado e;
        final String detalle;
        final long t;
        try {
            JSONObject j = new JSONObject(Codigo.descifra(codigo, texto));
            if (j.has("q")) { saluda(codigo); return; }
            if (!j.has("e")) return;
            e = Estado.valueOf(j.getString("e").toUpperCase(Locale.ROOT));
            String d = j.optString("d").replaceAll("\\p{Cntrl}", " ").trim();
            detalle = d.length() > 60 ? d.substring(0, 60) : d;
            t = j.getLong("t");
        } catch (JSONException | IllegalArgumentException | GeneralSecurityException ajeno) {
            return;
        }
        principal.post(new Runnable() { @Override public void run() { muestra(e, detalle, t); } });
    }

    private void muestra(Estado e, String detalle, long t) {
        SharedPreferences d = Gato.datos(this);
        long ultimo = d.getLong("t", 0);
        if (t <= ultimo && ultimo - t < 600000) return; // repetido o atrasado
        d.edit().putLong("t", t).commit();
        Gato.cambia(this, e, detalle.isEmpty() ? null : detalle, null);
    }

    /** Le dice a la ventana de la PC que este teléfono ya escucha. */
    private void saluda(String codigo) throws IOException, GeneralSecurityException {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVIDOR + Codigo.tema(codigo)).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setDoOutput(true);
            c.setRequestProperty("Cache", "no");
            OutputStream o = c.getOutputStream();
            o.write(Codigo.cifra(codigo, "{\"v\":1,\"h\":1,\"t\":" + System.currentTimeMillis() + "}").getBytes(StandardCharsets.UTF_8));
            o.close();
            if (c.getResponseCode() == 200) Gato.datos(this).edit().remove("saluda").apply();
        } finally {
            c.disconnect();
        }
    }
}
