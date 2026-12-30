package main

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"
)

const codigoPrueba = "ABCD2345WXYZ"

type servidor struct {
	*httptest.Server
	mu     sync.Mutex
	recibe []string
	crudo  []string
	falla  bool
}

func nuevoServidor(t *testing.T) *servidor {
	s := &servidor{}
	s.Server = httptest.NewServer(http.HandlerFunc(func(rw http.ResponseWriter, r *http.Request) {
		s.mu.Lock()
		defer s.mu.Unlock()
		if s.falla {
			rw.WriteHeader(429)
			return
		}
		b, _ := io.ReadAll(r.Body)
		claro, err := descifra(codigoPrueba, string(b))
		if err != nil || r.URL.Path != "/"+tema(codigoPrueba) {
			t.Errorf("mensaje ajeno en %s: %v", r.URL.Path, err)
			return
		}
		var a aviso
		json.Unmarshal(claro, &a)
		s.recibe = append(s.recibe, a.E+":"+a.D)
		s.crudo = append(s.crudo, string(b)+string(claro))
	}))
	t.Cleanup(s.Close)
	return s
}

func (s *servidor) toma() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	r := strings.Join(s.recibe, " | ")
	s.recibe = nil
	return r
}

func TestAvisos(t *testing.T) {
	s, dir := nuevoServidor(t), t.TempDir()
	os.WriteFile(filepath.Join(dir, "config.json"), textoJSON(config{codigoPrueba, s.URL}), 0o600)
	r := &ritmo{245, 170, 300 * time.Millisecond, 300 * time.Millisecond, 2 * time.Hour}
	ev := func(sesion, resto string) {
		atiende(dir, strings.NewReader(`{"session_id":"`+sesion+`",`+resto+`}`), r)
	}
	espera := func() { time.Sleep(350 * time.Millisecond) }
	pide := func(quiero string) {
		t.Helper()
		if hay := s.toma(); hay != quiero {
			t.Errorf("llegó %q, se esperaba %q", hay, quiero)
		}
	}

	ev("A", `"hook_event_name":"UserPromptSubmit","prompt":"secreto"`)
	pide("piensa:Leyendo tu mensaje")

	ev("A", `"hook_event_name":"PreToolUse","tool_name":"Edit","tool_input":{"file_path":"C:\\Users\\m\\secreto\\app.ts","new_string":"secreto"}`)
	pide("escribe:app.ts")

	espera()
	var g sync.WaitGroup
	for i := 0; i < 8; i++ {
		g.Add(1)
		go func() {
			defer g.Done()
			ev("A", fmt.Sprintf(`"hook_event_name":"PreToolUse","tool_name":"Edit","tool_input":{"file_path":"/a/%d.go"}`, i))
		}()
	}
	g.Wait()
	if n := strings.Count(s.toma(), "escribe:"); n < 1 || n > 2 {
		t.Errorf("8 eventos juntos mandaron %d avisos", n)
	}

	espera()
	ev("A", `"hook_event_name":"PreToolUse","tool_name":"Bash","tool_input":{"command":"cd x && npm run test -- --all"}`)
	pide("prueba:Corriendo las pruebas")
	ev("A", `"hook_event_name":"Notification","notification_type":"permission_prompt","message":"secreto"`)
	pide("permiso:Necesita tu permiso")
	ev("B", `"hook_event_name":"PreToolUse","tool_name":"Read"`)
	ev("A", `"hook_event_name":"PreToolUse","tool_name":"Read","agent_id":"z"`)
	pide("")
	ev("A", `"hook_event_name":"PostToolUse","tool_name":"Bash"`)
	pide("piensa:Siguiendo")

	s.falla = true
	ev("A", `"hook_event_name":"Stop"`)
	s.falla = false
	pide("")
	ev("A", `"hook_event_name":"Stop"`)
	pide("listo:Terminó de responder")
	ev("A", `"hook_event_name":"SessionEnd"`)
	ev("B", `"hook_event_name":"SessionEnd"`)
	if x := s.toma(); !strings.HasSuffix(x, "duerme:Sin sesión activa") {
		t.Errorf("al cerrar llegó %q", x)
	}

	if x := strings.Join(s.crudo, ""); strings.Contains(x, "secreto") {
		t.Error("salió algo privado")
	}
}

