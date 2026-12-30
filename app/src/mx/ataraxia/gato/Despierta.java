package mx.ataraxia.gato;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;

/** ntfy se enlaza aquí unos segundos para que Android no congele la app mientras el gato camina. No hace nada más. */
public class Despierta extends Service {
    @Override public IBinder onBind(Intent i) { return new Binder(); }
}
