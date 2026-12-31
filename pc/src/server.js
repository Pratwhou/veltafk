import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import express from 'express';
import { Server as SocketIOServer } from 'socket.io';
import prismarineAuth from 'prismarine-auth';
const { Authflow, Titles } = prismarineAuth;
import { JavaAdapter } from './adapters/javaAdapter.js';
import { BedrockAdapter } from './adapters/bedrockAdapter.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');
const PUBLIC_DIR = path.join(ROOT_DIR, 'public');
const DATA_DIR = path.join(ROOT_DIR, 'data');
const CONFIG_PATH = path.join(DATA_DIR, 'config.json');
const AUTH_CACHE_DIR = path.join(ROOT_DIR, 'auth-cache');
const BEDROCK_AUTH_CACHE_DIR = path.join(AUTH_CACHE_DIR, 'bedrock');

const PORT = Number(process.env.PORT) || 3000;
const HOST = '0.0.0.0';
const OWNER_EDITION = process.env.VELT_OWNER_EDITION === '1' || fs.existsSync(path.join(ROOT_DIR, '.owner_edition'));
const LICENSE_SERVER_URL = (process.env.LICENSE_SERVER_URL || 'https://veltafk-license.onrender.com').trim().replace(/\/$/, '');
const DEVICE_ID_PATH = path.join(DATA_DIR, 'device-id.txt');
const LICENSE_PATH = path.join(DATA_DIR, 'license.json');
const PC_APP_VERSION = '2.0.4';

fs.mkdirSync(DATA_DIR, { recursive: true });
fs.mkdirSync(AUTH_CACHE_DIR, { recursive: true });
fs.mkdirSync(BEDROCK_AUTH_CACHE_DIR, { recursive: true });

function getOrCreateDeviceId() {
  try {
    if (fs.existsSync(DEVICE_ID_PATH)) {
      const existing = fs.readFileSync(DEVICE_ID_PATH, 'utf8').trim();
      if (existing.length >= 8) return existing;
    }
  } catch {}
  const id = 'pc-' + crypto.randomBytes(12).toString('hex');
  try { fs.writeFileSync(DEVICE_ID_PATH, id, 'utf8'); } catch {}
  return id;
}

const PC_DEVICE_ID = getOrCreateDeviceId();

function loadLicenseState() {
  if (OWNER_EDITION) {
    return { licensed: true, key: 'OWNER-EDITION', lifetime: true, adFree: true, expiresAt: null, message: 'Owner Edition — Keyless' };
  }
  try {
    if (fs.existsSync(LICENSE_PATH)) {
      const raw = JSON.parse(fs.readFileSync(LICENSE_PATH, 'utf8'));
      if (raw && raw.key) {
        return {
          licensed: Boolean(raw.licensed),
          key: String(raw.key).trim().toUpperCase(),
          lifetime: Boolean(raw.lifetime),
          adFree: raw.adFree !== false,
          expiresAt: raw.expiresAt || null,
          durationLabel: raw.durationLabel || '',
          message: raw.message || ''
        };
      }
    }
  } catch {}
  return { licensed: false, key: '', lifetime: false, adFree: false, expiresAt: null, message: 'Enter your VeltLauncher license key to unlock.' };
}

let licenseState = loadLicenseState();

function saveLicenseState() {
  if (OWNER_EDITION) return;
  try { fs.writeFileSync(LICENSE_PATH, JSON.stringify(licenseState, null, 2), 'utf8'); } catch {}
}

