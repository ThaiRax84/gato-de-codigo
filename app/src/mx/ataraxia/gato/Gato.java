package mx.ataraxia.gato;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

/** Guarda el estado y dibuja los widgets. cambia() es la única entrada para cambiar de estado. */
final class Gato {
    static final int CUADRO_MS = 120;
    static final int TIRA = R.layout.tira, ALTO = R.layout.widget, EXTERNO = R.layout.externo;
    private static final int PANTALLA_EXTERNA = 1;
    private static final Handler HILO = new Handler(Looper.getMainLooper());

    private Gato() {}

    static SharedPreferences datos(Context c) { return c.getSharedPreferences("gato", Context.MODE_PRIVATE); }

    static Estado actual(Context c) {
        try { return Estado.valueOf(datos(c).getString("estado", "DUERME")); }
        catch (IllegalArgumentException e) { return Estado.DUERME; }
    }

    /** Camina al lugar del nuevo estado y ahí empieza la pose. alTerminar corre cuando ya llegó. */
    static void cambia(Context contexto, final Estado nuevo, String detalle, final Runnable alTerminar) {
        final Context c = contexto.getApplicationContext();
        Estado antes = actual(c);
        long ahora = System.currentTimeMillis();
        SharedPreferences.Editor e = datos(c).edit().putString("estado", nuevo.name());
        if (detalle != null) e.putString("detalle", detalle); else e.remove("detalle");
        if (antes == Estado.LISTO || antes == Estado.DUERME) e.putLong("inicio", ahora);
        if (nuevo == Estado.LISTO) e.putLong("fin", ahora); else e.remove("fin");
        final int vez = datos(c).getInt("vez", 0) + 1;
        e.putInt("vez", vez).commit();

        int[] camino = camino(c, antes.x, nuevo.x);
        if (camino.length == 0) {
            pinta(c, null);
            if (alTerminar != null) alTerminar.run();
            return;
        }
        pinta(c, camino);
        HILO.postDelayed(new Runnable() {
            @Override public void run() {
                if (datos(c).getInt("vez", 0) == vez) pinta(c, null); // otro cambio ya lo reemplazó
                if (alTerminar != null) alTerminar.run();
            }
        }, camino.length * CUADRO_MS);
    }

    /** camino != null: caminata de ida. null: el bucle normal del estado. */
    static void pinta(Context c, int[] camino) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, Widget.class))) pintaUno(c, m, id, false, camino);
        for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetExterno.class))) pintaUno(c, m, id, true, camino);
        for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetExternoTira.class))) pintaUno(c, m, id, true, camino);
    }

    static void pintaUno(Context c, AppWidgetManager m, int id, boolean externo, int[] camino) {
        // con dos filas o más cabe el pie con el detalle; si no, tira de una fila
        int alto = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        m.updateAppWidget(id, vista(c, alto < 150 && (!externo || alto > 0) ? TIRA : externo ? EXTERNO : ALTO, externo, camino));
    }

    static RemoteViews vista(Context c, int tipo, boolean externo, int[] camino) {
        Estado s = actual(c);
        int cuadro = tipo == ALTO ? R.layout.cuadro_piso : R.layout.cuadro;
        RemoteViews v = new RemoteViews(c.getPackageName(), tipo);
        v.setInt(R.id.cuarto, "setBackgroundColor", s.color);
        v.removeAllViews(R.id.pared);
        // de camino al escritorio, el escritorio sigue en su lugar
        v.addView(R.id.pared, imagen(c, cuadro, s.fondo));
        if (s == Estado.ESCRIBE && camino != null) v.addView(R.id.pared, imagen(c, cuadro, R.drawable.escritorio));
        v.removeAllViews(R.id.gato);
        for (int r : camino != null ? camino : bucle(c, s)) v.addView(R.id.gato, imagen(c, cuadro, r));

        v.setTextViewText(R.id.nombre, s.nombre);
        v.setTextViewText(R.id.detalle, datos(c).getString("detalle", s.detalle));
        long inicio = datos(c).getLong("inicio", System.currentTimeMillis()), fin = datos(c).getLong("fin", 0);
        long lleva = Math.max(0, (fin > 0 ? fin : System.currentTimeMillis()) - inicio);
        v.setViewVisibility(R.id.reloj, s == Estado.DUERME ? View.GONE : View.VISIBLE);
        v.setChronometer(R.id.reloj, SystemClock.elapsedRealtime() - lleva, null, s != Estado.LISTO && s != Estado.DUERME);

        v.setContentDescription(R.id.cuarto, s.nombre + ". Abrir Claude");
        v.setOnClickPendingIntent(R.id.cuarto, PendingIntent.getActivity(c, 1, claude(c), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (externo) {
            v.setViewVisibility(R.id.mesa, View.VISIBLE);
            v.setOnClickPendingIntent(R.id.mesa, PendingIntent.getActivity(c, 3, new Intent(c, Mesa.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, ActivityOptions.makeBasic().setLaunchDisplayId(PANTALLA_EXTERNA).toBundle()));
        }
        if (Conexion.codigo(c) != null) { // conectado: todo el widget abre Claude
            v.setOnClickPendingIntent(R.id.pie, PendingIntent.getActivity(c, 1, claude(c), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            return v;
        }
        Intent sig = new Intent(c, Widget.class).setAction(Widget.SIGUIENTE);
        v.setOnClickPendingIntent(R.id.pie, PendingIntent.getBroadcast(c, 2, sig, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    static Intent claude(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage("com.anthropic.claude");
        if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/code"));
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Dónde está el gato en cada cuadro de bucle(). */
    static int[] lugares(Context c, Estado s) {
        int[] r = new int[bucle(c, s).length];
        int paseo = lista(c, R.array.tr).length, pausa = lista(c, R.array.sb).length, ultimo = s.x + 4 * (paseo - 1);
        for (int i = 0; i < r.length; i++)
            r[i] = s != Estado.PIENSA ? s.x
                : i < paseo ? s.x + 4 * i
                : i < paseo + pausa ? ultimo
                : i < 2 * paseo + pausa ? ultimo - 4 * (i - paseo - pausa) : s.x;
        return r;
    }

    private static RemoteViews imagen(Context c, int layout, int r) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        v.setImageViewResource(R.id.img, r);
        return v;
    }

    private static int[] lista(Context c, int array) {
        TypedArray t = c.getResources().obtainTypedArray(array);
        int[] r = new int[t.length()];
        for (int i = 0; i < r.length; i++) r[i] = t.getResourceId(i, 0);
        t.recycle();
        return r;
    }

    static int[] bucle(Context c, Estado s) {
        if (s != Estado.PIENSA) return lista(c, s.pose);
        // va de x=48 a x=140, se sienta, regresa y se sienta
        int[] ida = lista(c, R.array.tr), vuelta = lista(c, R.array.tl), a = lista(c, R.array.sa), b = lista(c, R.array.sb);
        int[] r = new int[ida.length + vuelta.length + a.length + b.length];
        int n = 0;
        for (int x : ida) r[n++] = x;
        for (int x : b) r[n++] = x;
        for (int i = vuelta.length - 1; i >= 0; i--) r[n++] = vuelta[i];
        for (int x : a) r[n++] = x;
        return r;
    }

    static int[] camino(Context c, int de, int a) {
        int i = (de - 20) / 4, f = (a - 20) / 4, n = Math.abs(f - i);
        int[] t = lista(c, f > i ? R.array.wr : R.array.wl), r = new int[n];
        for (int k = 0; k < n; k++) r[k] = t[i + (f > i ? k + 1 : -k - 1)];
        return r;
    }
}
