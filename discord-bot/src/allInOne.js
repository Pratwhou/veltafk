import fs from 'node:fs';
import path from 'node:path';
import {
  checkGiveawayEligibility,
  formatGiveawayFooter,
  parseDurationMs,
  parseGiveawayFromMessage
} from './giveawayCore.js';
export {
  checkGiveawayEligibility,
  formatGiveawayFooter,
  parseDurationMs,
  parseGiveawayFromMessage
};
import {
  ActionRowBuilder,
  ButtonBuilder,
  ButtonStyle,
  ChannelType,
  EmbedBuilder,
  PermissionFlagsBits,
  SlashCommandBuilder
} from 'discord.js';

const DATA_FILE = path.resolve('bot-data.json');
const STATE_PREFIX = '📌 **[VeltLauncher Giveaway State — Do Not Delete]**';

function loadData() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
      return {
        warnings: parsed.warnings || {},
        giveaways: parsed.giveaways || {},
        inviteStats: parsed.inviteStats || {},
        giveawayStateMessageId: parsed.giveawayStateMessageId || null,
        automod: {
          antiInvite: true,
          antiSpam: true,
          antiCaps: false,
          bannedWords: [],
          ...(parsed.automod || {})
        },
        autoroleId: parsed.autoroleId || null,
        modlogChannelId: parsed.modlogChannelId || null,
        stickies: parsed.stickies || {},
        afk: parsed.afk || {},
        welcome: {
          enabled: false,
          channelId: null,
          message: 'Welcome {user} to **{server}**! You are member **#{count}** — grab the latest build in #downloads or ask anything in #support-questions.',
          goodbyeEnabled: false,
          ...(parsed.welcome || {})
        },
        xp: parsed.xp || {},
        xpConfig: {
          enabled: true,
          announceLevelUp: true,
          ...(parsed.xpConfig || {})
        },
        polls: parsed.polls || {},
        reminders: Array.isArray(parsed.reminders) ? parsed.reminders : []
      };
    }
  } catch {}
  return {
    warnings: {},
    giveaways: {},
    inviteStats: {},
    giveawayStateMessageId: null,
    automod: { antiInvite: true, antiSpam: true, antiCaps: false, bannedWords: [] },
    autoroleId: null,
    modlogChannelId: null,
    stickies: {},
    afk: {},
    welcome: {
      enabled: false,
      channelId: null,
      message: 'Welcome {user} to **{server}**! You are member **#{count}** — grab the latest build in #downloads or ask anything in #support-questions.',
      goodbyeEnabled: false
    },
    xp: {},
    xpConfig: { enabled: true, announceLevelUp: true },
    polls: {},
    reminders: []
  };
}

let db = loadData();
let stateSyncTimer = null;
let stateClientRef = null;
const guildInviteCache = new Map(); // guildId -> Map(code -> { uses, inviterId })

function saveData() {
  try {
    fs.writeFileSync(DATA_FILE, JSON.stringify(db, null, 2));
  } catch (e) {
    console.error('[AllInOne] Save error:', e.message);
  }
}

function scheduleRemoteGiveawaySync(client) {
  if (client) stateClientRef = client;
  if (stateSyncTimer) clearTimeout(stateSyncTimer);
  stateSyncTimer = setTimeout(() => {
    stateSyncTimer = null;
    if (stateClientRef) {
      syncRemoteGiveawayState(stateClientRef).catch((e) =>
        console.error('[GiveawayState] Remote sync error:', e.message)
      );
    }
  }, 2500);
}

function buildCompactGiveawayState() {
  const giveaways = {};
  for (const [id, gw] of Object.entries(db.giveaways)) {
    if (!gw || typeof gw !== 'object') continue;
    // Keep all active giveaways and the 10 most recent ended ones so state fits comfortably in 2000 chars
    if (!gw.ended) giveaways[id] = gw;
  }
  const endedSorted = Object.entries(db.giveaways)
    .filter(([, gw]) => gw && gw.ended)
    .sort((a, b) => (b[1].endsAt || 0) - (a[1].endsAt || 0))
    .slice(0, 5);
  for (const [id, gw] of endedSorted) giveaways[id] = gw;
  return {
    giveaways,
    inviteStats: db.inviteStats || {},
    updatedAt: Date.now()
  };
}

async function findAdminLogsChannel(guild) {
  const channels = await guild.channels.fetch().catch(() => null);
  if (!channels) return null;
  return channels.find((c) => c && c.type === ChannelType.GuildText && /admin-logs/i.test(c.name)) || null;
}

async function syncRemoteGiveawayState(client) {
  const guildId = process.env.GUILD_ID?.trim();
  if (!guildId || !client?.user) return;
  const guild = await client.guilds.fetch(guildId).catch(() => null);
  if (!guild) return;
  const logsCh = await findAdminLogsChannel(guild);
  if (!logsCh) return;

  const payload = JSON.stringify(buildCompactGiveawayState());
  const content = `${STATE_PREFIX}\n\`\`\`json\n${payload}\n\`\`\``;
  if (content.length > 1990) {
    // Fallback: keep only active giveaways if payload nears Discord's 2000-char limit
    const activeOnly = {
      giveaways: Object.fromEntries(Object.entries(db.giveaways).filter(([, gw]) => gw && !gw.ended)),
      inviteStats: db.inviteStats || {},
      updatedAt: Date.now()
    };
    const trimmed = `${STATE_PREFIX}\n\`\`\`json\n${JSON.stringify(activeOnly)}\n\`\`\``;
    if (trimmed.length > 1990) return;
    return upsertStateMessage(logsCh, client, trimmed);
  }
  return upsertStateMessage(logsCh, client, content);
}

async function upsertStateMessage(logsCh, client, content) {
  let msg = null;
  if (db.giveawayStateMessageId) {
    msg = await logsCh.messages.fetch(db.giveawayStateMessageId).catch(() => null);
  }
  if (!msg) {
    const recent = await logsCh.messages.fetch({ limit: 50 }).catch(() => null);
    msg = recent?.find((m) => m.author?.id === client.user.id && m.content?.startsWith(STATE_PREFIX)) || null;
  }
  if (msg) {
    db.giveawayStateMessageId = msg.id;
    await msg.edit({ content });
  } else {
    const sent = await logsCh.send({ content });
    db.giveawayStateMessageId = sent.id;
    saveData();
  }
}

async function hydrateRemoteGiveawayState(client) {
  const guildId = process.env.GUILD_ID?.trim();
  if (!guildId || !client?.user) return;
  const guild = await client.guilds.fetch(guildId).catch(() => null);
  if (!guild) return;

  // 1. Load persisted JSON state from #📜│admin-logs
  const logsCh = await findAdminLogsChannel(guild);
  if (logsCh) {
    const recent = await logsCh.messages.fetch({ limit: 50 }).catch(() => null);
    const stateMsg = recent?.find((m) => m.author?.id === client.user.id && m.content?.startsWith(STATE_PREFIX));
    if (stateMsg) {
      db.giveawayStateMessageId = stateMsg.id;
      const m = stateMsg.content.match(/```json\s*([\s\S]*?)\s*```/);
      if (m) {
        try {
          const parsed = JSON.parse(m[1]);
          if (parsed.giveaways && typeof parsed.giveaways === 'object') {
            for (const [id, gw] of Object.entries(parsed.giveaways)) {
              if (!db.giveaways[id]) {
                db.giveaways[id] = gw;
              } else {
                // Merge entries uniquely across restart snapshots
                db.giveaways[id].entries = [...new Set([...(db.giveaways[id].entries || []), ...(gw.entries || [])])];
                if (gw.ended) db.giveaways[id].ended = true;
              }
            }
          }
          if (parsed.inviteStats && typeof parsed.inviteStats === 'object') {
            for (const [uid, cnt] of Object.entries(parsed.inviteStats)) {
              db.inviteStats[uid] = Math.max(db.inviteStats[uid] || 0, Number(cnt) || 0);
            }
          }
          console.log(`[GiveawayState] Hydrated ${Object.keys(db.giveaways).length} giveaway(s) from #${logsCh.name}`);
        } catch (err) {
          console.error('[GiveawayState] Parse error:', err.message);
        }
      }
    }
  }

  // 2. Scan #*giveaway* channels to auto-hydrate any active bot giveaway message missing from state
  const channels = await guild.channels.fetch().catch(() => null);
  let discovered = 0;
  if (channels) {
    for (const ch of channels.values()) {
      if (!ch || ch.type !== ChannelType.GuildText || !/giveaway/i.test(ch.name)) continue;
      const msgs = await ch.messages.fetch({ limit: 30 }).catch(() => null);
      if (!msgs) continue;
      for (const msg of msgs.values()) {
        if (msg.author?.id !== client.user.id || db.giveaways[msg.id]) continue;
        const parsedGw = parseGiveawayFromMessage(msg);
        if (parsedGw) {
          db.giveaways[parsedGw.messageId] = parsedGw;
          discovered++;
        }
      }
    }
  }
  saveData();
  if (discovered > 0) {
    console.log(`[GiveawayState] Auto-hydrated ${discovered} giveaway message(s) from #giveaways`);
    scheduleRemoteGiveawaySync(client);
  }
}

