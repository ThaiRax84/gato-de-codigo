package mx.ataraxia.gato;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

/** El cuarto del gato a pantalla completa, con brillo bajo y sin apagarse. Pensado para el Flip cerrado sobre la mesa. */
public class Mesa extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final float BRILLO = 0.12f;
    private Cuarto cuarto;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cuarto = new Cuarto(this);
        cuarto.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        cuarto.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startActivity(Gato.claude(Mesa.this)); } });
        setContentView(cuarto);
    }

    @Override protected void onResume() {
        super.onResume();
        Gato.datos(this).registerOnSharedPreferenceChangeListener(this);
        cuarto.anda(true);
        ilumina();
    }

    @Override protected void onPause() {
        super.onPause();
        Gato.datos(this).unregisterOnSharedPreferenceChangeListener(this);
        cuarto.anda(false);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String k) {
        if (!"vez".equals(k)) return;
        cuarto.cambia();
        ilumina();
    }

    /** Brilla normal solo cuando Claude necesita a la persona. */
    private void ilumina() {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = Gato.actual(this) == Estado.PERMISO ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : BRILLO;
        getWindow().setAttributes(p);
    }

    private static final class Cuarto extends View implements Runnable {
        // El dibujo mide 224x56 y su origen está en x=28. Se ve un tramo que sigue al gato.
        private static final int ANCHO = 224, ALTO = 56, ORIGEN = 28, TRAMO = 112;
        private static final int PISO = 0xffb9774a, NEGRO = 0xff16131e;
        private final Paint pixel = new Paint();
        private final TextPaint nombre = new TextPaint(Paint.ANTI_ALIAS_FLAG), detalle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Rect de = new Rect(), a = new Rect();
        private final float dp;
        private Estado estado;
        private int[] cuadros, lugares;
        private boolean caminando;
        private int i, margenArriba;
        private float camara = -1;

        Cuarto(Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            nombre.setTextSize(34 * getResources().getDisplayMetrics().scaledDensity);
            nombre.setTypeface(Typeface.DEFAULT_BOLD);
            detalle.setTextSize(18 * getResources().getDisplayMetrics().scaledDensity);
            setOnApplyWindowInsetsListener(new OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets n) {
                    margenArriba = n.getDisplayCutout() == null ? 0 : n.getDisplayCutout().getSafeInsetTop();
                    return n;
                }
            });
            posa(Gato.actual(c));
        }

        void anda(boolean si) {
            removeCallbacks(this);
            if (!si) return;
            if (Gato.actual(getContext()) != estado) posa(Gato.actual(getContext()));
            run();
        }

        void cambia() {
            Estado nuevo = Gato.actual(getContext());
            int[] camino = Gato.camino(getContext(), estado.x, nuevo.x);
            int desde = estado.x;
            if (camino.length == 0) {
                if (nuevo != estado) posa(nuevo);
                return;
            }
            estado = nuevo;
            cuadros = camino;
            lugares = new int[camino.length];
            for (int k = 0; k < camino.length; k++) lugares[k] = desde + 4 * (k + 1) * Integer.signum(nuevo.x - desde);
            caminando = true;
            i = 0;
        }

        private void posa(Estado e) {
            estado = e;
            cuadros = Gato.bucle(getContext(), e);
            lugares = Gato.lugares(getContext(), e);
            caminando = false;
            i = 0;
        }

        @Override public void run() {
            if (++i >= cuadros.length) {
                if (caminando) posa(estado);
                i = 0;
            }
            invalidate();
            postDelayed(this, Gato.CUADRO_MS);
        }

        @Override protected void onDraw(Canvas g) {
            int w = getWidth(), h = getHeight(), escala = Math.max(1, Math.max(Math.min(w / TRAMO, h * 3 / 5 / ALTO), (w + ANCHO - 1) / ANCHO));
            float visible = (float) w / escala, meta = Math.max(0, Math.min(ANCHO - visible, lugares[i] + ORIGEN - visible / 2));
            camara = camara < 0 ? meta : camara + (meta - camara) * .15f;
            // se recorre unos pixeles cada minuto para no marcar la pantalla
            int cuida = (int) (System.currentTimeMillis() / 60000 % 5 - 2) * escala / 2;
            int arriba = (h - ALTO * escala) * 2 / 3 + cuida;
            g.drawColor(estado.color);
            pixel.setColor(PISO);
            g.drawRect(0, arriba + ALTO * escala, w, h, pixel);
            a.left = -Math.round(camara * escala);
            a.set(a.left, arriba, a.left + ANCHO * escala, arriba + ALTO * escala);
            pinta(g, estado.fondo);
            if (caminando && estado == Estado.ESCRIBE) pinta(g, R.drawable.escritorio);
            pinta(g, cuadros[i]);

            int tinta = estado == Estado.DUERME ? 0xffffffff : NEGRO;
            nombre.setColor(tinta);
            detalle.setColor(tinta);
            float x = 24 * dp, y = margenArriba + 20 * dp + cuida - nombre.ascent();
            g.drawText(estado.nombre, x, y, nombre);
            String d = Gato.datos(getContext()).getString("detalle", estado.detalle);
            g.drawText(TextUtils.ellipsize(d, detalle, w - 2 * x, TextUtils.TruncateAt.END).toString(), x, y + nombre.descent() + 4 * dp - detalle.ascent(), detalle);
            setContentDescription(estado.nombre + ". " + d);
        }

        private void pinta(Canvas g, int r) {
            Bitmap b = ((BitmapDrawable) getContext().getDrawable(r)).getBitmap();
            de.set(0, 0, b.getWidth(), b.getHeight());
            g.drawBitmap(b, de, a, pixel);
        }
    }
}