func TestReservaDelTope(t *testing.T) {
	s, dir := nuevoServidor(t), t.TempDir()
	os.WriteFile(filepath.Join(dir, "config.json"), textoJSON(config{codigoPrueba, s.URL}), 0o600)
	os.WriteFile(filepath.Join(dir, "estado.json"), []byte(fmt.Sprintf(`{"dia":%q,"n":170,"ult":{"e":"piensa","d":"x","t":1}}`, time.Now().Format("2006-01-02"))), 0o600)
	r := &ritmo{245, 170, time.Millisecond, time.Millisecond, 2 * time.Hour}
	atiende(dir, strings.NewReader(`{"session_id":"A","hook_event_name":"PreToolUse","tool_name":"Edit"}`), r)
	if x := s.toma(); x != "" {
		t.Errorf("pasó el tope de rutina: %q", x)
	}
	atiende(dir, strings.NewReader(`{"session_id":"A","hook_event_name":"Notification","notification_type":"permission_prompt"}`), r)
	if x := s.toma(); x != "permiso:Necesita tu permiso" {
		t.Errorf("el permiso no pasó: %q", x)
	}
}

func TestSinConfigurarNoHaceNada(t *testing.T) {
	dir := t.TempDir()
	os.WriteFile(filepath.Join(dir, "config.json"), []byte(`{"endpoint":"https://x"}`), 0o600)
	if atiende(dir, strings.NewReader(`{"hook_event_name":"Stop"}`), nil) == nil {
		t.Error("debía avisar que falta configuración")
	}
	if _, err := os.Stat(filepath.Join(dir, "estado.json")); err == nil {
		t.Error("contó un aviso que no salió")
	}
}

func TestAjustes(t *testing.T) {
	antes := `{
  "zeta": 1.50,
  "model": "opus",
  "hooks": {
    "Stop": [
      {
        "matcher": "a<b>&c",
        "hooks": [
          {
            "type": "command",
            "command": "echo mio"
          }
        ]
      }
    ],
    "SessionStart": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "node x"
          }
        ]
      }
    ]
  },
  "alfa": [
    1,
    2
  ]
}
`
	viejo := strings.Replace(antes, `"command": "echo mio"
          }`, `"command": "echo mio"
          },
          {
            "type": "command",
            "command": "node \"C:/Users/m/.claude/gato/gato.js\""
          }`, 1)
	exe := `C:\Users\Ana López\.claude\gato\gato.exe`
	con, err := cambiaAjustes([]byte("\xef\xbb\xbf"+viejo), exe)
	if err != nil {
		t.Fatal(err)
	}
	if n := strings.Count(string(con), "C:/Users/Ana López/.claude/gato/gato.exe"); n != len(eventosDelGato) {
		t.Errorf("quedaron %d hooks del gato", n)
	}
	if strings.Contains(string(con), "gato.js") {
		t.Error("siguió el hook de la versión anterior")
	}
	otra, _ := cambiaAjustes(con, exe)
	if string(otra) != string(con) {
		t.Error("instalar dos veces cambia el archivo")
	}
	sin, err := cambiaAjustes(con, "")
	if err != nil || string(sin) != antes {
		t.Errorf("al quitarlo no quedó igual: %v\n%s", err, sin)
	}
	if vacio, _ := cambiaAjustes(nil, exe); !json.Valid(vacio) {
		t.Error("sin archivo previo no sale un JSON válido")
	}
	for _, malo := range []string{"{malo", "[]", `{"hooks":[]}`, `{} x`} {
		if _, err := cambiaAjustes([]byte(malo), exe); err == nil {
			t.Errorf("aceptó %q", malo)
		}
	}
}

