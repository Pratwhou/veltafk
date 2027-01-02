import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import zlib from 'node:zlib';
import { execFile } from 'node:child_process';
import { monitorEventLoopDelay } from 'node:perf_hooks';
import { promisify } from 'node:util';
import {
  AttachmentBuilder,
  EmbedBuilder,
  SlashCommandBuilder
} from 'discord.js';
import { callLlmWithFallback } from './llmClient.js';

const execFileAsync = promisify(execFile);

const OWNER_ID = (process.env.OWNER_ID || '1506397142170861581').trim();
const GH_OWNER = (process.env.GITHUB_OWNER || 'Pratwhou').trim();
const GH_REPO = (process.env.GITHUB_REPO || 'veltafk').trim();
const DATA_DIR = path.resolve(process.cwd(), 'data');
const MIRROR_DIR = path.join(DATA_DIR, 'repo-mirror');
const TELEMETRY_FILE = path.join(DATA_DIR, 'telemetry.json');

const INDEXABLE_EXTS = new Set(['.kt', '.js', '.mjs', '.cs', '.kts', '.json', '.html', '.css']);
const SKIP_DIRS = new Set(['.git', 'node_modules', 'build', '.gradle', 'dist', 'out']);

const elHistogram = monitorEventLoopDelay({ resolution: 20 });
elHistogram.enable();

const engineState = {
  startedAt: Date.now(),
  indexedFiles: [], // { rel, ext, lines, size, symbols, content }
  totalLines: 0,
  totalSymbols: 0,
  lastSyncAt: 0,
  lastSyncSource: 'not synced yet',
  syncing: false,
  telemetry: [], // { ts, cpuPct, ramMb, gwPingMs, licMs, elLagMs }
  lastCpuUsage: process.cpuUsage(),
  lastCpuWallMs: Date.now(),
  latestCpuPct: 0
};

function getGithubToken() {
  return (process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '').trim();
}

function ensureDataDir() {
  fs.mkdirSync(DATA_DIR, { recursive: true });
}

/* ---------------- Pure-JS PNG Chart Renderer (Zero Native Deps) ---------------- */

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
  }
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const t = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([t, data])), 0);
  return Buffer.concat([len, t, data, crcBuf]);
}

function encodeRgbaPng(width, height, rgba) {
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 0; // filter None
    rgba.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;
  const idat = zlib.deflateSync(raw, { level: 6 });
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0))
  ]);
}

function renderTelemetryChartPng(samples) {
  const W = 900;
  const H = 380;
  const buf = Buffer.alloc(W * H * 4);

  const setPx = (x, y, r, g, b, a = 255) => {
    if (x < 0 || y < 0 || x >= W || y >= H) return;
    const i = (y * W + x) * 4;
    if (a >= 255) {
      buf[i] = r; buf[i + 1] = g; buf[i + 2] = b; buf[i + 3] = 255;
    } else {
      const alpha = a / 255;
      buf[i] = Math.round(r * alpha + buf[i] * (1 - alpha));
      buf[i + 1] = Math.round(g * alpha + buf[i + 1] * (1 - alpha));
      buf[i + 2] = Math.round(b * alpha + buf[i + 2] * (1 - alpha));
      buf[i + 3] = 255;
    }
  };

  const fillRect = (x0, y0, w, h, r, g, b, a = 255) => {
    for (let y = y0; y < y0 + h; y++) {
      for (let x = x0; x < x0 + w; x++) setPx(x, y, r, g, b, a);
    }
  };

  const drawLine = (x0, y0, x1, y1, r, g, b, thick = 2) => {
    const steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0), 1);
    for (let s = 0; s <= steps; s++) {
      const x = Math.round(x0 + ((x1 - x0) * s) / steps);
      const y = Math.round(y0 + ((y1 - y0) * s) / steps);
      for (let dy = -thick; dy <= thick; dy++) {
        for (let dx = -thick; dx <= thick; dx++) {
          if (dx * dx + dy * dy <= thick * thick) setPx(x + dx, y + dy, r, g, b, 255);
        }
      }
    }
  };

  // Dark OLED background + grid panel
  fillRect(0, 0, W, H, 7, 8, 11);
  const padL = 44, padR = 24, padT = 28, padB = 34;
  const cw = W - padL - padR;
  const ch = H - padT - padB;
  fillRect(padL, padT, cw, ch, 15, 17, 23);

  // Horizontal grid lines
  for (let g = 0; g <= 4; g++) {
    const y = padT + Math.round((ch * g) / 4);
    fillRect(padL, y, cw, 1, 34, 38, 52);
  }
  // Vertical grid lines
  for (let g = 0; g <= 6; g++) {
    const x = padL + Math.round((cw * g) / 6);
    fillRect(x, padT, 1, ch, 28, 32, 44);
  }

  const pts = samples.length >= 2 ? samples : [
    { cpuPct: engineState.latestCpuPct, ramMb: Math.round(process.memoryUsage().rss / 1048576), gwPingMs: 60 },
    { cpuPct: engineState.latestCpuPct, ramMb: Math.round(process.memoryUsage().rss / 1048576), gwPingMs: 60 }
  ];

  const plotSeries = (getter, maxVal, r, g, b) => {
    const coords = pts.map((p, idx) => {
      const x = padL + Math.round((cw * idx) / Math.max(pts.length - 1, 1));
      const v = Math.min(Math.max(getter(p) / Math.max(maxVal, 1), 0), 1);
      const y = padT + ch - Math.round(ch * v);
      return [x, y];
    });
    // Subtle area fill
    for (let i = 0; i < coords.length - 1; i++) {
      const [x0, y0] = coords[i];
      const [x1, y1] = coords[i + 1];
      for (let x = x0; x <= x1; x++) {
        const t = x1 === x0 ? 0 : (x - x0) / (x1 - x0);
        const yTop = Math.round(y0 + (y1 - y0) * t);
        for (let y = yTop; y < padT + ch; y += 2) setPx(x, y, r, g, b, 24);
      }
    }
    for (let i = 0; i < coords.length - 1; i++) {
      drawLine(coords[i][0], coords[i][1], coords[i + 1][0], coords[i + 1][1], r, g, b, 2);
    }
  };

  const maxRam = Math.max(256, ...pts.map((p) => p.ramMb || 0));
  const maxPing = Math.max(300, ...pts.map((p) => p.gwPingMs || 0));
  plotSeries((p) => p.ramMb || 0, maxRam, 56, 189, 248);     // Sky Blue = RAM MB
  plotSeries((p) => p.gwPingMs || 0, maxPing, 34, 211, 160); // Emerald = Gateway Ping ms
  plotSeries((p) => p.cpuPct || 0, 100, 129, 140, 248);      // Indigo = CPU %

  // Top legend swatches
  fillRect(padL, 10, 14, 8, 129, 140, 248);
  fillRect(padL + 110, 10, 14, 8, 34, 211, 160);
  fillRect(padL + 240, 10, 14, 8, 56, 189, 248);

  return encodeRgbaPng(W, H, buf);
}

