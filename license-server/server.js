import express from 'express';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT) || 4000;
const ADMIN_SECRET = (process.env.ADMIN_SECRET || 'veltafk-admin-2026').trim();
const DATA_DIR = path.join(__dirname, 'data');
const DB_FILE = path.join(DATA_DIR, 'licenses.json');

fs.mkdirSync(DATA_DIR, { recursive: true });

function loadDb() {
  try {
    if (fs.existsSync(DB_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DB_FILE, 'utf8'));
      if (parsed && Array.isArray(parsed.keys)) return parsed;
    }
  } catch (e) {
    console.error('[DB] Load error:', e.message);
  }
  return { keys: [] };
}

let db = loadDb();

function saveDb() {
  try {
    fs.writeFileSync(DB_FILE, JSON.stringify(db, null, 2));
  } catch (e) {
    console.error('[DB] Save error:', e.message);
  }
}

function generateKeyCode() {
  const seg = () => crypto.randomBytes(2).toString('hex').toUpperCase();
  return `VELT-${seg()}-${seg()}-${seg()}`;
}

function durationToMs(amount, unit) {
  const n = Number(amount);
  if (!Number.isFinite(n) || n <= 0) return 0;
  switch (unit) {
    case 'minutes': return n * 60 * 1000;
    case 'hours': return n * 60 * 60 * 1000;
    case 'days': return n * 24 * 60 * 60 * 1000;
    case 'years': return n * 365 * 24 * 60 * 60 * 1000;
    default: return n * 24 * 60 * 60 * 1000;
  }
}

function isKeyExpired(rec) {
  if (rec.lifetime) return false;
  if (!rec.expiresAt) return false; // Not activated yet (starts on first activation)
  return Date.now() > rec.expiresAt;
}

function formatKeyForAdmin(rec) {
  const now = Date.now();
  const online = Boolean(rec.lastSeen && now - rec.lastSeen < 120_000 && !rec.revoked && !isKeyExpired(rec));
  const status = rec.revoked
    ? 'revoked'
    : isKeyExpired(rec)
    ? 'expired'
    : rec.activatedAt
    ? 'active'
    : 'unused';
  return { ...rec, adFree: rec.adFree !== false, online, status };
}

const app = express();
app.use(express.json());
app.use(express.static(path.join(__dirname, 'public')));

// CORS for local/mobile clients
app.use((req, res, next) => {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, X-Admin-Secret');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, PATCH, DELETE, OPTIONS');
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  next();
});

function requireAdmin(req, res, next) {
  const secret = (req.headers['x-admin-secret'] || req.query.secret || '').toString().trim();
  if (secret !== ADMIN_SECRET) {
    return res.status(401).json({ error: 'Invalid admin password' });
  }
  next();
}

// Health check
app.get('/health', (_req, res) => res.json({ ok: true, service: 'veltafk-license' }));

// ---------- PUBLIC CLIENT ENDPOINTS (Android & PC Apps) ----------

app.post('/api/activate', (req, res) => {
  const rawKey = String(req.body?.key || '').trim().toUpperCase();
  const deviceId = String(req.body?.deviceId || '').trim();
  const platform = String(req.body?.platform || 'android').trim();
  const appVersion = String(req.body?.appVersion || '1.0.0').trim();
  const mcUsername = String(req.body?.mcUsername || '').trim();

  if (!rawKey || !deviceId) {
    return res.status(400).json({ valid: false, reason: 'Missing license key or device ID.' });
  }

  const rec = db.keys.find((k) => k.key === rawKey);
  if (!rec) {
    return res.status(404).json({ valid: false, reason: 'Invalid license key.' });
  }
  if (rec.revoked) {
    return res.status(403).json({ valid: false, reason: 'This key has been revoked by the owner.' });
  }

  // Device lock check
  if (rec.deviceId && rec.deviceId !== deviceId) {
    return res.status(403).json({ valid: false, reason: 'Key is already bound to another device. Ask the owner to reset HWID.' });
  }

  const now = Date.now();
  if (!rec.activatedAt) {
    rec.activatedAt = now;
    rec.deviceId = deviceId;
    if (!rec.lifetime) {
      rec.expiresAt = now + (rec.durationMs || 86_400_000);
    }
  }

  if (isKeyExpired(rec)) {
    saveDb();
    return res.status(403).json({ valid: false, reason: 'This license key has expired.' });
  }

  rec.lastSeen = now;
  rec.platform = platform;
  rec.appVersion = appVersion;
  if (mcUsername) rec.mcUsername = mcUsername;
  rec.lastIp = (req.headers['x-forwarded-for'] || req.socket.remoteAddress || '').toString().split(',')[0].trim();
  saveDb();

  return res.json({
    valid: true,
    key: rec.key,
    lifetime: Boolean(rec.lifetime),
    adFree: rec.adFree !== false,
    expiresAt: rec.expiresAt || null,
    durationLabel: rec.durationLabel,
    note: rec.note || ''
  });
});

