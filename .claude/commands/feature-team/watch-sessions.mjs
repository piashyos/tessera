#!/usr/bin/env node
/**
 * Монитор фоновых сессий команды: для инструмента Monitor (каждая строка stdout — событие в чате).
 * Смена `state` (working / idle / blocked / done) — сразу; пока кто-то работает — сводка раз в
 * HEARTBEAT: кто, сколько минут, последнее действие из транскрипта.
 *
 * node watch-sessions.mjs [--cwd <worktree>] [--heartbeat 180]
 *
 * `blocked` сразу после старта — почти всегда `--resume` с коротким id (висит выбор разговора):
 * `claude logs <id>`, `claude stop <id>`, перезапуск с полным UUID.
 */
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const argv = process.argv.slice(2);
const opt = (name, dflt) => {
  const i = argv.indexOf(`--${name}`);
  return i >= 0 ? argv[i + 1] : dflt;
};
const cwd = path.resolve(opt('cwd', execFileSync('git', ['rev-parse', '--show-toplevel'], { encoding: 'utf8' }).trim()));
const heartbeatMs = Number(opt('heartbeat', 180)) * 1000;
const pollMs = 15_000;
const projDir = path.join(os.homedir(), '.claude', 'projects', cwd.replace(/[^a-zA-Z0-9]/g, '-'));
// Скриншот в транскрипте — строка ~1 МБ: окно с запасом на несколько.
const TAIL_BYTES = 6_000_000;

const agents = () => {
  try {
    const data = JSON.parse(execFileSync('claude', ['agents', '--json'], { encoding: 'utf8', timeout: 20_000 }));
    const rows = Array.isArray(data) ? data : data.agents ?? data.sessions ?? [];
    return rows.filter(r => r.cwd === cwd);
  } catch {
    return undefined;
  }
};

const lastStep = sessionId => {
  const file = path.join(projDir, `${sessionId}.jsonl`);
  let text;
  try {
    const { size } = fs.statSync(file);
    const fd = fs.openSync(file, 'r');
    const len = Math.min(size, TAIL_BYTES);
    const buf = Buffer.alloc(len);
    fs.readSync(fd, buf, 0, len, size - len);
    fs.closeSync(fd);
    text = buf.toString('utf8');
  } catch {
    return 'транскрипта нет';
  }
  const lines = text.split('\n');
  for (let i = lines.length - 1; i >= 0; i -= 1) {
    let entry;
    try {
      entry = JSON.parse(lines[i]);
    } catch {
      continue;
    }
    const content = entry?.message?.content;
    if (entry.type !== 'assistant' || !Array.isArray(content)) continue;
    for (const item of [...content].reverse()) {
      if (item.type === 'tool_use') {
        const input = item.input ?? {};
        // Чтение скриншота повторяется на каждом шаге — оно ничего не говорит.
        if (item.name === 'Read' && String(input.file_path ?? '').endsWith('.png')) continue;
        const arg = String(input.description ?? input.file_path ?? input.pattern ?? '').replace(`${cwd}/`, '');
        return `${item.name} ${arg}`.slice(0, 110);
      }
      if (item.type === 'text') return `пишет: ${item.text.replace(/\s+/g, ' ').slice(0, 100)}`;
    }
  }
  return '—';
};

const name = r => String(r.name ?? r.id ?? '?').slice(0, 40);
const now = () => new Date().toTimeString().slice(0, 5);
const prev = new Map();
const startedAt = new Map();
let lastBeat = 0;

for (;;) {
  const rows = agents();
  if (rows) {
    const t = Date.now();
    for (const r of rows) {
      if (prev.get(r.id) === r.state) continue;
      if (r.state === 'working') startedAt.set(r.id, t);
      const tail = ['working', 'blocked'].includes(r.state) ? ` · ${lastStep(r.sessionId)}` : '';
      console.log(`[${now()}] ${name(r)} (${r.id}): ${prev.get(r.id) ?? '—'} → ${r.state}${tail}`);
      prev.set(r.id, r.state);
    }
    const working = rows.filter(r => r.state === 'working');
    if (working.length > 0 && t - lastBeat >= heartbeatMs) {
      const parts = working.map(r => `${name(r)} ${Math.floor((t - (startedAt.get(r.id) ?? t)) / 60_000)} мин: ${lastStep(r.sessionId)}`);
      console.log(`[${now()}] работают — ${parts.join(' | ')}`);
      lastBeat = t;
    }
  }
  await new Promise(resolve => setTimeout(resolve, pollMs));
}