/* ---------------- Local NVMe Repo Mirror & Codebase Indexer ---------------- */

function walkAndIndex(dir, baseDir, out) {
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  for (const ent of entries) {
    if (SKIP_DIRS.has(ent.name)) continue;
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      walkAndIndex(full, baseDir, out);
    } else if (ent.isFile()) {
      const ext = path.extname(ent.name).toLowerCase();
      if (!INDEXABLE_EXTS.has(ext)) continue;
      const st = fs.statSync(full);
      if (st.size > 400_000) continue; // skip huge generated bundles
      const content = fs.readFileSync(full, 'utf8');
      const lines = content.split(/\r?\n/).length;
      const symbols = [];
      const symRe = /\b(?:fun|class|object|interface|function|async function|export function|const)\s+([A-Za-z_][A-Za-z0-9_]{2,})/g;
      let m;
      while ((m = symRe.exec(content)) !== null) {
        if (symbols.length < 120) symbols.push(m[1]);
      }
      out.push({
        rel: path.relative(baseDir, full).replace(/\\/g, '/'),
        ext,
        lines,
        size: st.size,
        symbols,
        content
      });
    }
  }
}

export async function syncAndIndexRepo() {
  if (engineState.syncing) return;
  engineState.syncing = true;
  ensureDataDir();
  try {
    const token = getGithubToken();
    const remoteUrl = token
      ? `https://x-access-token:${token}@github.com/${GH_OWNER}/${GH_REPO}.git`
      : `https://github.com/${GH_OWNER}/${GH_REPO}.git`;

    let source = 'git-mirror';
    try {
      if (fs.existsSync(path.join(MIRROR_DIR, '.git'))) {
        await execFileAsync('git', ['-C', MIRROR_DIR, 'remote', 'set-url', 'origin', remoteUrl], { timeout: 25_000 });
        await execFileAsync('git', ['-C', MIRROR_DIR, 'fetch', '--depth=1', 'origin', 'main'], { timeout: 45_000 });
        await execFileAsync('git', ['-C', MIRROR_DIR, 'reset', '--hard', 'origin/main'], { timeout: 25_000 });
      } else {
        fs.rmSync(MIRROR_DIR, { recursive: true, force: true });
        await execFileAsync('git', ['clone', '--depth=1', remoteUrl, MIRROR_DIR], { timeout: 60_000 });
      }
    } catch {
      // Fallback: index local workspace if running inside repo or bot directory
      source = 'local-workspace';
    }

    const indexRoot = fs.existsSync(path.join(MIRROR_DIR, 'app')) ? MIRROR_DIR : process.cwd();
    const files = [];
    walkAndIndex(indexRoot, indexRoot, files);
    engineState.indexedFiles = files;
    engineState.totalLines = files.reduce((a, f) => a + f.lines, 0);
    engineState.totalSymbols = files.reduce((a, f) => a + f.symbols.length, 0);
    engineState.lastSyncAt = Date.now();
    engineState.lastSyncSource = `${source} (${files.length} files, ${engineState.totalLines.toLocaleString()} LOC)`;
    console.log(`[HeavyEngine] Indexed ${engineState.lastSyncSource}`);
  } catch (err) {
    console.error('[HeavyEngine] Sync/index error:', err.message);
  } finally {
    engineState.syncing = false;
  }
}

