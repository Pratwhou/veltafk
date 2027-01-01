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
const DEFAULT_MAX_DEVICES = 2;
const ACTIVE_WINDOW_MS = 120_000;
const MAX_AUDIT_ENTRIES = 100;
const BOT_INTERNAL_URL = (process.env.BOT_KEEPALIVE_URL || 'http://bot.heavycore.in:40033').trim().replace(/\/$/, '');

async function deliverKeyViaDiscordBot(payload) {
  if (!BOT_INTERNAL_URL) {
    return { ok: false, error: 'Discord bot URL is not configured (BOT_KEEPALIVE_URL).' };
  }
  try {
    const res = await fetch(`${BOT_INTERNAL_URL}/internal/deliver-key`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Admin-Secret': ADMIN_SECRET
      },
      body: JSON.stringify(payload),
      signal: AbortSignal.timeout(15000)
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.ok) {
      return { ok: false, error: data.error || `Bot responded with HTTP ${res.status}`, status: res.status };
    }
    return { ok: true, ...data };
  } catch (err) {
    return { ok: false, error: `Could not reach Discord bot: ${err?.message || 'timeout'}` };
  }
}

fs.mkdirSync(DATA_DIR, { recursive: true });

function loadDb() {
  try {
    if (fs.existsSync(DB_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DB_FILE, 'utf8'));
      if (parsed && Array.isArray(parsed.keys)) {
        if (!Array.isArray(parsed.auditLog)) parsed.auditLog = [];
        return parsed;
      }
    }
  } catch (e) {
    console.error('[DB] Load error:', e.message);
  }
  return { keys: [], auditLog: [] };
}

let db = loadDb();
let remoteRestoreComplete = false;
let remoteSyncTimer = null;

async function syncDbToRemote() {
  if (!BOT_INTERNAL_URL || !remoteRestoreComplete) return;
  try {
    await fetch(`${BOT_INTERNAL_URL}/internal/licenses-backup`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        'X-Admin-Secret': ADMIN_SECRET
      },
      body: JSON.stringify({
        keys: db.keys,
        auditLog: db.auditLog,
        updatedAt: db.updatedAt || Date.now(),
        allowEmpty: true
      }),
      signal: AbortSignal.timeout(10000)
    });
  } catch (err) {
    console.error('[DB] Remote backup sync failed:', err?.message || err);
  }
}

async function restoreDbFromRemote() {
  if (!BOT_INTERNAL_URL) {
    remoteRestoreComplete = true;
    return;
  }
  for (let attempt = 1; attempt <= 3; attempt++) {
    try {
      const res = await fetch(`${BOT_INTERNAL_URL}/internal/licenses-backup`, {
        headers: { 'X-Admin-Secret': ADMIN_SECRET },
        signal: AbortSignal.timeout(10000)
      });
      if (res.ok) {
        const data = await res.json();
        const remote = data?.backup;
        if (remote && Array.isArray(remote.keys)) {
          const localUpdated = Number(db.updatedAt || 0);
          const remoteUpdated = Number(remote.updatedAt || 0);
          if (remote.keys.length > 0 && (db.keys.length === 0 || remoteUpdated >= localUpdated)) {
            db = {
              keys: remote.keys,
              auditLog: Array.isArray(remote.auditLog) ? remote.auditLog : db.auditLog,
              updatedAt: remoteUpdated || Date.now()
            };
            fs.writeFileSync(DB_FILE, JSON.stringify(db, null, 2));
            console.log(`[DB] Restored ${db.keys.length} license key(s) from HeavyCore persistent backup.`);
          } else if (db.keys.length > 0 && remote.keys.length === 0) {
            remoteRestoreComplete = true;
            await syncDbToRemote();
          }
        }
        remoteRestoreComplete = true;
        return;
      }
    } catch (err) {
      console.error(`[DB] Remote restore attempt ${attempt} failed:`, err?.message || err);
    }
    await new Promise((r) => setTimeout(r, 1500));
  }
  remoteRestoreComplete = true;
}

function saveDb() {
  db.updatedAt = Date.now();
  try {
    fs.writeFileSync(DB_FILE, JSON.stringify(db, null, 2));
  } catch (e) {
    console.error('[DB] Save error:', e.message);
  }
  if (BOT_INTERNAL_URL && remoteRestoreComplete) {
    clearTimeout(remoteSyncTimer);
    remoteSyncTimer = setTimeout(() => {
      syncDbToRemote().catch(() => {});
    }, 400);
  }
}

