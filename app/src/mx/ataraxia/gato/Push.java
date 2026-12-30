package mx.ataraxia.gato;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONObject;

/** Recibe los avisos de Claude Code por UnifiedPush, con ntfy como mensajero. */
public class Push extends BroadcastReceiver {
    static final String NTFY = "io.heckel.ntfy";
    private static final String CONECTOR = "org.unifiedpush.android.connector.", REPARTIDOR = "org.unifiedpush.android.distributor.";

    static String enlace(Context c) { return Gato.datos(c).getString("enlace", null); }

    static boolean hayNtfy(Context c) {
        try { c.getPackageManager().getPackageInfo(NTFY, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    static void conecta(Context c) {
        String token = UUID.randomUUID().toString();
        Gato.datos(c).edit().putString("token", token).remove("error").commit();
        Intent i = new Intent(REPARTIDOR + "REGISTER").setPackage(NTFY);
        i.putExtra("token", token);
        i.putExtra("application", c.getPackageName());
        i.putExtra("message", "Gato de código");
        i.putExtra("pi", PendingIntent.getBroadcast(c, 9, new Intent("mx.ataraxia.gato.IDENTIDAD").setPackage(c.getPackageName()), 1 << 26));
        manda(c, i);
    }

    static void desconecta(Context c) {
        String token = Gato.datos(c).getString("token", null);
        if (token != null) manda(c, new Intent(REPARTIDOR + "UNREGISTER").setPackage(NTFY).putExtra("token", token));
        Gato.datos(c).edit().remove("token").remove("enlace").remove("detalle").commit();
        Gato.pinta(c, null);
    }

    /** Desde Android 14 ntfy puede pedir que el sistema confirme quién manda el registro (setShareIdentityEnabled). */
    private static void manda(Context c, Intent i) {
        if (android.os.Build.VERSION.SDK_INT >= 34) try {
            Class<?> k = Class.forName("android.app.BroadcastOptions");
            Object o = k.getMethod("makeBasic").invoke(null);
            k.getMethod("setShareIdentityEnabled", boolean.class).invoke(o, true);
            Context.class.getMethod("sendBroadcast", Intent.class, String.class, Bundle.class).invoke(c, i, null, k.getMethod("toBundle").invoke(o));
            return;
        } catch (Exception sigue) { /* se manda de la forma normal */ }
        c.sendBroadcast(i);
    }

    @Override public void onReceive(Context c, Intent i) {
        SharedPreferences d = Gato.datos(c);
        String token = d.getString("token", null), a = i.getAction();
        if (a == null || token == null || !token.equals(i.getStringExtra("token"))) return; // no viene de nuestro registro

        if (a.equals(CONECTOR + "NEW_ENDPOINT")) {
            String u = i.getStringExtra("endpoint");
            if (u == null || !u.matches("https?://[A-Za-z0-9.:/_-]+\\?up=1")) return;
            d.edit().putString("enlace", u).remove("error").commit();
            Gato.pinta(c, null);
        } else if (a.equals(CONECTOR + "REGISTRATION_FAILED")) {
            d.edit().putString("error", "ntfy no aceptó la conexión. Abre ntfy > Ajustes, activa UnifiedPush e intenta otra vez.").commit();
        } else if (a.equals(CONECTOR + "UNREGISTERED")) {
            d.edit().remove("token").remove("enlace").putString("error", "ntfy desconectó al gato. Vuelve a conectarlo.").commit();
            Gato.pinta(c, null);
        } else if (a.equals(CONECTOR + "MESSAGE")) {
            mensaje(c, d, i.getByteArrayExtra("bytesMessage"));
        }
    }

    private void mensaje(Context c, SharedPreferences d, byte[] b) {
        if (b == null || b.length > 2048) return;
        final Estado e; String detalle; long t;
        try {
            JSONObject j = new JSONObject(new String(b, StandardCharsets.UTF_8));
            e = Estado.valueOf(j.getString("e").toUpperCase(Locale.ROOT));
            detalle = j.optString("d", "").replaceAll("\\p{Cntrl}", " ").trim();
            t = j.optLong("t", System.currentTimeMillis());
        } catch (Exception malo) { return; }
        if (detalle.length() > 60) detalle = detalle.substring(0, 60);
        long ultimo = d.getLong("t", 0);
        if (t < ultimo && ultimo - t < 600000) return; // llegó tarde: ya se mostró algo más nuevo
        d.edit().putLong("t", t).commit();
        final PendingResult p = goAsync(); // la caminata dura menos de 4 s
        Gato.cambia(c, e, detalle.isEmpty() ? null : detalle, new Runnable() { @Override public void run() { p.finish(); } });
    }
}