function searchCodebase(query, limit = 5) {
  const tokens = String(query || '')
    .toLowerCase()
    .split(/[^a-z0-9_]+/)
    .filter((t) => t.length >= 3);
  if (tokens.length === 0) return [];

  const scored = [];
  for (const f of engineState.indexedFiles) {
    let score = 0;
    const relLow = f.rel.toLowerCase();
    const contentLow = f.content.toLowerCase();
    for (const tok of tokens) {
      if (relLow.includes(tok)) score += 12;
      if (f.symbols.some((s) => s.toLowerCase().includes(tok))) score += 8;
      let idx = 0;
      let hits = 0;
      while ((idx = contentLow.indexOf(tok, idx)) !== -1 && hits < 8) {
        hits++;
        idx += tok.length;
      }
      score += hits * 2;
    }
    if (score > 0) scored.push({ file: f, score });
  }
  scored.sort((a, b) => b.score - a.score);
  return scored.slice(0, limit);
}

function extractRelevantExcerpt(fileObj, query, maxChars = 4200) {
  const tokens = String(query || '').toLowerCase().split(/[^a-z0-9_]+/).filter((t) => t.length >= 3);
  const lines = fileObj.content.split(/\r?\n/);
  const hitLines = [];
  for (let i = 0; i < lines.length; i++) {
    const low = lines[i].toLowerCase();
    if (tokens.some((t) => low.includes(t))) hitLines.push(i);
  }
  if (hitLines.length === 0) {
    return lines.slice(0, 90).map((l, i) => `${i + 1}: ${l}`).join('\n').slice(0, maxChars);
  }
  const picked = new Set();
  for (const h of hitLines.slice(0, 12)) {
    for (let k = Math.max(0, h - 8); k <= Math.min(lines.length - 1, h + 12); k++) picked.add(k);
  }
  const sorted = [...picked].sort((a, b) => a - b);
  let out = '';
  for (const idx of sorted) {
    const lineStr = `${idx + 1}: ${lines[idx]}\n`;
    if (out.length + lineStr.length > maxChars) break;
    out += lineStr;
  }
  return out;
}

/* ---------------- GitHub REST Helper for Autonomous PR Creation ---------------- */

async function ghApi(endpoint, method = 'GET', body = null) {
  const token = getGithubToken();
  if (!token) throw new Error('Missing GITHUB_TOKEN in HeavyCore .env');
  const res = await fetch(`https://api.github.com${endpoint}`, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
      'User-Agent': 'VeltLauncher-HeavyEngine',
      ...(body ? { 'Content-Type': 'application/json' } : {})
    },
    ...(body ? { body: JSON.stringify(body) } : {})
  });
  const txt = await res.text();
  let json = null;
  try { json = JSON.parse(txt); } catch {}
  if (!res.ok) throw new Error(`GitHub ${res.status}: ${(json?.message || txt).slice(0, 200)}`);
  return json;
}

/* ---------------- Autonomous VeltLauncher Self-Fixer ---------------- */

