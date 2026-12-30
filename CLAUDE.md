# Gato de código

Widget de Android para el Galaxy Z Flip 8 de Máximo: un gato negro tuerto en pixel art, en su cuarto, que muestra qué está haciendo Claude Code en la PC. Sirve para trabajar desde el Flip o dejarlo en la mesa y notar cuando Claude pide un permiso que quedó en otra pestaña.

Háblale a Máximo en español, breve y directo. Di «PC», nunca «compu».

## Conectar un teléfono

Nadie debe usar la terminal ni pegar llaves: es una decisión de Máximo.

1. En la PC: abrir `Gato-para-Windows.exe` y tocar **Conectar**. Copia el programa a `~/.claude/gato/gato.exe`, agrega 8 hooks a `~/.claude/settings.json`, conserva los demás y deja copia en `settings.json.antes-del-gato`.
2. En el teléfono: escanear el QR, instalar el APK y tocar **Conectar con mi PC**. También se puede escribir en la app el código de 12 caracteres.
3. La app pide seguidos los permisos de notificaciones, batería y poner el widget. La ventana de la PC cambia sola a «Tu gato ya está conectado».

El código funciona como contraseña: no lo escribas en archivos del repo, commits ni registros. Se guarda solo en `~/.claude/gato/config.json` y en la app.

## Cómo funciona

Claude Code -> hook -> `~/.claude/gato/gato.exe aviso` -> ntfy.sh (cifrado) -> `Conexion.java` -> `Gato.cambia()` -> widget y modo mesa

| Evento | Estado |
|---|---|
| UserPromptSubmit | piensa |
| PreToolUse: Edit, Write, NotebookEdit | escribe (nombre del archivo) |
| PreToolUse: Bash con comando de pruebas | prueba |
| PreToolUse: AskUserQuestion; Notification: permission_prompt; StopFailure | permiso |
| Stop | listo |
| SessionEnd | duerme |

- Mensaje: `{"v":1,"e":"escribe","d":"app.ts","t":1790000000000}`. `q:1` es la PC preguntando si hay teléfono y `h:1` es el teléfono contestando.
- Del código salen el tema de ntfy (`gato` + 24 hex de SHA-256 de `tema:<código>`) y la llave AES-256-GCM (SHA-256 de `llave:<código>`). `pc/codigo.go` y `Codigo.java` deben dar lo mismo: las dos pruebas usan el mismo ejemplo.
- El aviso de permiso sale unos 6 segundos después de que aparece el diálogo, si no lo han contestado. Es a propósito.
- Tocar el gato abre la app de Claude. Autorizar desde ahí requiere Remote Control activo (`/remote-control`). El gato no aprueba permisos por sí mismo.

## Archivos

- `app/`: app de Android en Java, sin dependencias. `Gato.cambia()` es la única entrada para cambiar de estado; `Conexion.java` es el servicio que escucha a ntfy; `Mesa.java` es el modo mesa; `Principal.java` conecta y pide permisos; `Estado.java` tiene los seis estados.
- `pc/`: instalador y hook en Go, un solo `.exe`. `ventana.go` y `ventana.html` son la ventana; `ajustes.go` edita `settings.json` sin tocar lo ajeno; `avisos.go` traduce eventos y cuida el tope.
- `docs/`: página que abre el QR (GitHub Pages). El código viaja después del `#`, así que no llega al servidor.
- `gen/`: dibuja los cuadros (`gen.html`) y los exporta a PNG (`gen.py`, con Playwright y Pillow).
- `pruebas/CodigoPrueba.java`: comprueba el cifrado de la app; la corre `build.sh`. Las del instalador: `go test .` en `pc/`.
- `build.sh`: compila y firma. Solo Linux o WSL con Ubuntu; los paquetes están en su encabezado.
- `firma.jks`: llave de firma. Sin ella no se pueden instalar versiones nuevas encima. Está en `.gitignore`: no la subas ni la borres.

## Estado al 30 de diciembre de 2026

Versión 0.0.1 (publicada; APK interno 0.3): usaba la app ntfy y Node. Confirmada en el Flip 8 (One UI 9, Android 17) y Windows 11, incluido autorizar un permiso real desde el Flip con `/remote-control`.

Versión 0.0.2 (`versionCode` 4, sin publicar):
- Probado en la PC: instalador completo contra ntfy.sh real, sin tocar la configuración de Máximo; la app en Robolectric recibe, descifra y descarta avisos falsos o atrasados; cifrado cruzado entre Go y Java; firma igual a la 0.3.
- Sin confirmar en el Flip: que «Modo mesa» abra en la pantalla externa con el teléfono cerrado, que siga encendida, que la conexión aguante horas en reposo y la cadena de permisos.
- Sin confirmar desde antes: que «Gato externa, tira» ocupe una sola fila y cómo se ve con Always On Display.
- El QR necesita el merge, GitHub Pages activado sobre `docs/` y una release con `gato-de-codigo.apk` y `Gato-para-Windows.exe`. Mientras tanto se escribe el código a mano.

Quien venga de la 0.0.1 debe actualizar el APK y abrir el instalador nuevo: quita los hooks viejos y da un código nuevo. Ya no hace falta la app ntfy.

Limitación conocida: si Máximo interrumpe a Claude, el gato se queda en su último estado hasta el siguiente mensaje.

## Si algo falla

- La app dice «Buscando a tu PC»: es el internet del teléfono o ntfy.sh.
- La app dice «Conectado» pero el gato no se mueve: ver `/hooks` en Claude Code y reiniciarlo. Si no están los hooks, abrir el instalador otra vez.
- Los avisos llegan tarde con la pantalla apagada: quitarle a la app la restricción de batería y sacarla de «Apps en suspensión».
- `~/.claude/gato/estado.json` guarda el último estado y cuántos avisos van en el día.

## Después: quitar el límite de 250 avisos al día

Es de ntfy.sh gratis; un servidor propio no trae tope diario. `gato.exe` ya usa el campo `servidor` de `config.json` y quita su límite, pero la app todavía apunta siempre a ntfy.sh: falta que reciba el servidor junto con el código. También haría falta Tailscale en la PC y en el Flip. Pedir el visto bueno de Máximo para instalar programas.

## Decisiones ya tomadas

- Personaje propio. No usar ni imitar la mascota de Claude: es de Anthropic.
- El ojo que falta es el izquierdo del gato (a la derecha de quien mira).
- Nunca mandar código, comandos ni rutas; solo estado, nombre del archivo y hora.
- Los botones para aprobar desde el gato quedan para después, y solo para acciones de bajo riesgo.
- Sin app ntfy ni Node: el gato escucha por sí mismo y el instalador es un solo archivo.
- Un widget no puede mantener encendida la pantalla; por eso el modo mesa es una pantalla aparte de la app.