function recordAudit(action, key, detail = '') {
  if (!Array.isArray(db.auditLog)) db.auditLog = [];
  db.auditLog.unshift({
    ts: Date.now(),
    action: String(action || 'EVENT'),
    key: key ? String(key) : null,
    detail: String(detail || '').slice(0, 240)
  });
  if (db.auditLog.length > MAX_AUDIT_ENTRIES) {
    db.auditLog.length = MAX_AUDIT_ENTRIES;
  }
}

function generateKeyCode() {
  const seg = () => crypto.randomBytes(2).toString('hex').toUpperCase();
  return `VELT-${seg()}-${seg()}-${seg()}`;
}

function roundUsd(val) {
  const n = Number(val);
  if (!Number.isFinite(n) || n < 0) return 0;
  return Math.round(n * 100) / 100;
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
  if (!rec.expiresAt) return false;
  return Date.now() > rec.expiresAt;
}

function pruneActiveDevices(rec, now = Date.now()) {
  if (!rec.activeDevices || typeof rec.activeDevices !== 'object' || Array.isArray(rec.activeDevices)) {
    rec.activeDevices = {};
    if (rec.deviceId && rec.lastSeen && now - rec.lastSeen < ACTIVE_WINDOW_MS) {
      rec.activeDevices[rec.deviceId] = {
        lastSeen: rec.lastSeen,
        platform: rec.platform || 'app',
        appVersion: rec.appVersion || null,
        mcUsername: rec.mcUsername || null,
        serverHost: rec.serverHost || null,
        connectionState: rec.connectionState || 'ACTIVE',
        lastIp: rec.lastIp || null
      };
    }
  }
  for (const [id, info] of Object.entries(rec.activeDevices)) {
    if (!info || now - (info.lastSeen || 0) >= ACTIVE_WINDOW_MS) {
      delete rec.activeDevices[id];
    }
  }
  return rec.activeDevices;
}

function getMaxDevices(rec) {
  const n = Number(rec.maxDevices);
  return Number.isInteger(n) && n >= 1 ? Math.min(10, n) : DEFAULT_MAX_DEVICES;
}

function formatKeyForAdmin(rec) {
  const now = Date.now();
  const activeMap = pruneActiveDevices(rec, now);
  const activeEntries = Object.entries(activeMap).map(([deviceId, info]) => ({ deviceId, ...info }));
  const online = Boolean(activeEntries.length > 0 && !rec.revoked && !isKeyExpired(rec));
  const status = rec.revoked
    ? 'revoked'
    : isKeyExpired(rec)
    ? 'expired'
    : rec.activatedAt
    ? 'active'
    : 'unused';
  return {
    ...rec,
    priceUsd: roundUsd(rec.priceUsd || 0),
    planName: rec.planName || '',
    maxDevices: getMaxDevices(rec),
    activeDeviceCount: activeEntries.length,
    activeSessions: activeEntries,
    adFree: rec.adFree !== false,
    online,
    status
  };
}

function buildStats(list) {
  const activeSessionsTotal = list.reduce((sum, k) => sum + Number(k.activeDeviceCount || 0), 0);
  const estimatedRevenueUsd = roundUsd(list.reduce((sum, k) => sum + roundUsd(k.priceUsd || 0), 0));
  return {
    total: list.length,
    online: list.filter((k) => k.online).length,
    activeSessionsTotal,
    active: list.filter((k) => k.status === 'active').length,
    unused: list.filter((k) => k.status === 'unused').length,
    expired: list.filter((k) => k.status === 'expired').length,
    revoked: list.filter((k) => k.status === 'revoked').length,
    estimatedRevenueUsd
  };
}