async function seedGuildInvites(guild) {
  try {
    const invites = await guild.invites.fetch();
    const map = new Map();
    for (const inv of invites.values()) {
      map.set(inv.code, { uses: inv.uses || 0, inviterId: inv.inviterId || inv.inviter?.id || null });
    }
    guildInviteCache.set(guild.id, map);
  } catch {}
}

export async function getMemberInviteCount(guild, userId) {
  let liveUses = 0;
  try {
    const invites = await guild.invites.fetch();
    const cache = new Map();
    for (const inv of invites.values()) {
      const inviterId = inv.inviterId || inv.inviter?.id || null;
      cache.set(inv.code, { uses: inv.uses || 0, inviterId });
      if (inviterId === userId) {
        liveUses += inv.uses || 0;
      }
    }
    guildInviteCache.set(guild.id, cache);
  } catch {}
  return Math.max(liveUses, db.inviteStats[userId] || 0);
}

async function ensureGiveawaysChannel(guild, botUserId) {
  const channels = await guild.channels.fetch();
  const existing = channels.find((c) => c && c.type === ChannelType.GuildText && /giveaway/i.test(c.name));
  if (existing) return existing;
  const communityCat = channels.find((c) => c && c.type === ChannelType.GuildCategory && /community/i.test(c.name));
  const roles = await guild.roles.fetch();
  const overwrites = [
    {
      id: guild.id,
      allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.ReadMessageHistory, PermissionFlagsBits.AddReactions],
      deny: [
        PermissionFlagsBits.SendMessages,
        PermissionFlagsBits.SendMessagesInThreads,
        PermissionFlagsBits.CreatePublicThreads,
        PermissionFlagsBits.CreatePrivateThreads
      ]
    },
    {
      id: botUserId,
      allow: [
        PermissionFlagsBits.ViewChannel,
        PermissionFlagsBits.SendMessages,
        PermissionFlagsBits.EmbedLinks,
        PermissionFlagsBits.AttachFiles,
        PermissionFlagsBits.ManageMessages,
        PermissionFlagsBits.MentionEveryone,
        PermissionFlagsBits.ReadMessageHistory
      ]
    }
  ];
  for (const r of roles.values()) {
    if (/^(👑\s*)?owner$/i.test(r.name) || /^(🛡️\s*)?admin$/i.test(r.name)) {
      overwrites.push({
        id: r.id,
        allow: [
          PermissionFlagsBits.ViewChannel,
          PermissionFlagsBits.SendMessages,
          PermissionFlagsBits.EmbedLinks,
          PermissionFlagsBits.ManageMessages,
          PermissionFlagsBits.MentionEveryone,
          PermissionFlagsBits.ReadMessageHistory
        ]
      });
    }
  }
  return guild.channels.create({
    name: '🎉│giveaways',
    type: ChannelType.GuildText,
    parent: communityCat?.id || null,
    topic: 'Official VeltLauncher giveaways — click Join Giveaway to enter! (Check /invites for requirements)',
    permissionOverwrites: overwrites
  });
}