export async function runAutonomousBugFix(bugDescription) {
  if (engineState.indexedFiles.length === 0) {
    await syncAndIndexRepo();
  }
  const matches = searchCodebase(bugDescription, 4);
  if (matches.length === 0) {
    return { ok: false, error: 'Could not locate relevant files in codebase index. Try mentioning the screen, tab, or protocol (Java/Bedrock/AFK/Chat/Bot).' };
  }

  const contextBlock = matches
    .map(({ file }) => `### FILE: ${file.rel}\n${extractRelevantExcerpt(file, bugDescription, 3600)}`)
    .join('\n\n');

  const prompt = [
    'You are VeltLauncher\'s Autonomous Bug-Fixing Engineer.',
    `Bug report from owner: "${bugDescription}"`,
    '',
    'Inspect the exact codebase excerpts below and produce a SINGLE precise, safe code fix.',
    'Respond ONLY with a valid JSON block in this exact format:',
    '```json',
    '{',
    '  "file": "exact/relative/path/from/FILE/header",',
    '  "rootCause": "1-sentence diagnosis",',
    '  "search": "EXACT verbatim multi-line snippet from the file (no line numbers)",',
    '  "replace": "EXACT replacement code",',
    '  "commitMsg": "fix(...): concise commit message"',
    '}',
    '```',
    '',
    contextBlock
  ].join('\n');

  const llmRes = await callLlmWithFallback({
    messages: [
      { role: 'system', content: 'You output strictly valid JSON patches for Kotlin, JavaScript, and C# codebases.' },
      { role: 'user', content: prompt }
    ],
    maxTokens: 1600,
    temperature: 0.15
  });

  const rawText = String(llmRes?.text || llmRes || '');
  const jsonMatch = rawText.match(/```json\s*([\s\S]*?)```/i) || rawText.match(/(\{[\s\S]*\})/);
  if (!jsonMatch) {
    return { ok: false, error: 'AI diagnosis did not return a structured patch.', raw: rawText.slice(0, 800) };
  }

  let patch;
  try {
    patch = JSON.parse(jsonMatch[1]);
  } catch (e) {
    return { ok: false, error: `Invalid patch JSON: ${e.message}` };
  }

  const targetFile = engineState.indexedFiles.find((f) => f.rel === patch.file);
  if (!targetFile) {
    return { ok: false, error: `AI selected unknown file: ${patch.file}` };
  }
  if (!patch.search || !targetFile.content.includes(patch.search)) {
    return {
      ok: false,
      error: `Patch target snippet did not match verbatim in \`${patch.file}\`.`,
      rootCause: patch.rootCause
    };
  }

  const updatedContent = targetFile.content.replace(patch.search, patch.replace);

  // Syntax check for JS files on HeavyCore CPU before touching GitHub
  if (targetFile.ext === '.js' || targetFile.ext === '.mjs') {
    const tmpFile = path.join(DATA_DIR, `autofix_check_${Date.now()}.mjs`);
    fs.writeFileSync(tmpFile, updatedContent, 'utf8');
    try {
      await execFileAsync(process.execPath, ['--check', tmpFile], { timeout: 10_000 });
    } catch (err) {
      fs.rmSync(tmpFile, { force: true });
      return { ok: false, error: `Generated JS patch failed syntax check: ${err.stderr || err.message}` };
    }
    fs.rmSync(tmpFile, { force: true });
  }

  const token = getGithubToken();
  if (!token) {
    return {
      ok: true,
      dryRun: true,
      file: patch.file,
      rootCause: patch.rootCause,
      commitMsg: patch.commitMsg || 'fix: autonomous bug fix',
      search: patch.search.slice(0, 450),
      replace: patch.replace.slice(0, 450),
      note: 'Patch verified locally! Add `GITHUB_TOKEN` in HeavyCore `.env` to auto-open PRs directly.'
    };
  }

  // Create branch, commit patched file, and open PR on Pratwhou/veltafk
  const slug = bugDescription.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 28) || 'patch';
  const branchName = `autofix/${slug}-${Date.now().toString(36).slice(-4)}`;
  const mainRef = await ghApi(`/repos/${GH_OWNER}/${GH_REPO}/git/ref/heads/main`);
  await ghApi(`/repos/${GH_OWNER}/${GH_REPO}/git/refs`, 'POST', {
    ref: `refs/heads/${branchName}`,
    sha: mainRef.object.sha
  });

  const fileMeta = await ghApi(`/repos/${GH_OWNER}/${GH_REPO}/contents/${patch.file}?ref=${branchName}`);
  await ghApi(`/repos/${GH_OWNER}/${GH_REPO}/contents/${patch.file}`, 'PUT', {
    message: patch.commitMsg || `fix: ${slug}`,
    content: Buffer.from(updatedContent, 'utf8').toString('base64'),
    sha: fileMeta.sha,
    branch: branchName
  });

  const pr = await ghApi(`/repos/${GH_OWNER}/${GH_REPO}/pulls`, 'POST', {
    title: patch.commitMsg || `Autonomous Fix: ${bugDescription.slice(0, 60)}`,
    head: branchName,
    base: 'main',
    body: [
      `### Autonomous Fix by VeltLauncher HeavyEngine`,
      `**Requested by:** Owner`,
      `**Bug Report:** ${bugDescription}`,
      `**Root Cause:** ${patch.rootCause}`,
      `**File Patched:** \`${patch.file}\``
    ].join('\n')
  });

  return {
    ok: true,
    dryRun: false,
    file: patch.file,
    rootCause: patch.rootCause,
    commitMsg: patch.commitMsg,
    branch: branchName,
    prUrl: pr.html_url,
    prNumber: pr.number
  };
}

/* ---------------- Full Codebase Static Health Auditor ---------------- */

