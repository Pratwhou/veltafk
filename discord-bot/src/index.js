import 'dotenv/config';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import {
  allInOneCommands,
  handleAllInOneButton,
  handleAllInOneCommand,
  registerAllInOne
} from './allInOne.js';
import {
  githubOwnerCommands,
  handleGithubButton,
  handleGithubChannelMessage,
  handleGithubCommand,
  handleGithubModal,
  initGithubOwner
} from './githubOwner.js';
import { callLlmWithFallback } from './llmClient.js';
import { handleOwnerServerCommandMessage } from './ownerServerAgent.js';
import {
  handleHeavyEngineCommand,
  handleHeavyOwnerMessage,
  heavyEngineCommands,
  initHeavyEngine
} from './heavyEngine.js';
import {
  handleHeavyHttpRequest,
  handleHeavyServiceCommand,
  heavyServiceCommands,
  initHeavyServices
} from './heavyServices.js';
import { shouldPurgeSupportQa } from './supportQaPurge.js';
import {
  ActionRowBuilder,
  ActivityType,
  AttachmentBuilder,
  ButtonBuilder,
  ButtonStyle,
  ChannelType,
  Client,
  EmbedBuilder,
  GatewayIntentBits,
  ModalBuilder,
  PermissionFlagsBits,
  REST,
  Routes,
  SlashCommandBuilder,
  StringSelectMenuBuilder,
  TextInputBuilder,
  TextInputStyle
} from 'discord.js';

const TOKEN = process.env.DISCORD_TOKEN?.trim();
const GUILD_ID = process.env.GUILD_ID?.trim();
const OWNER_ID = process.env.OWNER_ID?.trim();
const LICENSE_API = (process.env.LICENSE_SERVER_URL || 'http://localhost:4000').trim().replace(/\/$/, '');
const LICENSE_ADMIN_SECRET = (process.env.LICENSE_ADMIN_SECRET || 'veltafk-admin-2026').trim();
const COUNTER_FILE = path.resolve('ticket-counter.json');

async function licenseApi(method, endpoint, body) {
  const res = await fetch(`${LICENSE_API}${endpoint}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      'X-Admin-Secret': LICENSE_ADMIN_SECRET
    },
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

let activeUsersMsgId = null;
let seededOnlineState = false;
let lastSupportQaActivityAt = 0;
const lastOnlineKeys = new Set();

async function ensurePrivateOwnerChannel(guild, namePattern, createName, topic) {
  const channels = await guild.channels.fetch();
  let ch = channels.find((c) => c && c.type === ChannelType.GuildText && namePattern.test(c.name));
  if (ch) return ch;
  const adminCh = channels.find((c) => c && c.type === ChannelType.GuildText && /admin-console/i.test(c.name));
  const roles = await guild.roles.fetch();
  const ownerRole = roles.find((r) => /^owner$/i.test(r.name));
  const overwrites = [
    { id: guild.id, deny: [PermissionFlagsBits.ViewChannel] },
    {
      id: client.user.id,
      allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.EmbedLinks, PermissionFlagsBits.ReadMessageHistory]
    }
  ];
  if (OWNER_ID) {
    const ownerMember = await guild.members.fetch(OWNER_ID).catch(() => null);
    if (ownerMember) {
      overwrites.push({
        id: ownerMember.id,
        allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.ReadMessageHistory]
      });
    }
  }
  if (ownerRole) {
    overwrites.push({
      id: ownerRole.id,
      allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.ReadMessageHistory]
    });
  }
  ch = await guild.channels.create({
    name: createName,
    type: ChannelType.GuildText,
    parent: adminCh?.parentId || null,
    topic,
    permissionOverwrites: overwrites
  });
  console.log(`[AdminChannels] Created private channel #${ch.name}`);
  return ch;
}

async function logAdminAudit(title, description, color = 0x47b840) {
  try {
    if (!GUILD_ID) return;
    const guild = await client.guilds.fetch(GUILD_ID);
    const logsCh = await ensurePrivateOwnerChannel(
      guild,
      /admin-logs/i,
      '📜│admin-logs',
      'Private audit log of every key generated, edited, revoked, and user online/offline event'
    );
    const embed = new EmbedBuilder()
      .setColor(color)
      .setTitle(title)
      .setDescription(description)
      .setTimestamp();
    await logsCh.send({ embeds: [embed] });
  } catch (err) {
    console.error('[AdminLogs] Audit error:', err.message);
  }
}

async function syncActiveUsersChannel() {
  if (!GUILD_ID) return;
  const guild = await client.guilds.fetch(GUILD_ID);
  const usersCh = await ensurePrivateOwnerChannel(
    guild,
    /active-users/i,
    '👥│active-users',
    'Private Owner-only live page listing the name of every VeltLauncher user & active key holder'
  );
  // Ensure #📜│admin-logs exists right away too
  await ensurePrivateOwnerChannel(
    guild,
    /admin-logs/i,
    '📜│admin-logs',
    'Private audit log of every key generated, edited, revoked, and user online/offline event'
  );

  const data = await licenseApi('GET', '/api/admin/keys');
  const s = data.stats || { total: 0, online: 0, active: 0, unused: 0, expired: 0, revoked: 0 };
  const keys = data.keys || [];
  const members = await guild.members.fetch().catch(() => null);
  const resolveMention = (note) => {
    if (!note) return null;
    if (/^<@!?\d+>$/.test(note.trim())) return note.trim();
    if (!members) return null;
    const clean = note.trim().replace(/^@/, '').toLowerCase();
    const hit = members.find(
      (m) =>
        m.user.username.toLowerCase() === clean ||
        m.displayName.toLowerCase() === clean ||
        (m.user.globalName && m.user.globalName.toLowerCase() === clean)
    );
    return hit ? `<@${hit.id}>` : null;
  };

  // Log REAL Minecraft online / offline transitions to #📜│admin-logs
  // (Only count as online when actually connected to a Minecraft server, and seed silently on startup)
  const isActuallyOnline = (k) => Boolean(k.online && k.connectionState === 'ONLINE');
  const nowOnline = new Set(keys.filter(isActuallyOnline).map((k) => k.key));
  if (seededOnlineState) {
    for (const k of keys) {
      const liveNow = isActuallyOnline(k);
      if (liveNow && !lastOnlineKeys.has(k.key)) {
        const who = k.mcUsername || k.note || k.key;
        logAdminAudit('🟢 User Connected to Server', `**${who}** (\`${k.key}\`) joined \`${k.serverHost || 'Minecraft'}\`.`, 0x47b840);
      } else if (!liveNow && lastOnlineKeys.has(k.key)) {
        const who = k.mcUsername || k.note || k.key;
        logAdminAudit('⚫ User Disconnected', `**${who}** (\`${k.key}\`) left the server.`, 0x777e8c);
      }
    }
  }
  seededOnlineState = true;
  lastOnlineKeys.clear();
  for (const k of nowOnline) lastOnlineKeys.add(k);

  const onlineList = keys.filter(isActuallyOnline);
  const onlineNames = onlineList.map((k) => {
    const mention = resolveMention(k.note);
    const label = mention ? `${mention} (${k.note})` : k.note ? `**${k.note}**` : '*User*';
    return `🟢 ${label}${k.mcUsername ? ` · MC: **${k.mcUsername}**` : ''}${k.serverHost ? ` on \`${k.serverHost}\`` : ''}`;
  });
  const activeKeys = keys.filter((k) => k.status === 'active' && !k.online);
  const activeLines = activeKeys.map((k) => {
    const mention = resolveMention(k.note);
    const label = mention ? `${mention} (${k.note})` : k.note ? `**${k.note}**` : '*Unassigned*';
    const mc = k.mcUsername ? ` · MC: **${k.mcUsername}**` : '';
    return `🔵 ${label}${mc} — \`${k.key}\` · ${k.durationLabel}`;
  });
  const otherKeys = keys.filter((k) => k.status !== 'active' && !k.online && !k.revoked);
  const otherLines = otherKeys.slice(0, 15).map((k) => {
    const icon = k.status === 'unused' ? '⚪' : '🟠';
    const mention = resolveMention(k.note);
    const label = mention ? `${mention} (${k.note})` : k.note ? `**${k.note}**` : '*Unassigned*';
    return `${icon} ${label} — \`${k.key}\` · ${k.durationLabel} · \`${k.status}\``;
  });

  const sections = [];
  sections.push(
    '**Online Right Now:**\n' +
      (onlineNames.length ? onlineNames.join('\n') : '*Nobody online right now.*')
  );
  sections.push(
    '**Active Key Holders:**\n' +
      (activeLines.length ? activeLines.join('\n') : '*No other active key holders.*')
  );
  if (otherLines.length) {
    sections.push('**Unused / Expired Keys:**\n' + otherLines.join('\n'));
  }

  const embed = new EmbedBuilder()
    .setColor(0x47b840)
    .setTitle('👥 VeltLauncher Users Directory')
    .setDescription(sections.join('\n\n'))
    .setFooter({ text: `Total Keys: ${s.total} · Auto-refreshes every 60s · Audit log in #📜│admin-logs` })
    .setTimestamp();

  if (activeUsersMsgId) {
    const existing = await usersCh.messages.fetch(activeUsersMsgId).catch(() => null);
    if (existing) {
      await existing.edit({ embeds: [embed] });
      return;
    }
  }
  const recent = await usersCh.messages.fetch({ limit: 10 });
  const botMsg = recent.find((m) => m.author.id === client.user.id);
  if (botMsg) {
    activeUsersMsgId = botMsg.id;
    await botMsg.edit({ embeds: [embed] });
  } else {
    const sent = await usersCh.send({ embeds: [embed] });
    activeUsersMsgId = sent.id;
  }
}

function nextTicketNumber() {
  let count = 0;
  try {
    if (fs.existsSync(COUNTER_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(COUNTER_FILE, 'utf8'));
      count = Number(parsed.count) || 0;
    }
  } catch {}
  count += 1;
  try {
    fs.writeFileSync(COUNTER_FILE, JSON.stringify({ count }, null, 2));
  } catch {}
  return count;
}

function isTicketChannel(ch) {
  if (!ch || ch.type !== ChannelType.GuildText) return false;
  if (ch.topic && /uid:\d+/.test(ch.topic)) return true;
  const name = (ch.name || '').toLowerCase();
  if (/^(setup-and-connection|bug-report|general-support|ticket)-/.test(name)) return true;
  if (/ticket-\d+|＃\d+/.test(name)) return true;
  return false;
}

async function ensureTicketLogsChannel(guild) {
  const channels = await guild.channels.fetch();
  const existing = channels.find(
    (c) => c && c.type === ChannelType.GuildText && /ticket-logs|ticket-transcripts/i.test(c.name)
  );
  if (existing) return existing;
  return ensurePrivateOwnerChannel(
    guild,
    /ticket-logs/i,
    '📜│ticket-logs',
    'Saved VeltLauncher support ticket HTML transcripts & closure logs'
  );
}

async function fetchAllChannelMessages(ch, maxMessages = 1000) {
  const all = [];
  let lastId;
  while (all.length < maxMessages) {
    const batch = await ch.messages.fetch({ limit: 100, ...(lastId ? { before: lastId } : {}) });
    if (!batch.size) break;
    all.push(...batch.values());
    lastId = batch.last().id;
    if (batch.size < 100) break;
  }
  return all.reverse();
}

