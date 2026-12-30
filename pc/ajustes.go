package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
)

var eventosDelGato = []string{"UserPromptSubmit", "PreToolUse", "PostToolUse", "PostToolUseFailure", "Notification", "Stop", "StopFailure", "SessionEnd"}

type campo struct {
	clave string
	valor json.RawMessage
}

// Conserva el orden y el texto de lo que no es del gato.
func leeObjeto(b []byte) (r []campo, err error) {
	d := json.NewDecoder(bytes.NewReader(b))
	if t, err := d.Token(); err != nil || t != json.Delim('{') {
		return nil, errors.New("se esperaba un objeto")
	}
	for d.More() {
		k, err := d.Token()
		if err != nil {
			return nil, err
		}
		c := campo{clave: k.(string)}
		if err := d.Decode(&c.valor); err != nil {
			return nil, err
		}
		r = append(r, c)
	}
	if _, err := d.Token(); err != nil {
		return nil, err
	}
	if _, err := d.Token(); err != io.EOF {
		return nil, errors.New("sobra texto al final")
	}
	return r, nil
}

func escribeObjeto(cs []campo) json.RawMessage {
	var b bytes.Buffer
	b.WriteByte('{')
	for i, c := range cs {
		if i > 0 {
			b.WriteByte(',')
		}
		b.Write(textoJSON(c.clave))
		b.WriteByte(':')
		b.Write(c.valor)
	}
	b.WriteByte('}')
	return b.Bytes()
}

func escribeLista(xs []json.RawMessage) json.RawMessage {
	return append(append([]byte{'['}, bytes.Join(asBytes(xs), []byte{','})...), ']')
}

func asBytes(xs []json.RawMessage) [][]byte {
	r := make([][]byte, len(xs))
	for i, x := range xs {
		r[i] = x
	}
	return r
}

func textoJSON(v any) []byte {
	var b bytes.Buffer
	e := json.NewEncoder(&b)
	e.SetEscapeHTML(false)
	e.Encode(v)
	return bytes.TrimSpace(b.Bytes())
}

func pon(cs []campo, clave string, v json.RawMessage) []campo {
	for i := range cs {
		if cs[i].clave == clave {
			cs[i].valor = v
			return cs
		}
	}
	return append(cs, campo{clave, v})
}

func quita(cs []campo, clave string) []campo {
	var r []campo
	for _, c := range cs {
		if c.clave != clave {
			r = append(r, c)
		}
	}
	return r
}

func busca(cs []campo, clave string) json.RawMessage {
	for _, c := range cs {
		if c.clave == clave {
			return c.valor
		}
	}
	return nil
}

func esDelGato(hook json.RawMessage) bool {
	var h struct {
		Command string `json:"command"`
	}
	json.Unmarshal(hook, &h)
	return strings.Contains(strings.ReplaceAll(h.Command, `\`, "/"), "/gato/gato")
}

func sinGato(grupos json.RawMessage) ([]json.RawMessage, error) {
	var gs, r []json.RawMessage
	if err := json.Unmarshal(grupos, &gs); err != nil {
		return nil, err
	}
	for _, g := range gs {
		cs, err := leeObjeto(g)
		if err != nil {
			return nil, err
		}
		var hs, quedan []json.RawMessage
		if json.Unmarshal(busca(cs, "hooks"), &hs) != nil {
			r = append(r, g)
			continue
		}
		for _, h := range hs {
			if !esDelGato(h) {
				quedan = append(quedan, h)
			}
		}
		switch {
		case len(quedan) == len(hs):
			r = append(r, g)
		case len(quedan) > 0:
			r = append(r, escribeObjeto(pon(cs, "hooks", escribeLista(quedan))))
		}
	}
	return r, nil
}

// exe vacío: solo quita los hooks del gato.
func cambiaAjustes(original []byte, exe string) ([]byte, error) {
	b := bytes.TrimSpace(bytes.TrimPrefix(original, []byte("\xef\xbb\xbf")))
	if len(b) == 0 {
		b = []byte("{}")
	}
	raiz, err := leeObjeto(b)
	if err != nil {
		return nil, err
	}
	var hooks []campo
	if v := busca(raiz, "hooks"); v != nil {
		if hooks, err = leeObjeto(v); err != nil {
			return nil, fmt.Errorf("hooks: %w", err)
		}
	}
	var limpios []campo
	for _, c := range hooks {
		gs, err := sinGato(c.valor)
		if err != nil {
			return nil, fmt.Errorf("%s: %w", c.clave, err)
		}
		if len(gs) > 0 {
			limpios = append(limpios, campo{c.clave, escribeLista(gs)})
		}
	}
	if exe != "" {
		for _, ev := range eventosDelGato {
			var gs []json.RawMessage
			json.Unmarshal(busca(limpios, ev), &gs)
			limpios = pon(limpios, ev, escribeLista(append(gs, grupoDelGato(ev, exe))))
		}
	}
	if len(limpios) > 0 {
		raiz = pon(raiz, "hooks", escribeObjeto(limpios))
	} else {
		raiz = quita(raiz, "hooks")
	}
	var r bytes.Buffer
	if err := json.Indent(&r, escribeObjeto(raiz), "", "  "); err != nil {
		return nil, err
	}
	r.WriteByte('\n')
	return r.Bytes(), nil
}

func grupoDelGato(ev, exe string) json.RawMessage {
	type hook struct {
		Type    string   `json:"type"`
		Command string   `json:"command"`
		Args    []string `json:"args"`
		Async   bool     `json:"async,omitempty"`
		Timeout int      `json:"timeout,omitempty"`
	}
	h := hook{"command", filepath.ToSlash(exe), []string{"aviso"}, true, 0}
	if ev == "SessionEnd" {
		h.Async, h.Timeout = false, 8
	}
	return textoJSON(map[string][]hook{"hooks": {h}})
}

func carpetaClaude() (string, error) {
	if d := os.Getenv("CLAUDE_CONFIG_DIR"); d != "" {
		return d, nil
	}
	casa, err := os.UserHomeDir()
	return filepath.Join(casa, ".claude"), err
}

func guardaAjustes(base, exe string) error {
	ruta := filepath.Join(base, "settings.json")
	original, err := os.ReadFile(ruta)
	if err != nil && !os.IsNotExist(err) {
		return err
	}
	nuevo, err := cambiaAjustes(original, exe)
	if err != nil {
		return fmt.Errorf("tu settings.json tiene un error y no lo toqué (%w)", err)
	}
	if len(original) > 0 && !bytes.Contains(original, []byte("/gato/gato")) {
		if err := os.WriteFile(ruta+".antes-del-gato", original, 0o600); err != nil {
			return err
		}
	}
	return os.WriteFile(ruta, nuevo, 0o600)
}
