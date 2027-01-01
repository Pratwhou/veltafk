import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import {
  ChannelType,
  EmbedBuilder,
  PermissionFlagsBits,
  SlashCommandBuilder
} from 'discord.js';
import { renderWebsiteHtml } from './webPortal.js';

const OWNER_ID = (process.env.OWNER_ID || '1506397142170861581').trim();
const DATA_DIR = path.resolve(process.cwd(), 'data');
const DOWNLOADS_DIR = path.join(DATA_DIR, 'downloads');
const MC_MONITOR_FILE = path.join(DATA_DIR, 'mc-monitor.json');
const LICENSES_BACKUP_FILE = path.join(DATA_DIR, 'licenses-backup.json');
const SHIELD_CONFIG_FILE = path.join(DATA_DIR, 'shield-config.json');

const WATCHED_MC_SERVERS = [
  { name: 'DonutSMP', host: 'donutsmp.net', port: 25565 },
  { name: 'Hypixel', host: 'mc.hypixel.net', port: 25565 },
  { name: 'LifeSteal', host: 'play.lifesteal.net', port: 25565 },
  { name: 'Hoplite', host: 'hoplite.gg', port: 25565 },
  { name: '2b2t', host: '2b2t.org', port: 25565 }
];

const monitorState = {
  servers: [], // { name, host, online, players, maxPlayers, pingMs, version, checkedAt }
  lastPollAt: 0,
  totalPolls: 0
};

const shieldState = {
  enabled: true,
  recentJoins: [], // timestamps
  msgBuckets: new Map(), // userId -> timestamps[]
  blockedCount: 0,
  raidAlerts: 0
};

function ensureDirs() {
  fs.mkdirSync(DATA_DIR, { recursive: true });
  fs.mkdirSync(DOWNLOADS_DIR, { recursive: true });
}

function loadShieldConfig() {
  try {
    if (fs.existsSync(SHIELD_CONFIG_FILE)) {
      const cfg = JSON.parse(fs.readFileSync(SHIELD_CONFIG_FILE, 'utf8'));
      if (typeof cfg.enabled === 'boolean') shieldState.enabled = cfg.enabled;
    }
  } catch {}
}

function saveShieldConfig() {
  try {
    ensureDirs();
    fs.writeFileSync(SHIELD_CONFIG_FILE, JSON.stringify({ enabled: shieldState.enabled }));
  } catch {}
}

/* ---------------- 1. 24/7 Multi-Server Minecraft Live Monitor ---------------- */

function tcpPing(host, port = 25565, timeoutMs = 4000) {
  return new Promise((resolve) => {
    const t0 = Date.now();
    const sock = net.createConnection({ host, port });
    let done = false;
    const finish = (ms) => {
      if (done) return;
      done = true;
      sock.destroy();
      resolve(ms);
    };
    sock.setTimeout(timeoutMs, () => finish(-1));
    sock.on('connect', () => finish(Date.now() - t0));
    sock.on('error', () => finish(-1));
  });
}

async function pollOneServer(srv) {
  const pingMs = await tcpPing(srv.host, srv.port, 3500);
  let online = pingMs >= 0;
  let players = 0;
  let maxPlayers = 0;
  let version = '';
  try {
    const ctrl = new AbortController();
    const t = setTimeout(() => ctrl.abort(), 5000);
    const res = await fetch(`https://api.mcsrvstat.us/3/${encodeURIComponent(srv.host)}`, {
      headers: { 'User-Agent': 'VeltLauncher-Monitor/1.0' },
      signal: ctrl.signal
    });
    clearTimeout(t);
    if (res.ok) {
      const d = await res.json();
      online = Boolean(d.online) || online;
      players = Number(d.players?.online || 0);
      maxPlayers = Number(d.players?.max || 0);
      version = String(d.version || '').slice(0, 32);
    }
  } catch {}
  return {
    name: srv.name,
    host: srv.host,
    online,
    players,
    maxPlayers,
    pingMs: pingMs >= 0 ? pingMs : null,
    version,
    checkedAt: Date.now()
  };
}

async function pollAllMcServers() {
  try {
    const results = await Promise.all(WATCHED_MC_SERVERS.map(pollOneServer));
    monitorState.servers = results;
    monitorState.lastPollAt = Date.now();
    monitorState.totalPolls++;
    ensureDirs();
    fs.writeFileSync(MC_MONITOR_FILE, JSON.stringify(monitorState));
  } catch (err) {
    console.error('[HeavyServices] MC monitor error:', err.message);
  }
}

