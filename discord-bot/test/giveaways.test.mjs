import assert from 'node:assert/strict';
import test from 'node:test';
import {
  checkGiveawayEligibility,
  formatGiveawayFooter,
  parseDurationMs,
  parseGiveawayFromMessage
} from '../src/giveawayCore.js';

test('parseDurationMs supports seconds, minutes, hours, and days', () => {
  assert.equal(parseDurationMs('30s'), 30_000);
  assert.equal(parseDurationMs('10m'), 600_000);
  assert.equal(parseDurationMs('2h'), 7_200_000);
  assert.equal(parseDurationMs('2d'), 172_800_000);
  assert.equal(parseDurationMs('2 days'), 172_800_000);
  assert.equal(parseDurationMs('invalid'), null);
});

test('formatGiveawayFooter and parseGiveawayFromMessage round-trip active invite-gated giveaway', () => {
  const gw = {
    messageId: '1586699999999999999',
    channelId: '1586600000000000001',
    prize: 'VeltLauncher 1-Month License Key (Ad-Free)',
    winnersCount: 1,
    minInvites: 3,
    hostId: '1506397142170861581',
    endsAt: 1798532000000,
    requiredRoleId: '1586490133706707125'
  };
  const footer = formatGiveawayFooter(gw, false);
  const parsed = parseGiveawayFromMessage({
    channelId: gw.channelId,
    author: { id: '1584263349078720716' },
    embeds: [{ title: `🎉 GIVEAWAY — ${gw.prize}`, footer: { text: footer } }],
    components: [{ components: [{ customId: `gw_join_${gw.messageId}` }] }]
  });
  assert.ok(parsed);
  assert.equal(parsed.messageId, gw.messageId);
  assert.equal(parsed.channelId, gw.channelId);
  assert.equal(parsed.prize, gw.prize);
  assert.equal(parsed.winnersCount, 1);
  assert.equal(parsed.minInvites, 3);
  assert.equal(parsed.hostId, gw.hostId);
  assert.equal(parsed.endsAt, gw.endsAt);
  assert.equal(parsed.requiredRoleId, gw.requiredRoleId);
  assert.equal(parsed.ended, false);
});

test('parseGiveawayFromMessage parses ended giveaway without required role', () => {
  const footer = formatGiveawayFooter(
    {
      messageId: '1586699999999999998',
      winnersCount: 2,
      minInvites: 3,
      hostId: '1506397142170861581',
      endsAt: 1798532000000
    },
    true
  );
  const parsed = parseGiveawayFromMessage({
    channelId: '1586600000000000001',
    author: { id: '1584263349078720716' },
    embeds: [{ title: '🎉 Giveaway Ended — Monthly Key', footer: { text: footer } }],
    components: [{ components: [{ customId: 'gw_join_1586699999999999998' }] }]
  });
  assert.ok(parsed);
  assert.equal(parsed.ended, true);
  assert.equal(parsed.winnersCount, 2);
  assert.equal(parsed.minInvites, 3);
  assert.equal(parsed.requiredRoleId, null);
});

test('checkGiveawayEligibility enforces minInvites and requiredRoleId', () => {
  const gw = { minInvites: 3, requiredRoleId: 'role_1' };

  const tooFew = checkGiveawayEligibility({ gw, inviteCount: 1, memberRoleIds: ['role_1'] });
  assert.equal(tooFew.ok, false);
  assert.match(tooFew.reason, /1\/3/);
  assert.match(tooFew.reason, /2/);

  const missingRole = checkGiveawayEligibility({ gw, inviteCount: 5, memberRoleIds: [] });
  assert.equal(missingRole.ok, false);
  assert.match(missingRole.reason, /<@&role_1>/);

  const ok = checkGiveawayEligibility({ gw, inviteCount: 3, memberRoleIds: ['role_1'] });
  assert.equal(ok.ok, true);

  const openGw = checkGiveawayEligibility({ gw: { minInvites: 0, requiredRoleId: null }, inviteCount: 0, memberRoleIds: [] });
  assert.equal(openGw.ok, true);
});
