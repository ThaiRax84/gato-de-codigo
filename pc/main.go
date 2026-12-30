package main

import (
	"os"
	"path/filepath"
)

const ntfyPublico = "https://ntfy.sh"

func main() {
	base, err := carpetaClaude()
	if err != nil {
		os.Exit(1)
	}
	dir := filepath.Join(base, "gato")
	if len(os.Args) > 1 && os.Args[1] == "aviso" {
		// Un aviso que falla no debe estorbar a Claude Code.
		atiende(dir, os.Stdin, nil)
		return
	}
	if err := abreVentana(base, dir); err != nil {
		os.Exit(1)
	}
}
