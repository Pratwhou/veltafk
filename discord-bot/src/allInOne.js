import fs from 'node:fs';
import path from 'node:path';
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

function loadData() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
      return {
        warnings: parsed.warnings || {},
        giveaways: parsed.giveaways || {},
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
        afk: parsed.afk || {}
      };
    }
  } catch {}
  return {
    warnings: {},
    giveaways: {},
    automod: { antiInvite: true, antiSpam: true, antiCaps: false, bannedWords: [] },
    autoroleId: null,
    modlogChannelId: null,
    stickies: {},
    afk: {}
  };
}

let db = loadData();
function saveData() {
  try {
    fs.writeFileSync(DATA_FILE, JSON.stringify(db, null, 2));
  } catch (e) {
    console.error('[AllInOne] Save error:', e.message);
  }
}

export function parseDurationMs(input) {
  const m = String(input || '').trim().toLowerCase().match(/^(\d+)\s*(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)$/);
  if (!m) return null;
  const val = Number(m[1]);
  const u = m[2];
  if (u.startsWith('s')) return val * 1000;
  if (u.startsWith('m')) return val * 60 * 1000;
  if (u.startsWith('h')) return val * 3600 * 1000;
  if (u.startsWith('d')) return val * 86400 * 1000;
  return null;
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

  // ---- GIVEAWAYBOT: Interactive Giveaways ----
  new SlashCommandBuilder()
    .setName('giveaway-start')
    .setDescription('[Giveaway] Start an interactive button giveaway')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addStringOption((o) => o.setName('prize').setDescription('Prize (e.g. VeltLauncher Monthly Key)').setRequired(true))
    .addStringOption((o) => o.setName('duration').setDescription('Duration (e.g. 30m, 2h, 1d, 7d)').setRequired(true))
    .addIntegerOption((o) => o.setName('winners').setDescription('Number of winners (1-20)').setMinValue(1).setMaxValue(20).setRequired(true))
    .addChannelOption((o) => o.setName('channel').setDescription('Channel to host in (defaults to current)')),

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
    .addStringOption((o) => o.setName('color').setDescription('Hex color e.g. #e5a00d'))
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
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageMessages)
].map((c) => c.toJSON());

async function sendModLog(guild, title, description, color = 0xe5a00d) {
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
  const desc = ended
    ? `**Winner(s):** ${winners.length ? winners.map((id) => `<@${id}>`).join(', ') : 'No valid entries'}\n**Hosted by:** <@${gw.hostId}>\n**Total Entries:** ${gw.entries.length}`
    : `Click **🎉 Join Giveaway** below to enter!\n\n• **Ends:** <t:${endSec}:R> (<t:${endSec}:f>)\n• **Winners:** ${gw.winnersCount}\n• **Hosted by:** <@${gw.hostId}>\n• **Entries:** ${gw.entries.length}`;
  return new EmbedBuilder()
    .setColor(ended ? 0x5865f2 : 0xe5a00d)
    .setTitle(ended ? `🎉 Giveaway Ended — ${gw.prize}` : `🎉 GIVEAWAY — ${gw.prize}`)
    .setDescription(desc)
    .setFooter({ text: ended ? `Ended · ID: ${gw.messageId}` : `Ends at · ID: ${gw.messageId}` })
    .setTimestamp(gw.endsAt);
}

