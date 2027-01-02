import { ChannelType, EmbedBuilder, PermissionFlagsBits } from 'discord.js';
import { callLlmWithFallback } from './llmClient.js';

const OWNER_ID = (process.env.OWNER_ID || '1506397142170861581').trim();

function parseDurationMs(raw) {
  if (raw === 0 || raw === '0' || /^off|none|unmute$/i.test(String(raw || '').trim())) return 0;
  const m = String(raw || '').trim().match(/^(\d+(?:\.\d+)?)\s*(s|sec|secs|m|min|mins|h|hr|hrs|d|day|days)?$/i);
  if (!m) return null;
  const n = Number(m[1]);
  const u = (m[2] || 'm').toLowerCase();
  if (!Number.isFinite(n) || n < 0) return null;
  if (u.startsWith('s')) return Math.round(n * 1000);
  if (u.startsWith('m')) return Math.round(n * 60_000);
  if (u.startsWith('h')) return Math.round(n * 3600_000);
  if (u.startsWith('d')) return Math.round(n * 86_400_000);
  return Math.round(n * 60_000);
}

function parseColor(raw) {
  if (raw === undefined || raw === null || raw === '') return undefined;
  const s = String(raw).trim().toLowerCase();
  if (s === 'default' || s === 'reset' || s === 'none' || s === 'clear') return 0;
  const hex = s.replace(/^#/, '').replace(/^0x/, '');
  if (/^[0-9a-f]{6}$/.test(hex)) return parseInt(hex, 16);
  const named = {
    red: 0xe53935, crimson: 0xf43f5e, 'dark red': 0x991b1b, rose: 0xfb7185,
    green: 0x47b840, emerald: 0x22d3a0, lime: 0x84cc16, 'neon green': 0x39ff14, 'dark green': 0x166534,
    blue: 0x3b82f6, 'light blue': 0x38bdf8, sky: 0x38bdf8, 'dark blue': 0x1e3a8a, navy: 0x1e40af,
    cyan: 0x06b6d4, aqua: 0x22d3ee, teal: 0x14b8a6,
    gold: 0xe8b339, yellow: 0xfacc15, amber: 0xf59e0b,
    purple: 0xa855f7, violet: 0x8b5cf6, indigo: 0x818cf8, lavender: 0xc084fc,
    pink: 0xec4899, magenta: 0xd946ef, 'hot pink': 0xff1493,
    orange: 0xf97316, coral: 0xff6b6b,
    white: 0xffffff, black: 0x010101, gray: 0x6b7280, grey: 0x6b7280, silver: 0xcbd5e1, slate: 0x475569
  };
  return named[s];
}

async function resolveMember(guild, query) {
  const clean = String(query || '').trim().replace(/^<@!?(\d+)>$/, '$1').replace(/^@/, '');
  if (!clean) return null;
  if (/^\d{17,20}$/.test(clean)) {
    return await guild.members.fetch(clean).catch(() => null);
  }
  const fetched = await guild.members.fetch({ query: clean, limit: 10 }).catch(() => null);
  const lower = clean.toLowerCase();
  if (fetched && fetched.size > 0) {
    return (
      fetched.find((m) => m.user.username.toLowerCase() === lower || m.displayName.toLowerCase() === lower) ||
      fetched.first()
    );
  }
  const all = await guild.members.fetch().catch(() => guild.members.cache);
  return (
    all.find(
      (m) =>
        m.user.username.toLowerCase() === lower ||
        m.displayName.toLowerCase() === lower ||
        m.user.username.toLowerCase().includes(lower) ||
        m.displayName.toLowerCase().includes(lower)
    ) || null
  );
}

async function resolveRole(guild, query) {
  const clean = String(query || '').trim().replace(/^<@&(\d+)>$/, '$1').replace(/^@/, '');
  if (!clean) return null;
  const roles = await guild.roles.fetch();
  if (/^\d{17,20}$/.test(clean)) return roles.get(clean) || null;
  const lower = clean.toLowerCase();
  return (
    roles.find((r) => r.name.toLowerCase() === lower) ||
    roles.find((r) => r.name.toLowerCase().includes(lower)) ||
    null
  );
}

async function resolveChannel(guild, query, fallbackChannel = null) {
  if (!query) return fallbackChannel;
  const clean = String(query).trim().replace(/^<#(\d+)>$/, '$1').replace(/^#/, '');
  const channels = await guild.channels.fetch();
  if (/^\d{17,20}$/.test(clean)) return channels.get(clean) || null;
  const lower = clean.toLowerCase();
  return (
    channels.find((c) => c && c.name.toLowerCase() === lower) ||
    channels.find((c) => c && c.name.toLowerCase().includes(lower)) ||
    null
  );
}

function buildRolePermissions(preset) {
  const p = String(preset || '').toLowerCase();
  if (p === 'admin' || p === 'administrator') return [PermissionFlagsBits.Administrator];
  if (p === 'mod' || p === 'moderator') {
    return [
      PermissionFlagsBits.KickMembers,
      PermissionFlagsBits.BanMembers,
      PermissionFlagsBits.ModerateMembers,
      PermissionFlagsBits.ManageMessages,
      PermissionFlagsBits.ManageNicknames,
      PermissionFlagsBits.ViewChannel,
      PermissionFlagsBits.SendMessages
    ];
  }
  return undefined;
}

const TOOL_SPECS = `
You are VeltLauncher's unrestricted Owner Server Admin Agent for Discord.
Only the server owner can talk to you here. Execute ANY server change the owner requests immediately and accurately.

To call a tool, respond ONLY with a JSON block in this exact format:
\`\`\`json
{"tool":"<tool_name>","args":{...}}
\`\`\`
When finished (no more tools needed), respond in concise plain text confirming what you did.
CRITICAL RULE: NEVER call discord_send_message to echo, repeat, or paraphrase what the user just said into the current channel. Only call discord_send_message if the user explicitly asks you to post/send/announce a specific message to a channel. If the user is just chatting, complaining, or asking a question, reply directly in plain text with NO tool call.

Available tools:
1. discord_server_overview({}) -> Lists channels, categories, roles & member count.
2. discord_find_member({"query":"name or id or mention"}) -> Finds member(s) in the server.
3. discord_dm_user({"target":"username, mention, or id","message":"text","title":"optional embed title"}) -> DMs a user.
4. discord_send_message({"channel":"name, id, or omit for current","message":"text","title":"optional embed title"}) -> Sends a message or embed to a channel.
5. discord_purge_messages({"channel":"optional","count":10}) -> Bulk deletes 1-100 recent messages in a channel.
6. discord_timeout_member({"target":"user","duration":"10m, 1h, 1d, or 0 to unmute","reason":"optional"}) -> Mutes/timeouts or unmutes a member.
7. discord_kick_member({"target":"user","reason":"optional"}) -> Kicks a member.
8. discord_ban_member({"target":"user or id","unban":false,"reason":"optional"}) -> Bans or unbans a user.
9. discord_set_nickname({"target":"user","nickname":"new nick or empty to reset"}) -> Changes a member's nickname.
10. discord_create_role({"name":"Role Name","color":"#ff0000 or red","hoist":true,"mentionable":true,"permissions":"none|mod|admin"}) -> Creates a role.
11. discord_edit_role({"role":"name or id","name":"optional","color":"hex (#ff00aa), named color (crimson, cyan, gold, indigo, etc.), or reset","hoist":true,"mentionable":true,"permissions":"optional"}) -> Edits an existing role including its color.
12. discord_set_role_color({"role":"name or id","color":"hex (#ff00aa), named color (red, cyan, gold, purple, neon green, etc.), or reset"}) -> Changes a role's color directly.
13. discord_set_role_position({"role":"role to move","above":"optional role name/id to place above","below":"optional role name/id to place below","position":"optional numeric position"}) -> Moves a role higher or lower in the hierarchy so its color/hoist shows over other roles. (In Discord, a member's displayed name color ALWAYS comes from their highest positioned colored role!)
14. discord_delete_role({"role":"name or id"}) -> Deletes a role.
15. discord_assign_role({"target":"user","role":"role name or id","action":"add|remove"}) -> Gives or removes a role from a member.
16. discord_create_channel({"name":"channel-name","type":"text|voice|category","category":"optional category name","topic":"optional","readOnly":false}) -> Creates a channel.
17. discord_edit_channel({"channel":"name or id or omit for current","name":"optional","topic":"optional","slowmode":0,"locked":true}) -> Edits channel name, topic, slowmode, or locks/unlocks @everyone SendMessages.
18. discord_delete_channel({"channel":"name or id"}) -> Deletes a channel.
19. discord_move_channel({"channel":"name or id","category":"category name or id"}) -> Moves a channel under a category.
20. discord_server_edit({"name":"optional new server name"}) -> Edits server settings.
`;

async function runTool(tool, args, message) {
  const guild = message.guild;
  const a = args || {};

  switch (tool) {
    case 'discord_server_overview': {
      const channels = await guild.channels.fetch();
      const roles = await guild.roles.fetch();
      return {
        ok: true,
        server: guild.name,
        memberCount: guild.memberCount,
        channels: [...channels.values()]
          .filter(Boolean)
          .slice(0, 60)
          .map((c) => ({ id: c.id, name: c.name, type: ChannelType[c.type], parent: c.parent?.name || null })),
        roles: [...roles.values()]
          .filter((r) => r.id !== guild.id)
          .sort((x, y) => y.position - x.position)
          .slice(0, 40)
          .map((r) => ({ id: r.id, name: r.name, position: r.position, color: r.hexColor, editable: r.editable }))
      };
    }

    case 'discord_find_member': {
      const m = await resolveMember(guild, a.query);
      if (!m) return { ok: false, error: `Member not found: ${a.query}` };
      return {
        ok: true,
        id: m.id,
        username: m.user.username,
        displayName: m.displayName,
        roles: m.roles.cache.filter((r) => r.id !== guild.id).map((r) => r.name)
      };
    }

    case 'discord_dm_user': {
      const m = await resolveMember(guild, a.target);
      let user = m?.user || null;
      if (!user && /^\d{17,20}$/.test(String(a.target || '').trim())) {
        user = await message.client.users.fetch(String(a.target).trim()).catch(() => null);
      }
      if (!user) return { ok: false, error: `User not found: ${a.target}` };
      const payload = a.title
        ? { embeds: [new EmbedBuilder().setColor(0x47b840).setTitle(String(a.title).slice(0, 256)).setDescription(String(a.message || '').slice(0, 4000))] }
        : { content: String(a.message || '').slice(0, 2000) };
      const dm = await user.send(payload);
      return { ok: true, user: user.username, dmId: dm.id };
    }

    case 'discord_send_message': {
      const ch = await resolveChannel(guild, a.channel, message.channel);
      if (!ch || !ch.isTextBased()) return { ok: false, error: `Text channel not found: ${a.channel}` };
      const payload = a.title
        ? { embeds: [new EmbedBuilder().setColor(0x47b840).setTitle(String(a.title).slice(0, 256)).setDescription(String(a.message || '').slice(0, 4000))] }
        : { content: String(a.message || '').slice(0, 2000) };
      const sent = await ch.send(payload);
      return { ok: true, channel: ch.name, messageId: sent.id };
    }

    case 'discord_purge_messages': {
      const ch = await resolveChannel(guild, a.channel, message.channel);
      if (!ch || !ch.isTextBased()) return { ok: false, error: 'Text channel not found' };
      const count = Math.max(1, Math.min(100, Number(a.count) || 10));
      const deleted = await ch.bulkDelete(count, true);
      return { ok: true, channel: ch.name, deleted: deleted.size };
    }

    case 'discord_timeout_member': {
      const m = await resolveMember(guild, a.target);
      if (!m) return { ok: false, error: `Member not found: ${a.target}` };
      if (m.id === OWNER_ID && message.author.id !== OWNER_ID) {
        return { ok: false, error: 'Cannot moderate the server owner.' };
      }
      const ms = parseDurationMs(a.duration ?? '10m');
      if (ms === null) return { ok: false, error: `Invalid duration: ${a.duration}` };
      const actorTag = message.author.id === OWNER_ID ? 'Owner' : `Admin ${message.author.username}`;
      if (ms === 0) {
        await m.timeout(null, a.reason || `Unmuted by ${actorTag}`);
        return { ok: true, user: m.user.username, action: 'unmuted' };
      }
      const capped = Math.min(ms, 28 * 86_400_000);
      await m.timeout(capped, a.reason || `Muted by ${actorTag}`);
      return { ok: true, user: m.user.username, action: 'muted', durationMs: capped };
    }

    case 'discord_kick_member': {
      const m = await resolveMember(guild, a.target);
      if (!m) return { ok: false, error: `Member not found: ${a.target}` };
      if (m.id === OWNER_ID && message.author.id !== OWNER_ID) {
        return { ok: false, error: 'Cannot kick the server owner.' };
      }
      await m.kick(a.reason || `Kicked by ${message.author.username}`);
      return { ok: true, user: m.user.username, action: 'kicked' };
    }

    case 'discord_ban_member': {
      if (a.unban) {
        const uid = String(a.target || '').replace(/[^0-9]/g, '');
        if (!uid) return { ok: false, error: 'Provide a user ID to unban.' };
        await guild.members.unban(uid, a.reason || `Unbanned by ${message.author.username}`);
        return { ok: true, userId: uid, action: 'unbanned' };
      }
      const m = await resolveMember(guild, a.target);
      const uid = m?.id || String(a.target || '').replace(/[^0-9]/g, '');
      if (!uid) return { ok: false, error: `User not found: ${a.target}` };
      if (uid === OWNER_ID && message.author.id !== OWNER_ID) {
        return { ok: false, error: 'Cannot ban the server owner.' };
      }
      await guild.members.ban(uid, { reason: a.reason || `Banned by ${message.author.username}` });
      return { ok: true, userId: uid, action: 'banned' };
    }

    case 'discord_set_nickname': {
      const m = await resolveMember(guild, a.target);
      if (!m) return { ok: false, error: `Member not found: ${a.target}` };
      const nick = a.nickname ? String(a.nickname).slice(0, 32) : null;
      await m.setNickname(nick, 'Updated by Owner');
      return { ok: true, user: m.user.username, nickname: nick || '(reset)' };
    }

    case 'discord_create_role': {
      const name = String(a.name || '').trim().slice(0, 100);
      if (!name) return { ok: false, error: 'Role name is required.' };
      const role = await guild.roles.create({
        name,
        color: parseColor(a.color),
        hoist: Boolean(a.hoist),
        mentionable: Boolean(a.mentionable),
        permissions: buildRolePermissions(a.permissions),
        reason: 'Created by Owner via Bot'
      });
      return { ok: true, id: role.id, name: role.name, color: role.hexColor };
    }

    case 'discord_edit_role': {
      const role = await resolveRole(guild, a.role);
      if (!role) return { ok: false, error: `Role not found: ${a.role}` };
      if (!role.editable) {
        return { ok: false, error: `Cannot edit "${role.name}" — move the bot's role above it in Server Settings -> Roles.` };
      }
      const patch = {};
      if (a.name) patch.name = String(a.name).slice(0, 100);
      if (a.color !== undefined && a.color !== null && a.color !== '') {
        const parsed = parseColor(a.color);
        if (parsed === undefined) return { ok: false, error: `Unrecognized color: ${a.color}. Use hex like #ff00aa or a color name.` };
        patch.color = parsed;
      }
      if (typeof a.hoist === 'boolean') patch.hoist = a.hoist;
      if (typeof a.mentionable === 'boolean') patch.mentionable = a.mentionable;
      const perms = buildRolePermissions(a.permissions);
      if (perms) patch.permissions = perms;
      const updated = await role.edit(patch, `Edited by ${message.author.username} via Bot`);
      return { ok: true, id: updated.id, name: updated.name, color: updated.hexColor };
    }

    case 'discord_set_role_color': {
      const role = await resolveRole(guild, a.role);
      if (!role) return { ok: false, error: `Role not found: ${a.role}` };
      if (!role.editable) {
        return { ok: false, error: `Cannot recolor "${role.name}" — move the bot's role above it in Server Settings -> Roles.` };
      }
      const parsed = parseColor(a.color);
      if (parsed === undefined) return { ok: false, error: `Unrecognized color: ${a.color}. Use hex like #ff00aa or a color name.` };
      const updated = await role.setColor(parsed, `Recolored by ${message.author.username} via Bot`);
      return { ok: true, id: updated.id, name: updated.name, color: updated.hexColor };
    }

    case 'discord_set_role_position': {
      const role = await resolveRole(guild, a.role);
      if (!role) return { ok: false, error: `Role not found: ${a.role}` };
      if (!role.editable) {
        return { ok: false, error: `Cannot move "${role.name}" — drag the bot's role above it in Server Settings -> Roles.` };
      }
      const botMaxPos = Math.max(1, (guild.members.me?.roles?.highest?.position || 1) - 1);
      let targetPos = typeof a.position === 'number' ? Math.floor(a.position) : null;
      if (a.above) {
        const ref = await resolveRole(guild, a.above);
        if (!ref) return { ok: false, error: `Reference role not found: ${a.above}` };
        if (ref.position >= botMaxPos) {
          return { ok: false, error: `Cannot place "${role.name}" above "${ref.name}" (pos ${ref.position}) because the bot's highest role is at pos ${botMaxPos + 1}. Drag the bot's role higher in Server Settings -> Roles.` };
        }
        targetPos = role.position < ref.position ? ref.position : ref.position + 1;
      } else if (a.below) {
        const ref = await resolveRole(guild, a.below);
        if (!ref) return { ok: false, error: `Reference role not found: ${a.below}` };
        targetPos = Math.max(1, role.position > ref.position ? ref.position : ref.position - 1);
      }
      if (targetPos === null || !Number.isFinite(targetPos)) {
        return { ok: false, error: 'Specify "above", "below", or numeric "position".' };
      }
      const clamped = Math.max(1, Math.min(botMaxPos, targetPos));
      const updated = await role.setPosition(clamped, { reason: `Reordered by ${message.author.username} via Bot` });
      return { ok: true, id: updated.id, name: updated.name, newPosition: updated.position, color: updated.hexColor };
    }

    case 'discord_delete_role': {
      const role = await resolveRole(guild, a.role);
      if (!role) return { ok: false, error: `Role not found: ${a.role}` };
      const name = role.name;
      await role.delete('Deleted by Owner via Bot');
      return { ok: true, deleted: name };
    }

    case 'discord_assign_role': {
      const m = await resolveMember(guild, a.target);
      if (!m) return { ok: false, error: `Member not found: ${a.target}` };
      const role = await resolveRole(guild, a.role);
      if (!role) return { ok: false, error: `Role not found: ${a.role}` };
      const remove = String(a.action || 'add').toLowerCase() === 'remove';
      if (remove) await m.roles.remove(role, 'Removed by Owner via Bot');
      else await m.roles.add(role, 'Assigned by Owner via Bot');
      return { ok: true, user: m.user.username, role: role.name, action: remove ? 'removed' : 'added' };
    }

    case 'discord_create_channel': {
      const name = String(a.name || '').trim().slice(0, 100);
      if (!name) return { ok: false, error: 'Channel name is required.' };
      const typeMap = {
        voice: ChannelType.GuildVoice,
        category: ChannelType.GuildCategory,
        text: ChannelType.GuildText
      };
      const chType = typeMap[String(a.type || 'text').toLowerCase()] ?? ChannelType.GuildText;
      const parent = a.category ? await resolveChannel(guild, a.category, null) : null;
      const overwrites = a.readOnly
        ? [{ id: guild.id, allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.ReadMessageHistory], deny: [PermissionFlagsBits.SendMessages] }]
        : undefined;
      const created = await guild.channels.create({
        name,
        type: chType,
        parent: parent?.type === ChannelType.GuildCategory ? parent.id : undefined,
        topic: a.topic ? String(a.topic).slice(0, 1024) : undefined,
        permissionOverwrites: overwrites
      });
      return { ok: true, id: created.id, name: created.name, type: ChannelType[created.type] };
    }

    case 'discord_edit_channel': {
      const ch = await resolveChannel(guild, a.channel, message.channel);
      if (!ch) return { ok: false, error: `Channel not found: ${a.channel}` };
      const patch = {};
      if (a.name) patch.name = String(a.name).slice(0, 100);
      if (typeof a.topic === 'string') patch.topic = a.topic.slice(0, 1024);
      if (typeof a.slowmode === 'number') patch.rateLimitPerUser = Math.max(0, Math.min(21600, Math.floor(a.slowmode)));
      if (Object.keys(patch).length > 0) await ch.edit(patch);
      if (typeof a.locked === 'boolean') {
        await ch.permissionOverwrites.edit(guild.id, { SendMessages: a.locked ? false : null });
      }
      return { ok: true, id: ch.id, name: ch.name, locked: a.locked };
    }

    case 'discord_delete_channel': {
      const ch = await resolveChannel(guild, a.channel, null);
      if (!ch) return { ok: false, error: `Channel not found: ${a.channel}` };
      const name = ch.name;
      await ch.delete('Deleted by Owner via Bot');
      return { ok: true, deleted: name };
    }

    case 'discord_move_channel': {
      const ch = await resolveChannel(guild, a.channel, message.channel);
      const cat = await resolveChannel(guild, a.category, null);
      if (!ch || !cat || cat.type !== ChannelType.GuildCategory) {
        return { ok: false, error: 'Provide valid channel and category.' };
      }
      await ch.setParent(cat.id);
      return { ok: true, channel: ch.name, category: cat.name };
    }

    case 'discord_server_edit': {
      if (a.name) await guild.setName(String(a.name).slice(0, 100));
      return { ok: true, server: guild.name };
    }

    default:
      return { ok: false, error: `Unknown tool: ${tool}` };
  }
}

function extractToolCall(text) {
  const clean = String(text || '').replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
  const fenced = clean.match(/```(?:json)?\s*([\s\S]*?)```/i);
  const candidates = [];
  if (fenced) candidates.push(fenced[1].trim());
  if (clean.startsWith('{')) candidates.push(clean);
  const firstBrace = clean.indexOf('{"tool"');
  const firstBraceSpaced = firstBrace === -1 ? clean.indexOf('{ "tool"') : firstBrace;
  const idx = firstBrace !== -1 ? firstBrace : firstBraceSpaced;
  if (idx !== -1) {
    const lastBrace = clean.lastIndexOf('}');
    if (lastBrace > idx) candidates.push(clean.slice(idx, lastBrace + 1));
  }
  for (const cand of candidates) {
    try {
      const parsed = JSON.parse(cand);
      if (parsed && typeof parsed.tool === 'string') return parsed;
    } catch {}
  }
  return null;
}

const STAFF_ACTION_HINT = /\b(mute|unmute|timeout|kick|ban|unban|role|roles|color|colour|recolor|recolour|hex|channel|category|dm|message|delete|remove|create|make|add|give|assign|rename|lock|unlock|purge|clear|nick|nickname|move|send|announce|edit|change|slowmode|set|server)\b/i;
const GITHUB_RESTRICTED_HINT = /\b(github|repo|repos|pull request|\bpr\b|\bprs\b|commit|branch|merge|autofix|codebase|source code|veltlauncher bug|fix.*velt|patch.*velt)\b/i;

export async function handleOwnerServerCommandMessage(message) {
  if (!message.guild || message.author.bot) return false;

  const isOwner = Boolean(OWNER_ID && message.author.id === OWNER_ID);
  const isAdmin = !isOwner && Boolean(message.member?.permissions?.has(PermissionFlagsBits.Administrator));
  // Normal players (non-owner, non-admin) can NEVER run Discord admin/mod actions
  if (!isOwner && !isAdmin) return false;

  const botId = message.client.user?.id;
  const raw = String(message.content || '').trim();
  const mentionedBot = botId && (raw.startsWith(`<@${botId}>`) || raw.startsWith(`<@!${botId}>`));
  const prefixed = /^(?:bot|velt)[,:\s]+/i.test(raw);
  const chName = message.channel?.name || '';
  const inSupportQa = /support-questions/i.test(chName);
  const inAdminChannel = /\b(admin|staff|mod)\b|admin/i.test(chName) && !/admin-logs|audit-logs/i.test(chName);
  const looksLikeAction = (inSupportQa || inAdminChannel) && STAFF_ACTION_HINT.test(raw);
  if (!mentionedBot && !prefixed && !looksLikeAction) return false;

  const instruction = raw
    .replace(new RegExp(`^<@!?${botId}>\\s*`), '')
    .replace(/^(?:bot|velt)[,:\s]+/i, '')
    .trim();
  if (!instruction) return false;

  // Admins have full Discord control, but STRICTLY NO GitHub / VeltLauncher code access
  if (isAdmin && GITHUB_RESTRICTED_HINT.test(instruction)) {
    await message.reply('🔒 GitHub, repository, and VeltLauncher code actions are restricted to the server owner. You can use me for any Discord moderation or server editing here!').catch(() => {});
    return true;
  }
  // Never hijack Owner's GitHub/PR/coding messages into Discord server tools
  if (isOwner && GITHUB_RESTRICTED_HINT.test(instruction)) {
    return false;
  }

  await message.channel.sendTyping().catch(() => {});

  // Pull recent channel messages so follow-ups ("fix it", "undo that", "make it red") have full context
  let recentContext = '';
  try {
    const recent = await message.channel.messages.fetch({ limit: 8, before: message.id });
    const ordered = [...recent.values()].reverse();
    if (ordered.length > 0) {
      recentContext = ordered
        .map((m) => `${m.author.bot ? 'Bot' : m.author.username}: ${(m.content || m.embeds?.[0]?.description || '').slice(0, 220)}`)
        .filter((l) => !l.endsWith(': '))
        .join('\n');
    }
  } catch {}

  const roleContext = isOwner
    ? 'Caller is the SERVER OWNER (unrestricted Discord & GitHub access).'
    : 'Caller is a SERVER ADMIN (full Discord moderation & server editing access; NO GitHub or code access).';

  const messages = [
    {
      role: 'system',
      content: `${TOOL_SPECS}\n${roleContext}\nCurrent server: "${message.guild.name}" (ID: ${message.guild.id}). Current channel: #${message.channel.name} (ID: ${message.channel.id}).${recentContext ? `\n\nRecent messages in this channel for context:\n${recentContext}` : ''}`
    },
    { role: 'user', content: instruction }
  ];

  let finalReply = '';
  let executedCount = 0;
  let nudged = false;
  for (let step = 0; step < 8; step++) {
    const res = await callLlmWithFallback(messages, { maxTokens: 900, temperature: 0.15 });
    if (!res?.text) {
      const diag = Array.isArray(res?.diagnostics) && res.diagnostics.length
        ? res.diagnostics.slice(0, 3).join('; ')
        : 'All AI providers returned empty response';
      finalReply = `⚠️ Could not execute action — AI provider error: \`${diag.slice(0, 300)}\``;
      break;
    }
    const text = String(res.text).replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
    const call = extractToolCall(text);
    if (!call) {
      if (executedCount === 0 && !nudged && STAFF_ACTION_HINT.test(instruction)) {
        nudged = true;
        messages.push({ role: 'assistant', content: text });
        messages.push({
          role: 'user',
          content: 'You have NOT executed any tool yet. Do NOT say Done. Respond ONLY with a ```json {"tool":"...","args":{...}} ``` block to actually perform the requested Discord action.'
        });
        continue;
      }
      finalReply = text || (executedCount > 0 ? 'Done.' : '⚠️ No action was executed.');
      break;
    }
    let result;
    try {
      result = await runTool(call.tool, call.args, message);
      if (result?.ok) executedCount++;
    } catch (err) {
      result = { ok: false, error: err?.message || String(err) };
    }
    messages.push({ role: 'assistant', content: text });
    messages.push({
      role: 'user',
      content: `Tool \`${call.tool}\` result:\n\`\`\`json\n${JSON.stringify(result).slice(0, 4000)}\n\`\`\`\nCall another tool if more steps remain, otherwise reply concisely confirming the exact change (or the exact error if ok=false).`
    });
  }

  await message.reply({ content: (finalReply || (executedCount > 0 ? 'Done.' : '⚠️ Could not complete action.')).slice(0, 1950) }).catch(() => {});
  return true;
}