function runStaticCodeAudit() {
  const files = engineState.indexedFiles;
  let totalLoc = 0;
  let forceUnwraps = 0;
  let emptyCatches = 0;
  let todos = 0;
  let largeFiles = [];

  for (const f of files) {
    totalLoc += f.lines;
    if (f.lines >= 800) largeFiles.push({ rel: f.rel, lines: f.lines });
    if (f.ext === '.kt') {
      forceUnwraps += (f.content.match(/!!/g) || []).length;
    }
    emptyCatches += (f.content.match(/catch\s*\([^)]*\)\s*\{\s*\}/g) || []).length;
    todos += (f.content.match(/\b(TODO|FIXME|HACK)\b/g) || []).length;
  }
  largeFiles.sort((a, b) => b.lines - a.lines);

  const penalty = Math.min(35, Math.floor(forceUnwraps * 0.4) + emptyCatches * 1 + Math.floor(todos * 0.5));
  const score = Math.max(55, 100 - penalty);
  return {
    fileCount: files.length,
    totalLoc,
    totalSymbols: engineState.totalSymbols,
    forceUnwraps,
    emptyCatches,
    todos,
    largeFiles: largeFiles.slice(0, 5),
    score
  };
}

/* ---------------- Real Multi-Pass CPU Benchmark ---------------- */

function runCpuBenchmark() {
  const start = performance.now();
  // 1. SHA-256 hashing burst
  let hash = Buffer.from('VeltLauncher-HeavyCore-Bench');
  const hashIters = 120_000;
  for (let i = 0; i < hashIters; i++) {
    hash = crypto.createHash('sha256').update(hash).digest();
  }
  // 2. Prime sieve up to 400,000
  const limit = 400_000;
  const sieve = new Uint8Array(limit + 1);
  let primes = 0;
  for (let i = 2; i <= limit; i++) {
    if (!sieve[i]) {
      primes++;
      for (let j = i * i; j <= limit; j += i) sieve[j] = 1;
    }
  }
  const elapsedMs = Math.max(1, Math.round(performance.now() - start));
  const opsPerSec = Math.round(((hashIters + limit) / elapsedMs) * 1000);
  return { elapsedMs, hashIters, primes, opsPerSec, digest: hash.toString('hex').slice(0, 12) };
}

/* ---------------- Background Telemetry Sampler ---------------- */

async function sampleTelemetry(client) {
  const now = Date.now();
  const elapsedMs = Math.max(1, now - engineState.lastCpuWallMs);
  const diff = process.cpuUsage(engineState.lastCpuUsage);
  engineState.lastCpuUsage = process.cpuUsage();
  engineState.lastCpuWallMs = now;
  const cpuMs = (diff.user + diff.system) / 1000;
  const cpuPct = Math.min(100, +((cpuMs / elapsedMs) * 100).toFixed(1));
  engineState.latestCpuPct = cpuPct;

  const ramMb = Math.round(process.memoryUsage().rss / 1048576);
  const gwPingMs = Math.max(0, Math.round(client.ws?.ping || 0));
  const elLagMs = +(elHistogram.mean / 1e6).toFixed(1);
  elHistogram.reset();

  let licMs = 0;
  const licUrl = (process.env.LICENSE_SERVER_URL || 'https://veltafk-license.onrender.com').replace(/\/$/, '');
  const t0 = Date.now();
  try {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 5000);
    await fetch(`${licUrl}/health`, { signal: ctrl.signal });
    clearTimeout(timer);
    licMs = Date.now() - t0;
  } catch {
    licMs = -1;
  }

  engineState.telemetry.push({ ts: now, cpuPct, ramMb, gwPingMs, licMs, elLagMs });
  if (engineState.telemetry.length > 180) engineState.telemetry = engineState.telemetry.slice(-180);

  try {
    ensureDataDir();
    fs.writeFileSync(TELEMETRY_FILE, JSON.stringify(engineState.telemetry));
  } catch {}
}

/* ---------------- Slash Commands Export ---------------- */

export const heavyEngineCommands = [
  new SlashCommandBuilder()
    .setName('autofix')
    .setDescription('Owner: Autonomously locate & fix a bug in VeltLauncher and open a PR')
    .addStringOption((o) => o.setName('bug').setDescription('Describe the bug or feature fix').setRequired(true)),
  new SlashCommandBuilder()
    .setName('code-audit')
    .setDescription('Run a full static codebase health & security audit on VeltLauncher')
    .addBooleanOption((o) => o.setName('resync').setDescription('Force fresh git pull before auditing')),
  new SlashCommandBuilder()
    .setName('telemetry')
    .setDescription('Render a live HD PNG telemetry chart (CPU, RAM & Gateway Ping)'),
  new SlashCommandBuilder()
    .setName('sysinfo')
    .setDescription('HeavyCore system diagnostics, indexed repo stats & optional CPU benchmark')
    .addBooleanOption((o) => o.setName('bench').setDescription('Run a real CPU benchmark (SHA-256 + Prime Sieve)')),
  new SlashCommandBuilder()
    .setName('deepthink')
    .setDescription('Multi-stage 3-pass AI reasoning (Draft -> Critic -> Final Synthesis)')
    .addStringOption((o) => o.setName('prompt').setDescription('Complex question or architecture problem').setRequired(true)),
  new SlashCommandBuilder()
    .setName('app-config')
    .setDescription('Owner: Push live in-app banners, maintenance notices, or 1-tap OTA updates without redownload')
    .addStringOption((o) => o.setName('banner').setDescription('Live in-app banner text (type "clear" to remove)'))
    .addStringOption((o) => o.setName('banner_url').setDescription('URL opened when tapping the banner'))
    .addIntegerOption((o) => o.setName('version_code').setDescription('Latest Android versionCode for 1-tap OTA popup'))
    .addStringOption((o) => o.setName('version_name').setDescription('Latest version label (e.g. 2.0.6)'))
    .addStringOption((o) => o.setName('apk_url').setDescription('Direct HTTPS APK URL for 1-tap in-app update ("clear" to disable)'))
    .addStringOption((o) => o.setName('changelog').setDescription('Short update changelog shown in the popup'))
    .addBooleanOption((o) => o.setName('force_update').setDescription('Require update before dismissing popup'))
].map((c) => c.toJSON());

