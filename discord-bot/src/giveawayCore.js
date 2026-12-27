export function parseDurationMs(input) {
  const m = String(input || '')
    .trim()
    .toLowerCase()
    .match(/^(\d+)\s*(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)$/);
  if (!m) return null;
  const val = Number(m[1]);
  const u = m[2];
  if (u.startsWith('s')) return val * 1000;
  if (u.startsWith('m')) return val * 60 * 1000;
  if (u.startsWith('h')) return val * 3600 * 1000;
  if (u.startsWith('d')) return val * 86400 * 1000;
  return null;
}

export function formatGiveawayFooter(gw, ended = false) {
  const endSec = Math.floor(gw.endsAt / 1000);
  const base = `ID:${gw.messageId} | W:${gw.winnersCount || 1} | INV:${gw.minInvites || 0} | H:${gw.hostId} | E:${endSec}`;
  const full = gw.requiredRoleId ? `${base} | R:${gw.requiredRoleId}` : base;
  return ended ? `Ended | ${full}` : full;
}

export function parseGiveawayFromMessage(msg) {
  if (!msg || !msg.embeds?.length) return null;
  const embed = msg.embeds[0];
  const footerText = embed?.footer?.text || '';
  const hasJoinBtn = msg.components?.some((row) =>
    row.components?.some((btn) => (btn.customId || btn.custom_id || '').startsWith('gw_join_'))
  );
  if (!hasJoinBtn || !/ID:\d+/.test(footerText)) return null;
  const idMatch = footerText.match(/ID:(\d+)/);
  const wMatch = footerText.match(/W:(\d+)/);
  const invMatch = footerText.match(/INV:(\d+)/);
  const hMatch = footerText.match(/H:(\d+)/);
  const eMatch = footerText.match(/E:(\d+)/);
  const rMatch = footerText.match(/R:(\d+)/);
  if (!idMatch || !eMatch) return null;
  const title = embed.title || 'Giveaway';
  const prize = title.replace(/^🎉\s*(?:GIVEAWAY|Giveaway Ended)\s*[—–-]\s*/i, '').trim() || 'Giveaway Prize';
  const ended = /^Ended\s*\|/i.test(footerText) || /Giveaway Ended/i.test(title);
  return {
    messageId: idMatch[1],
    channelId: msg.channelId,
    prize,
    description: null,
    winnersCount: Math.max(1, Number(wMatch?.[1] || 1)),
    minInvites: Math.max(0, Number(invMatch?.[1] || 0)),
    requiredRoleId: rMatch?.[1] || null,
    hostId: hMatch?.[1] || msg.author?.id || '',
    endsAt: Number(eMatch[1]) * 1000,
    entries: [],
    ended,
    winners: []
  };
}

export function checkGiveawayEligibility({ gw, inviteCount = 0, memberRoleIds = [] }) {
  const minInv = Number(gw?.minInvites || 0);
  if (minInv > 0 && inviteCount < minInv) {
    const remaining = minInv - inviteCount;
    return {
      ok: false,
      reason: `You need at least **${minInv} server invite${minInv === 1 ? '' : 's'}** to enter! You currently have **${inviteCount}/${minInv}**. Create a server invite link, invite **${remaining}** more friend${remaining === 1 ? '' : 's'}, and click **Join Giveaway** again!`
    };
  }
  if (gw?.requiredRoleId && !memberRoleIds.includes(gw.requiredRoleId)) {
    return {
      ok: false,
      reason: `You need the <@&${gw.requiredRoleId}> role to enter this giveaway.`
    };
  }
  return { ok: true };
}
