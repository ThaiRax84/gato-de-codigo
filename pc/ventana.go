package main

import (
	"bufio"
	"context"
	"crypto/rand"
	"embed"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os/exec"
	"runtime"
	"strings"
	"sync"
	"time"

	"rsc.io/qr"
)

const paginaTelefono = "https://thairax84.github.io/gato-de-codigo/#"

//go:embed ventana.html escenas
var archivos embed.FS

type vista struct {
	Paso      string `json:"paso"` // inicio, codigo, listo, quitado
	Instalado bool   `json:"instalado"`
	QR        string `json:"qr,omitempty"`
	Codigo    string `json:"codigo,omitempty"`
	Error     string `json:"error,omitempty"`
}

type ventana struct {
	base, dir string
	mu        sync.Mutex
	v         vista
	oyentes   map[chan vista]bool
	corta     context.CancelFunc
	cierre    *time.Timer
}

func (w *ventana) cambia(f func(*vista)) {
	w.mu.Lock()
	defer w.mu.Unlock()
	f(&w.v)
	for o := range w.oyentes {
		select {
		case <-o:
		default:
		}
		o <- w.v
	}
}

func conGuiones(c string) string { return c[:4] + "-" + c[4:8] + "-" + c[8:] }

func imagenQR(texto string) (string, error) {
	q, err := qr.Encode(texto, qr.M)
	if err != nil {
		return "", err
	}
	q.Scale = 8
	return "data:image/png;base64," + base64.StdEncoding.EncodeToString(q.PNG()), nil
}

func (w *ventana) conecta() error {
	c, err := instala(w.base, w.dir)
	if err != nil {
		return err
	}
	img, err := imagenQR(paginaTelefono + c.Codigo)
	if err != nil {
		return err
	}
	ctx, corta := context.WithCancel(context.Background())
	w.mu.Lock()
	if w.corta != nil {
		w.corta()
	}
	w.corta = corta
	w.mu.Unlock()
	w.cambia(func(v *vista) { *v = vista{Paso: "codigo", Instalado: true, QR: img, Codigo: conGuiones(c.Codigo)} })
	go w.esperaTelefono(ctx, c)
	return nil
}

// El teléfono saluda al conectarse, o contesta si ya estaba conectado.
func (w *ventana) esperaTelefono(ctx context.Context, c config) {
	for pausa := time.Second; ctx.Err() == nil; pausa = min(pausa*2, 30*time.Second) {
		err := escucha(ctx, c, func() { manda(c, aviso{Q: 1}, false) }, func(a aviso) bool { return a.H == 1 })
		if err == nil {
			w.cambia(func(v *vista) { v.Paso, v.Error = "listo", "" })
			manda(c, aviso{E: "listo", D: "¡Conectado!"}, true)
			return
		}
		if ctx.Err() == nil {
			w.cambia(func(v *vista) {
				v.Error = "No hay conexión con el servicio de avisos. Revisa tu internet; sigo intentando."
			})
		}
		select {
		case <-ctx.Done():
		case <-time.After(pausa):
		}
	}
}

func escucha(ctx context.Context, c config, alAbrir func(), acepta func(aviso) bool) error {
	q, err := http.NewRequestWithContext(ctx, "GET", c.Servidor+"/"+tema(c.Codigo)+"/json", nil)
	if err != nil {
		return err
	}
	r, err := http.DefaultClient.Do(q)
	if err != nil {
		return err
	}
	defer r.Body.Close()
	if r.StatusCode != http.StatusOK {
		return fmt.Errorf("respondió %d", r.StatusCode)
	}
	for l := bufio.NewScanner(r.Body); l.Scan(); {
		var m struct{ Event, Message string }
		if json.Unmarshal(l.Bytes(), &m) != nil {
			continue
		}
		if m.Event == "open" {
			go alAbrir()
		}
		if m.Event != "message" {
			continue
		}
		claro, err := descifra(c.Codigo, m.Message)
		if err != nil {
			continue
		}
		var a aviso
		if json.Unmarshal(claro, &a) == nil && acepta(a) {
			return nil
		}
	}
	return fmt.Errorf("se cortó la conexión")
}

