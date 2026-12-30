# Gato de código

Un gato negro tuerto en pixel art que vive en un widget de Android y te muestra qué está haciendo Claude Code en tu computadora. Si Claude necesita un permiso, el gato te llama; al tocarlo se abre la app de Claude.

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

Necesitas Claude Code, Node 18 o más nuevo y la app gratuita [ntfy](https://ntfy.sh).

1. Descarga `gato-de-codigo.apk` de la sección Releases e instálalo en tu teléfono.
2. En la app, toca **Instalar ntfy**, ábrela una vez y permítele funcionar en segundo plano.
3. Regresa al gato, toca **Conectar** y luego **Mandármelo a la compu**.
4. Descarga este repositorio en tu computadora y corre el comando dentro de `compu/`:

   ```
   node instalar.js "https://ntfy.sh/up...?up=1"
   ```

5. Agrega el widget desde la app o desde la pantalla de inicio.

El instalador agrega 8 hooks a `~/.claude/settings.json`, conserva los que ya tengas y guarda una copia. Para quitarlo: `node instalar.js --quitar`.

## Cómo viaja un aviso

```
Claude Code -> hook -> gato.js -> ntfy -> app ntfy del teléfono -> widget
```

## Privacidad

- Salen de tu computadora el estado, un texto corto fijo o el nombre del archivo que se edita, y la hora. Nunca código, comandos ni rutas.
- Pasan por el servidor de ntfy que uses; por defecto, ntfy.sh.
- El enlace funciona como contraseña: quien lo tenga puede mover a tu gato. No lo publiques.

## Límites

- ntfy.sh gratis permite 250 avisos al día. El gato reserva los últimos para permisos y finales. Con un servidor propio de ntfy no aplica su tope.
- El gato avisa de un permiso unos 6 segundos después de que aparece. No lo aprueba: para autorizar desde el teléfono activa `/remote-control` en Claude Code.
- Si interrumpes a Claude, el gato se queda en su último estado hasta el siguiente mensaje.

## Compilar

En Linux o WSL con Ubuntu. Los paquetes están en el encabezado de `build.sh`; además se usan Playwright y Pillow de Python para dibujar los cuadros.

```
./build.sh
```

La primera vez crea tu propia llave, `firma.jks`. Guárdala y no la subas: sin ella no podrás instalar versiones nuevas encima de la anterior. Un APK con otra llave tampoco se instala encima del de Releases.

Pruebas de la parte de la computadora: `node pruebas/hooks.js`. En Windows, desde Git Bash.

## Aviso

Proyecto independiente, sin relación con Anthropic, ntfy ni Samsung. Claude y Claude Code son marcas de Anthropic. El gato es un personaje propio.

## Licencia

Copyright (C) 2026 ThaiRax84

Software libre bajo la [Licencia Pública General de GNU, versión 3](LICENSE). Puedes usarlo, cambiarlo y compartirlo; si distribuyes una versión modificada, publica su código con la misma licencia. Se entrega sin garantía.