app.post('/api/heartbeat', (req, res) => {
  const rawKey = String(req.body?.key || '').trim().toUpperCase();
  const deviceId = String(req.body?.deviceId || '').trim();
  const mcUsername = String(req.body?.mcUsername || '').trim();
  const serverHost = String(req.body?.serverHost || '').trim();
  const connectionState = String(req.body?.connectionState || 'IDLE').trim();

  const rec = db.keys.find((k) => k.key === rawKey);
  if (!rec) return res.status(404).json({ valid: false, reason: 'License key no longer exists.' });
  if (rec.revoked) return res.status(403).json({ valid: false, reason: 'License key was revoked.' });
  if (rec.deviceId && deviceId && rec.deviceId !== deviceId) {
    return res.status(403).json({ valid: false, reason: 'Key bound to another device.' });
  }
  if (isKeyExpired(rec)) {
    return res.status(403).json({ valid: false, reason: 'License key has expired.' });
  }

  rec.lastSeen = Date.now();
  if (mcUsername) rec.mcUsername = mcUsername;
  rec.serverHost = serverHost || null;
  rec.connectionState = connectionState;
  saveDb();

  return res.json({
    valid: true,
    lifetime: Boolean(rec.lifetime),
    adFree: rec.adFree !== false,
    expiresAt: rec.expiresAt || null,
    durationLabel: rec.durationLabel
  });
});

// ---------- ADMIN CONSOLE API ----------

app.get('/api/admin/keys', requireAdmin, (_req, res) => {
  const list = db.keys.map(formatKeyForAdmin).sort((a, b) => (b.lastSeen || b.createdAt) - (a.lastSeen || a.createdAt));
  const stats = {
    total: list.length,
    online: list.filter((k) => k.online).length,
    active: list.filter((k) => k.status === 'active').length,
    unused: list.filter((k) => k.status === 'unused').length,
    expired: list.filter((k) => k.status === 'expired').length,
    revoked: list.filter((k) => k.status === 'revoked').length
  };
  res.json({ stats, keys: list });
});

app.post('/api/admin/keys', requireAdmin, (req, res) => {
  const note = String(req.body?.note || '').trim();
  const unit = String(req.body?.unit || 'days').trim();
  const amount = Number(req.body?.amount || 1);
  const lifetime = unit === 'lifetime' || Boolean(req.body?.lifetime);
  const adFree = req.body?.adFree !== false;
  const durationMs = lifetime ? null : durationToMs(amount, unit);
  const durationLabel = lifetime ? 'Lifetime' : `${amount} ${unit}`;

  const rec = {
    key: generateKeyCode(),
    note,
    lifetime,
    adFree,
    durationMs,
    durationLabel,
    createdAt: Date.now(),
    activatedAt: null,
    expiresAt: null,
    deviceId: null,
    mcUsername: null,
    platform: null,
    appVersion: null,
    serverHost: null,
    connectionState: null,
    lastSeen: null,
    lastIp: null,
    revoked: false
  };
  db.keys.unshift(rec);
  saveDb();
  res.status(201).json({ key: formatKeyForAdmin(rec) });
});

app.patch('/api/admin/keys/:key', requireAdmin, (req, res) => {
  const code = String(req.params.key || '').trim().toUpperCase();
  const rec = db.keys.find((k) => k.key === code);
  if (!rec) return res.status(404).json({ error: 'Key not found' });

  if (typeof req.body?.revoked === 'boolean') rec.revoked = req.body.revoked;
  if (typeof req.body?.adFree === 'boolean') rec.adFree = req.body.adFree;
  if (typeof req.body?.note === 'string') rec.note = req.body.note.trim();
  if (req.body?.resetDevice === true) rec.deviceId = null;

  // Modify duration/expiry dynamically (e.g. 1 minute, 2 days, 1 year, lifetime)
  if (req.body?.unit) {
    const unit = String(req.body.unit);
    const amount = Number(req.body.amount || 1);
    if (unit === 'lifetime') {
      rec.lifetime = true;
      rec.durationMs = null;
      rec.expiresAt = null;
      rec.durationLabel = 'Lifetime';
      rec.revoked = false;
    } else {
      const ms = durationToMs(amount, unit);
      rec.lifetime = false;
      rec.durationMs = ms;
      rec.durationLabel = `${amount} ${unit}`;
      if (rec.activatedAt) {
        // Reset expiry relative to NOW so modifying an active/expired key immediately applies!
        rec.expiresAt = Date.now() + ms;
      }
      rec.revoked = false;
    }
  }

  saveDb();
  res.json({ key: formatKeyForAdmin(rec) });
});

app.delete('/api/admin/keys/:key', requireAdmin, (req, res) => {
  const code = String(req.params.key || '').trim().toUpperCase();
  const before = db.keys.length;
  db.keys = db.keys.filter((k) => k.key !== code);
  if (db.keys.length === before) return res.status(404).json({ error: 'Key not found' });
  saveDb();
  res.json({ deleted: true });
});

// Serve Admin Console at root
app.get('/', (_req, res) => {
  res.sendFile(path.join(__dirname, 'public', 'index.html'));
});

app.listen(PORT, '0.0.0.0', () => {
  console.log(`[VeltLauncher License] Running on http://localhost:${PORT}`);
  // Mutual 4-minute keep-alive ping to keep VeltLauncher Discord bot awake 24/7 on Render
  const botUrl = (process.env.BOT_KEEPALIVE_URL || 'https://veltclient-bot.onrender.com/').trim();
  if (botUrl) {
    setInterval(() => {
      fetch(botUrl).catch(() => {});
    }, 4 * 60 * 1000);
  }
});
