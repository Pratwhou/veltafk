import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import express from 'express';
import { Server as SocketIOServer } from 'socket.io';
import { JavaAdapter } from './adapters/javaAdapter.js';
import { BedrockAdapter } from './adapters/bedrockAdapter.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');
const PUBLIC_DIR = path.join(ROOT_DIR, 'public');
const DATA_DIR = path.join(ROOT_DIR, 'data');
const CONFIG_PATH = path.join(DATA_DIR, 'config.json');
const AUTH_CACHE_DIR = path.join(ROOT_DIR, 'auth-cache');

const PORT = Number(process.env.PORT) || 3000;
const HOST = '0.0.0.0';

// Ensure required directories exist
fs.mkdirSync(DATA_DIR, { recursive: true });
fs.mkdirSync(AUTH_CACHE_DIR, { recursive: true });

const DEFAULT_CONFIG = {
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
      accountLabel: 'main-account',
      version: ''
    }
  ],
  macros: ['/home', '/spawn', '/bal', '/tpa', '/warp'],
  afk: {
    autoReconnect: true,
    reconnectDelaySec: 10,
    antiAfk: true,
    autoEat: true,
    lowHpDisconnect: false,
    lowHpThreshold: 6,
    keywordAlert: false,
    keywords: ['admin', 'mod', 'whisper']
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

// Live session state (replayed to newly connected mobile browser clients)
const MAX_CHAT_HISTORY = 150;
let activeAdapter = null;
let lastServerConfig = null;
let sessionState = {
  status: {
    state: 'disconnected',
    message: 'Idle — pick a server to connect',
    edition: null,
    username: null,
    server: null
  },
  stats: null,
  msaCode: null,
  inventory: null,
  window: null,
  mapPaused: false,
  chatHistory: []
};

function appendChatHistory(msg) {
  sessionState.chatHistory.push(msg);
  if (sessionState.chatHistory.length > MAX_CHAT_HISTORY) {
    sessionState.chatHistory.shift();
  }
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

// Health & Config REST API
app.get('/api/health', (_req, res) => {
  res.json({
    ok: true,
    status: sessionState.status.state,
    edition: sessionState.status.edition,
    uptimeSec: Math.floor(process.uptime())
  });
});

app.get('/api/config', (_req, res) => {
  res.json(appConfig);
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
    throw new Error('Enter a valid server host or IP address.');
  }

  return {
    id: input?.id && typeof input.id === 'string' ? input.id : crypto.randomUUID(),
    name,
    edition,
    host,
    port,
    accountLabel,
    version
  };
}

function stopActiveSession(reason = 'Disconnected') {
  if (activeAdapter) {
    try {
      activeAdapter.removeAllListeners();
      activeAdapter.disconnect(reason);
    } catch {
      // Ignore cleanup errors
    }
    activeAdapter = null;
  }
  sessionState.msaCode = null;
  sessionState.stats = null;
  sessionState.inventory = null;
  sessionState.window = null;
  sessionState.status = {
    state: 'disconnected',
    message: reason,
    edition: null,
    username: null,
    server: null
  };
  io.emit('msaClear');
  io.emit('status', sessionState.status);
  io.emit('windowClose', { id: null });
}

function startSession(rawServerConfig) {
  const serverCfg = sanitizeServerInput(rawServerConfig);
  lastServerConfig = serverCfg;

  // Stop any existing session cleanly first
  stopActiveSession('Switching servers...');
  sessionState.chatHistory = [];

  const adapter =
    serverCfg.edition === 'bedrock'
      ? new BedrockAdapter(AUTH_CACHE_DIR)
      : new JavaAdapter(AUTH_CACHE_DIR);

  adapter.setMapPaused(sessionState.mapPaused);
  activeAdapter = adapter;

  adapter.on('msaCode', (payload) => {
    const enriched = { ...payload, issuedAt: Date.now() };
    sessionState.msaCode = enriched;
    io.emit('msaCode', enriched);
  });

  adapter.on('status', (status) => {
    sessionState.status = status;
    if (status.state === 'online' || status.state === 'disconnected') {
      sessionState.msaCode = null;
      io.emit('msaClear');
    }
    io.emit('status', status);
  });

  adapter.on('chat', (msg) => {
    appendChatHistory(msg);
    io.emit('chat', msg);
  });

  adapter.on('stats', (stats) => {
    sessionState.stats = stats;
    io.emit('stats', stats);
  });

  adapter.on('mapUpdate', (mapData) => {
    io.emit('mapUpdate', mapData);
  });

  adapter.on('inventoryUpdate', (inv) => {
    sessionState.inventory = inv;
    io.emit('inventoryUpdate', inv);
  });

  adapter.on('windowOpen', (win) => {
    sessionState.window = win;
    io.emit('windowOpen', win);
  });

  adapter.on('windowClose', (payload) => {
    sessionState.window = null;
    io.emit('windowClose', payload);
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
    appendChatHistory(sysMsg);
    io.emit('chat', sysMsg);
    io.emit('kicked', payload);
  });

  adapter.on('error', (payload) => {
    io.emit('botError', payload);
  });

  adapter.on('alert', (payload) => {
    io.emit('alert', payload);
  });

  adapter.connect(serverCfg, appConfig.afk);
}

io.on('connection', (socket) => {
  // Hydrate newly opened mobile browser tab with current session state
  socket.emit('bootstrap', {
    config: appConfig,
    status: sessionState.status,
    stats: sessionState.stats,
    msaCode: sessionState.msaCode,
    inventory: sessionState.inventory,
    window: sessionState.window,
    mapPaused: sessionState.mapPaused,
    chatHistory: sessionState.chatHistory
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

  // AFK settings
  socket.on('updateAfk', (patch, cb) => {
    if (!patch || typeof patch !== 'object') return;
    const next = { ...appConfig.afk };
    if (typeof patch.autoReconnect === 'boolean') next.autoReconnect = patch.autoReconnect;
    if (patch.reconnectDelaySec !== undefined) {
      next.reconnectDelaySec = Math.max(3, Math.min(120, Math.round(Number(patch.reconnectDelaySec) || 10)));
    }
    if (typeof patch.antiAfk === 'boolean') next.antiAfk = patch.antiAfk;
    if (typeof patch.autoEat === 'boolean') next.autoEat = patch.autoEat;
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
    if (activeAdapter) {
      activeAdapter.updateAfkConfig(appConfig.afk);
    }
    broadcastConfig();
    if (typeof cb === 'function') cb({ ok: true, afk: appConfig.afk });
  });

  // Session lifecycle
  socket.on('connectServer', (payload, cb) => {
    try {
      let target = payload;
      if (typeof payload === 'string') {
        target = appConfig.servers.find((s) => s.id === payload);
        if (!target) throw new Error('Saved server not found.');
      }
      startSession(target);
      if (typeof cb === 'function') cb({ ok: true });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
      socket.emit('botError', { message: err.message });
    }
  });

  socket.on('disconnectServer', () => {
    stopActiveSession('Disconnected by user');
  });

  socket.on('refreshMsa', (_payload, cb) => {
    if (!lastServerConfig) {
      if (typeof cb === 'function') cb({ ok: false, error: 'Select a server to connect first.' });
      return;
    }
    try {
      startSession(lastServerConfig);
      if (typeof cb === 'function') cb({ ok: true });
    } catch (err) {
      if (typeof cb === 'function') cb({ ok: false, error: err.message });
    }
  });

  // Chat
  socket.on('sendChat', (message, cb) => {
    if (!activeAdapter) {
      if (typeof cb === 'function') cb({ ok: false, error: 'Not connected to any server' });
      return;
    }
    const ok = activeAdapter.sendChat(String(message || ''));
    if (typeof cb === 'function') cb({ ok });
  });

  // Controls
  socket.on('control', ({ control, state } = {}) => {
    if (activeAdapter) activeAdapter.setControl(control, state);
  });

  socket.on('turn', ({ deltaYaw, deltaPitch } = {}) => {
    if (activeAdapter) activeAdapter.turn(deltaYaw, deltaPitch);
  });

  socket.on('action', ({ type } = {}) => {
    if (activeAdapter) activeAdapter.action(type);
  });

  socket.on('selectHotbar', ({ slot } = {}) => {
    if (activeAdapter) activeAdapter.selectHotbar(slot);
  });

  socket.on('clickWindowSlot', ({ slot, button, mode } = {}) => {
    if (activeAdapter) activeAdapter.clickWindowSlot(slot, button, mode);
  });

  socket.on('closeWindow', () => {
    if (activeAdapter) activeAdapter.closeWindow();
  });

  socket.on('walkTo', ({ x, z } = {}) => {
    if (activeAdapter) activeAdapter.walkTo(x, z);
  });

  socket.on('stopWalk', () => {
    if (activeAdapter) activeAdapter.stopWalk();
  });

  socket.on('setMapPaused', (paused) => {
    sessionState.mapPaused = Boolean(paused);
    if (activeAdapter) activeAdapter.setMapPaused(sessionState.mapPaused);
    io.emit('mapPaused', sessionState.mapPaused);
  });
});

// Clean shutdown handlers
function shutdown(signal) {
  console.log(`\n[server] Received ${signal}, shutting down cleanly...`);
  stopActiveSession('Server shutting down');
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
  console.log(`[VeltLauncher] Auth cache directory: ${AUTH_CACHE_DIR}`);
  console.log(`[VeltLauncher] Config file: ${CONFIG_PATH}`);
});