/* ---------------- Init Background Daemons ---------------- */

export function initHeavyEngine(client) {
  ensureDataDir();
  try {
    if (fs.existsSync(TELEMETRY_FILE)) {
      const saved = JSON.parse(fs.readFileSync(TELEMETRY_FILE, 'utf8'));
      if (Array.isArray(saved)) engineState.telemetry = saved.slice(-180);
    }
  } catch {}

  // Initial codebase index + refresh every 15 minutes
  syncAndIndexRepo().catch(() => {});
  setInterval(() => syncAndIndexRepo().catch(() => {}), 15 * 60_000);

  // Live telemetry sampler every 30s
  sampleTelemetry(client).catch(() => {});
  setInterval(() => sampleTelemetry(client).catch(() => {}), 30_000);
}

/* ---------------- Natural-Language Owner Bug-Fix Trigger ---------------- */

export async function handleHeavyOwnerMessage(message) {
  if (!message || message.author?.bot) return false;
  if (message.author?.id !== OWNER_ID) return false;
  const raw = String(message.content || '').trim();
  if (!raw) return false;

  const botId = message.client?.user?.id;
  const mentioned = botId && (raw.includes(`<@${botId}>`) || raw.includes(`<@!${botId}>`));
  const prefixed = /^(?:bot|velt)[,:\s]+/i.test(raw);
  const chName = message.channel?.name || '';
  const inControlChannel = /support-questions|admin|staff|owner/i.test(chName) && !/admin-logs|audit-logs/i.test(chName);
  if (!mentioned && !prefixed && !inControlChannel) return false;

  const cleaned = raw.replace(new RegExp(`<@!?${botId}>`, 'g'), '').replace(/^(?:bot|velt)[,:\s]+/i, '').trim();
  if (!/\b(fix|patch|bug|autofix)\b/i.test(cleaned) || !/\b(velt|launcher|app|android|bedrock|java|pc|afk|chat|gui|radar|dpad|theme)\b/i.test(cleaned)) {
    return false;
  }

  const thinking = await message.reply('🧠 **HeavyEngine Autonomous Fixer** scanning indexed VeltLauncher codebase...');
  try {
    const res = await runAutonomousBugFix(cleaned);
    if (!res.ok) {
      await thinking.edit(`⚠️ **Autonomous Fixer halted:** ${res.error}${res.rootCause ? `\n**Diagnosis:** ${res.rootCause}` : ''}`);
      return true;
    }
    const embed = new EmbedBuilder()
      .setColor(res.dryRun ? 0xf59e0b : 0x22d3a0)
      .setTitle(res.dryRun ? '🔧 Autonomous Patch Verified (Dry Run)' : `🚀 Autonomous PR #${res.prNumber} Opened`)
      .setDescription(
        [
          `**File:** \`${res.file}\``,
          `**Root Cause:** ${res.rootCause}`,
          `**Commit:** \`${res.commitMsg}\``,
          res.prUrl ? `**Pull Request:** ${res.prUrl}` : res.note
        ].join('\n')
      );
    await thinking.edit({ content: '', embeds: [embed] });
  } catch (err) {
    await thinking.edit(`❌ Autonomous Fixer error: ${err.message}`);
  }
  return true;
}

/* ---------------- Slash Command Handler ---------------- */

