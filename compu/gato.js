#!/usr/bin/env node
// Avisa al gato del celular qué está haciendo Claude Code. Lo llaman los hooks (JSON por stdin).
// Solo sale de la compu: el estado, el nombre del archivo que se edita y la hora. Nunca código, comandos ni rutas.
'use strict';
const fs = require('fs'), path = require('path');
const DIR = process.env.GATO_DIR || __dirname;
const ESTADO = path.join(DIR, 'estado.json'), CANDADO = path.join(DIR, 'candado');
let endpoint = '';
try { endpoint = JSON.parse(fs.readFileSync(path.join(DIR, 'config.json'), 'utf8')).endpoint; } catch (_) {}
const PUBLICO = /^https?:\/\/ntfy\.sh\//.test(endpoint);
// ntfy.sh gratis: 250 al día, así que se reserva para permisos y finales. Con servidor propio no hay límite.
const LIMITE = PUBLICO ? 245 : Infinity, LIMITE_RUTINA = PUBLICO ? 170 : Infinity;
const PAUSA = +process.env.GATO_PAUSA || (PUBLICO ? 12000 : 5000);   // entre avisos de rutina
const PAUSA_DETALLE = PUBLICO ? PAUSA * 4 : PAUSA;                    // si solo cambió el nombre del archivo
const PRUEBAS = /\b(?:(?:npm|pnpm|yarn|bun)\s+(?:run\s+)?test|jest|vitest|pytest|ctest|phpunit|rspec|playwright\s+test|cypress\s+run|go\s+test|cargo\s+test|dotnet\s+test|mvn\s.*\btest|gradlew?\s.*\btest|make\s+(?:test|check)|node\s+--test|python3?\s+-m\s+(?:pytest|unittest))\b/;
const dormir = ms => new Promise(r => setTimeout(r, ms));

/** Traduce un evento de Claude Code a un estado del gato; null = no cambia nada. */
function traduce(ev, antes) {
  const h = ev.hook_event_name, i = ev.tool_input || {};
  if (antes === 'permiso' && ev.agent_id) return null;       // un subagente no resuelve el permiso pendiente
  switch (h) {
    case 'UserPromptSubmit': return ['piensa', 'Leyendo tu mensaje'];
    case 'PreToolUse':
      if (['Edit', 'Write', 'MultiEdit', 'NotebookEdit'].includes(ev.tool_name))
        return ['escribe', String(i.file_path || i.notebook_path || 'un archivo').split(/[\\/]/).pop().slice(0, 60)];
      if (['Bash', 'PowerShell'].includes(ev.tool_name))
        return PRUEBAS.test(String(i.command || '')) ? ['prueba', 'Corriendo las pruebas'] : ['piensa', 'Ejecutando un comando'];
      if (ev.tool_name === 'AskUserQuestion') return ['permiso', 'Tiene una pregunta'];
      if (['Read', 'Grep', 'Glob'].includes(ev.tool_name)) return ['piensa', 'Leyendo el proyecto'];
      if (['WebSearch', 'WebFetch'].includes(ev.tool_name)) return ['piensa', 'Buscando en la web'];
      return ['piensa', 'Trabajando'];
    case 'PostToolUse': case 'PostToolUseFailure': return antes === 'permiso' ? ['piensa', 'Siguiendo'] : null;
    case 'Notification':
      return ev.notification_type === 'permission_prompt' ? ['permiso', 'Necesita tu permiso']
        : /^(elicitation_dialog|elicitation_url_dialog|agent_needs_input)$/.test(ev.notification_type) ? ['permiso', 'Tiene una pregunta'] : null;
    case 'Stop': return ['listo', 'Terminó de responder'];
    case 'StopFailure': return ['permiso', 'Se detuvo por un error'];
    case 'SessionEnd': return ['duerme', 'Sin sesión activa'];
  }
  return null;
}

