# Gato de código

Widget de Android para el Galaxy Z Flip 8 de Máximo: un gato negro tuerto en pixel art, en su cuarto, que muestra qué está haciendo Claude Code en la compu. Sirve para trabajar desde el Flip o dejarlo en la mesa y notar cuando Claude pide un permiso que quedó en otra pestaña.

Háblale a Máximo en español, breve y directo.

## Conectar un teléfono

1. En el teléfono: instalar el APK de la release, abrir la app, **Instalar ntfy**, abrirla una vez, permitirle funcionar en segundo plano y regresar a tocar **Conectar**.
2. En la app, **Mandármelo a la compu** o **Copiar comando para la compu**.
3. En la compu, con Node 18 o más nuevo, correr ese comando desde `compu/`. Agrega 8 hooks a `~/.claude/settings.json`, conserva los demás y deja copia en `settings.json.antes-del-gato`. Antes de correrlo por Máximo, explícaselo y espera su sí.
4. El instalador manda una prueba de unos 25 segundos. Claude Code toma los hooks sin reiniciar; si no, ciérralo y ábrelo.

El enlace funciona como contraseña: no lo escribas en archivos del repo, commits ni registros. Se guarda solo en `~/.claude/gato/config.json`.

## Cómo funciona

Claude Code -> hook -> `~/.claude/gato/gato.js` -> ntfy -> app ntfy del Flip -> UnifiedPush -> app del gato -> widget

| Evento | Estado |
|---|---|
| UserPromptSubmit | piensa |
| PreToolUse: Edit, Write, NotebookEdit | escribe (nombre del archivo) |
| PreToolUse: Bash con comando de pruebas | prueba |
| PreToolUse: AskUserQuestion; Notification: permission_prompt; StopFailure | permiso |
| Stop | listo |
| SessionEnd | duerme |

- Mensaje: `{"v":1,"e":"escribe","d":"app.ts","t":1790000000000}`.
- El aviso de permiso sale unos 6 segundos después de que aparece el diálogo, si no lo han contestado. Es a propósito.
- Tocar el gato abre la app de Claude. Autorizar desde ahí requiere Remote Control activo (`/remote-control`). El gato no aprueba permisos por sí mismo.

## Archivos

- `app/`: app de Android en Java, sin dependencias ni permiso de internet. `Gato.cambia()` es la única entrada para cambiar de estado; `Push.java` recibe los avisos y revisa el token; `Estado.java` tiene los seis estados.
- `gen/`: dibuja los cuadros (`gen.html`) y los exporta a PNG (`gen.py`, con Playwright y Pillow).
- `compu/`: `gato.js` (hook), `instalar.js` (instala o quita con `--quitar`) y `LEEME.md`.
- `pruebas/hooks.js`: prueba el instalador y el hook contra un servidor local, sin tocar la configuración real. `node pruebas/hooks.js`. Usa `sh`, así que en Windows córrelo desde Git Bash.
- `build.sh`: compila y firma. Solo Linux o WSL con Ubuntu; los paquetes están en su encabezado.
- `firma.jks`: llave de firma. Sin ella no se pueden instalar versiones nuevas encima. Está en `.gitignore`: no la subas ni la borres.

## Estado al 30 de diciembre de 2026

Confirmado en el Flip 8 (One UI 9, Android 17) y Windows 11:
- El APK 0.3 recibe avisos reales por ntfy.sh y el gato cambia de estado.
- El instalador y `pruebas/hooks.js` funcionan en Windows.
- Un permiso real pone al gato en "¡Te necesito!", tocarlo abre Claude y se autoriza desde ahí con `/remote-control`.

Sin confirmar:
- Que "Gato externa, tira" ocupe una sola fila sin espacio negro alrededor.
- Cómo se ve el gato con Always On Display.
- `gen/gen.py` ya no usa rutas fijas; falta compilar un APK con ese cambio.

La release 0.0.1 del repo lleva el APK con versión interna 0.3 (`versionCode` 3). La siguiente compilación debe usar `versionCode` 4 o mayor para instalarse encima.

Limitación conocida: si Máximo interrumpe a Claude, el gato se queda en su último estado hasta el siguiente mensaje.

## Si algo falla

- Repetir la prueba en Windows: `node "$HOME/.claude/gato/gato.js" prueba`. Si dice "No se pudo avisar", es la red o el enlace.
- La prueba no da error pero el gato no se mueve: revisar en el Flip que ntfy siga conectado y sin restricción de batería, y que en la app del gato aparezca "Desconectar" (significa que tiene enlace).
- "ntfy no aceptó la conexión": en ntfy > Ajustes, activar UnifiedPush.
- La prueba funciona pero Claude Code no mueve al gato: ver `/hooks` en Claude Code y reiniciarlo.
- "ntfy respondió 507": ntfy.sh no ve al teléfono suscrito. Abrir ntfy en el teléfono y quitarle la restricción de batería. Si sigue, Desconectar, Conectar y correr el comando nuevo.
- `~/.claude/gato/estado.json` guarda el último estado y cuántos avisos van en el día.

## Después: quitar el límite de 250 avisos al día

Es de ntfy.sh gratis; un servidor propio no trae tope diario. `gato.js` ya lo detecta y quita su límite. Hacerlo solo cuando la conexión con ntfy.sh ya funcione, y con el visto bueno de Máximo para instalar programas:

1. Tailscale en la compu y en el Flip, para alcanzar la compu fuera de casa sin abrir puertos.
2. Servidor de ntfy en Windows (`scoop install ntfy` o el ZIP de sus releases en GitHub). Documentación: https://docs.ntfy.sh/install/#windows
3. En ntfy del Flip: Ajustes > Servidor predeterminado, con la dirección de Tailscale de la compu.
4. En el gato: Desconectar, Conectar, y correr el nuevo comando en la compu. `instalar.js` acepta `http://` solo en red local o Tailscale.

## Decisiones ya tomadas

- Personaje propio. No usar ni imitar la mascota de Claude: es de Anthropic.
- El ojo que falta es el izquierdo del gato (a la derecha de quien mira).
- Nunca mandar código, comandos ni rutas; solo estado, nombre del archivo y hora.
- Los botones para aprobar desde el gato quedan para después, y solo para acciones de bajo riesgo.