func (w *ventana) estado(rw http.ResponseWriter, r *http.Request) {
	o := make(chan vista, 1)
	w.mu.Lock()
	w.cierre.Stop()
	w.oyentes[o] = true
	o <- w.v
	w.mu.Unlock()
	defer func() {
		w.mu.Lock()
		delete(w.oyentes, o)
		if len(w.oyentes) == 0 {
			w.cierre.Reset(5 * time.Second)
		}
		w.mu.Unlock()
	}()
	rw.Header().Set("Content-Type", "text/event-stream")
	for {
		select {
		case <-r.Context().Done():
			return
		case v := <-o:
			fmt.Fprintf(rw, "data: %s\n\n", textoJSON(v))
			rw.(http.Flusher).Flush()
		}
	}
}

func (w *ventana) accion(f func() error) http.HandlerFunc {
	return func(rw http.ResponseWriter, r *http.Request) {
		if err := f(); err != nil {
			w.cambia(func(v *vista) { v.Error = "No se pudo: " + err.Error() })
		}
		rw.WriteHeader(http.StatusNoContent)
	}
}

func (w *ventana) quita() error {
	w.mu.Lock()
	if w.corta != nil {
		w.corta()
	}
	w.mu.Unlock()
	if err := desinstala(w.base, w.dir); err != nil {
		return err
	}
	w.cambia(func(v *vista) { *v = vista{Paso: "quitado"} })
	return nil
}

func (w *ventana) rutas(anfitrion, secreto string) http.Handler {
	m := http.NewServeMux()
	m.HandleFunc("GET /"+secreto+"/{$}", func(rw http.ResponseWriter, r *http.Request) {
		rw.Header().Set("Content-Type", "text/html; charset=utf-8")
		rw.Header().Set("Content-Security-Policy", "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'")
		rw.Header().Set("Referrer-Policy", "no-referrer")
		http.ServeFileFS(rw, r, archivos, "ventana.html")
	})
	m.Handle("GET /"+secreto+"/escenas/", http.StripPrefix("/"+secreto, http.FileServerFS(archivos)))
	m.HandleFunc("GET /"+secreto+"/estado", w.estado)
	m.HandleFunc("POST /"+secreto+"/conectar", w.accion(w.conecta))
	m.HandleFunc("POST /"+secreto+"/quitar", w.accion(w.quita))
	return http.HandlerFunc(func(rw http.ResponseWriter, r *http.Request) {
		if r.Host != anfitrion {
			http.NotFound(rw, r)
			return
		}
		m.ServeHTTP(rw, r)
	})
}

func abreVentana(base, dir string) error {
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return err
	}
	b := make([]byte, 16)
	rand.Read(b)
	secreto, anfitrion := hex.EncodeToString(b), l.Addr().String()
	_, err = leeConfig(dir)
	w := &ventana{base: base, dir: dir, v: vista{Paso: "inicio", Instalado: err == nil}, oyentes: map[chan vista]bool{}}
	s := &http.Server{Handler: w.rutas(anfitrion, secreto)}
	w.cierre = time.AfterFunc(2*time.Minute, func() { s.Close() })
	url := "http://" + anfitrion + "/" + secreto + "/"
	if err := abreNavegador(url); err != nil {
		return err
	}
	if err := s.Serve(l); err != http.ErrServerClosed {
		return err
	}
	return nil
}

func abreNavegador(url string) error {
	switch runtime.GOOS {
	case "windows":
		return exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
	case "darwin":
		return exec.Command("open", url).Start()
	}
	return exec.Command("xdg-open", strings.TrimSpace(url)).Start()
}