async function conCandado(f) {
  for (let k = 0; k < 60; k++) {
    try { fs.mkdirSync(CANDADO); break; }
    catch (e) {
      try { if (Date.now() - fs.statSync(CANDADO).mtimeMs > 3000) fs.rmdirSync(CANDADO); } catch (_) {}
      await dormir(20);
    }
  }
  try {
    let s = {};
    try { s = JSON.parse(fs.readFileSync(ESTADO, 'utf8')); } catch (_) {}
    const dia = new Date().toDateString();
    if (s.dia !== dia) { s.dia = dia; s.n = 0; }
    s.ses = s.ses || {};
    const r = f(s);
    fs.writeFileSync(ESTADO + '.tmp' + process.pid, JSON.stringify(s));
    fs.renameSync(ESTADO + '.tmp' + process.pid, ESTADO);
    return r;
  } finally { try { fs.rmdirSync(CANDADO); } catch (_) {} }
}

/** Con varias sesiones abiertas manda el permiso pendiente; si no, lo último que pasó. */
function visible(s, ahora) {
  for (const id in s.ses) if (ahora - s.ses[id].t > 2 * 3600e3) delete s.ses[id];
  const v = Object.values(s.ses).sort((a, b) => b.t - a.t);
  return v.find(x => x.e === 'permiso' && ahora - x.t < 600e3) || v[0] || { e: 'duerme', d: 'Sin sesión activa', t: ahora };
}

async function manda(m) {
  const r = await fetch(endpoint, { method: 'POST', body: JSON.stringify({ v: 1, e: m.e, d: m.d, t: Date.now() }), signal: AbortSignal.timeout(6000) });
  if (!r.ok) throw new Error('ntfy respondió ' + r.status);
}

async function procesa(ev) {
  if (!endpoint) return;
  const id = String(ev.session_id || 'x');
  const plan = await conCandado(s => {
    const ahora = Date.now(), t = traduce(ev, (s.ses[id] || {}).e);
    if (!t) return null;
    if (t[0] === 'duerme') delete s.ses[id]; else s.ses[id] = { e: t[0], d: t[1], t: ahora };
    const m = visible(s, ahora), u = s.ult || {};
    if (m.e === u.e && m.d === u.d) return null;
    const urgente = m.e !== u.e && (['permiso', 'listo', 'duerme'].includes(m.e) || ['permiso', 'listo', 'duerme', undefined].includes(u.e));
    if (s.n >= (urgente ? LIMITE : LIMITE_RUTINA)) return null;
    const falta = urgente ? 0 : (u.t || 0) + (m.e === u.e ? PAUSA_DETALLE : PAUSA) - ahora;
    if (falta > 0) {
      if (s.espera > ahora) return null;                    // ya hay un proceso que mandará lo más reciente
      s.espera = ahora + falta; return { falta };
    }
    s.ult = { e: m.e, d: m.d, t: ahora }; s.n++;
    return { m };
  });
  if (!plan) return;
  let m = plan.m;
  if (plan.falta) {
    await dormir(plan.falta);
    m = await conCandado(s => {
      s.espera = 0;
      const ahora = Date.now(), x = visible(s, ahora), u = s.ult || {};
      if (x.e === u.e && x.d === u.d) return null;
      s.ult = { e: x.e, d: x.d, t: ahora }; s.n++;
      return x;
    });
    if (!m) return;
  }
  try { await manda(m); } catch (_) { await conCandado(s => { s.ult = null; s.n = Math.max(0, s.n - 1); }); }  // se reintenta con el siguiente evento
}

async function demo() {
  for (const [e, d] of [['piensa', 'Prueba de conexión'], ['escribe', 'gato.js'], ['permiso', 'Esto es una prueba'], ['listo', '¡Conectado!']]) {
    process.stdout.write('  ' + e + '\n'); await manda({ e, d }); await dormir(6000);
  }
}

if (require.main === module) (async () => {
  if (process.argv[2] === 'prueba') return demo();
  let txt = ''; for await (const p of process.stdin) txt += p;
  await procesa(JSON.parse(txt));
})().catch(e => { if (process.argv[2] === 'prueba') { console.error('No se pudo avisar al gato: ' + e.message); process.exitCode = 1; } });
// En los hooks nunca falla ni imprime nada: el gato no debe estorbar a Claude Code.
module.exports = { traduce };
