package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"time"
)

type config struct {
	Codigo   string `json:"codigo"`
	Servidor string `json:"servidor"`
}

type aviso struct {
	V int    `json:"v"`
	E string `json:"e,omitempty"`
	D string `json:"d,omitempty"`
	T int64  `json:"t"`
	Q int    `json:"q,omitempty"`
	H int    `json:"h,omitempty"`
}

type marca struct {
	E string `json:"e"`
	D string `json:"d"`
	T int64  `json:"t"`
}

type estado struct {
	Dia    string           `json:"dia"`
	N      int              `json:"n"`
	Ses    map[string]marca `json:"ses"`
	Ult    marca            `json:"ult"`
	Espera int64            `json:"espera"`
}

type evento struct {
	Nombre  string          `json:"hook_event_name"`
	Sesion  string          `json:"session_id"`
	Agente  string          `json:"agent_id"`
	Tool    string          `json:"tool_name"`
	Tipo    string          `json:"notification_type"`
	Entrada json.RawMessage `json:"tool_input"`
}

type ritmo struct {
	limite, limiteRutina       int
	pausa, pausaDetalle, viejo time.Duration
}

const sinLimite = 1 << 30

var pruebas = regexp.MustCompile(`\b(?:(?:npm|pnpm|yarn|bun)\s+(?:run\s+)?test|jest|vitest|pytest|ctest|phpunit|rspec|playwright\s+test|cypress\s+run|go\s+test|cargo\s+test|dotnet\s+test|mvn\s.*\btest|gradlew?\s.*\btest|make\s+(?:test|check)|node\s+--test|python3?\s+-m\s+(?:pytest|unittest))\b`)

func ritmoDe(servidor string) ritmo {
	r := ritmo{sinLimite, sinLimite, 5 * time.Second, 5 * time.Second, 2 * time.Hour}
	if servidor == ntfyPublico {
		// ntfy.sh gratis admite 250 al día: el final se reserva para permisos y cierres.
		r = ritmo{245, 170, 12 * time.Second, 48 * time.Second, 2 * time.Hour}
	}
	return r
}

func en(s string, lista ...string) bool {
	for _, x := range lista {
		if s == x {
			return true
		}
	}
	return false
}