/* ---------------- 2. 24/7 Anti-Raid & Auto-Mod Shield ---------------- */

async function logShieldAlert(guild, title, desc) {
  try {
    const chans = await guild.channels.fetch();
    const audit = chans.find((c) => c && c.type === ChannelType.GuildText && /audit-logs/i.test(c.name));
    if (!audit) return;
    const embed = new EmbedBuilder()
      .setColor(0xf43f5e)
      .setTitle(`🛡️ Shield: ${title}`)
      .setDescription(desc)
      .setTimestamp();
    await audit.send({ embeds: [embed] });
  } catch {}
}

function registerShieldListeners(client) {
  client.on('guildMemberAdd', async (member) => {
    if (!shieldState.enabled) return;
    const now = Date.now();
    shieldState.recentJoins.push(now);
    shieldState.recentJoins = shieldState.recentJoins.filter((ts) => now - ts <= 20_000);
    if (shieldState.recentJoins.length >= 6) {
      shieldState.raidAlerts++;
      shieldState.recentJoins = [];
      await logShieldAlert(
        member.guild,
        'Join-Burst Raid Warning',
        `Detected **6+ members joining within 20s** (latest: <@${member.id}>). Monitor \`#welcome\` or lock verification if needed.`
      );
    }
  });

  client.on('messageCreate', async (msg) => {
    if (!shieldState.enabled || !msg.guild || msg.author?.bot) return;
    if (msg.author.id === OWNER_ID) return;
    if (msg.member?.permissions?.has(PermissionFlagsBits.Administrator) || msg.member?.permissions?.has(PermissionFlagsBits.ModerateMembers)) {
      return;
    }

    const now = Date.now();
    const mentionCount = (msg.mentions?.users?.size || 0) + (msg.mentions?.roles?.size || 0);
    const bucket = (shieldState.msgBuckets.get(msg.author.id) || []).filter((ts) => now - ts <= 5_000);
    bucket.push(now);
    shieldState.msgBuckets.set(msg.author.id, bucket);

    let reason = null;
    if (mentionCount >= 6) reason = `Mass-mention flood (${mentionCount} mentions)`;
    else if (bucket.length >= 6) reason = 'Rapid message spam (6+ msgs in 5s)';

    if (!reason) return;
    shieldState.blockedCount++;
    shieldState.msgBuckets.set(msg.author.id, []);
    await msg.delete().catch(() => {});
    if (msg.member?.moderatable) {
      await msg.member.timeout(2 * 60_000, `VeltShield: ${reason}`).catch(() => {});
    }
    await logShieldAlert(
      msg.guild,
      'Auto-Mod Action',
      `Timed out <@${msg.author.id}> for **2m** in <#${msg.channelId}>.\n**Reason:** ${reason}`
    );
  });
}

/* ---------------- 3. Fast NVMe License Mirror + Public Web Portal + Direct APK/EXE CDN ---------------- */

function readLocalDb() {
  try {
    if (fs.existsSync(LICENSES_BACKUP_FILE)) {
      return JSON.parse(fs.readFileSync(LICENSES_BACKUP_FILE, 'utf8'));
    }
  } catch {}
  return { keys: [], remoteConfig: null };
}

function listHostedDownloads() {
  ensureDirs();
  try {
    return fs.readdirSync(DOWNLOADS_DIR)
      .filter((f) => /\.(apk|exe|zip)$/i.test(f))
      .map((f) => {
        const st = fs.statSync(path.join(DOWNLOADS_DIR, f));
        return {
          name: f,
          bytes: st.size,
          sizeLabel: st.size >= 1048576 ? `${(st.size / 1048576).toFixed(2)} MB` : `${(st.size / 1024).toFixed(1)} KB`,
          url: `/downloads/${encodeURIComponent(f)}`
        };
      });
  } catch {
    return [];
  }
}