func TestCodigo(t *testing.T) {
	c := nuevoCodigo()
	if l, ok := limpiaCodigo(strings.ToLower(conGuiones(c))); !ok || l != c {
		t.Errorf("%q no regresó igual: %q", c, l)
	}
	if l, _ := limpiaCodigo("oil0-1234-5678"); l != "011012345678" {
		t.Errorf("letras confusas: %q", l)
	}
	for _, malo := range []string{"", "ABCD", "ABCD-2345-WXY!", "ABCD-2345-WXYZ-1"} {
		if _, ok := limpiaCodigo(malo); ok {
			t.Errorf("aceptó %q", malo)
		}
	}
	if _, err := descifra("000000000000", cifra(c, []byte("x"))); err == nil {
		t.Error("abrió con otro código")
	}
	// El mismo vector lo revisa pruebas/CodigoPrueba.java.
	if x := tema(codigoPrueba); x != "gato03752e51877b10e509f6e4f8" {
		t.Error(x)
	}
}

func TestVentana(t *testing.T) {
	var mu sync.Mutex
	var suscrito chan string
	ntfy := httptest.NewServer(http.HandlerFunc(func(rw http.ResponseWriter, r *http.Request) {
		if r.Method == "POST" {
			b, _ := io.ReadAll(r.Body)
			mu.Lock()
			defer mu.Unlock()
			if suscrito != nil {
				suscrito <- string(b)
			}
			return
		}
		mu.Lock()
		suscrito = make(chan string, 9)
		c := suscrito
		mu.Unlock()
		fmt.Fprintln(rw, `{"event":"open"}`)
		rw.(http.Flusher).Flush()
		for {
			select {
			case m := <-c:
				fmt.Fprintf(rw, "{\"event\":\"message\",\"message\":%q}\n", m)
				rw.(http.Flusher).Flush()
			case <-r.Context().Done():
				return
			}
		}
	}))
	defer ntfy.CloseClientConnections()
	base := t.TempDir()
	dir := filepath.Join(base, "gato")
	os.MkdirAll(dir, 0o700)
	os.WriteFile(filepath.Join(dir, "config.json"), textoJSON(config{codigoPrueba, ntfy.URL}), 0o600)
	os.WriteFile(filepath.Join(base, "settings.json"), []byte(`{"model":"opus"}`), 0o600)

	w := &ventana{base: base, dir: dir, v: vista{Paso: "inicio"}, oyentes: map[chan vista]bool{}, cierre: time.AfterFunc(time.Hour, func() {})}
	var web *httptest.Server
	web = httptest.NewServer(http.HandlerFunc(func(rw http.ResponseWriter, r *http.Request) {
		w.rutas(strings.TrimPrefix(web.URL, "http://"), "s3").ServeHTTP(rw, r)
	}))
	defer web.CloseClientConnections()

	for ruta, quiero := range map[string]int{"/s3/": 200, "/s3/escenas/espera.png": 200, "/": 404, "/otro/": 404} {
		if r, err := http.Get(web.URL + ruta); err != nil || r.StatusCode != quiero {
			t.Errorf("%s: %v %v", ruta, r.StatusCode, err)
		}
	}
	q, _ := http.NewRequest("GET", web.URL+"/s3/", nil)
	q.Host = "malo.example"
	if r, _ := http.DefaultClient.Do(q); r.StatusCode != 404 {
		t.Error("aceptó otro anfitrión")
	}

	http.Post(web.URL+"/s3/conectar", "", nil)
	paso := func() vista { w.mu.Lock(); defer w.mu.Unlock(); return w.v }
	if v := paso(); v.Paso != "codigo" || v.Codigo != "ABCD-2345-WXYZ" || v.QR == "" {
		t.Fatalf("%+v", v)
	}
	ctx, fin := context.WithTimeout(context.Background(), 5*time.Second)
	defer fin()
	for ctx.Err() == nil && paso().Paso != "listo" {
		manda(config{codigoPrueba, ntfy.URL}, aviso{H: 1}, false)
		time.Sleep(50 * time.Millisecond)
	}
	if paso().Paso != "listo" {
		t.Error("no vio el saludo del teléfono")
	}
	if b, _ := os.ReadFile(filepath.Join(base, "settings.json")); !strings.Contains(string(b), "/gato/gato") {
		t.Error("no instaló los hooks")
	}
	http.Post(web.URL+"/s3/quitar", "", nil)
	if b, _ := os.ReadFile(filepath.Join(base, "settings.json")); strings.Contains(string(b), "gato") {
		t.Error("no quitó los hooks")
	}
	if _, err := os.Stat(filepath.Join(dir, "config.json")); err == nil {
		t.Error("quedó el código guardado")
	}
}
