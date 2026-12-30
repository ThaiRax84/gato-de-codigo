#!/usr/bin/env node
// Instala o quita los hooks del gato en tu configuración de Claude Code.
//   node instalar.js "https://ntfy.sh/up...?up=1"     instala (o cambia el enlace)
//   node instalar.js --quitar                         lo quita todo
'use strict';
const fs = require('fs'), path = require('path'), os = require('os'), { spawnSync } = require('child_process');
const base = process.env.CLAUDE_CONFIG_DIR || path.join(os.homedir(), '.claude');
const dir = path.join(base, 'gato'), ajustes = path.join(base, 'settings.json');
const fin = m => { console.error(m); process.exit(1); };
const arg = process.argv[2] || '', quitar = arg === '--quitar';

if (+process.versions.node.split('.')[0] < 18) fin('Necesitas Node 18 o más nuevo. Tienes ' + process.version);
if (!quitar) {
  let u; try { u = new URL(arg); } catch (_) { fin('Falta el enlace. En la app del gato toca "Copiar comando para la compu".'); }
  // http solo dentro de tu red o de Tailscale
  const local = /^(localhost|127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.)|\.(local|ts\.net)$/.test(u.hostname);
  if ((u.protocol !== 'https:' && !local) || u.searchParams.get('up') !== '1') fin('Ese enlace no es del gato. Cópialo otra vez desde la app.');
}

let s = {}, original = null;
if (fs.existsSync(ajustes)) {
  original = fs.readFileSync(ajustes, 'utf8');
  try { s = original.trim() ? JSON.parse(original.replace(/^\uFEFF/, '')) : {}; }
  catch (e) { fin('Tu ' + ajustes + ' tiene un error y no lo toqué: ' + e.message); }
}

// quita solo lo nuestro; los demás hooks se conservan
const nuestro = h => typeof h.command === 'string' && h.command.replace(/\\/g, '/').includes('/gato/gato.js');
const hooks = s.hooks || {};
for (const ev of Object.keys(hooks)) {
  if (!Array.isArray(hooks[ev])) continue;
  hooks[ev] = hooks[ev].map(g => Array.isArray(g.hooks) && g.hooks.some(nuestro) ? { ...g, hooks: g.hooks.filter(h => !nuestro(h)) } : g)
    .filter(g => !Array.isArray(g.hooks) || g.hooks.length);
  if (!hooks[ev].length) delete hooks[ev];
}

if (!quitar) {
  fs.mkdirSync(dir, { recursive: true });
  fs.copyFileSync(path.join(__dirname, 'gato.js'), path.join(dir, 'gato.js'));
  fs.writeFileSync(path.join(dir, 'config.json'), JSON.stringify({ endpoint: arg }), { mode: 0o600 });
  const command = 'node "' + path.join(dir, 'gato.js').replace(/\\/g, '/') + '"';
  for (const ev of ['UserPromptSubmit', 'PreToolUse', 'PostToolUse', 'PostToolUseFailure', 'Notification', 'Stop', 'StopFailure', 'SessionEnd'])
    (hooks[ev] = hooks[ev] || []).push({ hooks: [ev === 'SessionEnd' ? { type: 'command', command, timeout: 8 } : { type: 'command', command, async: true }] });
}
if (Object.keys(hooks).length) s.hooks = hooks; else delete s.hooks;

fs.mkdirSync(base, { recursive: true });
if (original !== null && !original.includes('/gato/gato.js')) fs.writeFileSync(ajustes + '.antes-del-gato', original);
fs.writeFileSync(ajustes, JSON.stringify(s, null, 2) + '\n');
if (quitar) { fs.rmSync(dir, { recursive: true, force: true }); console.log('Listo: quité los hooks del gato. Tus demás ajustes siguen igual.'); process.exit(0); }

console.log('Hooks instalados en ' + ajustes + (fs.existsSync(ajustes + '.antes-del-gato') ? '\nCopia de lo que tenías: ' + ajustes + '.antes-del-gato' : ''));
if (process.argv[3] !== '--sin-prueba') {
  console.log('Mira tu Flip, mando una prueba de 25 segundos:');
  if (spawnSync(process.execPath, [path.join(dir, 'gato.js'), 'prueba'], { stdio: 'inherit' }).status) process.exit(1);
}
console.log('Cierra y vuelve a abrir Claude Code para que empiece a avisar.');