const app = express();
app.use(express.json());
app.use(express.static(path.join(__dirname, 'public')));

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

  const now = Date.now();
  let firstActivation = false;
  if (!rec.activatedAt) {
    firstActivation = true;
    rec.activatedAt = now;
    if (!rec.lifetime) {
      rec.expiresAt = now + (rec.durationMs || 86_400_000);
    }
  }

  if (isKeyExpired(rec)) {
    saveDb();
    return res.status(403).json({ valid: false, reason: 'This license key has expired.' });
  }

  const activeMap = pruneActiveDevices(rec, now);
  const maxDevices = getMaxDevices(rec);
  const alreadyActive = Boolean(activeMap[deviceId]);
  let evictedCount = 0;
  if (!alreadyActive && Object.keys(activeMap).length >= maxDevices) {
    const entries = Object.entries(activeMap).sort(
      (a, b) => (a[1]?.firstSeen || a[1]?.lastSeen || 0) - (b[1]?.firstSeen || b[1]?.lastSeen || 0)
    );
    while (entries.length >= maxDevices) {
      const [oldestId] = entries.shift();
      delete activeMap[oldestId];
      evictedCount++;
    }
    if (evictedCount > 0) {
      recordAudit('EVICT_OLDEST', rec.key, `Auto-disconnected ${evictedCount} oldest device(s) for new ${platform} login (max ${maxDevices})`);
    }
  }

  const lastIp = (req.headers['x-forwarded-for'] || req.socket.remoteAddress || '').toString().split(',')[0].trim();
  const prev = activeMap[deviceId] || {};
  activeMap[deviceId] = {
    firstSeen: prev.firstSeen || now,
    lastSeen: now,
    platform,
    appVersion,
    mcUsername: mcUsername || prev.mcUsername || null,
    serverHost: prev.serverHost || null,
    connectionState: prev.connectionState || 'ACTIVE',
    lastIp
  };
  rec.deviceId = deviceId;
  rec.lastSeen = now;
  rec.platform = platform;
  rec.appVersion = appVersion;
  if (mcUsername) rec.mcUsername = mcUsername;
  rec.lastIp = lastIp;
  if (firstActivation) {
    recordAudit('ACTIVATE', rec.key, `First activation on ${platform} v${appVersion}${mcUsername ? ` (${mcUsername})` : ''}`);
  }
  saveDb();

  return res.json({
    valid: true,
    key: rec.key,
    lifetime: Boolean(rec.lifetime),
    adFree: rec.adFree !== false,
    expiresAt: rec.expiresAt || null,
    durationLabel: rec.durationLabel,
    maxDevices,
    activeDeviceCount: Object.keys(activeMap).length,
    note: rec.note || ''
  });
});

app.post('/api/heartbeat', (req, res) => {
  const rawKey = String(req.body?.key || '').trim().toUpperCase();
  const deviceId = String(req.body?.deviceId || '').trim();
  const mcUsername = String(req.body?.mcUsername || '').trim();
  const serverHost = String(req.body?.serverHost || '').trim();
  const connectionState = String(req.body?.connectionState || 'IDLE').trim();

  if (!rawKey || !deviceId) {
    return res.status(400).json({ valid: false, reason: 'Missing license key or device ID.' });
  }

  const rec = db.keys.find((k) => k.key === rawKey);
  if (!rec) return res.status(404).json({ valid: false, reason: 'License key no longer exists.' });
  if (rec.revoked) return res.status(403).json({ valid: false, reason: 'License key was revoked.' });
  if (isKeyExpired(rec)) {
    return res.status(403).json({ valid: false, reason: 'License key has expired.' });
  }

  const now = Date.now();
  const activeMap = pruneActiveDevices(rec, now);
  const maxDevices = getMaxDevices(rec);
  if (!activeMap[deviceId] && Object.keys(activeMap).length >= maxDevices) {
    saveDb();
    return res.status(403).json({
      valid: false,
      reason: `This key is already active on ${maxDevices} devices simultaneously. Close the app on another device first.`
    });
  }

  const prev = activeMap[deviceId] || {};
  activeMap[deviceId] = {
    lastSeen: now,
    platform: prev.platform || rec.platform || 'app',
    appVersion: prev.appVersion || rec.appVersion || null,
    mcUsername: mcUsername || prev.mcUsername || null,
    serverHost: serverHost || null,
    connectionState,
    lastIp: prev.lastIp || rec.lastIp || null
  };
  rec.lastSeen = now;
  if (mcUsername) rec.mcUsername = mcUsername;
  rec.serverHost = serverHost || null;
  rec.connectionState = connectionState;
  saveDb();

  return res.json({
    valid: true,
    lifetime: Boolean(rec.lifetime),
    adFree: rec.adFree !== false,
    expiresAt: rec.expiresAt || null,
    durationLabel: rec.durationLabel,
    maxDevices,
    activeDeviceCount: Object.keys(activeMap).length
  });
});