async function callLicenseServer(endpoint, payload) {
  const res = await fetch(`${LICENSE_SERVER_URL}${endpoint}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(12000)
  });
  const data = await res.json().catch(() => ({}));
  return { ok: res.ok && data.valid === true, status: res.status, data };
}

async function verifyLicenseHeartbeat() {
  if (OWNER_EDITION || !licenseState.key) return;
  try {
    const active = getActiveSession();
    const { ok, data } = await callLicenseServer('/api/heartbeat', {
      key: licenseState.key,
      deviceId: PC_DEVICE_ID,
      mcUsername: active?.status?.username || '',
      serverHost: active?.server?.host || '',
      connectionState: active?.status?.state || 'IDLE'
    });
    if (ok) {
      licenseState = {
        ...licenseState,
        licensed: true,
        lifetime: Boolean(data.lifetime),
        adFree: data.adFree !== false,
        expiresAt: data.expiresAt || null,
        durationLabel: data.durationLabel || licenseState.durationLabel || '',
        message: 'Active'
      };
      saveLicenseState();
      io.emit('licenseUpdated', licenseState);
    } else if (data?.reason) {
      licenseState = { ...licenseState, licensed: false, message: data.reason };
      saveLicenseState();
      io.emit('licenseUpdated', licenseState);
    }
  } catch {
    // Keep cached state on transient offline hiccup
  }
}
if (!OWNER_EDITION) {
  setInterval(verifyLicenseHeartbeat, 45_000);
}

const DEFAULT_CONFIG = {
  accounts: [],
  servers: [
    {
      id: 'sample-java',
      name: 'Survival SMP (Java)',
      edition: 'java',
      host: 'play.example.net',
      port: 25565,
      accountLabel: 'main-account',
      version: ''
    },
    {
      id: 'sample-bedrock',
      name: 'Pocket Realm (Bedrock)',
      edition: 'bedrock',
      host: 'play.example.net',
      port: 19132,
      accountLabel: 'bedrock-main',
      version: ''
    }
  ],
  macros: ['/home', '/spawn', '/bal', '/tpa', '/warp'],
  afk: {
    autoReconnect: true,
    reconnectDelaySec: 10,
    antiAfk: true,
    autoEat: true,
    autoWelcome: true,
    lowHpDisconnect: false,
    lowHpThreshold: 6,
    keywordAlert: false,
    keywords: ['admin', 'mod', 'whisper'],
    discordKickDm: true,
    discordNotifyTarget: ''
  }
};

function loadConfig() {
  try {
    if (!fs.existsSync(CONFIG_PATH)) {
      fs.writeFileSync(CONFIG_PATH, JSON.stringify(DEFAULT_CONFIG, null, 2), 'utf8');
      return structuredClone(DEFAULT_CONFIG);
    }
    const raw = JSON.parse(fs.readFileSync(CONFIG_PATH, 'utf8'));
    return {
      accounts: Array.isArray(raw.accounts) ? raw.accounts : [],
      servers: Array.isArray(raw.servers) ? raw.servers : DEFAULT_CONFIG.servers,
      macros: Array.isArray(raw.macros) ? raw.macros : DEFAULT_CONFIG.macros,
      afk: { ...DEFAULT_CONFIG.afk, ...(raw.afk || {}) }
    };
  } catch (err) {
    console.warn('[config] Failed to read config.json, resetting defaults:', err.message);
    return structuredClone(DEFAULT_CONFIG);
  }
}

let appConfig = loadConfig();

function saveConfig() {
  try {
    fs.writeFileSync(CONFIG_PATH, JSON.stringify(appConfig, null, 2), 'utf8');
  } catch (err) {
    console.error('[config] Failed to persist config.json:', err.message);
  }
}

const MAX_CHAT_HISTORY = 150;

// Simultaneous Multi-Account Session Registry: Map<sessionId, SessionRecord>
const sessions = new Map();
let activeSessionId = null;
let pendingAccountLogin = null;

function createIdleStatus() {
  return {
    state: 'disconnected',
    message: 'Idle — pick a server to connect',
    edition: null,
    username: null,
    server: null
  };
}

function getActiveSession() {
  if (activeSessionId && sessions.has(activeSessionId)) {
    return sessions.get(activeSessionId);
  }
  const first = sessions.values().next().value || null;
  activeSessionId = first ? first.id : null;
  return first;
}

function serializeSessionsSummary() {
  return [...sessions.values()].map((s) => ({
    id: s.id,
    serverName: s.serverCfg.name,
    host: s.serverCfg.host,
    port: s.serverCfg.port,
    edition: s.serverCfg.edition,
    accountLabel: s.serverCfg.accountLabel,
    username: s.status.username || s.serverCfg.accountLabel,
    state: s.status.state,
    message: s.status.message,
    hp: s.stats?.health ?? null,
    ping: s.stats?.ping ?? null,
    selected: s.id === activeSessionId
  }));
}

function broadcastSessions() {
  io.emit('sessionsUpdate', {
    activeSessionId,
    sessions: serializeSessionsSummary()
  });
}

function emitFullSelectedState(target = io) {
  const s = getActiveSession();
  target.emit('status', s ? s.status : createIdleStatus());
  target.emit('stats', s ? s.stats : null);
  target.emit('inventoryUpdate', s ? s.inventory : null);
  target.emit('windowClose', {});
  if (s?.window) target.emit('windowOpen', s.window);
  target.emit('mapPaused', s ? s.mapPaused : false);
  target.emit('chatReplay', s ? s.chatHistory : []);
  if (s?.msaCode) {
    target.emit('msaCode', s.msaCode);
  } else if (pendingAccountLogin?.msaCode) {
    target.emit('msaCode', pendingAccountLogin.msaCode);
  } else {
    target.emit('msaClear');
  }
}

function upsertAccountRecord({ label, edition, username = null }) {
  const cleanLabel = String(label || '').trim().slice(0, 48);
  const cleanEd = edition === 'bedrock' ? 'bedrock' : 'java';
  if (!cleanLabel) return null;
  const id = `${cleanEd}:${cleanLabel.toLowerCase()}`;
  const existing = appConfig.accounts.find((a) => a.id === id);
  if (existing) {
    if (username) existing.username = username;
    existing.lastUsedAt = Date.now();
  } else {
    appConfig.accounts.unshift({
      id,
      label: cleanLabel,
      edition: cleanEd,
      username: username || cleanLabel,
      lastUsedAt: Date.now()
    });
  }
  saveConfig();
  broadcastConfig();
  return appConfig.accounts.find((a) => a.id === id);
}

function clearAccountCache(label, edition) {
  const dir = edition === 'bedrock' ? BEDROCK_AUTH_CACHE_DIR : AUTH_CACHE_DIR;
  const hash = crypto.createHash('sha1').update(String(label || '')).digest('hex').slice(0, 6);
  try {
    if (fs.existsSync(dir)) {
      for (const f of fs.readdirSync(dir)) {
        if (f.startsWith(`${hash}_`)) {
          fs.rmSync(path.join(dir, f), { force: true });
        }
      }
    }
  } catch {}
}

const app = express();
app.use(express.json({ limit: '64kb' }));
app.use(express.static(PUBLIC_DIR, {
  setHeaders(res, filePath) {
    if (filePath.endsWith('sw.js')) {
      res.setHeader('Cache-Control', 'no-cache');
    }
  }
}));

app.get('/api/health', (_req, res) => {
  const s = getActiveSession();
  res.json({
    ok: true,
    activeSessions: sessions.size,
    status: s ? s.status.state : 'disconnected',
    edition: s ? s.status.edition : null,
    uptimeSec: Math.floor(process.uptime())
  });
});

app.get('/api/config', (_req, res) => {
  res.json(appConfig);
});

app.use(express.json());
app.get('/api/license/status', (_req, res) => {
  res.json({ ownerEdition: OWNER_EDITION, license: licenseState });
});
app.post('/api/license/activate', async (req, res) => {
  if (OWNER_EDITION) return res.json({ ok: true, license: licenseState });
  const key = String(req.body?.key || '').trim().toUpperCase();
  if (!key) return res.status(400).json({ ok: false, error: 'Enter your license key.' });
  try {
    const { ok, data } = await callLicenseServer('/api/activate', {
      key,
      deviceId: PC_DEVICE_ID,
      platform: 'pc',
      appVersion: PC_APP_VERSION
    });
    if (!ok) {
      return res.status(403).json({ ok: false, error: data?.reason || 'Invalid or maxed-out license key.' });
    }
    licenseState = {
      licensed: true,
      key: data.key || key,
      lifetime: Boolean(data.lifetime),
      adFree: data.adFree !== false,
      expiresAt: data.expiresAt || null,
      durationLabel: data.durationLabel || '',
      message: 'Verified'
    };
    saveLicenseState();
    io.emit('licenseUpdated', licenseState);
    return res.json({ ok: true, license: licenseState });
  } catch (err) {
    return res.status(502).json({ ok: false, error: `License server unreachable: ${err.message}` });
  }
});
app.post('/api/license/clear', (_req, res) => {
  if (OWNER_EDITION) return res.json({ ok: true, license: licenseState });
  licenseState = { licensed: false, key: '', lifetime: false, adFree: false, expiresAt: null, message: 'Enter your VeltLauncher license key to unlock.' };
  saveLicenseState();
  io.emit('licenseUpdated', licenseState);
  res.json({ ok: true, license: licenseState });
});

const server = http.createServer(app);
const io = new SocketIOServer(server, {
  cors: { origin: false },
  pingInterval: 25000,
  pingTimeout: 20000
});

function broadcastConfig() {
  io.emit('configUpdate', appConfig);
}

function sanitizeServerInput(input) {
  const edition = input?.edition === 'bedrock' ? 'bedrock' : 'java';
  const defaultPort = edition === 'bedrock' ? 19132 : 25565;
  const host = String(input?.host || '').trim();
  const parsedPort = Number(input?.port);
  const port = Number.isInteger(parsedPort) && parsedPort >= 1 && parsedPort <= 65535 ? parsedPort : defaultPort;
  const name = String(input?.name || `${host}:${port}`).trim().slice(0, 48);
  const accountLabel = String(input?.accountLabel || 'main-account').trim().slice(0, 64) || 'main-account';
  const version = String(input?.version || '').trim().slice(0, 24);

  if (!host || host.length > 255 || /\s/.test(host)) {
    throw new Error('Please enter a valid server host or IP address.');
  }

  return {
    id: String(input?.id || crypto.randomUUID()),
    name: name || `${host}:${port}`,
    edition,
    host,
    port,
    accountLabel,
    version
  };
}

function stopSessionById(sessionId, reason = 'Disconnected by user') {
  const rec = sessions.get(sessionId);
  if (!rec) return;
  sessions.delete(sessionId);
  try {
    rec.adapter.removeAllListeners();
    rec.adapter.disconnect(reason);
  } catch (err) {
    console.warn('[server] Error stopping adapter:', err.message);
  }
  if (activeSessionId === sessionId) {
    const next = sessions.values().next().value || null;
    activeSessionId = next ? next.id : null;
  }
  broadcastSessions();
  emitFullSelectedState(io);
}

function stopAllSessions(reason = 'Disconnected by user') {
  for (const id of [...sessions.keys()]) {
    const rec = sessions.get(id);
    if (!rec) continue;
    try {
      rec.adapter.removeAllListeners();
      rec.adapter.disconnect(reason);
    } catch {}
    sessions.delete(id);
  }
  activeSessionId = null;
  broadcastSessions();
  emitFullSelectedState(io);
}

function startSession(rawServerConfig) {
  const serverCfg = sanitizeServerInput(rawServerConfig);
  const sessionKey = `${serverCfg.edition}:${serverCfg.accountLabel.toLowerCase()}@${serverCfg.host.toLowerCase()}:${serverCfg.port}`;

  // If this exact account+server is already open, restart only that single session (keep all other accounts running!)
  if (sessions.has(sessionKey)) {
    stopSessionById(sessionKey, 'Restarting session...');
  }

  const adapter =
    serverCfg.edition === 'bedrock'
      ? new BedrockAdapter(BEDROCK_AUTH_CACHE_DIR, OWNER_EDITION)
      : new JavaAdapter(AUTH_CACHE_DIR, OWNER_EDITION);

  const rec = {
    id: sessionKey,
    serverCfg,
    adapter,
    status: {
      state: 'connecting',
      message: `Connecting ${serverCfg.accountLabel} to ${serverCfg.host}:${serverCfg.port}...`,
      edition: serverCfg.edition,
      username: serverCfg.accountLabel,
      server: `${serverCfg.host}:${serverCfg.port}`
    },
    stats: null,
    msaCode: null,
    inventory: null,
    window: null,
    mapPaused: false,
    chatHistory: []
  };

  sessions.set(sessionKey, rec);
  activeSessionId = sessionKey;
  broadcastSessions();
  emitFullSelectedState(io);

  adapter.on('msaCode', (payload) => {
    const enriched = {
      ...payload,
      sessionId: sessionKey,
      accountLabel: serverCfg.accountLabel,
      edition: serverCfg.edition,
      issuedAt: Date.now()
    };
    rec.msaCode = enriched;
    if (activeSessionId === sessionKey) {
      io.emit('msaCode', enriched);
    }
    broadcastSessions();
  });

  adapter.on('status', (status) => {
    const prevConnectedAt = rec.connectedAt || null;
    const msgStr = String(status.message || '');
    const isManual = /disconnected by user|restarting|manual|stopped/i.test(msgStr);
    if (status.state === 'online') {
      if (!rec.connectedAt) rec.connectedAt = Date.now();
    } else if (status.state === 'disconnected' || status.state === 'reconnecting') {
      if (prevConnectedAt && !isManual && appConfig.afk?.discordKickDm !== false) {
        const nowMs = Date.now();
        if (!rec.lastKickAlertAt || nowMs - rec.lastKickAlertAt >= 15_000) {
          rec.lastKickAlertAt = nowMs;
          const durSec = Math.max(0, Math.floor((nowMs - prevConnectedAt) / 1000));
          const keyStr = OWNER_EDITION ? 'OWNER-EDITION' : (licenseState.key || '');
          if (keyStr) {
            fetch(`${LICENSE_SERVER_URL}/api/event/disconnect`, {
              method: 'POST',
              headers: { 'Content-Type': 'application/json' },
              body: JSON.stringify({
                key: keyStr,
                deviceId: PC_DEVICE_ID,
                discordTarget: appConfig.afk?.discordNotifyTarget || '',
                mcUsername: status.username || rec.status?.username || serverCfg.accountLabel,
                serverHost: `${serverCfg.host}:${serverCfg.port}`,
                edition: serverCfg.edition === 'bedrock' ? 'Bedrock' : 'Java',
                reason: msgStr || 'Disconnected by server',
                sessionDurationSec: durSec,
                autoReconnect: status.state === 'reconnecting' || Boolean(appConfig.afk?.autoReconnect)
              }),
              signal: AbortSignal.timeout(10000)
            }).catch(() => {});
          }
        }
      }
      rec.connectedAt = null;
    }
    const enrichedStatus = { ...status, connectedAt: rec.connectedAt || null };
    rec.status = enrichedStatus;
    if (status.username) {
      upsertAccountRecord({ label: serverCfg.accountLabel, edition: serverCfg.edition, username: status.username });
    }
    if (status.state === 'online' || status.state === 'disconnected') {
      rec.msaCode = null;
      if (activeSessionId === sessionKey) io.emit('msaClear');
    }
    if (activeSessionId === sessionKey) {
      io.emit('status', enrichedStatus);
    }
    broadcastSessions();
  });

  adapter.on('chat', (msg) => {
    rec.chatHistory.push(msg);
    if (rec.chatHistory.length > MAX_CHAT_HISTORY) rec.chatHistory.shift();
    if (activeSessionId === sessionKey) {
      io.emit('chat', msg);
    }
  });

  adapter.on('stats', (stats) => {
    rec.stats = stats;
    if (activeSessionId === sessionKey) {
      io.emit('stats', stats);
    }
    broadcastSessions();
  });

  adapter.on('mapUpdate', (mapData) => {
    if (activeSessionId === sessionKey) {
      io.emit('mapUpdate', mapData);
    }
  });

  adapter.on('inventoryUpdate', (inv) => {
    rec.inventory = inv;
    if (activeSessionId === sessionKey) {
      io.emit('inventoryUpdate', inv);
    }
  });

  adapter.on('windowOpen', (win) => {
    rec.window = win;
    if (activeSessionId === sessionKey) {
      io.emit('windowOpen', win);
    }
  });

  adapter.on('windowClose', (payload) => {
    rec.window = null;
    if (activeSessionId === sessionKey) {
      io.emit('windowClose', payload);
    }
  });

  adapter.on('kicked', (payload) => {
    const sysMsg = {
      id: `${Date.now()}-kick`,
      timestamp: Date.now(),
      position: 'system',
      segments: [{ text: `Kicked: ${payload.reason}`, color: '#f87171', bold: true, italic: false, underlined: false, strikethrough: false, obfuscated: false, clickEvent: null, hoverText: null }],
      plain: `Kicked: ${payload.reason}`,
      keywordHit: null
    };
    rec.chatHistory.push(sysMsg);
    if (rec.chatHistory.length > MAX_CHAT_HISTORY) rec.chatHistory.shift();
    if (activeSessionId === sessionKey) {
      io.emit('chat', sysMsg);
      io.emit('kicked', payload);
    }
  });

  adapter.on('error', (payload) => {
    io.emit('botError', { message: `[${rec.serverCfg.accountLabel}] ${payload?.message || 'Error'}` });
  });

  adapter.on('alert', (payload) => {
    io.emit('alert', { ...payload, message: `[${rec.serverCfg.accountLabel}] ${payload?.message || ''}` });
  });

  adapter.connect(serverCfg, appConfig.afk);
  return rec;
}

async function loginMicrosoftAccount({ label, edition = 'java', forceFresh = false }) {
  const cleanLabel = String(label || '').trim().slice(0, 48);
  const cleanEd = edition === 'bedrock' ? 'bedrock' : 'java';
  if (!cleanLabel) throw new Error('Enter an account label (e.g. main, alt-1, alt-2).');
  if (forceFresh) clearAccountCache(cleanLabel, cleanEd);

  const cacheDir = cleanEd === 'bedrock' ? BEDROCK_AUTH_CACHE_DIR : AUTH_CACHE_DIR;
  const authOptions =
    cleanEd === 'bedrock'
      ? { flow: 'live', authTitle: Titles.MinecraftNintendoSwitch, deviceType: 'Nintendo' }
      : { flow: 'live', authTitle: Titles.MinecraftJava, deviceType: 'Win32' };

  pendingAccountLogin = { label: cleanLabel, edition: cleanEd, msaCode: null };

  const flow = new Authflow(cleanLabel, cacheDir, authOptions, (code) => {
    const msaPayload = {
      userCode: code.user_code,
      verificationUri: code.verification_uri || 'https://www.microsoft.com/link',
      expiresIn: code.expires_in || 900,
      message: code.message || '',
      accountLabel: cleanLabel,
      edition: cleanEd,
      issuedAt: Date.now()
    };
    if (pendingAccountLogin) pendingAccountLogin.msaCode = msaPayload;
    io.emit('msaCode', msaPayload);
  });

  try {
    let username = cleanLabel;
    if (cleanEd === 'java') {
      const mc = await flow.getMinecraftJavaToken({ fetchProfile: true });
      username = mc?.profile?.name || cleanLabel;
    } else {
      const xbl = await flow.getXboxToken();
      username = xbl?.userXUID ? `${cleanLabel} (XUID ${xbl.userXUID.slice(-4)})` : cleanLabel;
    }
    pendingAccountLogin = null;
    io.emit('msaClear');
    const saved = upsertAccountRecord({ label: cleanLabel, edition: cleanEd, username });
    io.emit('accountLoggedIn', saved);
    return saved;
  } catch (err) {
    pendingAccountLogin = null;
    io.emit('msaClear');
    throw err;
  }
}

io.on('connection', (socket) => {
  const active = getActiveSession();
  socket.emit('bootstrap', {
    ownerEdition: OWNER_EDITION,
    version: PC_APP_VERSION,
    license: licenseState,
    config: appConfig,
    activeSessionId,
    sessions: serializeSessionsSummary(),
    status: active ? active.status : createIdleStatus(),
    stats: active ? active.stats : null,
    msaCode: active?.msaCode || pendingAccountLogin?.msaCode || null,
    inventory: active ? active.inventory : null,
    window: active ? active.window : null,
    mapPaused: active ? active.mapPaused : false,
    chatHistory: active ? active.chatHistory : []
  });

  // Dedicated Microsoft Account Login / Logout
  socket.on('loginAccount', async (payload, cb) => {
    try {
      const saved = await loginMicrosoftAccount(payload || {});
      if (typeof cb === 'function') cb({ ok: true, account: saved });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
      socket.emit('botError', { message: `Login failed: ${err.message}` });
    }
  });

  socket.on('logoutAccount', ({ id, label, edition } = {}, cb) => {
    const target = appConfig.accounts.find((a) => a.id === id) || { label, edition };
    if (target?.label) {
      clearAccountCache(target.label, target.edition || 'java');
    }
    appConfig.accounts = appConfig.accounts.filter((a) => a.id !== id);
    saveConfig();
    broadcastConfig();
    if (typeof cb === 'function') cb({ ok: true });
  });

  // Server CRUD
  socket.on('saveServer', (payload, cb) => {
    try {
      const clean = sanitizeServerInput(payload);
      const existingIdx = appConfig.servers.findIndex((s) => s.id === clean.id);
      if (existingIdx >= 0) {
        appConfig.servers[existingIdx] = clean;
      } else {
        appConfig.servers.unshift(clean);
      }
      saveConfig();
      broadcastConfig();
      if (typeof cb === 'function') cb({ ok: true, server: clean });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
    }
  });

  socket.on('deleteServer', (serverId, cb) => {
    appConfig.servers = appConfig.servers.filter((s) => s.id !== serverId);
    saveConfig();
    broadcastConfig();
    if (typeof cb === 'function') cb({ ok: true });
  });

  // Macros CRUD
  socket.on('addMacro', (command, cb) => {
    const cmd = String(command || '').trim().slice(0, 120);
    if (!cmd) {
      if (typeof cb === 'function') cb({ ok: false, error: 'Command cannot be empty' });
      return;
    }
    if (!appConfig.macros.includes(cmd)) {
      appConfig.macros.push(cmd);
      saveConfig();
      broadcastConfig();
    }
    if (typeof cb === 'function') cb({ ok: true });
  });

  socket.on('deleteMacro', (command, cb) => {
    appConfig.macros = appConfig.macros.filter((m) => m !== command);
    saveConfig();
    broadcastConfig();
    if (typeof cb === 'function') cb({ ok: true });
  });

  // AFK settings (applies to ALL simultaneous running sessions)
  socket.on('updateAfk', (patch, cb) => {
    if (!patch || typeof patch !== 'object') return;
    const next = { ...appConfig.afk };
    if (typeof patch.autoReconnect === 'boolean') next.autoReconnect = patch.autoReconnect;
    if (patch.reconnectDelaySec !== undefined) {
      next.reconnectDelaySec = Math.max(3, Math.min(120, Math.round(Number(patch.reconnectDelaySec) || 10)));
    }
    if (typeof patch.antiAfk === 'boolean') next.antiAfk = patch.antiAfk;
    if (OWNER_EDITION && typeof patch.autoEat === 'boolean') next.autoEat = patch.autoEat;
    if (OWNER_EDITION && typeof patch.autoWelcome === 'boolean') next.autoWelcome = patch.autoWelcome;
    if (typeof patch.lowHpDisconnect === 'boolean') next.lowHpDisconnect = patch.lowHpDisconnect;
    if (patch.lowHpThreshold !== undefined) {
      next.lowHpThreshold = Math.max(1, Math.min(19, Math.round(Number(patch.lowHpThreshold) || 6)));
    }
    if (typeof patch.keywordAlert === 'boolean') next.keywordAlert = patch.keywordAlert;
    if (Array.isArray(patch.keywords)) {
      next.keywords = patch.keywords
        .map((k) => String(k || '').trim())
        .filter(Boolean)
        .slice(0, 20);
    }

    appConfig.afk = next;
    saveConfig();
    for (const rec of sessions.values()) {
      rec.adapter.updateAfkConfig(appConfig.afk);
    }
    broadcastConfig();
    if (typeof cb === 'function') cb({ ok: true, afk: appConfig.afk });
  });

  // Simultaneous Session Lifecycle
  socket.on('connectServer', (payload, cb) => {
    try {
      if (!OWNER_EDITION && !licenseState.licensed) {
        throw new Error('Activate a valid VeltLauncher license key first.');
      }
      let target = payload;
      if (typeof payload === 'string') {
        target = appConfig.servers.find((s) => s.id === payload);
        if (!target) throw new Error('Saved server not found.');
      } else if (payload && payload.serverId) {
        const base = appConfig.servers.find((s) => s.id === payload.serverId);
        if (!base) throw new Error('Saved server not found.');
        target = { ...base, accountLabel: payload.accountLabel || base.accountLabel };
      }
      const rec = startSession(target);
      if (typeof cb === 'function') cb({ ok: true, sessionId: rec.id });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
      socket.emit('botError', { message: err.message });
    }
  });

  socket.on('selectSession', (sessionId, cb) => {
    if (sessions.has(sessionId)) {
      activeSessionId = sessionId;
      broadcastSessions();
      emitFullSelectedState(io);
      if (typeof cb === 'function') cb({ ok: true });
    } else if (typeof cb === 'function') {
      cb({ ok: false, error: 'Session not found' });
    }
  });

  socket.on('disconnectSession', (sessionId) => {
    if (sessionId) {
      stopSessionById(sessionId, 'Disconnected by user');
    } else if (activeSessionId) {
      stopSessionById(activeSessionId, 'Disconnected by user');
    }
  });

  socket.on('disconnectServer', () => {
    if (activeSessionId) {
      stopSessionById(activeSessionId, 'Disconnected by user');
    }
  });

  socket.on('disconnectAllSessions', () => {
    stopAllSessions('Disconnected all accounts');
  });

  socket.on('refreshMsa', (_payload, cb) => {
    const s = getActiveSession();
    if (!s) {
      if (typeof cb === 'function') cb({ ok: false, error: 'Select a server or click Login Account first.' });
      return;
    }
    try {
      clearAccountCache(s.serverCfg.accountLabel, s.serverCfg.edition);
      startSession(s.serverCfg);
      if (typeof cb === 'function') cb({ ok: true });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
    }
  });

  socket.on('tabComplete', async ({ text } = {}, cb) => {
    const s = getActiveSession();
    if (!s || typeof s.adapter.tabComplete !== 'function') {
      if (typeof cb === 'function') cb({ ok: false, start: 0, length: 0, matches: [] });
      return;
    }
    try {
      const result = await s.adapter.tabComplete(String(text || ''));
      if (typeof cb === 'function') cb({ ok: true, ...result });
    } catch {
      if (typeof cb === 'function') cb({ ok: false, start: 0, length: 0, matches: [] });
    }
  });

  // Chat & Controls route to currently selected live account
  socket.on('sendChat', (message, cb) => {
    const s = getActiveSession();
    if (!s) {
      if (typeof cb === 'function') cb({ ok: false, error: 'Not connected to any server' });
      return;
    }
    const ok = s.adapter.sendChat(String(message || ''));
    if (typeof cb === 'function') cb({ ok });
  });

  socket.on('control', ({ control, state } = {}) => {
    getActiveSession()?.adapter.setControl(control, state);
  });

  socket.on('turn', ({ deltaYaw, deltaPitch } = {}) => {
    getActiveSession()?.adapter.turn(deltaYaw, deltaPitch);
  });

  socket.on('action', ({ type } = {}) => {
    getActiveSession()?.adapter.action(type);
  });

  socket.on('selectHotbar', ({ slot } = {}) => {
    getActiveSession()?.adapter.selectHotbar(slot);
  });

  socket.on('clickWindowSlot', ({ slot, button, mode } = {}) => {
    getActiveSession()?.adapter.clickWindowSlot(slot, button, mode);
  });

  socket.on('closeWindow', () => {
    getActiveSession()?.adapter.closeWindow();
  });

  socket.on('walkTo', ({ x, z } = {}) => {
    getActiveSession()?.adapter.walkTo(x, z);
  });

  socket.on('stopWalk', () => {
    getActiveSession()?.adapter.stopWalk();
  });

  socket.on('setMapPaused', (paused) => {
    const s = getActiveSession();
    if (!s) return;
    s.mapPaused = Boolean(paused);
    s.adapter.setMapPaused(s.mapPaused);
    io.emit('mapPaused', s.mapPaused);
  });
});

function shutdown(signal) {
  console.log(`\n[server] Received ${signal}, shutting down cleanly...`);
  stopAllSessions('Server shutting down');
  server.close(() => {
    process.exit(0);
  });
  setTimeout(() => process.exit(0), 2000).unref();
}

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('unhandledRejection', (err) => {
  const message = err?.message || String(err);
  console.error('[server] Unhandled rejection:', message);
  io.emit('botError', { message });
});
process.on('uncaughtException', (err) => {
  const message = err?.message || String(err);
  console.error('[server] Uncaught exception:', message);
  io.emit('botError', { message });
});

server.listen(PORT, HOST, () => {
  console.log(`[VeltLauncher] Listening on http://${HOST}:${PORT}`);
  console.log(`[VeltLauncher] Multi-Account Engine Ready · Auth cache: ${AUTH_CACHE_DIR}`);
});