function renderPortalHtml(client) {
  const upMin = Math.floor(process.uptime() / 60);
  const ramMb = Math.round(process.memoryUsage().rss / 1048576);
  const ping = Math.max(0, Math.round(client.ws?.ping || 0));
  const files = listHostedDownloads();
  const db = readLocalDb();
  const keyCount = Array.isArray(db.keys) ? db.keys.length : 0;

  const srvCards = (monitorState.servers.length ? monitorState.servers : WATCHED_MC_SERVERS.map((s) => ({ ...s, online: true, players: 0, pingMs: null })))
    .map((s) => `
      <div class="card">
        <div class="row"><strong>${s.name}</strong><span class="badge ${s.online ? 'on' : 'off'}">${s.online ? 'ONLINE' : 'OFFLINE'}</span></div>
        <div class="muted">${s.host}</div>
        <div class="row" style="margin-top:8px">
          <span>${s.players ? s.players.toLocaleString() + ' players' : 'Live ping'}</span>
          <span class="acc">${s.pingMs != null ? s.pingMs + ' ms' : '—'}</span>
        </div>
      </div>`).join('');

  const dlCards = files.length
    ? files.map((f) => `
        <a class="dl-btn" href="${f.url}">
          <span>⬇️ ${f.name}</span>
          <span class="muted">${f.sizeLabel}</span>
        </a>`).join('')
    : '<div class="muted">Direct downloads syncing — check #downloads in Discord!</div>';

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>VeltLauncher — Live Status &amp; Downloads</title>
<style>
  *{box-sizing:border-box;margin:0;padding:0}
  body{background:#07080B;color:#F4F6FA;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Inter,sans-serif;padding:28px 18px;max-width:960px;margin:0 auto}
  .hdr{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px;padding-bottom:18px;border-bottom:1px solid #1E222E}
  .logo{display:flex;align-items:center;gap:10px;font-size:22px;font-weight:800}
  .crest{width:36px;height:36px;border-radius:10px;background:linear-gradient(135deg,#818CF8,#22D3A0);display:grid;place-items:center;color:#07080B;font-weight:900}
  .pill{padding:6px 12px;border-radius:999px;background:rgba(34,211,160,.14);border:1px solid rgba(34,211,160,.45);color:#22D3A0;font-family:ui-monospace,monospace;font-size:12px;font-weight:700}
  .grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:12px;margin-top:18px}
  .card{background:#0F1117;border:1px solid #1E222E;border-radius:14px;padding:14px}
  .row{display:flex;justify-content:space-between;align-items:center;gap:8px}
  .muted{color:#9BA3B5;font-size:13px;margin-top:4px}
  .acc{color:#818CF8;font-family:ui-monospace,monospace;font-weight:700}
  .badge{padding:3px 8px;border-radius:6px;font-family:ui-monospace,monospace;font-size:11px;font-weight:800}
  .badge.on{background:rgba(34,211,160,.15);color:#22D3A0}
  .badge.off{background:rgba(244,63,94,.15);color:#F43F5E}
  h2{margin-top:26px;font-size:15px;letter-spacing:.8px;color:#9BA3B5;font-family:ui-monospace,monospace;text-transform:uppercase}
  .dl-list{display:flex;flex-direction:column;gap:10px;margin-top:12px}
  .dl-btn{display:flex;justify-content:space-between;align-items:center;padding:14px 16px;border-radius:12px;background:#171A23;border:1px solid #2E3446;color:#F4F6FA;text-decoration:none;font-weight:700}
  .dl-btn:hover{border-color:#818CF8}
</style>
</head>
<body>
  <div class="hdr">
    <div class="logo"><div class="crest">VL</div>VeltLauncher Portal</div>
    <div class="pill">● ALL SYSTEMS ONLINE · ${ping}ms</div>
  </div>
  <div class="grid">
    <div class="card"><div class="muted">Bot Uptime</div><div style="font-size:22px;font-weight:800;margin-top:4px">${Math.floor(upMin/60)}h ${upMin%60}m</div></div>
    <div class="card"><div class="muted">HeavyCore RAM</div><div style="font-size:22px;font-weight:800;margin-top:4px">${ramMb} MB</div></div>
    <div class="card"><div class="muted">NVMe Keys Backed Up</div><div style="font-size:22px;font-weight:800;margin-top:4px">${keyCount}</div></div>
    <div class="card"><div class="muted">Shield Auto-Mod</div><div style="font-size:22px;font-weight:800;margin-top:4px;color:#22D3A0">${shieldState.enabled ? 'ACTIVE' : 'PAUSED'}</div></div>
  </div>
  <h2>Direct Fast Downloads (HeavyCore NVMe CDN)</h2>
  <div class="dl-list">${dlCards}</div>
  <h2>24/7 Live Minecraft Server Monitor</h2>
  <div class="grid">${srvCards}</div>
</body>
</html>`;
}

export function handleHeavyHttpRequest(req, res, client) {
  const reqPath = (req.url || '/').split('?')[0];

  if (req.method === 'GET' && reqPath === '/') {
    const db = readLocalDb();
    const html = renderWebsiteHtml({
      client,
      files: listHostedDownloads(),
      servers: monitorState.servers,
      keyCount: Array.isArray(db.keys) ? db.keys.length : 0,
      shieldEnabled: shieldState.enabled
    });
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    res.end(html);
    return true;
  }

  if (req.method === 'GET' && reqPath === '/api/status') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({
      ok: true,
      bot: client.user?.tag || 'VeltLauncher',
      uptimeSec: Math.floor(process.uptime()),
      ramMb: Math.round(process.memoryUsage().rss / 1048576),
      gwPingMs: Math.round(client.ws?.ping || 0),
      shield: { enabled: shieldState.enabled, blocked: shieldState.blockedCount, raidAlerts: shieldState.raidAlerts },
      downloads: listHostedDownloads(),
      mcServers: monitorState.servers
    }));
    return true;
  }

  if (req.method === 'GET' && reqPath === '/app-config') {
    const db = readLocalDb();
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({
      latestVersionCode: 36,
      latestVersionName: '2.0.5',
      apkDownloadUrl: 'http://bot.heavycore.in:40033/downloads/VeltLauncher-v2.0.5.apk',
      pcDownloadUrl: 'http://bot.heavycore.in:40033/downloads/VeltLauncher-PC-v2.0.5.exe',
      bannerText: '',
      bannerUrl: 'https://discord.gg/bFpxf26f',
      ...(db.remoteConfig || {})
    }));
    return true;
  }

  if (req.method === 'GET' && reqPath.startsWith('/downloads/')) {
    const fileName = path.basename(decodeURIComponent(reqPath.slice('/downloads/'.length)));
    const full = path.join(DOWNLOADS_DIR, fileName);
    if (!fs.existsSync(full) || !fs.statSync(full).isFile()) {
      res.writeHead(404, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ ok: false, error: 'File not found' }));
      return true;
    }
    const st = fs.statSync(full);
    const mime = fileName.endsWith('.apk') ? 'application/vnd.android.package-archive' : 'application/octet-stream';
    res.writeHead(200, {
      'Content-Type': mime,
      'Content-Length': st.size,
      'Content-Disposition': `attachment; filename="${fileName}"`
    });
    fs.createReadStream(full).pipe(res);
    return true;
  }

  return false;
}

/* ---------------- Slash Commands & Init ---------------- */

export const heavyServiceCommands = [
  new SlashCommandBuilder()
    .setName('mc-live')
    .setDescription('View 24/7 live Minecraft server status & player counts tracked on HeavyCore'),
  new SlashCommandBuilder()
    .setName('shield')
    .setDescription('Owner: View or toggle the 24/7 Anti-Raid & Auto-Mod Shield')
    .addBooleanOption((o) => o.setName('enabled').setDescription('Turn Anti-Raid & Auto-Mod Shield ON or OFF'))
].map((c) => c.toJSON());

export function initHeavyServices(client) {
  ensureDirs();
  loadShieldConfig();
  registerShieldListeners(client);
  pollAllMcServers().catch(() => {});
  setInterval(() => pollAllMcServers().catch(() => {}), 30_000);
}

export async function handleHeavyServiceCommand(interaction) {
  const name = interaction.commandName;
  if (name === 'mc-live') {
    await interaction.deferReply();
    if (monitorState.servers.length === 0) await pollAllMcServers();
    const lines = monitorState.servers.map((s) =>
      `${s.online ? '🟢' : '🔴'} **${s.name}** (\`${s.host}\`) — **${s.players ? s.players.toLocaleString() : '—'}** players · \`${s.pingMs != null ? `${s.pingMs}ms` : 'N/A'}\``
    );
    const embed = new EmbedBuilder()
      .setColor(0x22d3a0)
      .setTitle('🌍 24/7 Live Minecraft Server Monitor')
      .setDescription(lines.join('\n') || 'Polling servers...')
      .setFooter({ text: `Polled every 30s on HeavyCore • Total checks: ${monitorState.totalPolls}` });
    await interaction.editReply({ embeds: [embed] });
    return true;
  }

  if (name === 'shield') {
    if (interaction.user.id !== OWNER_ID) {
      await interaction.reply({ content: '🔒 Owner only.', ephemeral: true });
      return true;
    }
    const toggle = interaction.options.getBoolean('enabled');
    if (toggle !== null) {
      shieldState.enabled = toggle;
      saveShieldConfig();
    }
    await interaction.reply({
      content: `🛡️ **VeltShield Anti-Raid & Auto-Mod:** ${shieldState.enabled ? '🟢 **ON**' : '🔴 **OFF**'} · Blocked spam/floods: \`${shieldState.blockedCount}\` · Raid alerts: \`${shieldState.raidAlerts}\``,
      ephemeral: true
    });
    return true;
  }

  return false;
}