app.post('/api/event/disconnect', async (req, res) => {
  const rawKey = String(req.body?.key || '').trim().toUpperCase();
  const isOwner = rawKey === 'OWNER-EDITION';
  const rec = !isOwner && rawKey ? db.keys.find((k) => k.key === rawKey) : null;
  if (!isOwner && (!rec || rec.revoked || isKeyExpired(rec))) {
    return res.status(403).json({ ok: false, error: 'Valid license required for kick alerts.' });
  }
  const explicitTarget = String(req.body?.discordTarget || '').trim().slice(0, 80);
  const discordTarget = explicitTarget || rec?.discordUserId || rec?.discordTarget || rec?.note || (isOwner ? (process.env.OWNER_ID || '1506397142170861581') : '');
  if (!discordTarget) {
    return res.status(400).json({ ok: false, error: 'No Discord user ID or username linked to this key.' });
  }
  try {
    const botRes = await fetch(`${BOT_INTERNAL_URL}/internal/notify-kick`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Admin-Secret': ADMIN_SECRET
      },
      body: JSON.stringify({
        discordTarget,
        mcUsername: String(req.body?.mcUsername || rec?.mcUsername || 'Unknown').slice(0, 64),
        serverHost: String(req.body?.serverHost || rec?.serverHost || 'Unknown').slice(0, 120),
        edition: String(req.body?.edition || 'Java').slice(0, 32),
        reason: String(req.body?.reason || 'Disconnected by server').slice(0, 600),
        sessionDurationSec: Math.max(0, Math.floor(Number(req.body?.sessionDurationSec) || 0)),
        autoReconnect: Boolean(req.body?.autoReconnect)
      }),
      signal: AbortSignal.timeout(12000)
    });
    const data = await botRes.json().catch(() => ({}));
    return res.status(botRes.ok ? 200 : 502).json({ ok: Boolean(botRes.ok && data.ok), ...data });
  } catch (err) {
    return res.status(502).json({ ok: false, error: err?.message || 'Bot unreachable' });
  }
});

// ---------- ADMIN CONSOLE API ----------

app.get('/api/admin/keys', requireAdmin, (_req, res) => {
  const list = db.keys.map(formatKeyForAdmin).sort((a, b) => (b.lastSeen || b.createdAt) - (a.lastSeen || a.createdAt));
  const stats = buildStats(list);
  res.json({ stats, keys: list, auditLog: (db.auditLog || []).slice(0, 60) });
});

