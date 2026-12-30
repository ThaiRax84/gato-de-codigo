package main

import (
	"io"
	"os"
	"path/filepath"
	"runtime"
)

func rutaExe(dir string) string {
	if runtime.GOOS == "windows" {
		return filepath.Join(dir, "gato.exe")
	}
	return filepath.Join(dir, "gato")
}

func copiaExe(destino string) error {
	yo, err := os.Executable()
	if err != nil {
		return err
	}
	if a, err := os.Stat(yo); err == nil {
		if b, err := os.Stat(destino); err == nil && os.SameFile(a, b) {
			return nil
		}
	}
	de, err := os.Open(yo)
	if err != nil {
		return err
	}
	defer de.Close()
	// Windows no deja sobrescribir un programa en uso, pero sí cambiarle el nombre.
	os.Remove(destino + ".viejo")
	if err := os.Rename(destino, destino+".viejo"); err != nil && !os.IsNotExist(err) {
		return err
	}
	a, err := os.OpenFile(destino, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return err
	}
	if _, err := io.Copy(a, de); err != nil {
		a.Close()
		return err
	}
	return a.Close()
}

func instala(base, dir string) (config, error) {
	c, err := leeConfig(dir)
	if err != nil {
		c = config{nuevoCodigo(), ntfyPublico}
	}
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return c, err
	}
	if err := copiaExe(rutaExe(dir)); err != nil {
		return c, err
	}
	if err := os.WriteFile(filepath.Join(dir, "config.json"), textoJSON(c), 0o600); err != nil {
		return c, err
	}
	if err := guardaAjustes(base, rutaExe(dir)); err != nil {
		return c, err
	}
	os.Remove(filepath.Join(dir, "gato.js"))
	return c, nil
}

func desinstala(base, dir string) error {
	if err := guardaAjustes(base, ""); err != nil {
		return err
	}
	for _, f := range []string{"config.json", "estado.json", "gato.js"} {
		if err := os.Remove(filepath.Join(dir, f)); err != nil && !os.IsNotExist(err) {
			return err
		}
	}
	// El programa puede estar en uso si se abrió desde aquí; sin hooks ya no hace nada.
	os.RemoveAll(dir)
	return nil
}