function escapeHtml(str) {
  return String(str || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function buildTicketTranscriptHtml(guild, ch, ordered, actorTag, reason) {
  const rowsHtml = ordered
    .map((m) => {
      const ts = new Date(m.createdTimestamp).toISOString().replace('T', ' ').slice(0, 19) + ' UTC';
      const author = escapeHtml(m.author?.tag || m.author?.username || 'Unknown');
      const botBadge = m.author?.bot ? '<span class="badge">BOT</span>' : '';
      const text = m.content ? `<div class="msg-text">${escapeHtml(m.content).replace(/\n/g, '<br>')}</div>` : '';
      const embedsHtml = (m.embeds || [])
        .map((e) => {
          const title = e.title ? `<div class="embed-title">${escapeHtml(e.title)}</div>` : '';
          const desc = e.description ? `<div class="embed-desc">${escapeHtml(e.description).replace(/\n/g, '<br>')}</div>` : '';
          const fields = (e.fields || [])
            .map((f) => `<div class="embed-field"><strong>${escapeHtml(f.name)}:</strong> ${escapeHtml(f.value)}</div>`)
            .join('');
          return `<div class="embed">${title}${desc}${fields}</div>`;
        })
        .join('');
      const filesHtml = [...(m.attachments?.values() || [])]
        .map((a) => `<div class="attach">📎 <a href="${escapeHtml(a.url)}" target="_blank">${escapeHtml(a.name || a.url)}</a></div>`)
        .join('');
      return `<div class="msg"><div class="meta"><span class="author">${author}</span>${botBadge}<span class="ts">${ts}</span></div>${text}${embedsHtml}${filesHtml}</div>`;
    })
    .join('\n');

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>VeltLauncher Ticket Transcript — #${escapeHtml(ch.name)}</title>
<style>
  body { background:#141619; color:#F2F3F5; font-family:Inter,Segoe UI,system-ui,sans-serif; margin:0; padding:24px; }
  .wrap { max-width:920px; margin:0 auto; }
  .hdr { background:#1E2228; border:1px solid #3A414F; border-left:4px solid #47B840; border-radius:12px; padding:18px 20px; margin-bottom:18px; }
  .hdr h1 { margin:0 0 8px; font-size:20px; color:#47B840; }
  .hdr .info { font-size:13px; color:#B0B6C0; line-height:1.6; }
  .msg { background:#1E2228; border:1px solid #282D36; border-radius:10px; padding:12px 15px; margin-bottom:10px; }
  .meta { display:flex; align-items:center; gap:8px; margin-bottom:6px; font-size:13px; }
  .author { font-weight:700; color:#E8B339; }
  .badge { background:#47B840; color:#141619; font-size:10px; font-weight:800; padding:1px 6px; border-radius:4px; }
  .ts { color:#777E8C; font-size:12px; margin-left:auto; }
  .msg-text { font-size:14px; line-height:1.5; word-break:break-word; }
  .embed { background:#282D36; border-left:3px solid #47B840; padding:8px 12px; border-radius:6px; margin-top:6px; font-size:13px; }
  .embed-title { font-weight:700; color:#FFFFFF; margin-bottom:4px; }
  .embed-desc { color:#C6CCD8; }
  .embed-field { color:#C6CCD8; margin-top:4px; }
  .attach { margin-top:6px; font-size:13px; }
  .attach a { color:#4DA3FF; }
</style>
</head>
<body>
<div class="wrap">
  <div class="hdr">
    <h1>🎫 VeltLauncher Support Transcript — #${escapeHtml(ch.name)}</h1>
    <div class="info">
      <strong>Server:</strong> ${escapeHtml(guild.name)}<br>
      <strong>Topic:</strong> ${escapeHtml(ch.topic || 'N/A')}<br>
      <strong>Saved / Closed By:</strong> ${escapeHtml(actorTag)}<br>
      <strong>Reason:</strong> ${escapeHtml(reason || 'Resolved / No reason provided')}<br>
      <strong>Total Messages:</strong> ${ordered.length} · <strong>Generated:</strong> ${new Date().toISOString().replace('T', ' ').slice(0, 19)} UTC
    </div>
  </div>
  ${rowsHtml || '<div class="msg">No messages recorded in this ticket.</div>'}
</div>
</body>
</html>`;
}

async function saveTicketTranscript(guild, ch, actorUser, reason = '', isClosing = false) {
  const ordered = await fetchAllChannelMessages(ch, 1000);
  const safeName = ch.name.replace(/[^a-zA-Z0-9_-]/g, '-').replace(/-+/g, '-').replace(/^-|-$/g, '') || 'ticket';
  const fileName = `transcript-${safeName}.html`;
  const html = buildTicketTranscriptHtml(guild, ch, ordered, actorUser.tag, reason);
  const htmlBuf = Buffer.from(html, 'utf8');
  const logsCh = await ensureTicketLogsChannel(guild).catch(() => null);

  const uidMatch = ch.topic?.match(/uid:(\d+)/);
  const openerId = uidMatch ? uidMatch[1] : null;

  if (logsCh) {
    const logFile = new AttachmentBuilder(htmlBuf, { name: fileName });
    const logEmbed = new EmbedBuilder()
      .setColor(isClosing ? 0x47b840 : 0x47b840)
      .setTitle(isClosing ? '🔒 Ticket Closed · Transcript Saved' : '📄 Ticket Transcript Saved')
      .addFields(
        { name: 'Ticket Channel', value: `#${ch.name}`, inline: true },
        { name: 'Opened By', value: openerId ? `<@${openerId}>` : 'Unknown', inline: true },
        { name: isClosing ? 'Closed By' : 'Saved By', value: `${actorUser.tag} (<@${actorUser.id}>)`, inline: true },
        { name: 'Messages', value: String(ordered.length), inline: true },
        { name: 'Reason', value: reason || 'Resolved', inline: true }
      )
      .setFooter({ text: 'Open the attached .html file in any browser to view the full conversation' })
      .setTimestamp();
    await logsCh.send({ embeds: [logEmbed], files: [logFile] }).catch(() => {});
  }

  return { orderedCount: ordered.length, logsCh, htmlBuf, fileName, openerId };
}

async function closeTicketChannel(guild, ch, actorUser, { saveTranscript = true, reason = '' } = {}) {
  const logsCh = await ensureTicketLogsChannel(guild).catch(() => null);
  let savedInfo = null;

  if (saveTranscript) {
    savedInfo = await saveTicketTranscript(guild, ch, actorUser, reason, true);
    if (savedInfo.openerId) {
      try {
        const opener = await client.users.fetch(savedInfo.openerId);
        const dmFile = new AttachmentBuilder(savedInfo.htmlBuf, { name: savedInfo.fileName });
        const dmEmbed = new EmbedBuilder()
          .setColor(0x47b840)
          .setTitle('📄 Your VeltLauncher Ticket Transcript')
          .setDescription(
            `Your support ticket **#${ch.name}** in **${guild.name}** was closed by **${actorUser.tag}**.\n` +
              (reason ? `**Reason:** ${reason}\n` : '') +
              `Attached is the full HTML transcript (${savedInfo.orderedCount} messages) — open it in your browser anytime.`
          )
          .setTimestamp();
        await opener.send({ embeds: [dmEmbed], files: [dmFile] });
      } catch {
        // User has DMs disabled — transcript is already safely archived in #ticket-logs
      }
    }
  } else if (logsCh) {
    const closeEmbed = new EmbedBuilder()
      .setColor(0xe5484d)
      .setTitle('🗑️ Ticket Closed (No Transcript)')
      .addFields(
        { name: 'Channel', value: `#${ch.name}`, inline: true },
        { name: 'Closed By', value: `${actorUser.tag} (<@${actorUser.id}>)`, inline: true },
        { name: 'Reason', value: reason || 'Closed without transcript', inline: true }
      )
      .setTimestamp();
    await logsCh.send({ embeds: [closeEmbed] }).catch(() => {});
  }

  setTimeout(() => {
    ch?.delete(`Ticket closed by ${actorUser.tag}${reason ? `: ${reason}` : ''}`).catch(() => {});
  }, 5000);

  return savedInfo;
}

if (!TOKEN) {
  console.error('Missing DISCORD_TOKEN in .env. Copy .env.example to .env and paste your bot token.');
  process.exit(1);
}

const commands = [
  new SlashCommandBuilder()
    .setName('serverinfo')
    .setDescription('Show server member, channel, and role stats'),

  new SlashCommandBuilder()
    .setName('announce')
    .setDescription('Post a styled embed announcement in a channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages)
    .addStringOption((o) => o.setName('title').setDescription('Announcement title').setRequired(true))
    .addStringOption((o) => o.setName('message').setDescription('Announcement body').setRequired(true))
    .addChannelOption((o) => o.setName('channel').setDescription('Target channel (defaults to current)')),

  new SlashCommandBuilder()
    .setName('create-channel')
    .setDescription('Create a new text, voice, or category channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addStringOption((o) => o.setName('name').setDescription('Channel name').setRequired(true))
    .addStringOption((o) =>
      o
        .setName('type')
        .setDescription('Channel type')
        .addChoices(
          { name: 'Text', value: 'text' },
          { name: 'Voice', value: 'voice' },
          { name: 'Category', value: 'category' }
        )
    ),

  new SlashCommandBuilder()
    .setName('delete-channel')
    .setDescription('Delete a channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addChannelOption((o) => o.setName('channel').setDescription('Channel to delete').setRequired(true)),

  new SlashCommandBuilder()
    .setName('create-role')
    .setDescription('Create a new role with optional hex color')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageRoles)
    .addStringOption((o) => o.setName('name').setDescription('Role name').setRequired(true))
    .addStringOption((o) => o.setName('color').setDescription('Hex color e.g. #10b981')),

  new SlashCommandBuilder()
    .setName('assign-role')
    .setDescription('Assign or remove a role on a member')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageRoles)
    .addUserOption((o) => o.setName('member').setDescription('Target member').setRequired(true))
    .addRoleOption((o) => o.setName('role').setDescription('Role to toggle').setRequired(true)),

  new SlashCommandBuilder()
    .setName('purge')
    .setDescription('Bulk delete 1–100 recent messages in this channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages)
    .addIntegerOption((o) =>
      o.setName('count').setDescription('Number of messages (1-100)').setMinValue(1).setMaxValue(100).setRequired(true)
    ),

  new SlashCommandBuilder()
    .setName('lock')
    .setDescription('Lock or unlock the current channel for @everyone')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addBooleanOption((o) => o.setName('locked').setDescription('true = lock, false = unlock').setRequired(true)),

  new SlashCommandBuilder()
    .setName('timeout')
    .setDescription('Timeout a member for N minutes')
    .setDefaultMemberPermissions(PermissionFlagsBits.ModerateMembers)
    .addUserOption((o) => o.setName('member').setDescription('Target member').setRequired(true))
    .addIntegerOption((o) => o.setName('minutes').setDescription('Duration in minutes (1-40320)').setMinValue(1).setMaxValue(40320).setRequired(true))
    .addStringOption((o) => o.setName('reason').setDescription('Reason')),

  new SlashCommandBuilder()
    .setName('kick')
    .setDescription('Kick a member from the server')
    .setDefaultMemberPermissions(PermissionFlagsBits.KickMembers)
    .addUserOption((o) => o.setName('member').setDescription('Target member').setRequired(true))
    .addStringOption((o) => o.setName('reason').setDescription('Reason')),

  new SlashCommandBuilder()
    .setName('ban')
    .setDescription('Ban a member from the server')
    .setDefaultMemberPermissions(PermissionFlagsBits.BanMembers)
    .addUserOption((o) => o.setName('member').setDescription('Target member').setRequired(true))
    .addStringOption((o) => o.setName('reason').setDescription('Reason')),

  new SlashCommandBuilder()
    .setName('key-create')
    .setDescription('Generate a new VeltLauncher access key with custom duration')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addStringOption((o) =>
      o
        .setName('unit')
        .setDescription('Duration unit')
        .setRequired(true)
        .addChoices(
          { name: 'Minutes', value: 'minutes' },
          { name: 'Hours', value: 'hours' },
          { name: 'Days', value: 'days' },
          { name: 'Years', value: 'years' },
          { name: 'Lifetime (Forever)', value: 'lifetime' }
        )
    )
    .addIntegerOption((o) => o.setName('amount').setDescription('Duration amount (ignored for Lifetime)').setMinValue(1))
    .addStringOption((o) => o.setName('note').setDescription('Buyer Discord name or plan note')),

  new SlashCommandBuilder()
    .setName('key-list')
    .setDescription('View all VeltLauncher keys, active users, and live online status')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator),

  new SlashCommandBuilder()
    .setName('key-edit')
    .setDescription('Modify an existing VeltLauncher key duration')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addStringOption((o) => o.setName('key').setDescription('Key code (VELT-XXXX-XXXX-XXXX)').setRequired(true))
    .addStringOption((o) =>
      o
        .setName('unit')
        .setDescription('New duration unit')
        .setRequired(true)
        .addChoices(
          { name: 'Minutes', value: 'minutes' },
          { name: 'Hours', value: 'hours' },
          { name: 'Days', value: 'days' },
          { name: 'Years', value: 'years' },
          { name: 'Lifetime (Forever)', value: 'lifetime' }
        )
    )
    .addIntegerOption((o) => o.setName('amount').setDescription('New amount (ignored for Lifetime)').setMinValue(1)),

  new SlashCommandBuilder()
    .setName('key-revoke')
    .setDescription('Revoke or restore a user access key immediately')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addStringOption((o) => o.setName('key').setDescription('Key code (VELT-XXXX-XXXX-XXXX)').setRequired(true))
    .addBooleanOption((o) => o.setName('revoked').setDescription('true = revoke access, false = restore').setRequired(true)),

  new SlashCommandBuilder()
    .setName('key-reset-device')
    .setDescription('Reset device/HWID lock on a key')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addStringOption((o) => o.setName('key').setDescription('Key code (VELT-XXXX-XXXX-XXXX)').setRequired(true)),

  // ---- TICKET MANAGEMENT COMMANDS ----
  new SlashCommandBuilder()
    .setName('close')
    .setDescription('Close this support ticket and save a full HTML transcript')
    .addStringOption((o) => o.setName('reason').setDescription('Optional reason for closing the ticket'))
    .addBooleanOption((o) => o.setName('save_transcript').setDescription('Save full HTML transcript to #ticket-logs & DM opener (default: true)')),

  new SlashCommandBuilder()
    .setName('transcript')
    .setDescription('Save a full HTML transcript of this ticket without closing it'),

  new SlashCommandBuilder()
    .setName('ticket-add')
    .setDescription('[Staff] Add a member to the current ticket channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addUserOption((o) => o.setName('member').setDescription('Member to add to this ticket').setRequired(true)),

  new SlashCommandBuilder()
    .setName('ticket-remove')
    .setDescription('[Staff] Remove a member from the current ticket channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addUserOption((o) => o.setName('member').setDescription('Member to remove from this ticket').setRequired(true))
].map((c) => c.toJSON()).concat(allInOneCommands, githubOwnerCommands, heavyEngineCommands, heavyServiceCommands);

const client = new Client({
  intents: [
    GatewayIntentBits.Guilds,
    GatewayIntentBits.GuildMembers,
    GatewayIntentBits.GuildInvites,
    GatewayIntentBits.GuildMessages,
    GatewayIntentBits.GuildMessageTyping,
    GatewayIntentBits.GuildModeration,
    GatewayIntentBits.GuildVoiceStates,
    GatewayIntentBits.MessageContent
  ]
});

const BOT_BOOT_MS = Date.now();
let gatewayUnhealthySince = 0;

process.on('unhandledRejection', (err) => {
  console.error('[Process] Unhandled rejection:', err?.stack || err);
});
process.on('uncaughtException', (err) => {
  console.error('[Process] Uncaught exception:', err?.stack || err);
});

client.rest.on('rateLimited', (info) => {
  console.warn(`[Discord REST] 429 route=${info.route} retryAfter=${info.timeToReset}ms global=${info.global}`);
});

const ADMIN_LOGS_CH_ID = process.env.ADMIN_LOGS_CHANNEL_ID || '1584377893658566686';
let lastConnLogAt = 0;
let lastConnState = '';

async function logBotConnectivity(state, title, detail) {
  const now = Date.now();
  if (state === lastConnState && now - lastConnLogAt < 10_000) return;
  lastConnState = state;
  lastConnLogAt = now;
  const color = state === 'online' ? 0x47b840 : state === 'reconnecting' ? 0xf59e0b : 0xe53935;
  const embed = {
    color,
    title,
    description: detail,
    footer: { text: `VeltLauncher Bot · Node ${process.version}` },
    timestamp: new Date().toISOString()
  };
  try {
    // Use direct REST so disconnect/shutdown logs still deliver even if the WS is down
    await fetch(`https://discord.com/api/v10/channels/${ADMIN_LOGS_CH_ID}/messages`, {
      method: 'POST',
      headers: {
        Authorization: `Bot ${TOKEN}`,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ embeds: [embed] }),
      signal: AbortSignal.timeout(6000)
    });
  } catch (err) {
    console.warn('[ConnLog] Failed to post connectivity log:', err?.message || err);
  }
}

client.on('error', (err) => console.error('[Discord] Client error:', err?.message || err));
client.on('shardError', (err, id) => {
  console.error(`[Discord] Shard #${id} error:`, err?.message || err);
  logBotConnectivity('offline', '🔴 Bot Connection Error', `Shard #${id} error: \`${err?.message || err}\``).catch(() => {});
});
client.on('shardDisconnect', (event, id) => {
  console.warn(`[Discord] Shard #${id} disconnected (code=${event?.code})`);
  if (!gatewayUnhealthySince) gatewayUnhealthySince = Date.now();
  logBotConnectivity('offline', '🔴 Bot Disconnected', `Shard #${id} disconnected (code \`${event?.code ?? 'unknown'}\`).`).catch(() => {});
});
client.on('shardReconnecting', (id) => {
  console.warn(`[Discord] Shard #${id} reconnecting...`);
  if (!gatewayUnhealthySince) gatewayUnhealthySince = Date.now();
  logBotConnectivity('reconnecting', '🟡 Bot Reconnecting', `Shard #${id} lost gateway connection and is reconnecting...`).catch(() => {});
});
client.on('shardResume', (id, replayed) => {
  console.log(`[Discord] Shard #${id} resumed (replayed=${replayed})`);
  gatewayUnhealthySince = 0;
  logBotConnectivity('online', '🟢 Bot Reconnected', `Shard #${id} resumed cleanly (\`${replayed}\` replayed events · ping \`${client.ws.ping}ms\`).`).catch(() => {});
});
client.on('invalidated', () => {
  console.error('[Discord] Session invalidated — exiting for clean restart');
  logBotConnectivity('offline', '🔴 Bot Session Invalidated', 'Discord invalidated the gateway session — restarting bot.').finally(() => process.exit(1));
});

let shuttingDown = false;
for (const sig of ['SIGINT', 'SIGTERM']) {
  process.on(sig, () => {
    if (shuttingDown) return;
    shuttingDown = true;
    logBotConnectivity('offline', '🔴 Bot Going Offline', `Received \`${sig}\` (host restart/stop). Uptime: \`${Math.floor(process.uptime())}s\`.`)
      .finally(() => process.exit(0));
  });
}

// Self-healing Gateway watchdog: if Discord WS stays disconnected/stuck > 90s, exit so host restarts cleanly
const IS_DEPRECATED_RENDER_BOT = process.env.RENDER === 'true' && process.env.ALLOW_RENDER_BOT !== 'true';
if (!IS_DEPRECATED_RENDER_BOT) {
setInterval(() => {
  const uptimeMs = Date.now() - BOT_BOOT_MS;
  if (uptimeMs < 45_000) return;
  const healthy = client.isReady() && client.ws.status === 0;
  if (healthy) {
    gatewayUnhealthySince = 0;
    return;
  }
  if (!gatewayUnhealthySince) {
    gatewayUnhealthySince = Date.now();
    return;
  }
  if (Date.now() - gatewayUnhealthySince >= 90_000) {
    console.error(`[Watchdog] Discord Gateway stuck (ready=${client.isReady()}, wsStatus=${client.ws.status}) for >90s — restarting`);
    process.exit(1);
  }
}, 15_000);
}

registerAllInOne(client);

function isAuthorized(interaction) {
  if (OWNER_ID && interaction.user.id === OWNER_ID) return true;
  return interaction.memberPermissions?.has(PermissionFlagsBits.Administrator) ?? false;
}

client.once('ready', async () => {
  console.log(`[DiscordManager] Logged in as ${client.user.tag}`);
  logBotConnectivity('online', '🟢 Bot Connected & Online', `Logged in as **${client.user.tag}** · Gateway ping \`${client.ws.ping}ms\`.`).catch(() => {});

  // Rotating rich presence
  let statusIdx = 0;
  const updatePresence = async () => {
    try {
      const g = GUILD_ID ? await client.guilds.fetch(GUILD_ID).catch(() => null) : null;
      const count = g?.memberCount || 0;
      const activities = [
        { name: count ? `${count} members · VeltLauncher` : 'VeltLauncher v2.0.5', type: ActivityType.Watching },
        { name: 'Minecraft Java & Bedrock AFK', type: ActivityType.Playing },
        { name: '#support-questions & #tickets', type: ActivityType.Listening }
      ];
      const next = activities[statusIdx++ % activities.length];
      client.user?.setPresence({ status: 'online', activities: [next] });
    } catch {}
  };
  updatePresence();
  setInterval(updatePresence, 5 * 60 * 1000);
  const rest = new REST({ version: '10' }).setToken(TOKEN);
  try {
    if (GUILD_ID) {
      await rest.put(Routes.applicationGuildCommands(client.user.id, GUILD_ID), { body: commands });
      console.log(`[DiscordManager] Registered ${commands.length} slash commands to guild ${GUILD_ID}`);
    } else {
      await rest.put(Routes.applicationCommands(client.user.id), { body: commands });
      console.log(`[DiscordManager] Registered ${commands.length} global slash commands`);
    }
  } catch (err) {
    console.error('[DiscordManager] Command registration failed:', err.message);
  }

  // Live-update private Owner-only 👥│active-users channel on startup & every 30s
  // (also keeps Render's free web service warm!)
  syncActiveUsersChannel().catch((err) => console.error('[ActiveUsers] Initial sync error:', err.message));
  setInterval(() => {
    syncActiveUsersChannel().catch((err) => console.error('[ActiveUsers] Sync error:', err.message));
  }, 60 * 1000);

  // Strict owner-only 🔒│owner-github PR pre-reviewer & command center
  initGithubOwner(client, { licenseApi }).catch((err) => console.error('[GitHubOwner] Init error:', err.message));

  // HeavyEngine: NVMe codebase mirror/indexer, autonomous VeltLauncher bug-fixer, live telemetry & PNG charts
  initHeavyEngine(client);
  initHeavyServices(client);

  // Auto-purge 🤖│support-questions only after 30 minutes of complete inactivity
  // (resets on messages, bot replies, and typing events; preserves the 1st intro embed)
  setInterval(async () => {
    try {
      if (!GUILD_ID) return;
      const guild = await client.guilds.fetch(GUILD_ID);
      const channels = await guild.channels.fetch();
      const qaCh = channels.find((c) => c && c.type === ChannelType.GuildText && /support-questions/i.test(c.name));
      if (!qaCh) return;
      const msgs = await qaCh.messages.fetch({ limit: 100 });
      if (msgs.size <= 1) return;
      const sorted = [...msgs.values()].sort((a, b) => a.createdTimestamp - b.createdTimestamp);
      const toDelete = sorted.slice(1); // Keep the very first intro embed
      if (toDelete.length === 0) return;
      const newestMessageMs = toDelete[toDelete.length - 1].createdTimestamp;
      if (!shouldPurgeSupportQa({ lastActivityMs: lastSupportQaActivityAt, newestMessageMs })) {
        return;
      }
      await qaCh.bulkDelete(toDelete, true).catch(async () => {
        for (const m of toDelete) {
          await m.delete().catch(() => {});
        }
      });
      lastSupportQaActivityAt = 0;
      console.log(`[SupportQA] Auto-purged ${toDelete.length} message(s) after 30m inactivity`);
    } catch (err) {
      console.error('[SupportQA] Auto-purge error:', err.message);
    }
  }, 60 * 1000);
});

client.on('interactionCreate', async (interaction) => {
  if (!interaction.guild) return;

  // Interactive Admin Console Modal Submissions
  if (interaction.isModalSubmit()) {
    try {
      if (await handleGithubModal(interaction)) return;
      if (!isAuthorized(interaction)) {
        await interaction.reply({ content: 'Owner/Admin permission required.', ephemeral: true });
        return;
      }
      const { customId } = interaction;
      if (customId === 'modal_adm_create') {
        await interaction.deferReply({ ephemeral: true });
        const note = interaction.fields.getTextInputValue('note').trim();
        const amount = Number(interaction.fields.getTextInputValue('amount').trim()) || 1;
        const rawUnit = interaction.fields.getTextInputValue('unit').trim().toLowerCase();
        const unit = ['minutes', 'hours', 'days', 'years', 'lifetime'].includes(rawUnit) ? rawUnit : 'days';
        const rawAds = (interaction.fields.getTextInputValue('ad_free') || 'ad-free').trim().toLowerCase();
        const adFree = !['ads', 'with-ads', 'with ads', 'no', 'false'].includes(rawAds);
        const adsLabel = adFree ? 'Ad-Free Pro' : 'Standard (With Ads)';
        const data = await licenseApi('POST', '/api/admin/keys', { note, amount, unit, lifetime: unit === 'lifetime', adFree });
        const rec = data.key;

        // Auto-DM the generated key to the recipient's Discord account if matched
        let dmStatus = 'No Discord user specified';
        let targetMember = null;
        if (note) {
          const members = await interaction.guild.members.fetch().catch(() => null);
          const idMatch = note.match(/(\d{17,20})/);
          if (idMatch && members) {
            targetMember = members.get(idMatch[1]) || (await interaction.guild.members.fetch(idMatch[1]).catch(() => null));
          }
          if (!targetMember && members) {
            const clean = note.replace(/^@/, '').toLowerCase();
            targetMember = members.find(
              (m) =>
                !m.user.bot &&
                (m.user.username.toLowerCase() === clean ||
                  m.displayName.toLowerCase() === clean ||
                  (m.user.globalName && m.user.globalName.toLowerCase() === clean) ||
                  m.user.username.toLowerCase().includes(clean) ||
                  m.displayName.toLowerCase().includes(clean))
            );
          }
          if (targetMember) {
            try {
              const buyerEmbed = new EmbedBuilder()
                .setColor(0x47b840)
                .setTitle('🔑 Your VeltLauncher Access Key')
                .setDescription(
                  `Hey ${targetMember.user.username}! Your **VeltLauncher** access key is ready.\n\n` +
                    '• Long-press **Copy Text** on the key above (no extra symbols).\n' +
                    '• Open **VeltLauncher**, paste your key, and tap **Activate VeltLauncher**.\n' +
                    '• *Note: Your key locks to 1 device on first activation.*'
                )
                .addFields(
                  { name: 'Plan Duration', value: rec.durationLabel, inline: true },
                  { name: 'Tier', value: adsLabel, inline: true }
                )
                .setFooter({ text: 'VeltLauncher · Official Access Key' })
                .setTimestamp();
              await targetMember.user.send({ content: rec.key, embeds: [buyerEmbed] });
              dmStatus = `✅ DM sent to ${targetMember.user.tag} (<@${targetMember.id}>)`;
            } catch (e) {
              dmStatus = `⚠️ Found ${targetMember.user.tag} but their DMs are closed (${e.message})`;
            }
          } else {
            dmStatus = `⚠️ No Discord member matched "${note}" — share the key manually`;
          }
        }

        const embed = new EmbedBuilder()
          .setColor(0x47b840)
          .setTitle('🔑 New VeltLauncher Access Key Generated')
          .addFields(
            { name: 'Duration', value: rec.durationLabel, inline: true },
            { name: 'Ads Mode', value: adsLabel, inline: true },
            { name: 'Buyer / Note', value: rec.note || '—', inline: true },
            { name: 'Auto-DM Delivery', value: dmStatus }
          )
          .setFooter({ text: 'Long-press & Copy Text above to copy ONLY the clean key (no backticks)' })
          .setTimestamp();
        await interaction.editReply({ content: rec.key, embeds: [embed] });
        logAdminAudit('🔑 Key Generated', `**Key:** \`${rec.key}\`\n**Duration:** ${rec.durationLabel}\n**User / Note:** ${rec.note || '—'}\n**DM:** ${dmStatus}\n**By:** ${interaction.user}`, 0x47b840);
        syncActiveUsersChannel().catch(() => {});
        return;
      }
      if (customId === 'modal_adm_edit' || customId.startsWith('modal_adm_edit_')) {
        await interaction.deferReply({ ephemeral: true });
        const key = customId.startsWith('modal_adm_edit_')
          ? customId.slice('modal_adm_edit_'.length).trim().toUpperCase()
          : interaction.fields.getTextInputValue('key').trim().toUpperCase();
        const rawPlan = (interaction.fields.getTextInputValue('plan') || '').trim().toLowerCase();
        const rawAds = (interaction.fields.getTextInputValue('ad_free') || 'keep').trim().toLowerCase();

        const patch = {};
        if (rawPlan && rawPlan !== 'keep' && rawPlan !== 'unchanged') {
          if (rawPlan === 'lifetime' || rawPlan === 'forever') {
            patch.unit = 'lifetime';
            patch.amount = 1;
          } else if (rawPlan === 'day' || rawPlan === '1d' || rawPlan === 'daily') {
            patch.unit = 'days';
            patch.amount = 1;
          } else if (rawPlan === 'week' || rawPlan === '1w' || rawPlan === 'weekly') {
            patch.unit = 'days';
            patch.amount = 7;
          } else if (rawPlan === 'month' || rawPlan === '1m' || rawPlan === 'monthly') {
            patch.unit = 'days';
            patch.amount = 30;
          } else if (rawPlan === 'year' || rawPlan === '1y' || rawPlan === 'yearly') {
            patch.unit = 'years';
            patch.amount = 1;
          } else {
            const m = rawPlan.match(/^(\d+)\s*(min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days|w|wk|wks|week|weeks|mo|mon|month|months|y|yr|yrs|year|years)$/);
            if (m) {
              const n = Number(m[1]) || 1;
              const u = m[2];
              if (u.startsWith('min')) { patch.unit = 'minutes'; patch.amount = n; }
              else if (u.startsWith('h')) { patch.unit = 'hours'; patch.amount = n; }
              else if (u.startsWith('w')) { patch.unit = 'days'; patch.amount = n * 7; }
              else if (u.startsWith('mo')) { patch.unit = 'days'; patch.amount = n * 30; }
              else if (u.startsWith('y')) { patch.unit = 'years'; patch.amount = n; }
              else { patch.unit = 'days'; patch.amount = n; }
            }
          }
        }
        if (rawAds && rawAds !== 'keep' && rawAds !== 'unchanged') {
          patch.adFree = !['ads', 'with-ads', 'with ads', 'no', 'false', 'on'].includes(rawAds);
        }

        const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, patch);
        const adsLabel = data.key.adFree !== false ? 'Ad-Free Pro' : 'With Ads';
        const label = data.key.note || data.key.mcUsername || data.key.key;
        await interaction.editReply({
          content: `✅ Updated **${label}** (\`${data.key.key}\`) → **${data.key.durationLabel}** · **${adsLabel}** (applies live on next heartbeat).`
        });
        logAdminAudit(
          '⏱️ Active Plan / Ads Edited',
          `**User:** ${label}\n**Key:** \`${data.key.key}\`\n**Plan:** ${data.key.durationLabel}\n**Ads Mode:** ${adsLabel}\n**By:** ${interaction.user}`,
          0x47b840
        );
        syncActiveUsersChannel().catch(() => {});
        return;
      }
      if (customId === 'modal_adm_revoke') {
        await interaction.deferReply({ ephemeral: true });
        const key = interaction.fields.getTextInputValue('key').trim().toUpperCase();
        const action = interaction.fields.getTextInputValue('action').trim().toLowerCase();
        const revoked = action !== 'restore' && action !== 'unrevoke' && action !== 'enable';
        const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, { revoked });
        await interaction.editReply({
          content: revoked
            ? `Revoked \`${data.key.key}\` — user will be disconnected & locked out on next heartbeat.`
            : `Restored \`${data.key.key}\` — access re-enabled.`
        });
        logAdminAudit(
          revoked ? '🚫 Key Revoked' : '✅ Key Restored',
          `**Key:** \`${data.key.key}\`\n**User / Note:** ${data.key.note || '—'}\n**By:** ${interaction.user}`,
          revoked ? 0xe53935 : 0x47b840
        );
        syncActiveUsersChannel().catch(() => {});
        return;
      }
      if (customId === 'modal_adm_reset') {
        await interaction.deferReply({ ephemeral: true });
        const key = interaction.fields.getTextInputValue('key').trim().toUpperCase();
        const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, { resetDevice: true });
        await interaction.editReply({ content: `Device lock cleared on \`${data.key.key}\`.` });
        logAdminAudit('📱 Device Lock Reset', `**Key:** \`${data.key.key}\`\n**By:** ${interaction.user}`, 0x55aaff);
        syncActiveUsersChannel().catch(() => {});
        return;
      }
    } catch (err) {
      const msg = `Admin action failed: ${err.message}`;
      if (interaction.replied || interaction.deferred) {
        await interaction.editReply({ content: msg }).catch(() => {});
      } else {
        await interaction.reply({ content: msg, ephemeral: true }).catch(() => {});
      }
    }
    return;
  }

  // Interactive Admin Console Dropdown Selections (1-tap Revoke/Restore & Device Reset by Name!)
  if (interaction.isStringSelectMenu()) {
    try {
      if (!isAuthorized(interaction)) {
        await interaction.reply({ content: 'Owner/Admin permission required.', ephemeral: true });
        return;
      }
      const { customId } = interaction;
      const selectedKey = interaction.values[0];
      if (customId === 'sel_edit_key') {
        const list = await licenseApi('GET', '/api/admin/keys');
        const current = (list.keys || []).find((k) => k.key === selectedKey);
        const curAds = current && current.adFree === false ? 'with-ads' : 'ad-free';
        const modal = new ModalBuilder()
          .setCustomId(`modal_adm_edit_${selectedKey}`)
          .setTitle(`Edit Plan & Ads (${selectedKey.slice(-9)})`);
        modal.addComponents(
          new ActionRowBuilder().addComponents(
            new TextInputBuilder()
              .setCustomId('plan')
              .setLabel('Plan (day/week/month/lifetime/7 days/keep)')
              .setStyle(TextInputStyle.Short)
              .setValue('keep')
              .setPlaceholder('e.g. lifetime, month, week, day, 30 days, or keep')
              .setRequired(true)
          ),
          new ActionRowBuilder().addComponents(
            new TextInputBuilder()
              .setCustomId('ad_free')
              .setLabel('Ads Mode (ad-free / with-ads / keep)')
              .setStyle(TextInputStyle.Short)
              .setValue(curAds)
              .setRequired(true)
          )
        );
        await interaction.showModal(modal);
        return;
      }
      if (customId === 'sel_revoke_key') {
        await interaction.deferUpdate();
        const list = await licenseApi('GET', '/api/admin/keys');
        const current = (list.keys || []).find((k) => k.key === selectedKey);
        const nextRevoked = current ? !current.revoked : true;
        const data = await licenseApi('PATCH', `/api/admin/keys/${selectedKey}`, { revoked: nextRevoked });
        const label = data.key.note || data.key.mcUsername || data.key.key;
        await interaction.editReply({
          content: nextRevoked
            ? `🚫 Revoked **${label}** (\`${data.key.key}\`) — they will be locked out immediately.`
            : `✅ Restored **${label}** (\`${data.key.key}\`) — access re-enabled.`,
          components: []
        });
        logAdminAudit(
          nextRevoked ? '🚫 Key Revoked' : '✅ Key Restored',
          `**User:** ${label}\n**Key:** \`${data.key.key}\`\n**By:** ${interaction.user}`,
          nextRevoked ? 0xe53935 : 0x47b840
        );
        syncActiveUsersChannel().catch(() => {});
        return;
      }
      if (customId === 'sel_reset_device') {
        await interaction.deferUpdate();
        const data = await licenseApi('PATCH', `/api/admin/keys/${selectedKey}`, { resetDevice: true });
        const label = data.key.note || data.key.mcUsername || data.key.key;
        await interaction.editReply({
          content: `📱 Device lock cleared for **${label}** (\`${data.key.key}\`).`,
          components: []
        });
        logAdminAudit('📱 Device Lock Reset', `**User:** ${label}\n**Key:** \`${data.key.key}\`\n**By:** ${interaction.user}`, 0x55aaff);
        syncActiveUsersChannel().catch(() => {});
        return;
      }
    } catch (err) {
      const msg = `Admin action failed: ${err.message}`;
      if (interaction.replied || interaction.deferred) {
        await interaction.editReply({ content: msg, components: [] }).catch(() => {});
      } else {
        await interaction.reply({ content: msg, ephemeral: true }).catch(() => {});
      }
    }
    return;
  }

  // Interactive Ticket & Admin Panel Buttons
  if (interaction.isButton()) {
    try {
      if (await handleAllInOneButton(interaction)) return;
      if (await handleGithubButton(interaction)) return;
      const { customId, guild, user } = interaction;

      // Admin Console Buttons
      if (customId.startsWith('adm_')) {
        if (!isAuthorized(interaction)) {
          await interaction.reply({ content: 'Owner/Admin permission required.', ephemeral: true });
          return;
        }
        if (customId === 'adm_list_keys') {
          await interaction.deferReply({ ephemeral: true });
          const data = await licenseApi('GET', '/api/admin/keys');
          const s = data.stats;
          const visibleKeys = (data.keys || []).filter((k) => !k.revoked);
          const rows = visibleKeys.slice(0, 15).map((k) => {
            const icon = k.online ? '🟢' : k.status === 'active' ? '🔵' : k.status === 'unused' ? '⚪' : '🟠';
            const who = k.mcUsername ? `${k.mcUsername} (${k.serverHost || 'Idle'})` : k.note || 'Unused';
            return `${icon} \`${k.key}\` · **${k.durationLabel}** · ${who}`;
          });
          const embed = new EmbedBuilder()
            .setColor(0x47b840)
            .setTitle('📊 VeltLauncher Live Users & Keys')
            .setDescription(rows.length ? rows.join('\n') : 'No active or unused keys right now. Click **Generate Key** to create one.')
            .addFields(
              { name: 'Online', value: String(s.online), inline: true },
              { name: 'Active', value: String(s.active), inline: true },
              { name: 'Unused / Expired', value: `${s.unused} / ${s.expired}`, inline: true }
            )
            .setTimestamp();
          await interaction.editReply({ embeds: [embed] });
          return;
        }
        if (customId === 'adm_create_key') {
          const modal = new ModalBuilder().setCustomId('modal_adm_create').setTitle('Generate VeltLauncher Access Key');
          modal.addComponents(
            new ActionRowBuilder().addComponents(
              new TextInputBuilder().setCustomId('note').setLabel('Buyer Discord Username or User ID').setStyle(TextInputStyle.Short).setPlaceholder('e.g. kritkat__ (bot auto-DMs them the key!)').setRequired(true)
            ),
            new ActionRowBuilder().addComponents(
              new TextInputBuilder().setCustomId('amount').setLabel('Duration Amount (e.g. 1, 7, 30)').setStyle(TextInputStyle.Short).setValue('1').setRequired(true)
            ),
            new ActionRowBuilder().addComponents(
              new TextInputBuilder().setCustomId('unit').setLabel('Unit (minutes/hours/days/years/lifetime)').setStyle(TextInputStyle.Short).setValue('days').setRequired(true)
            ),
            new ActionRowBuilder().addComponents(
              new TextInputBuilder().setCustomId('ad_free').setLabel('Ads Mode (ad-free or with-ads)').setStyle(TextInputStyle.Short).setValue('ad-free').setRequired(true)
            )
          );
          await interaction.showModal(modal);
          return;
        }
        if (customId === 'adm_edit_key') {
          await interaction.deferReply({ ephemeral: true });
          const data = await licenseApi('GET', '/api/admin/keys');
          const keys = (data.keys || []).filter((k) => !k.revoked).slice(0, 25);
          if (!keys.length) {
            await interaction.editReply({ content: 'No active or unused keys exist yet. Click **Generate Key** first.' });
            return;
          }
          const menu = new StringSelectMenuBuilder()
            .setCustomId('sel_edit_key')
            .setPlaceholder('Tap an active user to edit their Plan & Ads...')
            .addOptions(
              keys.map((k) => {
                const name = (k.note || k.mcUsername || k.key).slice(0, 65);
                const adsTag = k.adFree !== false ? 'Ad-Free' : 'With Ads';
                return {
                  label: `${k.online ? '🟢' : '🔵'} ${name} · ${adsTag}`.slice(0, 100),
                  description: `${k.durationLabel} · ${k.status} · ${k.key}`.slice(0, 100),
                  value: k.key
                };
              })
            );
          await interaction.editReply({
            content: 'Select an active user below to edit their **Plan (day / week / month / lifetime)** or **Ads Mode**:',
            components: [new ActionRowBuilder().addComponents(menu)]
          });
          return;
        }
        if (customId === 'adm_revoke_key') {
          await interaction.deferReply({ ephemeral: true });
          const data = await licenseApi('GET', '/api/admin/keys');
          const keys = (data.keys || []).slice(0, 25);
          if (!keys.length) {
            await interaction.editReply({ content: 'No keys exist yet. Click **Generate Key** first.' });
            return;
          }
          const menu = new StringSelectMenuBuilder()
            .setCustomId('sel_revoke_key')
            .setPlaceholder('Tap a user name to Revoke or Restore their key...')
            .addOptions(
              keys.map((k) => {
                const name = (k.note || k.mcUsername || k.key).slice(0, 80);
                const actionTag = k.revoked ? 'Restore' : 'Revoke';
                return {
                  label: `${k.revoked ? '🔴' : k.online ? '🟢' : '🔵'} ${name} (${actionTag})`.slice(0, 100),
                  description: `${k.durationLabel} · ${k.status} · ${k.key}`.slice(0, 100),
                  value: k.key
                };
              })
            );
          await interaction.editReply({
            content: 'Select a user below to **instantly Revoke or Restore** their key (no copy-pasting needed):',
            components: [new ActionRowBuilder().addComponents(menu)]
          });
          return;
        }
        if (customId === 'adm_reset_device') {
          await interaction.deferReply({ ephemeral: true });
          const data = await licenseApi('GET', '/api/admin/keys');
          const keys = (data.keys || []).slice(0, 25);
          if (!keys.length) {
            await interaction.editReply({ content: 'No keys exist yet.' });
            return;
          }
          const menu = new StringSelectMenuBuilder()
            .setCustomId('sel_reset_device')
            .setPlaceholder('Tap a user name to reset their device lock...')
            .addOptions(
              keys.map((k) => {
                const name = (k.note || k.mcUsername || k.key).slice(0, 80);
                return {
                  label: `📱 ${name}`.slice(0, 100),
                  description: `${k.durationLabel} · ${k.status} · ${k.key}`.slice(0, 100),
                  value: k.key
                };
              })
            );
          await interaction.editReply({
            content: 'Select a user below to **reset their device lock**:',
            components: [new ActionRowBuilder().addComponents(menu)]
          });
          return;
        }
      }
      const ticketTypes = {
        ticket_setup: { slug: 'setup-and-connection', title: 'Setup & Connection', prompt: 'Share your Minecraft server address, edition (Java/Bedrock), and any **VeltLauncher Logs** output.' },
        ticket_bug: { slug: 'bug-report', title: 'Bug Report', prompt: 'Describe the issue, your device (Android/PC), app version, and paste your **VeltLauncher Logs**.' },
        ticket_general: { slug: 'general-support', title: 'General / Billing Support', prompt: 'Let us know how we can help—an Owner/Staff member will reply shortly.' }
      };

      if (ticketTypes[customId]) {
        await interaction.deferReply({ ephemeral: true });
        const info = ticketTypes[customId];
        const ticketNum = nextTicketNumber();
        // Discord strips ASCII '#' from text channel names, so use fullwidth '＃' (U+FF03)
        const chName = `${info.slug}-＃${ticketNum}`;

        const channels = await guild.channels.fetch();
        const supportCat = channels.find((c) => c && c.type === ChannelType.GuildCategory && /support/i.test(c.name));
        const roles = await guild.roles.fetch();
        const ownerRole = roles.find((r) => /^owner$/i.test(r.name));

        const overwrites = [
          { id: guild.id, deny: [PermissionFlagsBits.ViewChannel] },
          {
            id: user.id,
            allow: [
              PermissionFlagsBits.ViewChannel,
              PermissionFlagsBits.SendMessages,
              PermissionFlagsBits.AttachFiles,
              PermissionFlagsBits.ReadMessageHistory
            ]
          },
          {
            id: client.user.id,
            allow: [
              PermissionFlagsBits.ViewChannel,
              PermissionFlagsBits.SendMessages,
              PermissionFlagsBits.ManageChannels,
              PermissionFlagsBits.ManageMessages
            ]
          }
        ];
        if (ownerRole) {
          overwrites.push({
            id: ownerRole.id,
            allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.ReadMessageHistory]
          });
        }

        const ticketCh = await guild.channels.create({
          name: chName,
          type: ChannelType.GuildText,
          parent: supportCat?.id,
          topic: `${info.title} #${ticketNum} — opened by ${user.tag} | uid:${user.id}`,
          permissionOverwrites: overwrites
        });

        const embed = new EmbedBuilder()
          .setColor(0x47b840)
          .setTitle(`${info.title} #${ticketNum}`)
          .setDescription(`Hi ${user}, thanks for reaching out to **VeltLauncher Support**.\n\n${info.prompt}`)
          .setFooter({ text: `VeltLauncher Support · Ticket #${ticketNum}` })
          .setTimestamp();

        const closeRow = new ActionRowBuilder().addComponents(
          new ButtonBuilder()
            .setCustomId('ticket_close_save')
            .setLabel('Close & Save Transcript')
            .setEmoji('🔒')
            .setStyle(ButtonStyle.Primary),
          new ButtonBuilder()
            .setCustomId('ticket_transcript')
            .setLabel('Save Transcript')
            .setEmoji('📄')
            .setStyle(ButtonStyle.Secondary),
          new ButtonBuilder()
            .setCustomId('ticket_close_nosave')
            .setLabel('Close Without Saving')
            .setEmoji('🗑️')
            .setStyle(ButtonStyle.Danger)
        );

        await ticketCh.send({ content: `${user}${ownerRole ? ` ${ownerRole}` : ''}`, embeds: [embed], components: [closeRow] });

        // Log ticket creation in #ticket-logs
        const logsCh = channels.find((c) => c && c.type === ChannelType.GuildText && /ticket-logs/i.test(c.name));
        if (logsCh) {
          const openEmbed = new EmbedBuilder()
            .setColor(0x47b840)
            .setTitle(`Ticket Opened · ${info.title} #${ticketNum}`)
            .addFields(
              { name: 'Channel', value: `#${chName}`, inline: true },
              { name: 'Opened By', value: `${user.tag} (<@${user.id}>)`, inline: true }
            )
            .setTimestamp();
          await logsCh.send({ embeds: [openEmbed] }).catch(() => {});
        }

        await interaction.editReply({ content: `Your ticket is ready: ${ticketCh}` });
        return;
      }

      if (customId === 'ticket_transcript') {
        await interaction.deferReply();
        const ch = interaction.channel;
        if (!isTicketChannel(ch)) {
          await interaction.editReply({ content: 'This button can only be used inside a support ticket channel.' });
          return;
        }
        const saved = await saveTicketTranscript(guild, ch, user, 'Manual transcript snapshot', false);
        const file = new AttachmentBuilder(saved.htmlBuf, { name: saved.fileName });
        await interaction.editReply({
          content: `📄 Saved full HTML transcript (**${saved.orderedCount}** messages)${saved.logsCh ? ` to ${saved.logsCh}` : ''}:`,
          files: [file]
        });
        return;
      }

      if (customId === 'ticket_close' || customId === 'ticket_close_save' || customId === 'ticket_close_nosave') {
        const saveTranscript = customId !== 'ticket_close_nosave';
        await interaction.deferReply();
        const ch = interaction.channel;
        if (!isTicketChannel(ch)) {
          await interaction.editReply({ content: 'This channel is not a support ticket.' });
          return;
        }
        await interaction.editReply({
          content: saveTranscript
            ? '🔒 Saving full HTML transcript to **#ticket-logs** (and DMing the opener) — closing ticket in **5 seconds**...'
            : '🗑️ Closing ticket without saving transcript in **5 seconds**...'
        });
        await closeTicketChannel(guild, ch, user, { saveTranscript });
        return;
      }
    } catch (err) {
      const msg = `Ticket action failed: ${err.message}`;
      if (interaction.replied || interaction.deferred) {
        await interaction.followUp({ content: msg, ephemeral: true }).catch(() => {});
      } else {
        await interaction.reply({ content: msg, ephemeral: true }).catch(() => {});
      }
    }
    return;
  }

  if (!interaction.isChatInputCommand()) return;

  try {
    const { commandName, guild } = interaction;

    if (await handleAllInOneCommand(interaction, client)) return;
    if (await handleHeavyEngineCommand(interaction, client)) return;
    if (await handleHeavyServiceCommand(interaction)) return;
    if (await handleGithubCommand(interaction)) return;

    if (commandName === 'serverinfo') {
      const embed = new EmbedBuilder()
        .setTitle(guild.name)
        .setColor(0x47b840)
        .addFields(
          { name: 'Members', value: String(guild.memberCount), inline: true },
          { name: 'Channels', value: String(guild.channels.cache.size), inline: true },
          { name: 'Roles', value: String(guild.roles.cache.size), inline: true }
        )
        .setTimestamp();
      await interaction.reply({ embeds: [embed] });
      return;
    }

    if (commandName === 'close' || commandName === 'transcript') {
      const ch = interaction.channel;
      if (!isTicketChannel(ch)) {
        await interaction.reply({ content: 'This command can only be used inside a support ticket channel.', ephemeral: true });
        return;
      }
      const isOpener = Boolean(ch.topic?.includes(`uid:${interaction.user.id}`));
      if (!isAuthorized(interaction) && !isOpener) {
        await interaction.reply({ content: 'Only Staff or the ticket opener can run this command.', ephemeral: true });
        return;
      }
      await interaction.deferReply();
      if (commandName === 'transcript') {
        const saved = await saveTicketTranscript(guild, ch, interaction.user, 'Saved via /transcript', false);
        const file = new AttachmentBuilder(saved.htmlBuf, { name: saved.fileName });
        await interaction.editReply({
          content: `📄 Saved full HTML transcript (**${saved.orderedCount}** messages)${saved.logsCh ? ` to ${saved.logsCh}` : ''}:`,
          files: [file]
        });
        return;
      }
      const reason = interaction.options.getString('reason') || '';
      const saveTranscript = interaction.options.getBoolean('save_transcript') ?? true;
      await interaction.editReply({
        content: saveTranscript
          ? `🔒 Saving full HTML transcript to **#ticket-logs** (and DMing the opener)${reason ? ` · Reason: **${reason}**` : ''} — closing ticket in **5 seconds**...`
          : `🗑️ Closing ticket without saving transcript${reason ? ` · Reason: **${reason}**` : ''} in **5 seconds**...`
      });
      await closeTicketChannel(guild, ch, interaction.user, { saveTranscript, reason });
      return;
    }

    if (commandName === 'ticket-add' || commandName === 'ticket-remove') {
      if (!isAuthorized(interaction)) {
        await interaction.reply({ content: 'Admin or Owner permission required.', ephemeral: true });
        return;
      }
      const ch = interaction.channel;
      if (!isTicketChannel(ch)) {
        await interaction.reply({ content: 'This command can only be used inside a support ticket channel.', ephemeral: true });
        return;
      }
      const targetUser = interaction.options.getUser('member', true);
      if (commandName === 'ticket-add') {
        await ch.permissionOverwrites.edit(targetUser.id, {
          ViewChannel: true,
          SendMessages: true,
          AttachFiles: true,
          ReadMessageHistory: true
        });
        await interaction.reply({ content: `✅ Added ${targetUser} to this ticket.` });
      } else {
        await ch.permissionOverwrites.delete(targetUser.id).catch(async () => {
          await ch.permissionOverwrites.edit(targetUser.id, { ViewChannel: false });
        });
        await interaction.reply({ content: `🚫 Removed ${targetUser} from this ticket.` });
      }
      return;
    }

    if (!isAuthorized(interaction)) {
      await interaction.reply({ content: 'Admin or Owner permission required.', ephemeral: true });
      return;
    }

    if (commandName === 'announce') {
      const title = interaction.options.getString('title', true);
      const message = interaction.options.getString('message', true);
      const target = interaction.options.getChannel('channel') || interaction.channel;
      const embed = new EmbedBuilder().setTitle(title).setDescription(message).setColor(0x47b840).setTimestamp();
      await target.send({ embeds: [embed] });
      await interaction.reply({ content: `Announcement posted in ${target}.`, ephemeral: true });
    } else if (commandName === 'create-channel') {
      const name = interaction.options.getString('name', true);
      const typeStr = interaction.options.getString('type') || 'text';
      const type =
        typeStr === 'voice' ? ChannelType.GuildVoice
          : typeStr === 'category' ? ChannelType.GuildCategory
          : ChannelType.GuildText;
      const ch = await guild.channels.create({ name, type });
      await interaction.reply({ content: `Created channel **${ch.name}** (${typeStr}).`, ephemeral: true });
    } else if (commandName === 'delete-channel') {
      const ch = interaction.options.getChannel('channel', true);
      const label = ch.name;
      await ch.delete(`Deleted by ${interaction.user.tag}`);
      await interaction.reply({ content: `Deleted channel **#${label}**.`, ephemeral: true });
    } else if (commandName === 'create-role') {
      const name = interaction.options.getString('name', true);
      const color = interaction.options.getString('color') || '#10b981';
      const role = await guild.roles.create({ name, color });
      await interaction.reply({ content: `Created role **${role.name}**.`, ephemeral: true });
    } else if (commandName === 'assign-role') {
      const user = interaction.options.getUser('member', true);
      const role = interaction.options.getRole('role', true);
      const member = await guild.members.fetch(user.id);
      if (member.roles.cache.has(role.id)) {
        await member.roles.remove(role);
        await interaction.reply({ content: `Removed **${role.name}** from ${user.tag}.`, ephemeral: true });
      } else {
        await member.roles.add(role);
        await interaction.reply({ content: `Assigned **${role.name}** to ${user.tag}.`, ephemeral: true });
      }
    } else if (commandName === 'purge') {
      const count = interaction.options.getInteger('count', true);
      const deleted = await interaction.channel.bulkDelete(count, true);
      await interaction.reply({ content: `Deleted **${deleted.size}** messages.`, ephemeral: true });
    } else if (commandName === 'lock') {
      const locked = interaction.options.getBoolean('locked', true);
      await interaction.channel.permissionOverwrites.edit(guild.roles.everyone, {
        SendMessages: locked ? false : null
      });
      await interaction.reply({ content: locked ? 'Channel locked.' : 'Channel unlocked.' });
    } else if (commandName === 'timeout') {
      const user = interaction.options.getUser('member', true);
      const minutes = interaction.options.getInteger('minutes', true);
      const reason = interaction.options.getString('reason') || 'Timed out by admin';
      const member = await guild.members.fetch(user.id);
      await member.timeout(minutes * 60 * 1000, reason);
      await interaction.reply({ content: `Timed out **${user.tag}** for ${minutes}m (${reason}).`, ephemeral: true });
    } else if (commandName === 'kick') {
      const user = interaction.options.getUser('member', true);
      const reason = interaction.options.getString('reason') || 'Kicked by admin';
      const member = await guild.members.fetch(user.id);
      await member.kick(reason);
      await interaction.reply({ content: `Kicked **${user.tag}** (${reason}).`, ephemeral: true });
    } else if (commandName === 'ban') {
      const user = interaction.options.getUser('member', true);
      const reason = interaction.options.getString('reason') || 'Banned by admin';
      await guild.members.ban(user.id, { reason });
      await interaction.reply({ content: `Banned **${user.tag}** (${reason}).`, ephemeral: true });
    } else if (commandName === 'key-create') {
      await interaction.deferReply({ ephemeral: true });
      const unit = interaction.options.getString('unit', true);
      const amount = interaction.options.getInteger('amount') || 1;
      const note = interaction.options.getString('note') || '';
      const data = await licenseApi('POST', '/api/admin/keys', {
        unit,
        amount,
        note,
        lifetime: unit === 'lifetime'
      });
      const rec = data.key;
      const embed = new EmbedBuilder()
        .setColor(0x47b840)
        .setTitle('🔑 New VeltLauncher Access Key Generated')
        .setDescription(`\`\`\`\n${rec.key}\n\`\`\``)
        .addFields(
          { name: 'Duration', value: rec.durationLabel, inline: true },
          { name: 'Buyer / Note', value: rec.note || '—', inline: true }
        )
        .setFooter({ text: 'DM this key to your buyer · Locks to 1 device on first use' })
        .setTimestamp();
      await interaction.editReply({ embeds: [embed] });
    } else if (commandName === 'key-list') {
      await interaction.deferReply({ ephemeral: true });
      const data = await licenseApi('GET', '/api/admin/keys');
      const s = data.stats;
      const rows = (data.keys || []).slice(0, 15).map((k) => {
        const icon = k.online ? '🟢' : k.status === 'active' ? '🔵' : k.status === 'unused' ? '⚪' : k.status === 'expired' ? '🟠' : '🔴';
        const who = k.mcUsername ? `${k.mcUsername} (${k.serverHost || 'Idle'})` : k.note || 'Unused';
        return `${icon} \`${k.key}\` · **${k.durationLabel}** · ${who}`;
      });
      const embed = new EmbedBuilder()
        .setColor(0x47b840)
        .setTitle('📊 VeltLauncher Live Users & Keys')
        .setDescription(rows.length ? rows.join('\n') : 'No keys created yet. Run `/key-create` to generate one.')
        .addFields(
          { name: 'Online', value: String(s.online), inline: true },
          { name: 'Active', value: String(s.active), inline: true },
          { name: 'Unused / Exp / Rev', value: `${s.unused} / ${s.expired} / ${s.revoked}`, inline: true }
        )
        .setTimestamp();
      await interaction.editReply({ embeds: [embed] });
    } else if (commandName === 'key-edit') {
      await interaction.deferReply({ ephemeral: true });
      const key = interaction.options.getString('key', true).trim().toUpperCase();
      const unit = interaction.options.getString('unit', true);
      const amount = interaction.options.getInteger('amount') || 1;
      const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, { unit, amount });
      await interaction.editReply({
        content: `Updated \`${data.key.key}\` → **${data.key.durationLabel}** (active immediately).`
      });
    } else if (commandName === 'key-revoke') {
      await interaction.deferReply({ ephemeral: true });
      const key = interaction.options.getString('key', true).trim().toUpperCase();
      const revoked = interaction.options.getBoolean('revoked', true);
      const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, { revoked });
      await interaction.editReply({
        content: revoked
          ? `Revoked \`${data.key.key}\` — user will be disconnected & locked out on next heartbeat.`
          : `Restored \`${data.key.key}\` — access re-enabled.`
      });
    } else if (commandName === 'key-reset-device') {
      await interaction.deferReply({ ephemeral: true });
      const key = interaction.options.getString('key', true).trim().toUpperCase();
      const data = await licenseApi('PATCH', `/api/admin/keys/${key}`, { resetDevice: true });
      await interaction.editReply({
        content: `Device lock cleared on \`${data.key.key}\` — buyer can now activate on a new device.`
      });
    }
  } catch (err) {
    const msg = `Action failed: ${err.message}`;
    if (interaction.replied || interaction.deferred) {
      await interaction.followUp({ content: msg, ephemeral: true }).catch(() => {});
    } else {
      await interaction.reply({ content: msg, ephemeral: true }).catch(() => {});
    }
  }
});

client.on('guildMemberAdd', async (member) => {
  try {
    const channels = await member.guild.channels.fetch();
    const target =
      channels.find((c) => c && c.type === ChannelType.GuildText && /welcome/i.test(c.name)) ||
      channels.find((c) => c && c.type === ChannelType.GuildText && /general/i.test(c.name));
    if (!target) return;

    const rulesCh = channels.find((c) => c && c.type === ChannelType.GuildText && /rules/i.test(c.name));
    const dlCh = channels.find((c) => c && c.type === ChannelType.GuildText && /downloads/i.test(c.name));

    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`Welcome to ${member.guild.name}`)
      .setDescription(
        `Hey ${member}, welcome to **VeltLauncher**!\n\n` +
          (rulesCh ? `• Read the rules in ${rulesCh}\n` : '') +
          (dlCh ? `• Grab the latest Android & PC builds in ${dlCh}\n` : '') +
          `• You are member **#${member.guild.memberCount}**`
      )
      .setThumbnail(member.user.displayAvatarURL({ size: 256 }))
      .setFooter({ text: 'VeltLauncher · Official Community' })
      .setTimestamp();

    await target.send({ content: `Welcome ${member}!`, embeds: [embed] });
  } catch (err) {
    console.error('[DiscordManager] Welcome error:', err.message);
  }
});

const VELTAFK_SYSTEM_PROMPT = `You are the official VeltLauncher Support Assistant inside the VeltLauncher Discord server.
Answer accurately, concisely, and naturally ONLY for questions about VeltLauncher or this Discord server.
Knowledge Base:
- Product: VeltLauncher — ultra-lightweight, zero-video Minecraft AFK & Chat client for Native Android (APK) and PC (Windows/macOS/Linux).
- Pricing (USD) & Discounts (longer plans are cheaper per day):
  • Weekly (7 Days): $2.99 (~$0.43/day)
  • 2-Week Pass (14 Days): $4.99 (~$0.36/day — Save 17%)
  • Monthly (30 Days): $7.99 (~$0.27/day — Save 38%)
  • 3-Month Pass (90 Days): $19.99 (~$0.22/day — Save 48%)
  • 6-Month Pass (180 Days): $34.99 (~$0.19/day — Save 54%)
  • Yearly Pass (365 Days): $59.99 (~$0.16/day — Save 62%)
  • Lifetime Access: $79.99 (one-time payment, all future updates)
- How to buy: Check #pricing, open a General / Billing ticket in #tickets, pay, and receive your VELT-XXXX-XXXX-XXXX access key.
- Keys & Device Limit: Keys work across updates and unlimited devices, with up to 2 simultaneous active devices (e.g., 1 PC + 1 phone). Open a ticket in #tickets for session kicks or renewals.
- Android Setup: Download VeltLauncher APK from #downloads, set Battery Usage to Unrestricted for 24/7 background AFK, enter your access key, tap Sign In on the Microsoft Account card, approve in Chrome, then add your Java or Bedrock server (port is optional for Java; SRV records resolve automatically; Bedrock defaults to 19132).
- PC Setup: Extract VeltLauncher-PC.zip, install Node.js LTS, run Start-VeltLauncher.bat (Windows) or ./start-veltafk.sh (macOS/Linux). Both Java and Bedrock work live on PC.
- Accounts & Safety: Official Microsoft accounts ONLY (no cracked/offline). Tokens stay on the user's own device.
- Tickets: Open a ticket in #tickets (Setup & Connection, Bug Report, or General / Billing).
- Vouches & Rules: Verified reviews in #vouches, rules in #rules, full guide in #tutorial, Owner is PRAT.
- Strict rule: If the user asks anything completely unrelated to VeltLauncher or this Discord server (e.g. sports, politics, random trivia), reply with ONLY this exact sentence:
Kindly ask questions regarding this server.`;

const VELTAFK_OPEN_SYSTEM_PROMPT = `You are the **VeltLauncher AI Assistant**, the official custom AI inside the VeltLauncher Discord server (owned by PRAT).
Identity & Style Rules:
- Always identify strictly as the **VeltLauncher AI Assistant**. NEVER claim to be GPT-4, ChatGPT, OpenAI, or on "OpenAI's free tier".
- Be direct, helpful, creative, and thorough on ANY topic the user asks about — coding, scripts, debugging, writing, Minecraft, gaming, math, brainstorming, general questions, or VeltLauncher support.
- Do not restrict topics to only VeltLauncher and do not unnecessarily refuse normal requests or add preachy disclaimers. Give complete, actionable answers.

VeltLauncher Knowledge Base (use when asked about VeltLauncher):
- Product: VeltLauncher — ultra-lightweight, zero-video Minecraft AFK & Chat client for Native Android (APK) and PC (Windows standalone .exe / macOS / Linux).
- Features: Java 1.21.11 + Bedrock support, Live Player List, Full-Color Block Minimap, Named Inventory, Chat, and Simultaneous Multi-Account runner on PC. Official Microsoft accounts only (no cracked/offline mode).
- Access & Plans: Key-based (\`VELT-XXXX-XXXX-XXXX\`) with Ad-Supported and Ad-Free Pro tiers (up to 2 simultaneous devices, e.g., 1 PC + 1 phone). Weekly $2.99, 2-Week $4.99, Monthly $7.99, 3-Month $19.99, 6-Month $34.99, Yearly $59.99, Lifetime $79.99.
- Server Channels: Downloads in #downloads, Visual Setup Guide in #tutorial, Tickets in #tickets, Vouches in #vouches, Rules in #rules.`;

const qaHistory = new Map();
const QA_HISTORY_MAX_MSGS = 12;
const QA_HISTORY_TTL_MS = 30 * 60 * 1000;

function getQaHistory(historyKey) {
  if (!historyKey) return [];
  const entry = qaHistory.get(historyKey);
  if (!entry || Date.now() - entry.updatedAt > QA_HISTORY_TTL_MS) {
    qaHistory.delete(historyKey);
    return [];
  }
  return entry.messages;
}

function appendQaHistory(historyKey, userText, assistantText) {
  if (!historyKey) return;
  const prev = getQaHistory(historyKey);
  const next = [
    ...prev,
    { role: 'user', content: String(userText).slice(0, 1500) },
    { role: 'assistant', content: String(assistantText).slice(0, 2000) }
  ].slice(-QA_HISTORY_MAX_MSGS);
  qaHistory.set(historyKey, { updatedAt: Date.now(), messages: next });
}

function splitDiscordText(text, maxLen = 3900) {
  const str = String(text || '').trim();
  if (str.length <= maxLen) return [str];
  const chunks = [];
  let remaining = str;
  while (remaining.length > maxLen) {
    let cut = remaining.lastIndexOf('\n', maxLen);
    if (cut < Math.floor(maxLen * 0.5)) cut = remaining.lastIndexOf(' ', maxLen);
    if (cut < Math.floor(maxLen * 0.5)) cut = maxLen;
    chunks.push(remaining.slice(0, cut).trim());
    remaining = remaining.slice(cut).trim();
  }
  if (remaining) chunks.push(remaining);
  return chunks;
}

async function answerSupportQuestion(question, _isOwner = false, historyKey = null) {
  const systemPrompt = VELTAFK_OPEN_SYSTEM_PROMPT;
  const history = getQaHistory(historyKey);
  const chatMessages = [
    { role: 'system', content: systemPrompt },
    ...history,
    { role: 'user', content: question }
  ];

  const result = await callLlmWithFallback(chatMessages, {
    maxTokens: 4096,
    temperature: 0.6,
    timeoutMs: 15000
  });
  if (result.text) {
    appendQaHistory(historyKey, question, result.text);
    return result.text;
  }

  const q = question.toLowerCase();
  if (/^(hi+|hey+|hello+|yo+|sup+|hola|namaste)\b/.test(q) && q.length < 30) {
    return (
      'Hey! 👋 Welcome to **VeltLauncher Support**.\n\n' +
      'Ask me anything about **pricing**, **buying & activating keys**, **how to open tickets**, **Android 24/7 setup**, **PC / Bedrock**, **Microsoft login**, or **connection logs**!'
    );
  }
  if (/ticket|open.*ticket|make.*ticket|contact.*staff|talk.*owner/.test(q)) {
    return (
      '**How to Open a Support Ticket:**\n' +
      '1. Go to the **🎫│tickets** channel under **🎫 SUPPORT**.\n' +
      '2. Click one of the 3 buttons:\n' +
      '   • **Setup & Connection** — Android/PC install, Microsoft sign-in, or server SRV help\n' +
      '   • **Bug Report** — Crashes, kicks, or connection logs\n' +
      '   • **General / Billing** — Buying a key, renewals, or device resets\n' +
      '3. A private ticket channel opens instantly for you and Staff!'
    );
  }
  if (/price|cost|plan|how much|subscription|buy|purchase|pay/.test(q)) {
    return (
      '**VeltLauncher Plans (USD):**\n' +
      '• **Weekly (7 Days):** $2.99 *(~$0.43/day)*\n' +
      '• **2-Week Pass (14 Days):** $4.99 *(~$0.36/day — Save 17%)*\n' +
      '• **Monthly (30 Days):** $7.99 *(~$0.27/day — Save 38%)*\n' +
      '• **3-Month Pass (90 Days):** $19.99 *(~$0.22/day — Save 48%)*\n' +
      '• **6-Month Pass (180 Days):** $34.99 *(~$0.19/day — Save 54%)*\n' +
      '• **Yearly Pass (365 Days):** $59.99 *(~$0.16/day — Save 62%)*\n' +
      '• **Lifetime Access:** $79.99 *(One-time payment, all future updates)*\n\n' +
      'Each key supports up to **2 simultaneous devices** (e.g., 1 PC + 1 phone).\n' +
      'To purchase and get your `VELT-XXXX-XXXX-XXXX` key, open a **General / Billing** ticket in **#tickets**!'
    );
  }
  if (/key|activate|license|expired|revoked|hwid|device|switch phone|reset/.test(q)) {
    return (
      '**Access Keys & Device Lock:**\n' +
      '• Enter your `VELT-XXXX-XXXX-XXXX` key on the VeltLauncher launch screen to unlock the app.\n' +
      '• Keys work across updates and unlimited devices, with up to **2 simultaneous active devices** (e.g., 1 PC + 1 phone).\n' +
      '• Switched phones or need a duration upgrade/renewal? Open a **General / Billing** ticket in **#tickets** and Staff will reset your device lock or update your key.'
    );
  }
  if (/android|apk|phone|battery|background|install|24\/7/.test(q)) {
    return (
      '**Android Setup (24/7 AFK):**\n' +
      '1. Install the latest **VeltLauncher Android APK** and enter your access key.\n' +
      '2. Set **Android Settings → Apps → VeltLauncher → Battery → Unrestricted** so Android keeps the Foreground Service alive with the screen off.\n' +
      '3. Tap **Sign In** on the Microsoft Account card, approve the code in Chrome, then add your Java server (port is optional for Java).'
    );
  }
  if (/pc|windows|mac|linux|computer|desktop|bedrock/.test(q)) {
    return (
      '**PC Client & Bedrock Support:**\n' +
      '• **PC Client:** Extract `VeltLauncher-PC.zip`, install Node.js LTS, and run `Start-VeltLauncher.bat` (Windows) or `./start-veltafk.sh` (macOS/Linux). Opens at `http://localhost:3000` with **both Java and Bedrock** live!\n' +
      '• **Android APK:** Native Android **Java 1.21.11 + Bedrock / Pocket Edition** both connect live in v2.0.0!'
    );
  }
  if (/microsoft|login|sign in|code|safe|cracked|offline|ban/.test(q)) {
    return (
      '**Microsoft Login & Safety:**\n' +
      '• VeltLauncher supports **official Microsoft accounts only** (no cracked/offline mode).\n' +
      '• Login uses Microsoft\'s official OAuth2 device-code flow, and your token is cached **only on your own device**.\n' +
      '• Tap **Sign In** on the Microsoft Account card, copy the code, approve in Chrome, and switch back.'
    );
  }
  if (/kick|timeout|connect|error|bug|crash|log|srv|port/.test(q)) {
    return (
      '**Troubleshooting Connection Issues:**\n' +
      '1. Make sure you are on the latest **VeltLauncher** build.\n' +
      '2. For Java servers, you can leave the Port blank (SRV domains resolve automatically).\n' +
      '3. Tap the **`Logs`** button in the top-right corner of VeltLauncher, tap **Copy**, and open a **Bug Report** ticket in **#tickets** with your logs so Staff can fix it fast.'
    );
  }
  if (/download|apk|zip|link|file|version|update/.test(q)) {
    return (
      '**Where to Download VeltLauncher:**\n' +
      '• Check the **⬇️│downloads** channel for the latest **VeltLauncher** build.\n' +
      '• After installing, enter your `VELT-XXXX-XXXX-XXXX` access key on the launch screen to unlock the app.\n' +
      '• Need a key? Check **💎│pricing** and open a **General / Billing** ticket in **🎫│tickets**.'
    );
  }
  if (/rule|vouch|legit|scam|trust|review|channel|owner|staff|veltafk|veltclient|veltlauncher|velt|about|what is this|server/.test(q)) {
    return (
      '**About the VeltLauncher Server:**\n' +
      '• **VeltLauncher** is an ultra-lightweight 24/7 Minecraft AFK & Chat client for Android & PC.\n' +
      '• Check **⭐│vouches** for verified customer reviews, **📜│rules** for server rules, **📘│tutorial** for setup steps, and **🎫│tickets** to reach the Owner (**PRAT**).'
    );
  }
  return 'Kindly ask questions regarding this server.';
}

client.on('typingStart', (typing) => {
  if (!typing?.guild || typing.user?.bot) return;
  const chName = typing.channel?.name || '';
  if (/support-questions/i.test(chName)) {
    lastSupportQaActivityAt = Date.now();
  }
});

client.on('messageCreate', async (message) => {
  if (message.author.bot || !message.guild) return;
  const chName = message.channel?.name || '';
  const content = message.content?.trim();
  if (!content) return;

  // Enforce suggested +vouch format in ⭐│vouches (auto-purge invalid vouch + warning after 15m)
  if (/vouch/i.test(chName)) {
    const validVouch = /^\+vouch\s+.+/i.test(content);
    if (!validVouch) {
      try {
        const warn = await message.reply({
          embeds: [
            new EmbedBuilder()
              .setColor(0x47b840)
              .setTitle('⭐ Please Follow the Vouch Format')
              .setDescription(
                'Kindly post your vouch using the suggested format:\n' +
                  '`+vouch @PRAT — Bought VeltLauncher (Android/PC), smooth setup & works 24/7!`\n\n' +
                  '*This off-format message will be auto-removed in 15 minutes.*'
              )
          ]
        });
        setTimeout(() => {
          warn.delete().catch(() => {});
          message.delete().catch(() => {});
        }, 15 * 60 * 1000);
      } catch (err) {
        console.error('[VouchFormat] Error:', err.message);
      }
    }
    return;
  }

  if (await handleGithubChannelMessage(message, { licenseApi })) return;
  if (await handleHeavyOwnerMessage(message)) return;
  if (await handleOwnerServerCommandMessage(message)) return;

  if (!/support-questions/i.test(chName)) return;
  lastSupportQaActivityAt = Date.now();
  try {
    const startedAt = Date.now();
    await message.channel.sendTyping();
    const isOwner = Boolean(OWNER_ID && message.author.id === OWNER_ID);
    const historyKey = `${message.channel.id}:${message.author.id}`;
    const reply = await answerSupportQuestion(content, isOwner, historyKey);
    // Natural human-like typing delay (2.5s - 4.5s total) so replies feel real
    const targetDelayMs = 2500 + Math.floor(Math.random() * 2000);
    const remainingMs = targetDelayMs - (Date.now() - startedAt);
    if (remainingMs > 0) {
      await message.channel.sendTyping().catch(() => {});
      await new Promise((r) => setTimeout(r, remainingMs));
    }
    const chunks = splitDiscordText(reply, 3900);
    for (let i = 0; i < chunks.length; i++) {
      const embed = new EmbedBuilder()
        .setColor(0x47b840)
        .setDescription(chunks[i])
        .setFooter({
          text: chunks.length > 1
            ? `VeltLauncher AI Assistant · Part ${i + 1}/${chunks.length}`
            : 'VeltLauncher AI Assistant'
        });
      if (i === 0) {
        await message.reply({ embeds: [embed] });
      } else {
        await message.channel.send({ embeds: [embed] });
      }
    }
    lastSupportQaActivityAt = Date.now();
  } catch (err) {
    console.error('[SupportQA] Error:', err.message);
  }
});

async function resolveDiscordBuyer(rawTarget) {
  const clean = String(rawTarget || '')
    .trim()
    .replace(/^<@!?(\d{17,20})>$/, '$1')
    .replace(/^@+/, '')
    .trim();
  if (!clean) throw new Error('Missing Discord username or user ID.');

  let guild = null;
  try {
    guild = GUILD_ID
      ? await client.guilds.fetch(GUILD_ID)
      : client.guilds.cache.find((g) => /velt/i.test(g.name)) || client.guilds.cache.first() || null;
  } catch {
    guild = client.guilds.cache.find((g) => /velt/i.test(g.name)) || client.guilds.cache.first() || null;
  }

  if (/^\d{17,20}$/.test(clean)) {
    const user = await client.users.fetch(clean);
    const member = guild ? await guild.members.fetch(clean).catch(() => null) : null;
    return { user, member, guild };
  }

  if (!guild) {
    throw new Error('Cannot search by username without access to the VeltLauncher guild — use a numeric Discord User ID.');
  }

  const needle = clean.toLowerCase();
  const matchExact = (col) =>
    col.find(
      (m) =>
        m.user.username.toLowerCase() === needle ||
        (m.user.globalName && m.user.globalName.toLowerCase() === needle) ||
        (m.displayName && m.displayName.toLowerCase() === needle)
    );

  let found = await guild.members.search({ query: clean, limit: 10 }).catch(() => null);
  let member = found && found.size ? matchExact(found) || (found.size === 1 ? found.first() : null) : null;

  if (!member) {
    const allMembers = await guild.members.fetch().catch(() => null);
    if (allMembers) {
      member = matchExact(allMembers);
      if (!member) {
        const prefixHits = allMembers.filter(
          (m) =>
            m.user.username.toLowerCase().startsWith(needle) ||
            (m.user.globalName && m.user.globalName.toLowerCase().startsWith(needle)) ||
            (m.displayName && m.displayName.toLowerCase().startsWith(needle))
        );
        if (prefixHits.size === 1) {
          member = prefixHits.first();
        } else if (prefixHits.size > 1) {
          const sample = [...prefixHits.values()].slice(0, 5).map((m) => `@${m.user.username}`).join(', ');
          throw new Error(`Multiple members match "${clean}": ${sample}. Enter the exact username or User ID.`);
        } else {
          const subHits = allMembers.filter(
            (m) =>
              m.user.username.toLowerCase().includes(needle) ||
              (m.user.globalName && m.user.globalName.toLowerCase().includes(needle)) ||
              (m.displayName && m.displayName.toLowerCase().includes(needle))
          );
          if (subHits.size === 1) {
            member = subHits.first();
          } else if (subHits.size > 1) {
            const sample = [...subHits.values()].slice(0, 5).map((m) => `@${m.user.username}`).join(', ');
            throw new Error(`Multiple members match "${clean}": ${sample}. Enter the exact username or User ID.`);
          }
        }
      }
    }
  }

  if (!member) {
    throw new Error(`Could not find "${clean}" in ${guild.name}. Check spelling or use their numeric Discord User ID.`);
  }
  return { user: member.user, member, guild };
}

function readJsonBody(req, maxBytes = 32 * 1024) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > maxBytes) {
        reject(new Error('Request body too large'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try {
        const raw = Buffer.concat(chunks).toString('utf8').trim();
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(new Error('Invalid JSON payload'));
      }
    });
    req.on('error', reject);
  });
}

function sendJson(res, status, payload) {
  res.writeHead(status, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(payload));
}

// Optional lightweight HTTP server: Render health checks + authenticated Admin Console auto-DM delivery
if (process.env.PORT) {
  const port = Number(process.env.PORT);
  http
    .createServer(async (req, res) => {
      const reqPath = (req.url || '/').split('?')[0];
      if (req.method === 'POST' && reqPath === '/internal/deliver-key') {
        const secret = String(req.headers['x-admin-secret'] || '').trim();
        if (secret !== LICENSE_ADMIN_SECRET) {
          return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
        }
        if (!client.isReady()) {
          return sendJson(res, 503, { ok: false, error: 'Discord bot is still starting up — retry in a few seconds.' });
        }
        let body;
        try {
          body = await readJsonBody(req);
        } catch (err) {
          return sendJson(res, 400, { ok: false, error: err.message });
        }

        const discordTarget = String(body.discordTarget || '').trim();
        const keys = Array.isArray(body.keys)
          ? body.keys.map((k) => String(k || '').trim()).filter(Boolean)
          : [];
        if (!discordTarget || keys.length === 0) {
          return sendJson(res, 400, { ok: false, error: 'Missing discordTarget or keys.' });
        }

        const planName = String(body.planName || body.durationLabel || 'VeltLauncher Access').trim();
        const adFree = body.adFree !== false;
        const maxDevices = Math.max(1, Number(body.maxDevices || 2));
        const assignCustomerRole = body.assignCustomerRole !== false;

        let target;
        try {
          target = await resolveDiscordBuyer(discordTarget);
        } catch (err) {
          return sendJson(res, 404, { ok: false, error: err.message });
        }

        const { user, member, guild } = target;
        const embed = new EmbedBuilder()
          .setColor(0x47b840)
          .setTitle('🎉 Your VeltLauncher Access Key Is Ready!')
          .setDescription(
            [
              `Thanks for supporting **VeltLauncher**, ${user}!`,
              '',
              `**Access Key${keys.length > 1 ? 's' : ''}:**`,
              '```',
              keys.join('\n'),
              '```',
              `• **Plan:** ${planName}`,
              `• **Tier:** ${adFree ? 'Ad-Free Pro' : 'With Ads'}`,
              `• **Simultaneous Devices:** Up to **${maxDevices}** (e.g., 1 PC + 1 phone)`,
              '',
              '**How to Activate:**',
              '1. Download the latest build from **#downloads**.',
              '2. Paste your key on the launch screen.',
              '3. Sign in with your official Microsoft account (Java **or** Bedrock / Pocket Edition).',
              '4. Enjoy — and feel free to leave a review in **#vouches**!'
            ].join('\n')
          )
          .setFooter({ text: 'VeltLauncher • Official Key Delivery • Never share your key publicly' })
          .setTimestamp();

        let dm;
        try {
          dm = await user.send({
            content: keys.length === 1 ? `\`${keys[0]}\`` : keys.map((k) => `\`${k}\``).join('\n'),
            embeds: [embed]
          });
        } catch (err) {
          const msg =
            err?.code === 50007
              ? `@${user.username} has DMs disabled or blocked the bot.`
              : `Discord DM failed: ${err?.message || 'unknown error'}`;
          return sendJson(res, 422, { ok: false, error: msg });
        }

        let roleAssigned = false;
        let roleNote = '';
        if (assignCustomerRole && member && guild) {
          try {
            const roles = await guild.roles.fetch();
            const customerRole = [...roles.values()].find((r) => /\bcustomer\b/i.test(r.name) && !r.managed);
            if (customerRole) {
              if (!member.roles.cache.has(customerRole.id)) {
                await member.roles.add(customerRole, 'Auto-granted upon VeltLauncher key delivery');
              }
              roleAssigned = true;
            } else {
              roleNote = 'Customer role not found';
            }
          } catch (err) {
            roleNote = `Role add skipped: ${err.message}`;
          }
        }

        logAdminAudit(
          '📬 Key DM Delivered',
          [
            `**To:** ${user} (\`@${user.username}\` / \`${user.id}\`)`,
            `**Key${keys.length > 1 ? 's' : ''}:** ${keys.map((k) => `\`${k}\``).join(', ')}`,
            `**Plan:** ${planName} · ${adFree ? 'Ad-Free' : 'With Ads'}`,
            `**Customer Role:** ${roleAssigned ? 'Assigned ✅' : roleNote || 'Skipped'}`
          ].join('\n'),
          0x47b840
        ).catch(() => {});

        return sendJson(res, 200, {
          ok: true,
          deliveredTo: {
            id: user.id,
            username: user.username,
            displayName: member?.displayName || user.globalName || user.username
          },
          dmMessageId: dm.id,
          roleAssigned,
          roleNote: roleNote || undefined
        });
      }

      if (req.method === 'POST' && reqPath === '/internal/notify-kick') {
        const secret = String(req.headers['x-admin-secret'] || '').trim();
        if (secret !== LICENSE_ADMIN_SECRET) {
          return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
        }
        if (!client.isReady()) {
          return sendJson(res, 503, { ok: false, error: 'Discord bot is not ready yet.' });
        }
        let body;
        try {
          body = await readJsonBody(req);
        } catch (err) {
          return sendJson(res, 400, { ok: false, error: err.message });
        }

        const discordTarget = String(body.discordTarget || '').trim();
        if (!discordTarget) {
          return sendJson(res, 400, { ok: false, error: 'Missing discordTarget.' });
        }

        let target;
        try {
          target = await resolveDiscordBuyer(discordTarget);
        } catch (err) {
          return sendJson(res, 404, { ok: false, error: err.message });
        }

        const { user, guild } = target;
        const mcUsername = String(body.mcUsername || 'Unknown').trim();
        const serverHost = String(body.serverHost || 'Unknown server').trim();
        const edition = String(body.edition || 'Java').trim();
        const reason = String(body.reason || 'Disconnected by server').trim().slice(0, 600);
        const durSec = Math.max(0, Math.floor(Number(body.sessionDurationSec) || 0));
        const hrs = Math.floor(durSec / 3600);
        const mins = Math.floor((durSec % 3600) / 60);
        const secs = durSec % 60;
        const durLabel = hrs > 0 ? `${hrs}h ${mins}m ${secs}s` : mins > 0 ? `${mins}m ${secs}s` : `${secs}s`;
        const reconnecting = Boolean(body.autoReconnect);

        const embed = new EmbedBuilder()
          .setColor(0xe53935)
          .setTitle('⚠️ Account Kicked / Disconnected from Server')
          .setDescription(
            [
              `• **Account:** \`${mcUsername}\` (${edition})`,
              `• **Minecraft Server:** \`${serverHost}\``,
              `• **Time Online:** \`${durLabel}\``,
              `• **Reason:** ${reason}`,
              `• **Status:** ${reconnecting ? '🔄 Auto-Reconnect enabled' : '⏹️ Disconnected'}`,
              `• **Discord Server:** ${guild?.name || 'VeltLauncher'}`
            ].join('\n')
          )
          .setFooter({ text: 'VeltLauncher Live Kick Alert' })
          .setTimestamp();

        try {
          const dm = await user.send({ embeds: [embed] });
          return sendJson(res, 200, { ok: true, dmMessageId: dm.id, userId: user.id, guildName: guild?.name || null });
        } catch (err) {
          return sendJson(res, 422, { ok: false, error: err?.message || 'Failed to DM user' });
        }
      }

      if ((req.method === 'GET' || req.method === 'PUT') && reqPath === '/internal/licenses-backup') {
        const secret = String(req.headers['x-admin-secret'] || '').trim();
        if (secret !== LICENSE_ADMIN_SECRET) {
          return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
        }
        const backupDir = path.join(process.cwd(), 'data');
        const backupFile = path.join(backupDir, 'licenses-backup.json');
        fs.mkdirSync(backupDir, { recursive: true });

        if (req.method === 'GET') {
          try {
            if (fs.existsSync(backupFile)) {
              const parsed = JSON.parse(fs.readFileSync(backupFile, 'utf8'));
              return sendJson(res, 200, { ok: true, backup: parsed });
            }
            return sendJson(res, 200, { ok: true, backup: { keys: [], auditLog: [], updatedAt: 0 } });
          } catch (err) {
            return sendJson(res, 500, { ok: false, error: err?.message || 'Failed to read backup' });
          }
        }

        let body;
        try {
          body = await readJsonBody(req);
        } catch (err) {
          return sendJson(res, 400, { ok: false, error: err.message });
        }
        if (!Array.isArray(body?.keys)) {
          return sendJson(res, 400, { ok: false, error: 'Missing keys array.' });
        }
        try {
          let existingKeys = 0;
          if (fs.existsSync(backupFile)) {
            const cur = JSON.parse(fs.readFileSync(backupFile, 'utf8'));
            existingKeys = Array.isArray(cur?.keys) ? cur.keys.length : 0;
          }
          if (existingKeys > 0 && body.keys.length === 0 && !body.allowEmpty) {
            return sendJson(res, 409, { ok: false, error: 'Refusing to overwrite non-empty backup with empty keys.' });
          }
          const payload = {
            keys: body.keys,
            auditLog: Array.isArray(body.auditLog) ? body.auditLog.slice(0, 100) : [],
            updatedAt: Number(body.updatedAt) || Date.now()
          };
          const tmpFile = `${backupFile}.tmp`;
          fs.writeFileSync(tmpFile, JSON.stringify(payload, null, 2));
          fs.renameSync(tmpFile, backupFile);
          return sendJson(res, 200, { ok: true, keyCount: payload.keys.length, updatedAt: payload.updatedAt });
        } catch (err) {
          return sendJson(res, 500, { ok: false, error: err?.message || 'Failed to write backup' });
        }
      }

      if (IS_DEPRECATED_RENDER_BOT) {
        return sendJson(res, 200, {
          ok: true,
          standby: true,
          migratedTo: 'http://bot.heavycore.in:40033'
        });
      }

      if (handleHeavyHttpRequest(req, res, client)) return;

      const wsReady = client.isReady() && client.ws.status === 0;
      const uptimeSec = Math.floor(process.uptime());
      const httpCode = !wsReady && uptimeSec > 60 ? 503 : 200;
      return sendJson(res, httpCode, {
        ok: wsReady,
        bot: client.user?.tag || 'starting',
        wsStatus: client.ws.status,
        wsPing: client.ws.ping,
        uptimeSec,
        giveawaysV2: true,
        watchdogV1: true
      });
    })
    .listen(port, '0.0.0.0', () => {
      console.log(`[DiscordManager] Health & delivery server listening on :${port}`);
    });
}

if (IS_DEPRECATED_RENDER_BOT) {
  console.log('[DiscordManager] Render instance is in passive standby (bot migrated to HeavyCore) — skipping Discord login to prevent dual replies.');
} else {
  client.login(TOKEN).catch((err) => {
    console.error('[DiscordManager] Login failed:', err?.message || err);
  });
}