app.post('/api/admin/keys', requireAdmin, async (req, res) => {
  const note = String(req.body?.note || '').trim();
  const unit = String(req.body?.unit || 'days').trim();
  const amount = Math.max(1, Number(req.body?.amount || 1));
  const lifetime = unit === 'lifetime' || Boolean(req.body?.lifetime);
  const adFree = req.body?.adFree !== false;
  const priceUsd = roundUsd(req.body?.priceUsd || 0);
  const planName = String(req.body?.planName || '').trim().slice(0, 48);
  const discordTarget = String(req.body?.discordTarget || '').trim().slice(0, 80);
  const sendDm = Boolean(discordTarget) && req.body?.sendDm !== false;
  const assignCustomerRole = req.body?.assignCustomerRole !== false;
  const maxDevicesRaw = Number(req.body?.maxDevices);
  const maxDevices = Number.isInteger(maxDevicesRaw) && maxDevicesRaw >= 1 ? Math.min(10, maxDevicesRaw) : DEFAULT_MAX_DEVICES;
  const countRaw = Number(req.body?.count);
  const count = Number.isInteger(countRaw) && countRaw >= 1 ? Math.min(25, countRaw) : 1;
  const durationMs = lifetime ? null : durationToMs(amount, unit);
  const durationLabel = lifetime ? 'Lifetime' : `${amount} ${unit}`;

  const rawRecords = [];
  for (let i = 0; i < count; i++) {
    const rec = {
      key: generateKeyCode(),
      note: count > 1 && note ? `${note} #${i + 1}` : note,
      planName,
      priceUsd,
      discordTarget,
      discordUserId: null,
      discordUsername: null,
      dmDeliveredAt: null,
      customerRoleAssigned: false,
      lifetime,
      adFree,
      maxDevices,
      durationMs,
      durationLabel,
      createdAt: Date.now(),
      activatedAt: null,
      expiresAt: null,
      deviceId: null,
      activeDevices: {},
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
    rawRecords.push(rec);
  }

  recordAudit(
    count > 1 ? 'BATCH_CREATE' : 'CREATE_KEY',
    count > 1 ? `${count} keys` : rawRecords[0].key,
    `${planName || durationLabel}${priceUsd > 0 ? ` · $${priceUsd.toFixed(2)}` : ''}${note ? ` · ${note}` : ''}`
  );

  let delivery = null;
  if (sendDm) {
    delivery = await deliverKeyViaDiscordBot({
      discordTarget,
      keys: rawRecords.map((r) => r.key),
      planName: planName || durationLabel,
      durationLabel,
      adFree,
      maxDevices,
      assignCustomerRole
    });
    if (delivery.ok) {
      const now = Date.now();
      for (const r of rawRecords) {
        r.discordUserId = delivery.deliveredTo?.id || null;
        r.discordUsername = delivery.deliveredTo?.username || null;
        r.dmDeliveredAt = now;
        r.customerRoleAssigned = Boolean(delivery.roleAssigned);
      }
      recordAudit(
        'DM_DELIVER',
        rawRecords.length > 1 ? `${rawRecords.length} keys` : rawRecords[0].key,
        `Sent to @${delivery.deliveredTo?.username || discordTarget}${delivery.roleAssigned ? ' (+ Customer role)' : ''}`
      );
    } else {
      recordAudit(
        'DM_FAILED',
        rawRecords.length > 1 ? `${rawRecords.length} keys` : rawRecords[0].key,
        `${discordTarget}: ${delivery.error || 'failed'}`
      );
    }
  }

  saveDb();
  const created = rawRecords.map(formatKeyForAdmin);
  res.status(201).json({ key: created[0], keys: created, delivery });
});

app.post('/api/admin/keys/:key/deliver', requireAdmin, async (req, res) => {
  const code = String(req.params.key || '').trim().toUpperCase();
  const rec = db.keys.find((k) => k.key === code);
  if (!rec) return res.status(404).json({ ok: false, error: 'Key not found' });

  const discordTarget = String(req.body?.discordTarget || rec.discordTarget || rec.note || '').trim().slice(0, 80);
  if (!discordTarget) {
    return res.status(400).json({ ok: false, error: 'Enter a Discord username or user ID.' });
  }
  const assignCustomerRole = req.body?.assignCustomerRole !== false;

  const delivery = await deliverKeyViaDiscordBot({
    discordTarget,
    keys: [rec.key],
    planName: rec.planName || rec.durationLabel,
    durationLabel: rec.durationLabel,
    adFree: rec.adFree !== false,
    maxDevices: getMaxDevices(rec),
    assignCustomerRole
  });

  rec.discordTarget = discordTarget;
  if (delivery.ok) {
    rec.discordUserId = delivery.deliveredTo?.id || rec.discordUserId || null;
    rec.discordUsername = delivery.deliveredTo?.username || rec.discordUsername || null;
    rec.dmDeliveredAt = Date.now();
    rec.customerRoleAssigned = Boolean(delivery.roleAssigned) || Boolean(rec.customerRoleAssigned);
    recordAudit(
      'DM_DELIVER',
      rec.key,
      `Sent to @${delivery.deliveredTo?.username || discordTarget}${delivery.roleAssigned ? ' (+ Customer role)' : ''}`
    );
    saveDb();
    return res.json({ ok: true, key: formatKeyForAdmin(rec), delivery });
  }

  recordAudit('DM_FAILED', rec.key, `${discordTarget}: ${delivery.error || 'failed'}`);
  saveDb();
  return res.status(delivery.status === 404 ? 404 : delivery.status === 422 ? 422 : 502).json({
    ok: false,
    error: delivery.error || 'Failed to deliver DM',
    delivery
  });
});

app.patch('/api/admin/keys/:key', requireAdmin, (req, res) => {
  const code = String(req.params.key || '').trim().toUpperCase();
  const rec = db.keys.find((k) => k.key === code);
  if (!rec) return res.status(404).json({ error: 'Key not found' });

  const changes = [];
  if (typeof req.body?.revoked === 'boolean' && req.body.revoked !== Boolean(rec.revoked)) {
    rec.revoked = req.body.revoked;
    recordAudit(rec.revoked ? 'REVOKE' : 'UNREVOKE', rec.key, rec.note || '');
  }
  if (typeof req.body?.adFree === 'boolean' && req.body.adFree !== (rec.adFree !== false)) {
    rec.adFree = req.body.adFree;
    recordAudit('ADS_MODE', rec.key, rec.adFree ? 'Switched to Ad-Free Pro' : 'Switched to With Ads');
  }
  if (typeof req.body?.note === 'string') {
    rec.note = req.body.note.trim();
    changes.push('note');
  }
  if (typeof req.body?.planName === 'string') {
    rec.planName = req.body.planName.trim().slice(0, 48);
    changes.push('plan');
  }
  if (req.body?.priceUsd !== undefined && req.body?.priceUsd !== '') {
    rec.priceUsd = roundUsd(req.body.priceUsd);
    changes.push(`$${rec.priceUsd.toFixed(2)}`);
  }
  if (req.body?.maxDevices !== undefined) {
    const md = Number(req.body.maxDevices);
    if (Number.isInteger(md) && md >= 1) {
      rec.maxDevices = Math.min(10, md);
      changes.push(`max=${rec.maxDevices}`);
    }
  }
  if (req.body?.resetDevice === true) {
    rec.deviceId = null;
    rec.activeDevices = {};
    recordAudit('KICK_ALL_SESSIONS', rec.key, 'Cleared all active device sessions');
  }
  if (typeof req.body?.kickDeviceId === 'string' && req.body.kickDeviceId.trim()) {
    const devId = req.body.kickDeviceId.trim();
    const activeMap = pruneActiveDevices(rec);
    if (activeMap[devId]) {
      const label = activeMap[devId].mcUsername || activeMap[devId].platform || devId.slice(0, 12);
      delete activeMap[devId];
      if (rec.deviceId === devId) rec.deviceId = null;
      recordAudit('KICK_DEVICE', rec.key, `Kicked session ${label}`);
    }
  }

  const extendDays = Number(req.body?.extendDays || 0);
  const extendHours = Number(req.body?.extendHours || 0);
  const extendMs = (Number.isFinite(extendDays) && extendDays > 0 ? extendDays * 86_400_000 : 0) +
    (Number.isFinite(extendHours) && extendHours > 0 ? extendHours * 3_600_000 : 0);
  if (extendMs > 0 && !rec.lifetime) {
    if (rec.activatedAt) {
      rec.expiresAt = Math.max(Date.now(), rec.expiresAt || Date.now()) + extendMs;
    } else {
      rec.durationMs = (rec.durationMs || 0) + extendMs;
      rec.durationLabel = `${Math.round(rec.durationMs / 86_400_000 * 10) / 10} days`;
    }
    rec.revoked = false;
    const extLabel = [extendDays > 0 ? `+${extendDays}d` : '', extendHours > 0 ? `+${extendHours}h` : ''].filter(Boolean).join(' ');
    recordAudit('EXTEND_TIME', rec.key, `Extended ${extLabel}`);
  }

  if (req.body?.unit) {
    const unit = String(req.body.unit);
    const amount = Math.max(1, Number(req.body.amount || 1));
    if (unit === 'lifetime') {
      rec.lifetime = true;
      rec.durationMs = null;
      rec.expiresAt = null;
      rec.durationLabel = 'Lifetime';
      rec.revoked = false;
      recordAudit('SET_DURATION', rec.key, 'Set to Lifetime');
    } else {
      const ms = durationToMs(amount, unit);
      rec.lifetime = false;
      rec.durationMs = ms;
      rec.durationLabel = `${amount} ${unit}`;
      if (rec.activatedAt) {
        rec.expiresAt = Date.now() + ms;
      }
      rec.revoked = false;
      recordAudit('SET_DURATION', rec.key, `Reset duration to ${rec.durationLabel}`);
    }
  } else if (changes.length > 0 && !req.body?.kickDeviceId && req.body?.resetDevice !== true && !(extendMs > 0)) {
    recordAudit('EDIT_KEY', rec.key, changes.join(', '));
  }

  saveDb();
  res.json({ key: formatKeyForAdmin(rec) });
});

app.get('/api/admin/export', requireAdmin, (_req, res) => {
  const list = db.keys.map(formatKeyForAdmin);
  const payload = {
    exportedAt: new Date().toISOString(),
    stats: buildStats(list),
    keys: list
  };
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Content-Disposition', 'attachment; filename="veltlauncher-licenses-backup.json"');
  res.send(JSON.stringify(payload, null, 2));
});

app.post('/api/admin/purge-inactive', requireAdmin, (req, res) => {
  const target = String(req.body?.status || 'expired').toLowerCase();
  const before = db.keys.length;
  db.keys = db.keys.filter((rec) => {
    const formatted = formatKeyForAdmin(rec);
    if (target === 'expired') return formatted.status !== 'expired';
    if (target === 'revoked') return formatted.status !== 'revoked';
    if (target === 'both') return formatted.status !== 'expired' && formatted.status !== 'revoked';
    return true;
  });
  const removed = before - db.keys.length;
  recordAudit('PURGE_INACTIVE', null, `Removed ${removed} ${target} key(s)`);
  saveDb();
  res.json({ removed });
});

app.delete('/api/admin/keys/:key', requireAdmin, (req, res) => {
  const code = String(req.params.key || '').trim().toUpperCase();
  const before = db.keys.length;
  const target = db.keys.find((k) => k.key === code);
  db.keys = db.keys.filter((k) => k.key !== code);
  if (db.keys.length === before) return res.status(404).json({ error: 'Key not found' });
  recordAudit('DELETE_KEY', code, target?.note || '');
  saveDb();
  res.json({ deleted: true });
});

const DEFAULT_REMOTE_CONFIG = {
  latestVersionCode: 36,
  latestVersionName: '2.0.5',
  apkDownloadUrl: '',
  pcDownloadUrl: '',
  bannerText: '',
  bannerUrl: 'https://discord.gg/bFpxf26f',
  changelog: '6 Live OLED Themes, Floating Glass Dock, Circular Ring AFK Timer, ChatCraft Tools & 1-Tap OTA Updates!',
  forceUpdate: false,
  maintenanceMessage: '',
  updatedAt: 0
};

app.get('/app-config', (_req, res) => {
  res.json({
    ...DEFAULT_REMOTE_CONFIG,
    ...(db.remoteConfig || {})
  });
});

app.post('/api/admin/app-config', requireAdmin, (req, res) => {
  const b = req.body || {};
  const cur = { ...DEFAULT_REMOTE_CONFIG, ...(db.remoteConfig || {}) };
  if (b.latestVersionCode !== undefined && Number.isFinite(Number(b.latestVersionCode))) {
    cur.latestVersionCode = Number(b.latestVersionCode);
  }
  if (typeof b.latestVersionName === 'string' && b.latestVersionName.trim()) {
    cur.latestVersionName = b.latestVersionName.trim();
  }
  if (typeof b.apkDownloadUrl === 'string') {
    cur.apkDownloadUrl = b.apkDownloadUrl.trim() === 'clear' ? '' : b.apkDownloadUrl.trim();
  }
  if (typeof b.pcDownloadUrl === 'string') {
    cur.pcDownloadUrl = b.pcDownloadUrl.trim() === 'clear' ? '' : b.pcDownloadUrl.trim();
  }
  if (typeof b.bannerText === 'string') {
    cur.bannerText = b.bannerText.trim() === 'clear' ? '' : b.bannerText.trim();
  }
  if (typeof b.bannerUrl === 'string' && b.bannerUrl.trim()) {
    cur.bannerUrl = b.bannerUrl.trim();
  }
  if (typeof b.changelog === 'string' && b.changelog.trim()) {
    cur.changelog = b.changelog.trim();
  }
  if (typeof b.forceUpdate === 'boolean') {
    cur.forceUpdate = b.forceUpdate;
  }
  if (typeof b.maintenanceMessage === 'string') {
    cur.maintenanceMessage = b.maintenanceMessage.trim() === 'clear' ? '' : b.maintenanceMessage.trim();
  }
  cur.updatedAt = Date.now();
  db.remoteConfig = cur;
  recordAudit('APP_CONFIG', null, `Updated live remote config (v${cur.latestVersionName}, banner=${cur.bannerText ? 'ON' : 'OFF'})`);
  saveDb();
  res.json({ ok: true, config: cur });
});

app.get('/', (_req, res) => {
  res.sendFile(path.join(__dirname, 'public', 'index.html'));
});

restoreDbFromRemote().finally(() => {
  app.listen(PORT, '0.0.0.0', () => {
    console.log(`[VeltLauncher License] Running on http://localhost:${PORT} (${db.keys.length} keys loaded)`);
    if (BOT_INTERNAL_URL) {
      setInterval(() => {
        if (db.keys.length === 0) {
          restoreDbFromRemote().catch(() => {});
        } else {
          fetch(`${BOT_INTERNAL_URL}/`).catch(() => {});
        }
      }, 60 * 1000);
    }
  });
});
