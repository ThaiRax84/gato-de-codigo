# Gato de código

Un gato negro tuerto en pixel art que vive en un widget de Android y te muestra qué está haciendo Claude Code en tu PC. Si Claude necesita un permiso, el gato te llama; al tocarlo se abre la app de Claude.

Hecho para el Galaxy Z Flip 8, con widgets para la pantalla de inicio y la pantalla externa. Pide Android 8 o más nuevo; solo se ha probado en ese teléfono.

## Estados

| Claude Code | El gato |
|---|---|
| Recibe tu mensaje, lee o corre un comando | Piensa y camina por su cuarto |
| Edita un archivo | Escribe en su escritorio |
| Corre pruebas | Las mira en la tele |
| Pide permiso, pregunta o se detiene por un error | Te llama: "¡Te necesito!" |
| Termina | Festeja |
| Se cierra la sesión | Duerme |

## Instalación

1. En tu PC con Windows, descarga **Gato-para-Windows.exe** de [Releases](https://github.com/ThaiRax84/gato-de-codigo/releases/latest), ábrelo y toca **Conectar**.
2. Escanea el código QR con la cámara de tu teléfono. Te lleva a descargar el gato y a conectarlo.
3. En la app, toca **Conectar** y acepta los permisos, que salen uno tras otro.

No hace falta usar la terminal ni instalar otra app. Si no puedes escanear, instala `gato-de-codigo.apk` en el teléfono y escribe el código de 12 letras y números que muestra la PC.

El instalador no está firmado, así que Windows puede mostrar un aviso: **Más información > Ejecutar de todas formas**.

Agrega 8 hooks a `~/.claude/settings.json`, conserva los que ya tengas y guarda una copia en `settings.json.antes-del-gato`. Para quitarlo, abre el instalador otra vez y toca **Quitar el gato de esta PC**.

### Permisos del teléfono

| Permiso | Para qué |
|---|---|
| Notificaciones | Android exige un aviso fijo mientras el gato escucha a tu PC |
| Funcionar sin restricción de batería | Que los avisos lleguen con el teléfono en reposo |
| Poner el widget | Dejarlo en tu pantalla de inicio |

## Modo mesa

El cuarto del gato a pantalla completa, con brillo bajo y sin que se apague la pantalla. Cuando Claude te necesita, sube el brillo. Está pensado para la pantalla externa de un Flip cerrado: toca **Modo mesa** en el widget externo. También se abre desde la app.

Gasta batería, así que conviene tener el teléfono en el cargador.

## Cómo viaja un aviso

```
Claude Code -> hook -> gato.exe -> ntfy.sh (cifrado) -> app del gato -> widget y modo mesa
```

El código de 12 letras y números nace en tu PC. De él salen el canal de ntfy y la llave de cifrado.

## Privacidad

- Salen de tu PC el estado, un texto corto fijo o el nombre del archivo que se edita, y la hora. Nunca código, comandos ni rutas.
- Van cifrados con AES-256-GCM: ntfy.sh los transporta, pero no puede leerlos. Sí ve tu dirección IP y a qué hora hay avisos.
- El código funciona como contraseña: quien lo tenga puede leer los avisos y mover a tu gato. No lo publiques.

## Límites

- El instalador es solo para Windows.
- ntfy.sh gratis permite 250 avisos al día. El gato reserva los últimos para permisos y finales.
- El gato avisa de un permiso unos 6 segundos después de que aparece. No lo aprueba: para autorizar desde el teléfono activa `/remote-control` en Claude Code.
- Si interrumpes a Claude, el gato se queda en su último estado hasta el siguiente mensaje.

## Compilar

- **App:** `./build.sh`, en Linux o WSL con Ubuntu. Los paquetes están en su encabezado. La primera vez crea tu propia llave, `firma.jks`: guárdala y no la subas, porque sin ella no podrás instalar versiones nuevas encima. Un APK con otra llave tampoco se instala encima del de Releases.
- **Instalador:** con Go 1.23 o más nuevo, dentro de `pc/`: `GOOS=windows go build -trimpath -ldflags "-s -w -H windowsgui" -o ../out/Gato-para-Windows.exe .`
- **Dibujos:** `python gen/gen.py`, con Playwright y Pillow.

Pruebas del instalador: `go test .` dentro de `pc/`. `build.sh` comprueba que la app y la PC cifren igual.

## Aviso

Proyecto independiente, sin relación con Anthropic, ntfy ni Samsung. Claude y Claude Code son marcas de Anthropic. El gato es un personaje propio.

## Licencia

Copyright (C) 2026 ThaiRax84

Software libre bajo la [Licencia Pública General de GNU, versión 3](LICENSE). Puedes usarlo, cambiarlo y compartirlo; si distribuyes una versión modificada, publica su código con la misma licencia. Se entrega sin garantía.

El instalador incluye código de terceros con licencia BSD: ver [pc/TERCEROS.txt](pc/TERCEROS.txt).
