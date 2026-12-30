package mx.ataraxia.gato;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public class Widget extends AppWidgetProvider {
    static final String SIGUIENTE = "mx.ataraxia.gato.SIGUIENTE";

    boolean externo() { return false; }

    @Override public void onReceive(Context c, Intent i) {
        if (!SIGUIENTE.equals(i.getAction())) { super.onReceive(c, i); return; }
        final BroadcastReceiver.PendingResult p = goAsync(); // la caminata dura menos de 4 s
        Gato.cambia(c, Gato.actual(c).siguiente(), null, new Runnable() { @Override public void run() { p.finish(); } });
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) Gato.pintaUno(c, m, id, externo(), null);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        Gato.pintaUno(c, m, id, externo(), null);
    }
}