func nombreCorto(ruta string) string {
	r := []rune(ruta[strings.LastIndexAny(ruta, `/\`)+1:])
	if len(r) > 60 {
		r = r[:60]
	}
	return string(r)
}

func traduce(ev evento, antes string) (e, d string) {
	if antes == "permiso" && ev.Agente != "" {
		return "", ""
	}
	switch ev.Nombre {
	case "UserPromptSubmit":
		return "piensa", "Leyendo tu mensaje"
	case "PreToolUse":
		return traduceTool(ev)
	case "PostToolUse", "PostToolUseFailure":
		if antes == "permiso" {
			return "piensa", "Siguiendo"
		}
	case "Notification":
		if ev.Tipo == "permission_prompt" {
			return "permiso", "Necesita tu permiso"
		}
		if en(ev.Tipo, "elicitation_dialog", "elicitation_url_dialog", "agent_needs_input") {
			return "permiso", "Tiene una pregunta"
		}
	case "Stop":
		return "listo", "Terminó de responder"
	case "StopFailure":
		return "permiso", "Se detuvo por un error"
	case "SessionEnd":
		return "duerme", "Sin sesión activa"
	}
	return "", ""
}

func traduceTool(ev evento) (e, d string) {
	var i struct {
		Archivo  string `json:"file_path"`
		Cuaderno string `json:"notebook_path"`
		Comando  string `json:"command"`
	}
	json.Unmarshal(ev.Entrada, &i)
	switch {
	case en(ev.Tool, "Edit", "Write", "MultiEdit", "NotebookEdit"):
		if n := nombreCorto(i.Archivo + i.Cuaderno); n != "" {
			return "escribe", n
		}
		return "escribe", "un archivo"
	case en(ev.Tool, "Bash", "PowerShell"):
		if pruebas.MatchString(i.Comando) {
			return "prueba", "Corriendo las pruebas"
		}
		return "piensa", "Ejecutando un comando"
	case ev.Tool == "AskUserQuestion":
		return "permiso", "Tiene una pregunta"
	case en(ev.Tool, "Read", "Grep", "Glob"):
		return "piensa", "Leyendo el proyecto"
	case en(ev.Tool, "WebSearch", "WebFetch"):
		return "piensa", "Buscando en la web"
	}
	return "piensa", "Trabajando"
}

func conCandado(dir string, f func(*estado)) error {
	candado := filepath.Join(dir, "candado")
	for k := 0; k < 60; k++ {
		if os.Mkdir(candado, 0o700) == nil {
			break
		}
		if s, err := os.Stat(candado); err == nil && time.Since(s.ModTime()) > 3*time.Second {
			os.Remove(candado)
		}
		time.Sleep(20 * time.Millisecond)
	}
	defer os.Remove(candado)

	var s estado
	ruta := filepath.Join(dir, "estado.json")
	if b, err := os.ReadFile(ruta); err == nil {
		json.Unmarshal(b, &s)
	}
	if hoy := time.Now().Format("2006-01-02"); s.Dia != hoy {
		s.Dia, s.N = hoy, 0
	}
	if s.Ses == nil {
		s.Ses = map[string]marca{}
	}
	f(&s)
	b, err := json.Marshal(s)
	if err != nil {
		return err
	}
	tmp := fmt.Sprintf("%s.%d", ruta, os.Getpid())
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, ruta)
}

// Con varias sesiones manda el permiso pendiente; si no hay, lo último que pasó.
func visible(s *estado, ahora int64, viejo time.Duration) marca {
	ultimo, permiso := marca{E: "duerme", D: "Sin sesión activa"}, marca{}
	for id, m := range s.Ses {
		if ahora-m.T > viejo.Milliseconds() {
			delete(s.Ses, id)
			continue
		}
		if m.T > ultimo.T {
			ultimo = m
		}
		if m.E == "permiso" && ahora-m.T < 600000 && m.T > permiso.T {
			permiso = m
		}
	}
	if permiso.E != "" {
		return permiso
	}
	return ultimo
}

func manda(c config, a aviso, guardar bool) error {
	a.V, a.T = 1, time.Now().UnixMilli()
	claro, err := json.Marshal(a)
	if err != nil {
		return err
	}
	ctx, fin := context.WithTimeout(context.Background(), 6*time.Second)
	defer fin()
	q, err := http.NewRequestWithContext(ctx, "POST", c.Servidor+"/"+tema(c.Codigo), strings.NewReader(cifra(c.Codigo, claro)))
	if err != nil {
		return err
	}
	if !guardar {
		q.Header.Set("Cache", "no")
	}
	r, err := http.DefaultClient.Do(q)
	if err != nil {
		return err
	}
	defer r.Body.Close()
	if r.StatusCode != http.StatusOK {
		return fmt.Errorf("el servidor de avisos respondió %d", r.StatusCode)
	}
	return nil
}

func leeConfig(dir string) (c config, err error) {
	b, err := os.ReadFile(filepath.Join(dir, "config.json"))
	if err != nil {
		return c, err
	}
	if err = json.Unmarshal(b, &c); err != nil {
		return c, err
	}
	if _, ok := limpiaCodigo(c.Codigo); !ok || c.Servidor == "" {
		return config{}, errors.New("configuración incompleta")
	}
	return c, nil
}

func atiende(dir string, entrada io.Reader, r *ritmo) error {
	c, err := leeConfig(dir)
	if err != nil {
		return err
	}
	if r == nil {
		x := ritmoDe(c.Servidor)
		r = &x
	}
	var ev evento
	if err := json.NewDecoder(entrada).Decode(&ev); err != nil {
		return err
	}
	var m marca
	var falta time.Duration
	err = conCandado(dir, func(s *estado) { m, falta = decide(s, ev, r) })
	if err != nil || (m.E == "" && falta == 0) {
		return err
	}
	if falta > 0 {
		time.Sleep(falta)
		err = conCandado(dir, func(s *estado) {
			s.Espera = 0
			ahora := time.Now().UnixMilli()
			if x := visible(s, ahora, r.viejo); x.E != s.Ult.E || x.D != s.Ult.D {
				m = x
				s.Ult = marca{x.E, x.D, ahora}
				s.N++
			}
		})
		if err != nil || m.E == "" {
			return err
		}
	}
	if err = manda(c, aviso{E: m.E, D: m.D}, true); err != nil {
		conCandado(dir, func(s *estado) { s.Ult = marca{}; s.N = max(0, s.N-1) })
	}
	return err
}

func decide(s *estado, ev evento, r *ritmo) (m marca, falta time.Duration) {
	id, ahora := ev.Sesion, time.Now().UnixMilli()
	e, d := traduce(ev, s.Ses[id].E)
	if e == "" {
		return
	}
	if e == "duerme" {
		delete(s.Ses, id)
	} else {
		s.Ses[id] = marca{e, d, ahora}
	}
	x, u := visible(s, ahora, r.viejo), s.Ult
	if x.E == u.E && x.D == u.D {
		return
	}
	urgente := x.E != u.E && (en(x.E, "permiso", "listo", "duerme") || en(u.E, "permiso", "listo", "duerme", ""))
	tope, pausa := r.limiteRutina, r.pausa
	if urgente {
		tope, pausa = r.limite, 0
	} else if x.E == u.E {
		pausa = r.pausaDetalle
	}
	if s.N >= tope {
		return
	}
	if f := time.Duration(u.T-ahora)*time.Millisecond + pausa; pausa > 0 && f > 0 {
		if s.Espera <= ahora {
			s.Espera, falta = ahora+f.Milliseconds(), f
		}
		return
	}
	s.Ult = marca{x.E, x.D, ahora}
	s.N++
	return x, 0
}
