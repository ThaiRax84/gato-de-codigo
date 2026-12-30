package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"strings"
)

const letras = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
const largoCodigo = 12

func nuevoCodigo() string {
	b := make([]byte, largoCodigo)
	rand.Read(b)
	for i := range b {
		b[i] = letras[b[i]%32]
	}
	return string(b)
}

func limpiaCodigo(s string) (string, bool) {
	var r strings.Builder
	for _, c := range strings.ToUpper(s) {
		switch c {
		case 'O':
			c = '0'
		case 'I', 'L':
			c = '1'
		case '-', ' ':
			continue
		}
		if !strings.ContainsRune(letras, c) {
			return "", false
		}
		r.WriteRune(c)
	}
	return r.String(), r.Len() == largoCodigo
}

func tema(codigo string) string {
	h := sha256.Sum256([]byte("tema:" + codigo))
	return "gato" + hex.EncodeToString(h[:12])
}

func candadoDe(codigo string) cipher.AEAD {
	k := sha256.Sum256([]byte("llave:" + codigo))
	b, _ := aes.NewCipher(k[:])
	g, _ := cipher.NewGCM(b)
	return g
}

func cifra(codigo string, claro []byte) string {
	iv := make([]byte, 12)
	rand.Read(iv)
	return hex.EncodeToString(candadoDe(codigo).Seal(iv, iv, claro, nil))
}

func descifra(codigo, texto string) ([]byte, error) {
	b, err := hex.DecodeString(texto)
	if err != nil || len(b) < 12 {
		return nil, errors.New("mensaje ilegible")
	}
	return candadoDe(codigo).Open(nil, b[:12], b[12:], nil)
}