export const allInOneCommands = [
  // ---- DYNO: Moderation & Utility ----
  new SlashCommandBuilder()
    .setName('warn')
    .setDescription('[Mod] Warn a member and record it')
    .setDefaultMemberPermissions(PermissionFlagsBits.ModerateMembers)
    .addUserOption((o) => o.setName('member').setDescription('Member to warn').setRequired(true))
    .addStringOption((o) => o.setName('reason').setDescription('Warning reason').setRequired(true)),

  new SlashCommandBuilder()
    .setName('warnings')
    .setDescription('[Mod] View all warnings for a member')
    .setDefaultMemberPermissions(PermissionFlagsBits.ModerateMembers)
    .addUserOption((o) => o.setName('member').setDescription('Member to check').setRequired(true)),

  new SlashCommandBuilder()
    .setName('clearwarnings')
    .setDescription('[Mod] Clear all warnings for a member')
    .setDefaultMemberPermissions(PermissionFlagsBits.ModerateMembers)
    .addUserOption((o) => o.setName('member').setDescription('Member to clear').setRequired(true)),

  new SlashCommandBuilder()
    .setName('unban')
    .setDescription('[Mod] Unban a user by their Discord User ID')
    .setDefaultMemberPermissions(PermissionFlagsBits.BanMembers)
    .addStringOption((o) => o.setName('userid').setDescription('Discord User ID').setRequired(true))
    .addStringOption((o) => o.setName('reason').setDescription('Reason')),

  new SlashCommandBuilder()
    .setName('untimeout')
    .setDescription('[Mod] Remove timeout / unmute a member')
    .setDefaultMemberPermissions(PermissionFlagsBits.ModerateMembers)
    .addUserOption((o) => o.setName('member').setDescription('Member to untimeout').setRequired(true)),

  new SlashCommandBuilder()
    .setName('slowmode')
    .setDescription('[Mod] Set slowmode cooldown (seconds) on a channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageChannels)
    .addIntegerOption((o) => o.setName('seconds').setDescription('0 to disable, up to 21600').setMinValue(0).setMaxValue(21600).setRequired(true))
    .addChannelOption((o) => o.setName('channel').setDescription('Target channel (defaults to current)')),

  new SlashCommandBuilder()
    .setName('nick')
    .setDescription('[Mod] Change or reset a member nickname')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageNicknames)
    .addUserOption((o) => o.setName('member').setDescription('Target member').setRequired(true))
    .addStringOption((o) => o.setName('nickname').setDescription('New nickname (leave empty to reset)')),

  new SlashCommandBuilder()
    .setName('whois')
    .setDescription('Show user account info, join date, roles, and warnings')
    .addUserOption((o) => o.setName('member').setDescription('Member to inspect')),

  new SlashCommandBuilder()
    .setName('afk')
    .setDescription('Set your AFK status so the bot replies when others ping you')
    .addStringOption((o) => o.setName('reason').setDescription('AFK reason')),

  new SlashCommandBuilder()
    .setName('autorole')
    .setDescription('[Admin] Set or clear the automatic role given to new members')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addRoleOption((o) => o.setName('role').setDescription('Role to auto-assign (omit to disable)')),

  new SlashCommandBuilder()
    .setName('modlog')
    .setDescription('[Admin] Set the audit log channel for joins, leaves, deletes, and mod actions')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addChannelOption((o) => o.setName('channel').setDescription('Log channel (omit to disable)')),

  new SlashCommandBuilder()
    .setName('automod')
    .setDescription('[Admin] Configure Dyno-style AutoMod filters')
    .setDefaultMemberPermissions(PermissionFlagsBits.Administrator)
    .addBooleanOption((o) => o.setName('anti_invite').setDescription('Block external Discord invite links'))
    .addBooleanOption((o) => o.setName('anti_spam').setDescription('Auto-timeout rapid message spam'))
    .addBooleanOption((o) => o.setName('anti_caps').setDescription('Warn on excessive ALL CAPS messages'))
    .addStringOption((o) => o.setName('add_word').setDescription('Add a banned word to filter'))
    .addStringOption((o) => o.setName('remove_word').setDescription('Remove a banned word from filter')),

  // ---- GIVEAWAYBOT: Interactive Invite-Gated Giveaways ----
  new SlashCommandBuilder()
    .setName('giveaway-start')
    .setDescription('[Giveaway] Start an interactive button giveaway in #giveaways')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addStringOption((o) => o.setName('prize').setDescription('Prize (e.g. VeltLauncher 1-Month Key)').setRequired(true))
    .addStringOption((o) => o.setName('duration').setDescription('Duration (e.g. 30m, 12h, 2d, 7d)').setRequired(true))
    .addIntegerOption((o) => o.setName('winners').setDescription('Number of winners (1-20)').setMinValue(1).setMaxValue(20).setRequired(true))
    .addIntegerOption((o) => o.setName('min_invites').setDescription('Minimum server invites required to enter (0 = none)').setMinValue(0).setMaxValue(100))
    .addRoleOption((o) => o.setName('required_role').setDescription('Optional role required to enter'))
    .addStringOption((o) =>
      o
        .setName('ping')
        .setDescription('Optional ping when posting the giveaway')
        .addChoices(
          { name: 'No ping', value: 'none' },
          { name: '@everyone', value: 'everyone' },
          { name: '@here', value: 'here' }
        )
    )
    .addStringOption((o) => o.setName('description').setDescription('Optional extra details or rules'))
    .addChannelOption((o) => o.setName('channel').setDescription('Target channel (defaults to #🎉│giveaways)')),

  new SlashCommandBuilder()
    .setName('giveaway-list')
    .setDescription('[Giveaway] List all active giveaways and entry counts'),

  new SlashCommandBuilder()
    .setName('giveaway-end')
    .setDescription('[Giveaway] End an active giveaway early and pick winner(s)')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addStringOption((o) => o.setName('message_id').setDescription('Giveaway message ID').setRequired(true)),

  new SlashCommandBuilder()
    .setName('giveaway-reroll')
    .setDescription('[Giveaway] Reroll a new winner for an ended giveaway')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addStringOption((o) => o.setName('message_id').setDescription('Giveaway message ID').setRequired(true)),

  new SlashCommandBuilder()
    .setName('invites')
    .setDescription('Check your or another member\'s server invite count')
    .addUserOption((o) => o.setName('member').setDescription('Member to check (defaults to you)')),

  // ---- SAPPHIRE: Role Panels, Custom Embeds, Sticky Messages ----
  new SlashCommandBuilder()
    .setName('rolepanel-create')
    .setDescription('[Sapphire] Create a self-assignable button role panel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageRoles)
    .addStringOption((o) => o.setName('title').setDescription('Panel title').setRequired(true))
    .addStringOption((o) => o.setName('description').setDescription('Panel description').setRequired(true))
    .addRoleOption((o) => o.setName('role1').setDescription('Role button 1').setRequired(true))
    .addRoleOption((o) => o.setName('role2').setDescription('Role button 2'))
    .addRoleOption((o) => o.setName('role3').setDescription('Role button 3'))
    .addRoleOption((o) => o.setName('role4').setDescription('Role button 4'))
    .addRoleOption((o) => o.setName('role5').setDescription('Role button 5')),

  new SlashCommandBuilder()
    .setName('embed')
    .setDescription('[Sapphire] Post a custom styled embed in any channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages)
    .addStringOption((o) => o.setName('title').setDescription('Embed title').setRequired(true))
    .addStringOption((o) => o.setName('description').setDescription('Embed body (use \\n for new lines)').setRequired(true))
    .addStringOption((o) => o.setName('color').setDescription('Hex color e.g. #47B840'))
    .addStringOption((o) => o.setName('footer').setDescription('Footer text'))
    .addStringOption((o) => o.setName('image').setDescription('Optional image URL'))
    .addChannelOption((o) => o.setName('channel').setDescription('Target channel (defaults to current)')),

  new SlashCommandBuilder()
    .setName('sticky-set')
    .setDescription('[Sapphire] Pin a sticky message that always stays at the bottom of this channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages)
    .addStringOption((o) => o.setName('message').setDescription('Sticky message text').setRequired(true)),

  new SlashCommandBuilder()
    .setName('sticky-remove')
    .setDescription('[Sapphire] Remove the sticky message from this channel')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages),

  new SlashCommandBuilder()
    .setName('welcome-config')
    .setDescription('Configure welcome & goodbye cards for new members')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addBooleanOption((o) => o.setName('enabled').setDescription('Enable or disable welcome cards'))
    .addChannelOption((o) => o.setName('channel').setDescription('Welcome channel'))
    .addStringOption((o) => o.setName('message').setDescription('Custom message ({user}, {server}, {count})'))
    .addBooleanOption((o) => o.setName('goodbye').setDescription('Also post a goodbye card when members leave')),

  new SlashCommandBuilder()
    .setName('rank')
    .setDescription('Check your (or a member\'s) server XP, level & rank')
    .addUserOption((o) => o.setName('member').setDescription('Member to check')),

  new SlashCommandBuilder()
    .setName('leaderboard')
    .setDescription('View the top 10 most active members by XP & level'),

  new SlashCommandBuilder()
    .setName('xp-config')
    .setDescription('Enable or disable the server XP & level-up system')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addBooleanOption((o) => o.setName('enabled').setDescription('Enable passive chat XP'))
    .addBooleanOption((o) => o.setName('announce').setDescription('Announce level-ups in chat')),

  new SlashCommandBuilder()
    .setName('poll')
    .setDescription('Create a live interactive button poll with real-time percentage bars')
    .addStringOption((o) => o.setName('question').setDescription('Poll question').setRequired(true))
    .addStringOption((o) => o.setName('option1').setDescription('Option 1').setRequired(true))
    .addStringOption((o) => o.setName('option2').setDescription('Option 2').setRequired(true))
    .addStringOption((o) => o.setName('option3').setDescription('Option 3 (optional)'))
    .addStringOption((o) => o.setName('option4').setDescription('Option 4 (optional)'))
    .addStringOption((o) => o.setName('option5').setDescription('Option 5 (optional)')),

  new SlashCommandBuilder()
    .setName('remind')
    .setDescription('Set a persistent reminder (survives bot restarts)')
    .addStringOption((o) => o.setName('duration').setDescription('e.g. 10m, 2h, 1d').setRequired(true))
    .addStringOption((o) => o.setName('message').setDescription('What to remind you about').setRequired(true))
].map((c) => c.toJSON());

const xpCooldowns = new Map();
function levelFromXp(xp) {
  return Math.floor(0.1 * Math.sqrt(Math.max(0, Number(xp) || 0)));
}
function xpForLevel(lvl) {
  return Math.ceil((lvl / 0.1) ** 2);
}
function buildPollEmbed(poll) {
  const votes = poll.votes || {};
  const counts = poll.options.map((_, idx) => Object.values(votes).filter((v) => v === idx).length);
  const total = counts.reduce((a, b) => a + b, 0);
  const lines = poll.options.map((opt, idx) => {
    const c = counts[idx];
    const pct = total > 0 ? Math.round((c / total) * 100) : 0;
    const filled = Math.round(pct / 10);
    const bar = '🟩'.repeat(filled) + '⬛'.repeat(10 - filled);
    return `**${idx + 1}. ${opt}**\n${bar} **${pct}%** (${c} vote${c === 1 ? '' : 's'})`;
  });
  return new EmbedBuilder()
    .setColor(0x47b840)
    .setTitle(`📊 ${poll.question}`)
    .setDescription(lines.join('\n\n'))
    .setFooter({ text: `Total votes: ${total} • Click a button below to vote or switch` })
    .setTimestamp(poll.createdAt);
}

async function sendModLog(guild, title, description, color = 0x47b840) {
  if (!db.modlogChannelId || !guild) return;
  try {
    const ch = await guild.channels.fetch(db.modlogChannelId).catch(() => null);
    if (!ch || ch.type !== ChannelType.GuildText) return;
    await ch.send({
      embeds: [new EmbedBuilder().setColor(color).setTitle(title).setDescription(description).setTimestamp()]
    });
  } catch {}
}

function buildGiveawayEmbed(gw, ended = false, winners = []) {
  const endSec = Math.floor(gw.endsAt / 1000);
  const reqs = [];
  if ((gw.minInvites || 0) > 0) reqs.push(`🎟️ At least **${gw.minInvites} server invite${gw.minInvites === 1 ? '' : 's'}**`);
  if (gw.requiredRoleId) reqs.push(`🛡️ Role: <@&${gw.requiredRoleId}>`);
  const reqBlock = reqs.length ? `\n• **Requirement:** ${reqs.join(' + ')}` : '';
  const extraNote = gw.description ? `${gw.description}\n\n` : '';
  const desc = ended
    ? `${extraNote}**Winner(s):** ${winners.length ? winners.map((id) => `<@${id}>`).join(', ') : 'No valid entries'}\n**Hosted by:** <@${gw.hostId}>${reqBlock}\n**Total Entries:** ${(gw.entries || []).length}`
    : `${extraNote}Click **🎉 Join Giveaway** below to enter!\n\n• **Ends:** <t:${endSec}:R> (<t:${endSec}:f>)\n• **Winners:** ${gw.winnersCount}${reqBlock}\n• **Hosted by:** <@${gw.hostId}>\n• **Entries:** ${(gw.entries || []).length}`;
  return new EmbedBuilder()
    .setColor(ended ? 0x55aaff : 0x47b840)
    .setTitle(ended ? `🎉 Giveaway Ended — ${gw.prize}` : `🎉 GIVEAWAY — ${gw.prize}`)
    .setDescription(desc)
    .setFooter({ text: formatGiveawayFooter(gw, ended) })
    .setTimestamp(gw.endsAt);
}

function buildGiveawayRow(gw, ended = false) {
  const count = (gw.entries || []).length;
  const row = new ActionRowBuilder().addComponents(
    new ButtonBuilder()
      .setCustomId(`gw_join_${gw.messageId}`)
      .setLabel(ended ? `Giveaway Ended (${count})` : `Join Giveaway (${count})`)
      .setEmoji('🎉')
      .setStyle(ended ? ButtonStyle.Secondary : ButtonStyle.Success)
      .setDisabled(ended)
  );
  if (!ended) {
    row.addComponents(
      new ButtonBuilder()
        .setCustomId('gw_invites')
        .setLabel('Check My Invites')
        .setEmoji('🔎')
        .setStyle(ButtonStyle.Secondary)
    );
  }
  return row;
}

function pickRandomWinners(entries, count) {
  const pool = [...new Set(entries)];
  const chosen = [];
  while (pool.length > 0 && chosen.length < count) {
    const idx = Math.floor(Math.random() * pool.length);
    chosen.push(pool.splice(idx, 1)[0]);
  }
  return chosen;
}

async function finalizeGiveaway(client, messageId) {
  const gw = db.giveaways[messageId];
  if (!gw || gw.ended) return null;
  gw.ended = true;
  const winners = pickRandomWinners(gw.entries || [], gw.winnersCount || 1);
  gw.winners = winners;
  saveData();
  scheduleRemoteGiveawaySync(client);

  try {
    const ch = await client.channels.fetch(gw.channelId).catch(() => null);
    if (ch && ch.type === ChannelType.GuildText) {
      const msg = await ch.messages.fetch(gw.messageId).catch(() => null);
      if (msg) {
        await msg.edit({ embeds: [buildGiveawayEmbed(gw, true, winners)], components: [buildGiveawayRow(gw, true)] });
      }
      if (winners.length) {
        await ch.send({
          content: `🎉 Congratulations ${winners.map((id) => `<@${id}>`).join(', ')}! You won **${gw.prize}**! (Hosted by <@${gw.hostId}> — open a ticket to claim!)`,
          allowedMentions: { users: [...new Set([...winners, gw.hostId].filter(Boolean))] }
        });
        for (const wid of winners) {
          const wUser = await client.users.fetch(wid).catch(() => null);
          if (wUser) {
            await wUser.send(`🎉 Congratulations! You won **${gw.prize}** in **VeltLauncher**! Open a ticket or DM staff to claim your prize.`).catch(() => {});
          }
        }
      } else {
        await ch.send(`Giveaway for **${gw.prize}** ended with no valid entries.`);
      }
    }
  } catch (e) {
    console.error('[Giveaway] Finalize error:', e.message);
  }
  return winners;
}

const spamTracker = new Map();
const stickyCooldown = new Map();

export function registerAllInOne(client) {
  stateClientRef = client;

  client.once('ready', async () => {
    for (const g of client.guilds.cache.values()) {
      await seedGuildInvites(g);
    }
    await hydrateRemoteGiveawayState(client).catch((e) =>
      console.error('[GiveawayState] Hydrate error:', e.message)
    );
  });

  client.on('inviteCreate', (invite) => {
    if (!invite.guild) return;
    const map = guildInviteCache.get(invite.guild.id) || new Map();
    map.set(invite.code, { uses: invite.uses || 0, inviterId: invite.inviterId || invite.inviter?.id || null });
    guildInviteCache.set(invite.guild.id, map);
  });

  client.on('inviteDelete', (invite) => {
    if (!invite.guild) return;
    guildInviteCache.get(invite.guild.id)?.delete(invite.code);
  });

  // Poll giveaways every 10s so giveaways finish automatically even across restarts
  setInterval(() => {
    const now = Date.now();
    for (const [id, gw] of Object.entries(db.giveaways)) {
      if (!gw.ended && gw.endsAt <= now) {
        finalizeGiveaway(client, id);
      }
    }
  }, 10_000);

  // AutoRole + Invite Tracking + ModLog on member join/leave
  client.on('guildMemberAdd', async (member) => {
    try {
      const prevCache = guildInviteCache.get(member.guild.id) || new Map();
      const freshInvites = await member.guild.invites.fetch().catch(() => null);
      if (freshInvites) {
        const nextCache = new Map();
        let matchedInviter = null;
        for (const inv of freshInvites.values()) {
          const inviterId = inv.inviterId || inv.inviter?.id || null;
          const prev = prevCache.get(inv.code);
          const uses = inv.uses || 0;
          if (!matchedInviter && inviterId && uses > (prev?.uses || 0)) {
            matchedInviter = inviterId;
          }
          nextCache.set(inv.code, { uses, inviterId });
        }
        guildInviteCache.set(member.guild.id, nextCache);
        if (matchedInviter && matchedInviter !== member.id) {
          db.inviteStats[matchedInviter] = (db.inviteStats[matchedInviter] || 0) + 1;
          saveData();
          scheduleRemoteGiveawaySync(client);
        }
      }
    } catch {}

    if (db.autoroleId) {
      const role = member.guild.roles.cache.get(db.autoroleId) || (await member.guild.roles.fetch(db.autoroleId).catch(() => null));
      if (role) await member.roles.add(role, 'VeltLauncher AutoRole').catch(() => {});
    }
    if (db.welcome?.enabled && db.welcome.channelId) {
      const wCh = await member.guild.channels.fetch(db.welcome.channelId).catch(() => null);
      if (wCh && wCh.type === ChannelType.GuildText) {
        const text = String(db.welcome.message || 'Welcome {user} to **{server}**!')
          .replace(/\{user\}/gi, `${member}`)
          .replace(/\{server\}/gi, member.guild.name)
          .replace(/\{count\}/gi, String(member.guild.memberCount));
        const wEmbed = new EmbedBuilder()
          .setColor(0x47b840)
          .setTitle(`👋 Welcome to ${member.guild.name}!`)
          .setDescription(text)
          .setThumbnail(member.user.displayAvatarURL({ size: 256 }))
          .setFooter({ text: `Member #${member.guild.memberCount}` })
          .setTimestamp();
        wCh.send({ content: `${member}`, embeds: [wEmbed] }).catch(() => {});
      }
    }
    sendModLog(
      member.guild,
      '📥 Member Joined',
      `${member} (\`${member.user.tag}\` · ID \`${member.id}\`)\nAccount created <t:${Math.floor(member.user.createdTimestamp / 1000)}:R>`,
      0x47b840
    );
  });

  client.on('guildMemberRemove', async (member) => {
    if (db.welcome?.enabled && db.welcome.goodbyeEnabled && db.welcome.channelId) {
      const wCh = await member.guild.channels.fetch(db.welcome.channelId).catch(() => null);
      if (wCh && wCh.type === ChannelType.GuildText) {
        wCh.send({
          embeds: [
            new EmbedBuilder()
              .setColor(0x777e8c)
              .setDescription(`👋 **${member.user?.tag || 'A member'}** left **${member.guild.name}** (${member.guild.memberCount} members left).`)
              .setTimestamp()
          ]
        }).catch(() => {});
      }
    }
    sendModLog(
      member.guild,
      '📤 Member Left',
      `**${member.user?.tag || member.id}** (ID \`${member.id}\`) left the server.`,
      0xe53935
    );
  });

  // Persistent reminder scheduler (checks every 15s)
  setInterval(async () => {
    if (!Array.isArray(db.reminders) || db.reminders.length === 0) return;
    const now = Date.now();
    const due = db.reminders.filter((r) => r.dueAt <= now);
    if (due.length === 0) return;
    db.reminders = db.reminders.filter((r) => r.dueAt > now);
    saveData();
    for (const r of due) {
      try {
        const ch = r.channelId ? await client.channels.fetch(r.channelId).catch(() => null) : null;
        if (ch && ch.type === ChannelType.GuildText) {
          await ch.send({
            content: `⏰ <@${r.userId}> **Reminder:** ${r.message}`,
            allowedMentions: { users: [r.userId] }
          });
        } else {
          const u = await client.users.fetch(r.userId).catch(() => null);
          if (u) await u.send(`⏰ **Reminder:** ${r.message}`).catch(() => {});
        }
      } catch {}
    }
  }, 15_000);

  // Dyno / Sapphire Message Audit Logs
  client.on('messageDelete', (message) => {
    if (!message.guild || message.author?.bot || !message.content) return;
    sendModLog(
      message.guild,
      '🗑️ Message Deleted',
      `**Author:** ${message.author}\n**Channel:** ${message.channel}\n**Content:** ${message.content.slice(0, 900)}`,
      0xe53935
    );
  });

  client.on('messageUpdate', (oldMsg, newMsg) => {
    if (!newMsg.guild || newMsg.author?.bot || oldMsg.content === newMsg.content) return;
    if (!oldMsg.content && !newMsg.content) return;
    sendModLog(
      newMsg.guild,
      '✏️ Message Edited',
      `**Author:** ${newMsg.author}\n**Channel:** ${newMsg.channel}\n**Before:** ${(oldMsg.content || '—').slice(0, 400)}\n**After:** ${(newMsg.content || '—').slice(0, 400)}`,
      0x47b840
    );
  });

  // AutoMod + AFK + Sticky Messages on messageCreate
  client.on('messageCreate', async (message) => {
    if (message.author.bot || !message.guild) return;

    // 0. Anti-Spam Honeypot / Trap Channel (Soft-Ban: ban + purge 1h messages + unban)
    const chName = (message.channel?.name || '').toLowerCase();
    if (/anti-spam-trap|spam-trap|honeypot|do-not-type/.test(chName)) {
      const isStaff =
        message.member?.permissions?.has(PermissionFlagsBits.Administrator) ||
        message.member?.permissions?.has(PermissionFlagsBits.BanMembers) ||
        message.member?.permissions?.has(PermissionFlagsBits.KickMembers);
      if (!isStaff) {
        const offender = message.author;
        const snippet = (message.content || '[attachment/embed]').slice(0, 300);
        await message.delete().catch(() => {});
        await offender
          .send(
            `⚠️ You were **soft-banned** (kicked and recent messages cleared) from **${message.guild.name}** because you sent a message in the **Anti-Spam Trap** channel. If your account was compromised, please secure it with 2FA before rejoining.`
          )
          .catch(() => {});
        try {
          await message.guild.members.ban(offender.id, {
            deleteMessageSeconds: 3600,
            reason: 'VeltLauncher Anti-Spam Trap triggered (soft-ban)'
          });
          await message.guild.members.unban(offender.id, 'VeltLauncher Anti-Spam Trap soft-ban complete');
          sendModLog(
            message.guild,
            '🍯 Anti-Spam Trap Triggered (Soft-Banned)',
            `**User:** ${offender.tag} (\`${offender.id}\`)\n**Channel:** ${message.channel}\n**Action:** Soft-banned (banned + purged last 1h of messages across server + immediately unbanned)\n**Message:** ${snippet}`,
            0xe53935
          );
        } catch (err) {
          await message.member?.kick('VeltLauncher Anti-Spam Trap triggered').catch(() => {});
          sendModLog(
            message.guild,
            '🍯 Anti-Spam Trap Triggered (Kicked)',
            `**User:** ${offender.tag} (\`${offender.id}\`)\n**Channel:** ${message.channel}\n**Message:** ${snippet}\n**Note:** ${err.message}`,
            0xe53935
          );
        }
        return;
      }
    }

    // 1. Clear AFK if author speaks; notify if author pings an AFK user
    if (db.afk[message.author.id]) {
      delete db.afk[message.author.id];
      saveData();
      message.reply({ content: `Welcome back ${message.author}! Your AFK status has been cleared.` }).then((m) => setTimeout(() => m.delete().catch(() => {}), 6000)).catch(() => {});
    }
    for (const [, user] of message.mentions.users) {
      const afkInfo = db.afk[user.id];
      if (afkInfo && user.id !== message.author.id) {
        const since = Math.floor(afkInfo.since / 1000);
        message.reply({ content: `💤 **${user.username}** is AFK: *${afkInfo.reason}* (<t:${since}:R>)` }).catch(() => {});
        break;
      }
    }

    // 2. Dyno-style AutoMod (skip Administrators)
    const isAdmin = message.member?.permissions?.has(PermissionFlagsBits.Administrator) ?? false;
    if (!isAdmin) {
      const content = message.content || '';
      if (db.automod.antiInvite && /(discord\.gg\/|discord\.com\/invite\/|discordapp\.com\/invite\/)/i.test(content)) {
        await message.delete().catch(() => {});
        message.channel.send(`${message.author}, external Discord invite links are not allowed here.`).then((m) => setTimeout(() => m.delete().catch(() => {}), 5000)).catch(() => {});
        sendModLog(message.guild, '🛡️ AutoMod: Invite Blocked', `Deleted invite link from ${message.author} in ${message.channel}`, 0xe53935);
        return;
      }
      if (db.automod.bannedWords.length > 0) {
        const lower = content.toLowerCase();
        const hit = db.automod.bannedWords.find((w) => w && lower.includes(w.toLowerCase()));
        if (hit) {
          await message.delete().catch(() => {});
          message.channel.send(`${message.author}, please watch your language.`).then((m) => setTimeout(() => m.delete().catch(() => {}), 5000)).catch(() => {});
          sendModLog(message.guild, '🛡️ AutoMod: Filtered Word', `Deleted message from ${message.author} in ${message.channel} (matched \`${hit}\`)`, 0xe53935);
          return;
        }
      }
      if (db.automod.antiCaps && content.length >= 12) {
        const letters = content.replace(/[^a-zA-Z]/g, '');
        const upper = letters.replace(/[^A-Z]/g, '');
        if (letters.length >= 10 && upper.length / letters.length > 0.75) {
          await message.delete().catch(() => {});
          message.channel.send(`${message.author}, please avoid excessive ALL CAPS.`).then((m) => setTimeout(() => m.delete().catch(() => {}), 5000)).catch(() => {});
          return;
        }
      }
      if (db.automod.antiSpam) {
        const now = Date.now();
        const times = (spamTracker.get(message.author.id) || []).filter((t) => now - t < 4000);
        times.push(now);
        spamTracker.set(message.author.id, times);
        if (times.length >= 5) {
          spamTracker.set(message.author.id, []);
          await message.delete().catch(() => {});
          await message.member?.timeout(60_000, 'VeltLauncher AutoMod: Anti-Spam').catch(() => {});
          message.channel.send(`🛡️ ${message.author} was timed out for **1 minute** for spamming.`).then((m) => setTimeout(() => m.delete().catch(() => {}), 7000)).catch(() => {});
          sendModLog(message.guild, '🛡️ AutoMod: Anti-Spam', `Timed out ${message.author} for 1m in ${message.channel}`, 0xe53935);
          return;
        }
      }
    }

    // 3. Sapphire-style Sticky Message (debounced 4s)
    const sticky = db.stickies[message.channel.id];
    if (sticky) {
      const last = stickyCooldown.get(message.channel.id) || 0;
      if (Date.now() - last > 4000) {
        stickyCooldown.set(message.channel.id, Date.now());
        if (sticky.lastMessageId) {
          const old = await message.channel.messages.fetch(sticky.lastMessageId).catch(() => null);
          if (old) await old.delete().catch(() => {});
        }
        const sent = await message.channel.send({
          embeds: [new EmbedBuilder().setColor(0x47b840).setDescription(`📌 ${sticky.text}`)]
        }).catch(() => null);
        if (sent) {
          sticky.lastMessageId = sent.id;
          saveData();
        }
      }
    }

    // 4. Passive Chat XP & Leveling (60s anti-spam cooldown)
    if (db.xpConfig?.enabled !== false && (message.content || '').trim().length >= 3) {
      const now = Date.now();
      const lastXp = xpCooldowns.get(message.author.id) || 0;
      if (now - lastXp >= 60_000) {
        xpCooldowns.set(message.author.id, now);
        const rec = db.xp[message.author.id] || { xp: 0, messages: 0, tag: message.author.username };
        const oldLvl = levelFromXp(rec.xp);
        const gain = 15 + Math.floor(Math.random() * 11);
        rec.xp += gain;
        rec.messages = (rec.messages || 0) + 1;
        rec.tag = message.author.username;
        db.xp[message.author.id] = rec;
        saveData();
        const newLvl = levelFromXp(rec.xp);
        if (newLvl > oldLvl && db.xpConfig?.announceLevelUp !== false) {
          const targetCh =
            (db.xpConfig?.levelUpChannelId && message.guild.channels.cache.get(db.xpConfig.levelUpChannelId)) ||
            message.guild.channels.cache.find((c) => c.isTextBased() && typeof c.name === 'string' && c.name.toLowerCase().includes('command')) ||
            message.channel;
          targetCh
            .send({
              embeds: [
                new EmbedBuilder()
                  .setColor(0x47b840)
                  .setDescription(`🎉 ${message.author} leveled up to **Level ${newLvl}**! (\`${rec.xp} XP\`)`)
              ]
            })
            .catch(() => {});
        }
      }
    }
  });
}

export async function handleAllInOneButton(interaction) {
  const { customId, guild, user } = interaction;

  // Interactive Poll Vote Button
  if (customId.startsWith('pollvote_')) {
    const parts = customId.split('_'); // pollvote_<pollId>_<optIdx>
    const pollId = parts[1];
    const optIdx = Number(parts[2]);
    const poll = db.polls?.[pollId];
    if (!poll || !Number.isInteger(optIdx) || optIdx < 0 || optIdx >= poll.options.length) {
      await interaction.reply({ content: 'This poll is no longer active.', ephemeral: true });
      return true;
    }
    poll.votes = poll.votes || {};
    poll.votes[user.id] = optIdx;
    saveData();
    await interaction.update({ embeds: [buildPollEmbed(poll)] });
    return true;
  }

  // Check My Invites Button
  if (customId === 'gw_invites') {
    const count = await getMemberInviteCount(guild, user.id);
    await interaction.reply({
      content: `🔎 You currently have **${count} invite${count === 1 ? '' : 's'}** in **${guild.name}**.\nTip: Right-click the server name → **Invite People** to share your invite link!`,
      ephemeral: true
    });
    return true;
  }

  // Giveaway Join / Leave Button (with invite & role eligibility checks)
  if (customId.startsWith('gw_join_')) {
    const msgId = customId.replace('gw_join_', '');
    const parsedFromEmbed = parseGiveawayFromMessage(interaction.message);
    let gw = db.giveaways[msgId];
    if (!gw) {
      gw = parsedFromEmbed;
      if (gw) {
        db.giveaways[gw.messageId] = gw;
        saveData();
      }
    } else if (parsedFromEmbed) {
      // Keep requirements synced if the giveaway embed was edited live
      let changed = false;
      if (gw.minInvites !== parsedFromEmbed.minInvites) {
        gw.minInvites = parsedFromEmbed.minInvites;
        changed = true;
      }
      if (gw.winnersCount !== parsedFromEmbed.winnersCount) {
        gw.winnersCount = parsedFromEmbed.winnersCount;
        changed = true;
      }
      if (gw.requiredRoleId !== parsedFromEmbed.requiredRoleId) {
        gw.requiredRoleId = parsedFromEmbed.requiredRoleId;
        changed = true;
      }
      if (changed) saveData();
    }
    if (!gw || gw.ended || gw.endsAt <= Date.now()) {
      if (gw && !gw.ended && gw.endsAt <= Date.now()) {
        finalizeGiveaway(interaction.client, gw.messageId).catch(() => {});
      }
      await interaction.reply({ content: 'This giveaway has already ended.', ephemeral: true });
      return true;
    }
    gw.entries = gw.entries || [];
    const idx = gw.entries.indexOf(user.id);
    let replyText;
    if (idx === -1) {
      const inviteCount = (gw.minInvites || 0) > 0 ? await getMemberInviteCount(guild, user.id) : 0;
      let memberRoleIds = [];
      if (gw.requiredRoleId) {
        const member = await guild.members.fetch(user.id).catch(() => null);
        memberRoleIds = member ? [...member.roles.cache.keys()] : [];
      }
      const check = checkGiveawayEligibility({ gw, inviteCount, memberRoleIds });
      if (!check.ok) {
        await interaction.reply({ content: `❌ ${check.reason}`, ephemeral: true });
        return true;
      }
      gw.entries.push(user.id);
      replyText = `🎉 You entered the giveaway for **${gw.prize}**!${(gw.minInvites || 0) > 0 ? ` (${inviteCount}/${gw.minInvites} invites verified ✅)` : ''} Good luck!`;
    } else {
      gw.entries.splice(idx, 1);
      replyText = `You left the giveaway for **${gw.prize}**.`;
    }
    saveData();
    scheduleRemoteGiveawaySync(interaction.client);
    await interaction.update({ embeds: [buildGiveawayEmbed(gw, false)], components: [buildGiveawayRow(gw, false)] });
    await interaction.followUp({ content: replyText, ephemeral: true });
    return true;
  }

  // Sapphire Self-Role Panel Button
  if (customId.startsWith('rolebtn_')) {
    const roleId = customId.replace('rolebtn_', '');
    const member = await guild.members.fetch(user.id);
    const role = guild.roles.cache.get(roleId) || (await guild.roles.fetch(roleId).catch(() => null));
    if (!role) {
      await interaction.reply({ content: 'That role no longer exists.', ephemeral: true });
      return true;
    }
    if (member.roles.cache.has(roleId)) {
      await member.roles.remove(role);
      await interaction.reply({ content: `Removed role **${role.name}**.`, ephemeral: true });
    } else {
      await member.roles.add(role);
      await interaction.reply({ content: `Added role **${role.name}**!`, ephemeral: true });
    }
    return true;
  }

  return false;
}

export async function handleAllInOneCommand(interaction, client) {
  const { commandName, guild } = interaction;

  if (commandName === 'warn') {
    const user = interaction.options.getUser('member', true);
    const reason = interaction.options.getString('reason', true);
    if (!db.warnings[user.id]) db.warnings[user.id] = [];
    db.warnings[user.id].push({ reason, by: interaction.user.id, at: Date.now() });
    saveData();
    const count = db.warnings[user.id].length;
    await user.send(`⚠️ You were warned in **${guild.name}**: ${reason} (Total warnings: ${count})`).catch(() => {});
    await interaction.reply({ content: `⚠️ Warned **${user.tag}** (${count} total warning${count === 1 ? '' : 's'}): *${reason}*` });
    sendModLog(guild, '⚠️ Member Warned', `**User:** ${user}\n**By:** ${interaction.user}\n**Reason:** ${reason}\n**Total Warnings:** ${count}`, 0x47b840);
    return true;
  }

  if (commandName === 'warnings') {
    const user = interaction.options.getUser('member', true);
    const list = db.warnings[user.id] || [];
    const lines = list.map((w, i) => `**#${i + 1}** — ${w.reason} *(by <@${w.by}> · <t:${Math.floor(w.at / 1000)}:R>)*`);
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`⚠️ Warnings for ${user.tag}`)
      .setDescription(lines.length ? lines.join('\n') : 'No warnings on record.');
    await interaction.reply({ embeds: [embed], ephemeral: true });
    return true;
  }

  if (commandName === 'clearwarnings') {
    const user = interaction.options.getUser('member', true);
    const count = (db.warnings[user.id] || []).length;
    delete db.warnings[user.id];
    saveData();
    await interaction.reply({ content: `Cleared **${count}** warning(s) for **${user.tag}**.`, ephemeral: true });
    return true;
  }

  if (commandName === 'unban') {
    const uid = interaction.options.getString('userid', true).trim();
    const reason = interaction.options.getString('reason') || 'Unbanned via VeltLauncher';
    await guild.members.unban(uid, reason);
    await interaction.reply({ content: `✅ Unbanned user ID \`${uid}\` (${reason}).` });
    sendModLog(guild, '✅ Member Unbanned', `**User ID:** \`${uid}\`\n**By:** ${interaction.user}\n**Reason:** ${reason}`, 0x47b840);
    return true;
  }

  if (commandName === 'untimeout') {
    const user = interaction.options.getUser('member', true);
    const member = await guild.members.fetch(user.id);
    await member.timeout(null, 'Timeout removed via VeltLauncher');
    await interaction.reply({ content: `✅ Removed timeout from **${user.tag}**.` });
    return true;
  }

  if (commandName === 'slowmode') {
    const sec = interaction.options.getInteger('seconds', true);
    const ch = interaction.options.getChannel('channel') || interaction.channel;
    await ch.setRateLimitPerUser(sec, `Slowmode set by ${interaction.user.tag}`);
    await interaction.reply({ content: sec === 0 ? `Disabled slowmode in ${ch}.` : `Set slowmode in ${ch} to **${sec}s**.`, ephemeral: true });
    return true;
  }

  if (commandName === 'nick') {
    const user = interaction.options.getUser('member', true);
    const nick = interaction.options.getString('nickname') || null;
    const member = await guild.members.fetch(user.id);
    await member.setNickname(nick);
    await interaction.reply({ content: nick ? `Updated **${user.tag}** nickname to **${nick}**.` : `Reset nickname for **${user.tag}**.`, ephemeral: true });
    return true;
  }

  if (commandName === 'whois') {
    const user = interaction.options.getUser('member') || interaction.user;
    const member = await guild.members.fetch(user.id).catch(() => null);
    const warns = (db.warnings[user.id] || []).length;
    const roles = member ? member.roles.cache.filter((r) => r.id !== guild.id).map((r) => `${r}`).slice(0, 15).join(' ') || 'None' : '—';
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`👤 ${user.tag}`)
      .setThumbnail(user.displayAvatarURL({ size: 256 }))
      .addFields(
        { name: 'User ID', value: `\`${user.id}\``, inline: true },
        { name: 'Warnings', value: String(warns), inline: true },
        { name: 'Created', value: `<t:${Math.floor(user.createdTimestamp / 1000)}:R>`, inline: true },
        { name: 'Joined Server', value: member?.joinedTimestamp ? `<t:${Math.floor(member.joinedTimestamp / 1000)}:R>` : '—', inline: true },
        { name: 'Roles', value: roles }
      );
    await interaction.reply({ embeds: [embed], ephemeral: true });
    return true;
  }

  if (commandName === 'afk') {
    const reason = interaction.options.getString('reason') || 'AFK';
    db.afk[interaction.user.id] = { reason, since: Date.now() };
    saveData();
    await interaction.reply({ content: `💤 Set your AFK status: *${reason}*`, ephemeral: true });
    return true;
  }

  if (commandName === 'autorole') {
    const role = interaction.options.getRole('role');
    db.autoroleId = role ? role.id : null;
    saveData();
    await interaction.reply({
      content: role ? `✅ New members will automatically receive ${role}.` : 'Disabled AutoRole.',
      ephemeral: true
    });
    return true;
  }

  if (commandName === 'modlog') {
    const ch = interaction.options.getChannel('channel');
    db.modlogChannelId = ch ? ch.id : null;
    saveData();
    await interaction.reply({
      content: ch ? `✅ Audit & mod logs will now be posted in ${ch}.` : 'Disabled mod logs.',
      ephemeral: true
    });
    return true;
  }

  if (commandName === 'automod') {
    const ai = interaction.options.getBoolean('anti_invite');
    const as = interaction.options.getBoolean('anti_spam');
    const ac = interaction.options.getBoolean('anti_caps');
    const addW = interaction.options.getString('add_word')?.trim();
    const remW = interaction.options.getString('remove_word')?.trim();
    if (ai !== null) db.automod.antiInvite = ai;
    if (as !== null) db.automod.antiSpam = as;
    if (ac !== null) db.automod.antiCaps = ac;
    if (addW && !db.automod.bannedWords.includes(addW.toLowerCase())) db.automod.bannedWords.push(addW.toLowerCase());
    if (remW) db.automod.bannedWords = db.automod.bannedWords.filter((w) => w !== remW.toLowerCase());
    saveData();
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle('🛡️ VeltLauncher AutoMod Settings')
      .addFields(
        { name: 'Anti-Invite', value: db.automod.antiInvite ? '✅ ON' : '❌ OFF', inline: true },
        { name: 'Anti-Spam', value: db.automod.antiSpam ? '✅ ON' : '❌ OFF', inline: true },
        { name: 'Anti-Caps', value: db.automod.antiCaps ? '✅ ON' : '❌ OFF', inline: true },
        { name: 'Filtered Words', value: db.automod.bannedWords.length ? db.automod.bannedWords.join(', ') : 'None' }
      );
    await interaction.reply({ embeds: [embed], ephemeral: true });
    return true;
  }

  if (commandName === 'giveaway-start') {
    const prize = interaction.options.getString('prize', true);
    const durStr = interaction.options.getString('duration', true);
    const winnersCount = interaction.options.getInteger('winners', true);
    const minInvites = interaction.options.getInteger('min_invites') || 0;
    const requiredRole = interaction.options.getRole('required_role');
    const ping = interaction.options.getString('ping') || 'none';
    const description = interaction.options.getString('description')?.replace(/\\n/g, '\n') || null;
    const ch = interaction.options.getChannel('channel') || (await ensureGiveawaysChannel(guild, client.user.id));
    const ms = parseDurationMs(durStr);
    if (!ms || ms < 5000) {
      await interaction.reply({ content: 'Invalid duration. Use formats like `30s`, `10m`, `12h`, `2d`, `7d`.', ephemeral: true });
      return true;
    }
    const gw = {
      messageId: 'pending',
      channelId: ch.id,
      prize,
      description,
      winnersCount,
      minInvites,
      requiredRoleId: requiredRole?.id || null,
      hostId: interaction.user.id,
      endsAt: Date.now() + ms,
      entries: [],
      ended: false,
      winners: []
    };
    const content =
      ping === 'everyone'
        ? `@everyone 🎉 **NEW GIVEAWAY — ${prize}!**`
        : ping === 'here'
          ? `@here 🎉 **NEW GIVEAWAY — ${prize}!**`
          : undefined;
    const allowedMentions =
      ping === 'everyone' || ping === 'here' ? { parse: ['everyone'] } : undefined;
    const msg = await ch.send({
      content,
      allowedMentions,
      embeds: [buildGiveawayEmbed(gw, false)],
      components: [buildGiveawayRow(gw, false)]
    });
    gw.messageId = msg.id;
    await msg.edit({
      content,
      allowedMentions,
      embeds: [buildGiveawayEmbed(gw, false)],
      components: [buildGiveawayRow(gw, false)]
    });
    db.giveaways[msg.id] = gw;
    saveData();
    scheduleRemoteGiveawaySync(client);
    await interaction.reply({
      content: `🎉 Giveaway started in ${ch}! (ID: \`${msg.id}\`${minInvites > 0 ? ` · Min ${minInvites} invites` : ''})`,
      ephemeral: true
    });
    return true;
  }

  if (commandName === 'giveaway-list') {
    const active = Object.values(db.giveaways)
      .filter((gw) => gw && !gw.ended && gw.endsAt > Date.now())
      .sort((a, b) => a.endsAt - b.endsAt);
    if (!active.length) {
      await interaction.reply({ content: 'No active giveaways right now.', ephemeral: true });
      return true;
    }
    const lines = active.map((gw) => {
      const req = (gw.minInvites || 0) > 0 ? ` · Min **${gw.minInvites}** invites` : '';
      return `• **${gw.prize}** in <#${gw.channelId}> — **${(gw.entries || []).length}** entries${req} · Ends <t:${Math.floor(gw.endsAt / 1000)}:R>\n  ID: \`${gw.messageId}\``;
    });
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`🎉 Active Giveaways (${active.length})`)
      .setDescription(lines.join('\n\n'));
    await interaction.reply({ embeds: [embed], ephemeral: true });
    return true;
  }

  if (commandName === 'giveaway-end') {
    const msgId = interaction.options.getString('message_id', true).trim();
    if (!db.giveaways[msgId]) {
      await interaction.reply({ content: 'Giveaway not found for that message ID.', ephemeral: true });
      return true;
    }
    await finalizeGiveaway(client, msgId);
    await interaction.reply({ content: `✅ Ended giveaway \`${msgId}\` and announced the winner(s).`, ephemeral: true });
    return true;
  }

  if (commandName === 'giveaway-reroll') {
    const msgId = interaction.options.getString('message_id', true).trim();
    const gw = db.giveaways[msgId];
    if (!gw || !(gw.entries || []).length) {
      await interaction.reply({ content: 'Giveaway not found or has no entries to reroll.', ephemeral: true });
      return true;
    }
    const prevWinners = new Set(gw.winners || []);
    const freshPool = gw.entries.filter((id) => !prevWinners.has(id));
    const winners = pickRandomWinners(freshPool.length ? freshPool : gw.entries, gw.winnersCount || 1);
    gw.winners = [...new Set([...(gw.winners || []), ...winners])];
    saveData();
    scheduleRemoteGiveawaySync(client);
    const ch = await client.channels.fetch(gw.channelId).catch(() => null);
    if (ch && ch.type === ChannelType.GuildText) {
      await ch.send({
        content: `🎉 **Reroll Winner(s)** for **${gw.prize}**: ${winners.map((id) => `<@${id}>`).join(', ')}!`,
        allowedMentions: { users: winners }
      });
    }
    await interaction.reply({ content: `✅ Rerolled winner(s) for \`${msgId}\`.`, ephemeral: true });
    return true;
  }

  if (commandName === 'invites') {
    const target = interaction.options.getUser('member') || interaction.user;
    const count = await getMemberInviteCount(guild, target.id);
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`🎟️ Invites — ${target.tag}`)
      .setDescription(`${target} currently has **${count} invite${count === 1 ? '' : 's'}** in **${guild.name}**.`)
      .setThumbnail(target.displayAvatarURL({ size: 128 }));
    await interaction.reply({ embeds: [embed], ephemeral: true });
    return true;
  }

  if (commandName === 'rolepanel-create') {
    const title = interaction.options.getString('title', true);
    const desc = interaction.options.getString('description', true).replace(/\\n/g, '\n');
    const roles = ['role1', 'role2', 'role3', 'role4', 'role5']
      .map((k) => interaction.options.getRole(k))
      .filter(Boolean);
    const row = new ActionRowBuilder().addComponents(
      roles.map((r) => new ButtonBuilder().setCustomId(`rolebtn_${r.id}`).setLabel(r.name).setStyle(ButtonStyle.Secondary))
    );
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(title)
      .setDescription(desc)
      .setFooter({ text: 'Click a button below to add or remove a role' });
    await interaction.channel.send({ embeds: [embed], components: [row] });
    await interaction.reply({ content: `✅ Created role panel with ${roles.length} role button(s).`, ephemeral: true });
    return true;
  }

  if (commandName === 'embed') {
    const title = interaction.options.getString('title', true);
    const desc = interaction.options.getString('description', true).replace(/\\n/g, '\n');
    const colorHex = interaction.options.getString('color') || '#47B840';
    const footer = interaction.options.getString('footer');
    const image = interaction.options.getString('image');
    const ch = interaction.options.getChannel('channel') || interaction.channel;
    const colorNum = parseInt(colorHex.replace('#', ''), 16);
    const embed = new EmbedBuilder()
      .setColor(Number.isNaN(colorNum) ? 0x47b840 : colorNum)
      .setTitle(title)
      .setDescription(desc)
      .setTimestamp();
    if (footer) embed.setFooter({ text: footer });
    if (image) embed.setImage(image);
    await ch.send({ embeds: [embed] });
    await interaction.reply({ content: `✅ Posted custom embed in ${ch}.`, ephemeral: true });
    return true;
  }

  if (commandName === 'sticky-set') {
    const text = interaction.options.getString('message', true);
    const sent = await interaction.channel.send({
      embeds: [new EmbedBuilder().setColor(0x47b840).setDescription(`📌 ${text}`)]
    });
    db.stickies[interaction.channel.id] = { text, lastMessageId: sent.id };
    saveData();
    await interaction.reply({ content: '📌 Sticky message enabled for this channel.', ephemeral: true });
    return true;
  }

  if (commandName === 'sticky-remove') {
    const existing = db.stickies[interaction.channel.id];
    if (existing?.lastMessageId) {
      const old = await interaction.channel.messages.fetch(existing.lastMessageId).catch(() => null);
      if (old) await old.delete().catch(() => {});
    }
    delete db.stickies[interaction.channel.id];
    saveData();
    await interaction.reply({ content: 'Removed sticky message from this channel.', ephemeral: true });
    return true;
  }

  if (commandName === 'welcome-config') {
    const enabled = interaction.options.getBoolean('enabled');
    const ch = interaction.options.getChannel('channel');
    const msg = interaction.options.getString('message');
    const goodbye = interaction.options.getBoolean('goodbye');
    if (enabled !== null) db.welcome.enabled = enabled;
    if (ch) db.welcome.channelId = ch.id;
    if (msg) db.welcome.message = msg.slice(0, 600);
    if (goodbye !== null) db.welcome.goodbyeEnabled = goodbye;
    saveData();
    await interaction.reply({
      content: `✅ Welcome cards **${db.welcome.enabled ? 'enabled' : 'disabled'}** · Channel: ${db.welcome.channelId ? `<#${db.welcome.channelId}>` : 'not set'} · Goodbye: **${db.welcome.goodbyeEnabled ? 'on' : 'off'}**.`,
      ephemeral: true
    });
    return true;
  }

  if (commandName === 'rank') {
    const target = interaction.options.getUser('member') || interaction.user;
    const rec = db.xp?.[target.id] || { xp: 0, messages: 0 };
    const lvl = levelFromXp(rec.xp);
    const curFloor = xpForLevel(lvl);
    const nextFloor = xpForLevel(lvl + 1);
    const progress = Math.max(0, Math.min(1, (rec.xp - curFloor) / Math.max(1, nextFloor - curFloor)));
    const bar = '🟩'.repeat(Math.round(progress * 10)) + '⬛'.repeat(10 - Math.round(progress * 10));
    const sorted = Object.entries(db.xp || {}).sort((a, b) => (b[1]?.xp || 0) - (a[1]?.xp || 0));
    const rankPos = sorted.findIndex(([id]) => id === target.id) + 1;
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`🏅 Rank — ${target.username}`)
      .setThumbnail(target.displayAvatarURL({ size: 128 }))
      .setDescription(
        [
          `**Rank:** ${rankPos > 0 ? `#${rankPos}` : 'Unranked'} · **Level:** \`${lvl}\` · **XP:** \`${rec.xp}\``,
          `${bar} \`${rec.xp - curFloor} / ${nextFloor - curFloor} XP\` to Level ${lvl + 1}`,
          `**Messages counted:** \`${rec.messages || 0}\``
        ].join('\n')
      );
    await interaction.reply({ embeds: [embed] });
    return true;
  }

  if (commandName === 'leaderboard') {
    const sorted = Object.entries(db.xp || {})
      .sort((a, b) => (b[1]?.xp || 0) - (a[1]?.xp || 0))
      .slice(0, 10);
    if (sorted.length === 0) {
      await interaction.reply({ content: 'No XP recorded yet — start chatting to climb the leaderboard!', ephemeral: true });
      return true;
    }
    const medals = ['🥇', '🥈', '🥉'];
    const lines = sorted.map(([id, rec], i) => `${medals[i] || `**#${i + 1}**`} <@${id}> — Level **${levelFromXp(rec.xp)}** (\`${rec.xp} XP\`)`);
    const embed = new EmbedBuilder()
      .setColor(0x47b840)
      .setTitle(`🏆 ${guild.name} — Top Active Members`)
      .setDescription(lines.join('\n'))
      .setTimestamp();
    await interaction.reply({ embeds: [embed] });
    return true;
  }

  if (commandName === 'xp-config') {
    const enabled = interaction.options.getBoolean('enabled');
    const announce = interaction.options.getBoolean('announce');
    if (enabled !== null) db.xpConfig.enabled = enabled;
    if (announce !== null) db.xpConfig.announceLevelUp = announce;
    saveData();
    await interaction.reply({
      content: `✅ XP System: **${db.xpConfig.enabled ? 'ON' : 'OFF'}** · Level-Up Announcements: **${db.xpConfig.announceLevelUp ? 'ON' : 'OFF'}**.`,
      ephemeral: true
    });
    return true;
  }

  if (commandName === 'poll') {
    const question = interaction.options.getString('question', true).trim();
    const options = ['option1', 'option2', 'option3', 'option4', 'option5']
      .map((k) => interaction.options.getString(k)?.trim())
      .filter(Boolean);
    const pollId = Date.now().toString(36);
    const poll = { id: pollId, question, options, votes: {}, createdAt: Date.now(), authorId: interaction.user.id };
    db.polls[pollId] = poll;
    saveData();
    const row = new ActionRowBuilder().addComponents(
      options.map((opt, idx) =>
        new ButtonBuilder()
          .setCustomId(`pollvote_${pollId}_${idx}`)
          .setLabel(`${idx + 1}. ${opt.slice(0, 68)}`)
          .setStyle(ButtonStyle.Secondary)
      )
    );
    await interaction.reply({ embeds: [buildPollEmbed(poll)], components: [row] });
    return true;
  }

  if (commandName === 'remind') {
    const durStr = interaction.options.getString('duration', true).trim();
    const msg = interaction.options.getString('message', true).trim().slice(0, 400);
    const durMs = parseDurationMs(durStr);
    if (!durMs || durMs < 10_000 || durMs > 90 * 86_400_000) {
      await interaction.reply({ content: 'Invalid duration. Try `10m`, `2h`, or `3d`.', ephemeral: true });
      return true;
    }
    const dueAt = Date.now() + durMs;
    db.reminders.push({ id: Date.now().toString(36), userId: interaction.user.id, channelId: interaction.channel.id, message: msg, dueAt });
    saveData();
    await interaction.reply({ content: `⏰ Got it! I'll remind you <t:${Math.floor(dueAt / 1000)}:R>: **${msg}**`, ephemeral: true });
    return true;
  }

  return false;
}