function buildGiveawayRow(gw, ended = false) {
  return new ActionRowBuilder().addComponents(
    new ButtonBuilder()
      .setCustomId(`gw_join_${gw.messageId}`)
      .setLabel(ended ? `Giveaway Ended (${gw.entries.length})` : `Join Giveaway (${gw.entries.length})`)
      .setEmoji('🎉')
      .setStyle(ended ? ButtonStyle.Secondary : ButtonStyle.Success)
      .setDisabled(ended)
  );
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
  const winners = pickRandomWinners(gw.entries, gw.winnersCount);
  gw.winners = winners;
  saveData();

  try {
    const ch = await client.channels.fetch(gw.channelId).catch(() => null);
    if (ch && ch.type === ChannelType.GuildText) {
      const msg = await ch.messages.fetch(gw.messageId).catch(() => null);
      if (msg) {
        await msg.edit({ embeds: [buildGiveawayEmbed(gw, true, winners)], components: [buildGiveawayRow(gw, true)] });
      }
      if (winners.length) {
        await ch.send({
          content: `🎉 Congratulations ${winners.map((id) => `<@${id}>`).join(', ')}! You won **${gw.prize}**!`,
          allowedMentions: { users: winners }
        });
      } else {
        await ch.send(`Giveaway for **${gw.prize}** ended with no entries.`);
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
  // Poll giveaways every 10s so giveaways finish automatically even across restarts
  setInterval(() => {
    const now = Date.now();
    for (const [id, gw] of Object.entries(db.giveaways)) {
      if (!gw.ended && gw.endsAt <= now) {
        finalizeGiveaway(client, id);
      }
    }
  }, 10_000);

  // AutoRole + ModLog on member join/leave
  client.on('guildMemberAdd', async (member) => {
    if (db.autoroleId) {
      const role = member.guild.roles.cache.get(db.autoroleId) || (await member.guild.roles.fetch(db.autoroleId).catch(() => null));
      if (role) await member.roles.add(role, 'VeltLauncher AutoRole').catch(() => {});
    }
    sendModLog(
      member.guild,
      '📥 Member Joined',
      `${member} (\`${member.user.tag}\` · ID \`${member.id}\`)\nAccount created <t:${Math.floor(member.user.createdTimestamp / 1000)}:R>`,
      0x3ba55c
    );
  });

  client.on('guildMemberRemove', (member) => {
    sendModLog(
      member.guild,
      '📤 Member Left',
      `**${member.user?.tag || member.id}** (ID \`${member.id}\`) left the server.`,
      0xed4245
    );
  });

  // Dyno / Sapphire Message Audit Logs
  client.on('messageDelete', (message) => {
    if (!message.guild || message.author?.bot || !message.content) return;
    sendModLog(
      message.guild,
      '🗑️ Message Deleted',
      `**Author:** ${message.author}\n**Channel:** ${message.channel}\n**Content:** ${message.content.slice(0, 900)}`,
      0xed4245
    );
  });

  client.on('messageUpdate', (oldMsg, newMsg) => {
    if (!newMsg.guild || newMsg.author?.bot || oldMsg.content === newMsg.content) return;
    if (!oldMsg.content && !newMsg.content) return;
    sendModLog(
      newMsg.guild,
      '✏️ Message Edited',
      `**Author:** ${newMsg.author}\n**Channel:** ${newMsg.channel}\n**Before:** ${(oldMsg.content || '—').slice(0, 400)}\n**After:** ${(newMsg.content || '—').slice(0, 400)}`,
      0xe5a00d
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
            0xed4245
          );
        } catch (err) {
          await message.member?.kick('VeltLauncher Anti-Spam Trap triggered').catch(() => {});
          sendModLog(
            message.guild,
            '🍯 Anti-Spam Trap Triggered (Kicked)',
            `**User:** ${offender.tag} (\`${offender.id}\`)\n**Channel:** ${message.channel}\n**Message:** ${snippet}\n**Note:** ${err.message}`,
            0xed4245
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
        sendModLog(message.guild, '🛡️ AutoMod: Invite Blocked', `Deleted invite link from ${message.author} in ${message.channel}`, 0xed4245);
        return;
      }
      if (db.automod.bannedWords.length > 0) {
        const lower = content.toLowerCase();
        const hit = db.automod.bannedWords.find((w) => w && lower.includes(w.toLowerCase()));
        if (hit) {
          await message.delete().catch(() => {});
          message.channel.send(`${message.author}, please watch your language.`).then((m) => setTimeout(() => m.delete().catch(() => {}), 5000)).catch(() => {});
          sendModLog(message.guild, '🛡️ AutoMod: Filtered Word', `Deleted message from ${message.author} in ${message.channel} (matched \`${hit}\`)`, 0xed4245);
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
          sendModLog(message.guild, '🛡️ AutoMod: Anti-Spam', `Timed out ${message.author} for 1m in ${message.channel}`, 0xed4245);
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
          embeds: [new EmbedBuilder().setColor(0xe5a00d).setDescription(`📌 ${sticky.text}`)]
        }).catch(() => null);
        if (sent) {
          sticky.lastMessageId = sent.id;
          saveData();
        }
      }
    }
  });
}

export async function handleAllInOneButton(interaction) {
  const { customId, guild, user } = interaction;

  // Giveaway Join / Leave Button
  if (customId.startsWith('gw_join_')) {
    const msgId = customId.replace('gw_join_', '');
    const gw = db.giveaways[msgId];
    if (!gw || gw.ended) {
      await interaction.reply({ content: 'This giveaway has already ended.', ephemeral: true });
      return true;
    }
    const idx = gw.entries.indexOf(user.id);
    let replyText;
    if (idx === -1) {
      gw.entries.push(user.id);
      replyText = `🎉 You entered the giveaway for **${gw.prize}**! Good luck!`;
    } else {
      gw.entries.splice(idx, 1);
      replyText = `You left the giveaway for **${gw.prize}**.`;
    }
    saveData();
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
    sendModLog(guild, '⚠️ Member Warned', `**User:** ${user}\n**By:** ${interaction.user}\n**Reason:** ${reason}\n**Total Warnings:** ${count}`, 0xe5a00d);
    return true;
  }

  if (commandName === 'warnings') {
    const user = interaction.options.getUser('member', true);
    const list = db.warnings[user.id] || [];
    const lines = list.map((w, i) => `**#${i + 1}** — ${w.reason} *(by <@${w.by}> · <t:${Math.floor(w.at / 1000)}:R>)*`);
    const embed = new EmbedBuilder()
      .setColor(0xe5a00d)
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
    sendModLog(guild, '✅ Member Unbanned', `**User ID:** \`${uid}\`\n**By:** ${interaction.user}\n**Reason:** ${reason}`, 0x3ba55c);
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
      .setColor(0xe5a00d)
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
      .setColor(0xe5a00d)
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
    const ch = interaction.options.getChannel('channel') || interaction.channel;
    const ms = parseDurationMs(durStr);
    if (!ms || ms < 5000) {
      await interaction.reply({ content: 'Invalid duration. Use formats like `30s`, `10m`, `2h`, `3d`.', ephemeral: true });
      return true;
    }
    const gw = {
      messageId: 'pending',
      channelId: ch.id,
      prize,
      winnersCount,
      hostId: interaction.user.id,
      endsAt: Date.now() + ms,
      entries: [],
      ended: false,
      winners: []
    };
    const msg = await ch.send({ embeds: [buildGiveawayEmbed(gw, false)], components: [buildGiveawayRow(gw, false)] });
    gw.messageId = msg.id;
    await msg.edit({ embeds: [buildGiveawayEmbed(gw, false)], components: [buildGiveawayRow(gw, false)] });
    db.giveaways[msg.id] = gw;
    saveData();
    await interaction.reply({ content: `🎉 Giveaway started in ${ch}! (Message ID: \`${msg.id}\`)`, ephemeral: true });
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
    if (!gw || !gw.entries.length) {
      await interaction.reply({ content: 'Giveaway not found or has no entries to reroll.', ephemeral: true });
      return true;
    }
    const winners = pickRandomWinners(gw.entries, gw.winnersCount);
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
      .setColor(0xe5a00d)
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
    const colorHex = interaction.options.getString('color') || '#e5a00d';
    const footer = interaction.options.getString('footer');
    const image = interaction.options.getString('image');
    const ch = interaction.options.getChannel('channel') || interaction.channel;
    const colorNum = parseInt(colorHex.replace('#', ''), 16);
    const embed = new EmbedBuilder()
      .setColor(Number.isNaN(colorNum) ? 0xe5a00d : colorNum)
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
      embeds: [new EmbedBuilder().setColor(0xe5a00d).setDescription(`📌 ${text}`)]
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

  return false;
}