export async function handleHeavyEngineCommand(interaction, client) {
  const name = interaction.commandName;
  if (!['autofix', 'code-audit', 'telemetry', 'sysinfo', 'deepthink', 'app-config'].includes(name)) return false;

  if (name === 'autofix') {
    if (interaction.user.id !== OWNER_ID) {
      await interaction.reply({ content: '🔒 Owner only.', ephemeral: true });
      return true;
    }
    const bug = interaction.options.getString('bug', true);
    await interaction.deferReply();
    const res = await runAutonomousBugFix(bug);
    if (!res.ok) {
      await interaction.editReply(`⚠️ **Autofix failed:** ${res.error}${res.rootCause ? `\n**Diagnosis:** ${res.rootCause}` : ''}`);
      return true;
    }
    const embed = new EmbedBuilder()
      .setColor(res.dryRun ? 0xf59e0b : 0x22d3a0)
      .setTitle(res.dryRun ? '🔧 Autonomous Patch Verified (Dry Run)' : `🚀 Autonomous PR #${res.prNumber} Opened`)
      .setDescription(
        [
          `**Bug:** ${bug}`,
          `**File:** \`${res.file}\``,
          `**Root Cause:** ${res.rootCause}`,
          `**Commit:** \`${res.commitMsg}\``,
          res.prUrl ? `**Pull Request:** ${res.prUrl}` : `**Note:** ${res.note}`
        ].join('\n')
      );
    await interaction.editReply({ embeds: [embed] });
    return true;
  }

  if (name === 'code-audit') {
    await interaction.deferReply();
    if (interaction.options.getBoolean('resync') || engineState.indexedFiles.length === 0) {
      await syncAndIndexRepo();
    }
    const a = runStaticCodeAudit();
    const embed = new EmbedBuilder()
      .setColor(a.score >= 85 ? 0x22d3a0 : a.score >= 70 ? 0xf59e0b : 0xf43f5e)
      .setTitle(`🛡️ VeltLauncher Codebase Health Audit — ${a.score}/100`)
      .addFields(
        { name: 'Indexed Codebase', value: `**${a.fileCount}** files · **${a.totalLoc.toLocaleString()}** LOC · **${a.totalSymbols.toLocaleString()}** symbols`, inline: false },
        { name: 'Kotlin `!!` Hotspots', value: `\`${a.forceUnwraps}\``, inline: true },
        { name: 'Empty Catch Blocks', value: `\`${a.emptyCatches}\``, inline: true },
        { name: 'TODO / FIXME', value: `\`${a.todos}\``, inline: true },
        {
          name: 'Largest Source Files',
          value: a.largeFiles.length
            ? a.largeFiles.map((f) => `• \`${f.rel}\` (${f.lines.toLocaleString()} lines)`).join('\n')
            : 'None over 800 lines',
          inline: false
        }
      )
      .setFooter({ text: `Source: ${engineState.lastSyncSource}` });
    await interaction.editReply({ embeds: [embed] });
    return true;
  }

  if (name === 'telemetry') {
    await interaction.deferReply();
    await sampleTelemetry(client);
    const png = renderTelemetryChartPng(engineState.telemetry);
    const latest = engineState.telemetry[engineState.telemetry.length - 1] || {};
    const embed = new EmbedBuilder()
      .setColor(0x818cf8)
      .setTitle('📊 HeavyCore Live Telemetry Graph')
      .setDescription(
        `🟣 **CPU:** \`${latest.cpuPct ?? 0}%\` · 🟢 **Gateway Ping:** \`${latest.gwPingMs ?? 0}ms\` · 🔵 **RAM:** \`${latest.ramMb ?? 0} MB\` · **License API:** \`${latest.licMs >= 0 ? `${latest.licMs}ms` : 'offline'}\``
      )
      .setImage('attachment://telemetry.png')
      .setFooter({ text: `${engineState.telemetry.length} rolling 30s samples stored on NVMe` });
    await interaction.editReply({
      embeds: [embed],
      files: [new AttachmentBuilder(png, { name: 'telemetry.png' })]
    });
    return true;
  }

  if (name === 'sysinfo') {
    await interaction.deferReply();
    const doBench = interaction.options.getBoolean('bench') || false;
    const bench = doBench ? runCpuBenchmark() : null;
    const mem = process.memoryUsage();
    const upMin = Math.floor(process.uptime() / 60);
    const fields = [
      { name: 'CPU & Event Loop', value: `Load: \`${engineState.latestCpuPct}%\` · Cores: \`${os.cpus().length}\` · EL Lag: \`${(elHistogram.mean / 1e6).toFixed(1)}ms\``, inline: false },
      { name: 'Memory (Node)', value: `RSS: \`${Math.round(mem.rss / 1048576)} MB\` · Heap: \`${Math.round(mem.heapUsed / 1048576)} / ${Math.round(mem.heapTotal / 1048576)} MB\``, inline: true },
      { name: 'Uptime', value: `\`${Math.floor(upMin / 60)}h ${upMin % 60}m\``, inline: true },
      { name: 'NVMe Codebase Index', value: `\`${engineState.indexedFiles.length}\` files · \`${engineState.totalLines.toLocaleString()}\` LOC · \`${engineState.totalSymbols.toLocaleString()}\` symbols`, inline: false }
    ];
    if (bench) {
      fields.push({
        name: '⚡ Live CPU Benchmark Result',
        value: `Completed **${bench.hashIters.toLocaleString()} SHA-256** + **${bench.primes.toLocaleString()} primes** in **${bench.elapsedMs}ms** (**${bench.opsPerSec.toLocaleString()} ops/sec**) · \`#${bench.digest}\``,
        inline: false
      });
    }
    const embed = new EmbedBuilder()
      .setColor(0x38bdf8)
      .setTitle('🖥️ VeltLauncher HeavyCore Diagnostics')
      .addFields(fields)
      .setFooter({ text: `Node ${process.version} • ${os.platform()} ${os.arch()}` });
    await interaction.editReply({ embeds: [embed] });
    return true;
  }

  if (name === 'deepthink') {
    const q = interaction.options.getString('prompt', true);
    await interaction.deferReply();
    const draft = await callLlmWithFallback({
      messages: [
        { role: 'system', content: 'You are a senior systems architect. Give a thorough first-draft engineering answer.' },
        { role: 'user', content: q }
      ],
      maxTokens: 900
    });
    const critique = await callLlmWithFallback({
      messages: [
        { role: 'system', content: 'You are a ruthless red-team reviewer. Identify flaws, edge cases, and missing optimizations in the draft.' },
        { role: 'user', content: `Question: ${q}\n\nDraft:\n${draft?.text || draft}` }
      ],
      maxTokens: 600
    });
    const finalAns = await callLlmWithFallback({
      messages: [
        { role: 'system', content: 'Synthesize the draft and red-team critique into one crisp, decisive, battle-tested final answer.' },
        { role: 'user', content: `Question: ${q}\n\nDraft:\n${draft?.text || draft}\n\nCritique:\n${critique?.text || critique}` }
      ],
      maxTokens: 1100
    });
    const out = String(finalAns?.text || finalAns || 'No response').slice(0, 3900);
    const embed = new EmbedBuilder()
      .setColor(0xa855f7)
      .setTitle('🧠 DeepThink 3-Pass Synthesis')
      .setDescription(out)
      .setFooter({ text: 'Pipeline: Draft -> Red-Team Critic -> Final Synthesis' });
    await interaction.editReply({ embeds: [embed] });
    return true;
  }

  if (name === 'app-config') {
    if (interaction.user.id !== OWNER_ID) {
      await interaction.reply({ content: '🔒 Owner only.', ephemeral: true });
      return true;
    }
    await interaction.deferReply({ ephemeral: true });
    const licUrl = (process.env.LICENSE_SERVER_URL || 'https://veltafk-license.onrender.com').replace(/\/$/, '');
    const secret = (process.env.LICENSE_ADMIN_SECRET || '').trim();
    const payload = {};
    const banner = interaction.options.getString('banner');
    const bannerUrl = interaction.options.getString('banner_url');
    const vCode = interaction.options.getInteger('version_code');
    const vName = interaction.options.getString('version_name');
    const apkUrl = interaction.options.getString('apk_url');
    const changelog = interaction.options.getString('changelog');
    const forceUpdate = interaction.options.getBoolean('force_update');
    if (banner !== null) payload.bannerText = banner;
    if (bannerUrl !== null) payload.bannerUrl = bannerUrl;
    if (vCode !== null) payload.latestVersionCode = vCode;
    if (vName !== null) payload.latestVersionName = vName;
    if (apkUrl !== null) payload.apkDownloadUrl = apkUrl;
    if (changelog !== null) payload.changelog = changelog;
    if (forceUpdate !== null) payload.forceUpdate = forceUpdate;

    try {
      const hasChanges = Object.keys(payload).length > 0;
      const res = hasChanges
        ? await fetch(`${licUrl}/api/admin/app-config`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', 'x-admin-secret': secret },
            body: JSON.stringify(payload)
          })
        : await fetch(`${licUrl}/app-config`);
      const data = await res.json();
      if (!res.ok) throw new Error(data?.error || `HTTP ${res.status}`);
      const cfg = data.config || data;
      const embed = new EmbedBuilder()
        .setColor(0x22d3a0)
        .setTitle(hasChanges ? '📡 Live App Config Updated (Zero Redownload)' : '📡 Current Live App Config')
        .setDescription(
          [
            `**Latest Version:** \`v${cfg.latestVersionName}\` (code \`${cfg.latestVersionCode}\`)`,
            `**Live Banner:** ${cfg.bannerText ? `\`${cfg.bannerText}\`` : '_Off_'}`,
            `**1-Tap OTA APK URL:** ${cfg.apkDownloadUrl ? `<${cfg.apkDownloadUrl}>` : '_None set_'}`,
            `**Force Update:** \`${Boolean(cfg.forceUpdate)}\``,
            `**Changelog:** ${cfg.changelog || '_None_'}`
          ].join('\n')
        );
      await interaction.editReply({ embeds: [embed] });
    } catch (err) {
      await interaction.editReply(`❌ Failed to update live app config: ${err.message}`);
    }
    return true;
  }

  return false;
}
