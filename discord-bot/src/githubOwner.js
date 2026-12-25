import fs from 'node:fs';
import path from 'node:path';
import {
  ActionRowBuilder,
  ButtonBuilder,
  ButtonStyle,
  ChannelType,
  EmbedBuilder,
  ModalBuilder,
  PermissionFlagsBits,
  SlashCommandBuilder,
  TextInputBuilder,
  TextInputStyle
} from 'discord.js';

import {
  CHANNEL_PATTERN,
  isOwnerGithubChannel,
  isStrictOwner,
  parseGhCustomId,
  runPrHeuristics
} from './githubOwnerCore.js';

export { isOwnerGithubChannel, isStrictOwner, parseGhCustomId, runPrHeuristics };

const STATE_FILE = path.resolve('github-pr-state.json');
const POLL_INTERVAL_MS = 3 * 60 * 1000;

function getEnvConfig() {
  return {
    ownerId: process.env.OWNER_ID?.trim() || '',
    guildId: process.env.GUILD_ID?.trim() || '',
    githubOwner: (process.env.GITHUB_OWNER || 'Pratwhou').trim(),
    githubToken: (process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '').trim()
  };
}

function loadState() {
  try {
    if (fs.existsSync(STATE_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(STATE_FILE, 'utf8'));
      if (parsed && typeof parsed === 'object') return parsed;
    }
  } catch {
    // Ignore corrupt state file and start fresh.
  }
  return {};
}

function saveState(state) {
  try {
    fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2) + '\n', 'utf8');
  } catch (err) {
    console.error('[GitHubOwner] Failed to persist PR state:', err.message);
  }
}

export async function ensureStrictOwnerGithubChannel(guild, client) {
  const { ownerId } = getEnvConfig();
  const channels = await guild.channels.fetch();
  let ch = channels.find((c) => c && c.type === ChannelType.GuildText && CHANNEL_PATTERN.test(c.name));
  const roles = await guild.roles.fetch();

  const overwrites = [
    {
      id: guild.id,
      deny: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages]
    },
    {
      id: client.user.id,
      allow: [
        PermissionFlagsBits.ViewChannel,
        PermissionFlagsBits.SendMessages,
        PermissionFlagsBits.EmbedLinks,
        PermissionFlagsBits.ReadMessageHistory,
        PermissionFlagsBits.ManageMessages
      ]
    }
  ];

  // Explicitly deny every non-bot role (including Admin roles where Discord permits overwrites).
  for (const role of roles.values()) {
    if (role.id === guild.id) continue;
    if (role.managed) continue; // Keep bot's own managed integration role untouched
    overwrites.push({
      id: role.id,
      deny: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages]
    });
  }

  if (ownerId) {
    const ownerMember = await guild.members.fetch(ownerId).catch(() => null);
    if (ownerMember) {
      overwrites.push({
        id: ownerMember.id,
        allow: [
          PermissionFlagsBits.ViewChannel,
          PermissionFlagsBits.SendMessages,
          PermissionFlagsBits.ReadMessageHistory,
          PermissionFlagsBits.AttachFiles
        ]
      });
    }
  }

  const topic =
    'Owner-only GitHub PR Reviewer & Command Center (bot actions strictly locked to OWNER_ID). ' +
    'Note: Discord Administrator permission bypasses channel hiding at Discord platform level, but bot commands reject everyone except Owner.';

  if (ch) {
    await ch.permissionOverwrites.set(overwrites).catch((err) => {
      console.error('[GitHubOwner] Could not sync overwrites:', err.message);
    });
    if (ch.topic !== topic) {
      await ch.setTopic(topic).catch(() => {});
    }
    return ch;
  }

  const adminCh = channels.find((c) => c && c.type === ChannelType.GuildText && /admin-console/i.test(c.name));
  ch = await guild.channels.create({
    name: '🔒│owner-github',
    type: ChannelType.GuildText,
    parent: adminCh?.parentId || null,
    topic,
    permissionOverwrites: overwrites
  });
  console.log(`[GitHubOwner] Created strict owner channel #${ch.name}`);
  return ch;
}

async function ghRequest(endpoint, { method = 'GET', body, requireAuth = false } = {}) {
  const { githubToken } = getEnvConfig();
  if (requireAuth && !githubToken) {
    throw new Error(
      'Missing GITHUB_TOKEN in bot host environment variables. Add a fine-grained PAT with Contents, Pull Requests, Issues, and Metadata permissions.'
    );
  }
  const headers = {
    Accept: 'application/vnd.github+json',
    'User-Agent': 'VeltLauncher-GitHub-Owner-Bot',
    'X-GitHub-Api-Version': '2022-11-28'
  };
  if (githubToken) {
    headers.Authorization = `Bearer ${githubToken}`;
  }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(`https://api.github.com${endpoint}`, {
    method,
    headers,
    signal: AbortSignal.timeout(15000),
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!res.ok) {
    const msg = (data && typeof data === 'object' && data.message) ? data.message : `HTTP ${res.status}`;
    throw new Error(`GitHub API ${method} ${endpoint} failed: ${msg}`);
  }
  return data;
}

async function listPublicOwnedRepos(owner) {
  const repos = await ghRequest(`/users/${encodeURIComponent(owner)}/repos?type=owner&sort=updated&per_page=100`);
  return (Array.isArray(repos) ? repos : []).filter((r) => !r.fork && !r.archived);
}

async function listOpenPrs(owner, repo) {
  const prs = await ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/pulls?state=open&per_page=30`);
  return Array.isArray(prs) ? prs : [];
}

async function getPrDetails(owner, repo, number) {
  const base = `/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}`;
  const [pr, files] = await Promise.all([
    ghRequest(`${base}/pulls/${number}`),
    ghRequest(`${base}/pulls/${number}/files?per_page=50`)
  ]);
  let checks = [];
  if (pr?.head?.sha) {
    try {
      const checkRes = await ghRequest(`${base}/commits/${pr.head.sha}/check-runs?per_page=30`);
      checks = Array.isArray(checkRes?.check_runs) ? checkRes.check_runs : [];
    } catch {
      checks = [];
    }
  }
  return { pr, files: Array.isArray(files) ? files : [], checks };
}

async function reviewPr(owner, repo, number, event, body) {
  return ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/pulls/${number}/reviews`, {
    method: 'POST',
    requireAuth: true,
    body: { event, body }
  });
}

async function mergePr(owner, repo, number, method = 'squash') {
  return ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/pulls/${number}/merge`, {
    method: 'PUT',
    requireAuth: true,
    body: { merge_method: method }
  });
}

async function commentIssueOrPr(owner, repo, number, body) {
  return ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/issues/${number}/comments`, {
    method: 'POST',
    requireAuth: true,
    body: { body }
  });
}

async function closePrOrIssue(owner, repo, number, comment) {
  if (comment) {
    await commentIssueOrPr(owner, repo, number, comment);
  }
  return ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/issues/${number}`, {
    method: 'PATCH',
    requireAuth: true,
    body: { state: 'closed' }
  });
}

async function createIssue(owner, repo, title, body, labels = []) {
  return ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/issues`, {
    method: 'POST',
    requireAuth: true,
    body: { title, body, labels }
  });
}

async function upsertRepoFile(owner, repo, filePath, content, message, branch = 'main') {
  const encodedPath = filePath.split('/').map(encodeURIComponent).join('/');
  const endpoint = `/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${encodedPath}`;
  let sha;
  try {
    const existing = await ghRequest(`${endpoint}?ref=${encodeURIComponent(branch)}`, { requireAuth: true });
    if (existing && typeof existing === 'object' && existing.sha) {
      sha = existing.sha;
    }
  } catch (err) {
    if (!String(err.message).includes('404') && !String(err.message).toLowerCase().includes('not found')) {
      throw err;
    }
  }
  return ghRequest(endpoint, {
    method: 'PUT',
    requireAuth: true,
    body: {
      message,
      content: Buffer.from(content, 'utf8').toString('base64'),
      branch,
      ...(sha ? { sha } : {})
    }
  });
}

async function updateRepoMeta(owner, repo, { description, topics }) {
  const results = {};
  if (description) {
    results.repo = await ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}`, {
      method: 'PATCH',
      requireAuth: true,
      body: { description }
    });
  }
  if (Array.isArray(topics) && topics.length > 0) {
    results.topics = await ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/topics`, {
      method: 'PUT',
      requireAuth: true,
      body: { names: topics }
    });
  }
  return results;
}

async function callAiJson(systemPrompt, userPrompt) {
  const groqKey = process.env.GROQ_API_KEY?.trim();
  if (groqKey) {
    for (const model of ['llama-3.3-70b-versatile', 'llama-3.1-8b-instant']) {
      try {
        const res = await fetch('https://api.groq.com/openai/v1/chat/completions', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${groqKey}` },
          signal: AbortSignal.timeout(15000),
          body: JSON.stringify({
            model,
            temperature: 0.2,
            max_tokens: 700,
            messages: [
              { role: 'system', content: systemPrompt },
              { role: 'user', content: userPrompt }
            ]
          })
        });
        if (res.ok) {
          const data = await res.json();
          const text = data?.choices?.[0]?.message?.content?.trim();
          if (text) return text;
        }
      } catch {
        // try next provider
      }
    }
  }

  const xaiKey = (process.env.XAI_API_KEY || process.env.GROK_API_KEY)?.trim();
  if (xaiKey) {
    try {
      const res = await fetch('https://api.x.ai/v1/chat/completions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${xaiKey}` },
        signal: AbortSignal.timeout(15000),
        body: JSON.stringify({
          model: process.env.XAI_MODEL || 'grok-2-latest',
          temperature: 0.2,
          max_tokens: 700,
          messages: [
            { role: 'system', content: systemPrompt },
            { role: 'user', content: userPrompt }
          ]
        })
      });
      if (res.ok) {
        const data = await res.json();
        const text = data?.choices?.[0]?.message?.content?.trim();
        if (text) return text;
      }
    } catch {
      // fall through
    }
  }

  const geminiKey = process.env.GEMINI_API_KEY?.trim();
  if (geminiKey) {
    try {
      const res = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(geminiKey)}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          signal: AbortSignal.timeout(15000),
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: systemPrompt }] },
            contents: [{ role: 'user', parts: [{ text: userPrompt }] }]
          })
        }
      );
      if (res.ok) {
        const data = await res.json();
        const text = data?.candidates?.[0]?.content?.parts?.[0]?.text?.trim();
        if (text) return text;
      }
    } catch {
      // fall through
    }
  }

  return null;
}

async function analyzePullRequest(details) {
  const heuristics = runPrHeuristics(details);
  const diffExcerpt = details.files
    .slice(0, 12)
    .map((f) => `--- ${f.filename} (+${f.additions}/-${f.deletions})\n${(f.patch || '(binary/no patch)').slice(0, 600)}`)
    .join('\n')
    .slice(0, 5500);

  const systemPrompt =
    'You are a concise senior code reviewer pre-screening GitHub pull requests for the repository owner. ' +
    'Return strict JSON with keys: {"verdict":"PRE_APPROVED"|"NEEDS_CHANGES"|"FLAGGED","summary":"<=2 sentences","risks":["..."],"suggestedComment":"<=2 sentences"}. No markdown fences.';
  const userPrompt =
    `PR #${details.pr.number}: ${details.pr.title}\n` +
    `Author: ${details.pr.user?.login || 'unknown'}\n` +
    `Description: ${(details.pr.body || '').slice(0, 800)}\n` +
    `Heuristic verdict: ${heuristics.verdict}\n` +
    `Critical flags: ${heuristics.critical.join('; ') || 'none'}\n` +
    `Caution flags: ${heuristics.cautions.join('; ') || 'none'}\n\n` +
    `Diff excerpt:\n${diffExcerpt}`;

  let aiSummary = null;
  const raw = await callAiJson(systemPrompt, userPrompt);
  if (raw) {
    try {
      const cleaned = raw.replace(/^```json\s*/i, '').replace(/```$/i, '').trim();
      aiSummary = JSON.parse(cleaned);
    } catch {
      aiSummary = { summary: raw.slice(0, 350), risks: [] };
    }
  }

  // Critical heuristic flags can never be downgraded by AI.
  let finalVerdict = heuristics.verdict;
  if (heuristics.critical.length === 0 && aiSummary?.verdict && ['PRE_APPROVED', 'NEEDS_CHANGES', 'FLAGGED'].includes(aiSummary.verdict)) {
    finalVerdict = aiSummary.verdict;
  }

  return { heuristics, aiSummary, finalVerdict };
}

function buildPrEmbed(repo, details, analysis) {
  const { pr } = details;
  const { heuristics, aiSummary, finalVerdict } = analysis;
  const color = finalVerdict === 'PRE_APPROVED' ? 0x10b981 : finalVerdict === 'FLAGGED' ? 0xef4444 : 0xf59e0b;
  const badge =
    finalVerdict === 'PRE_APPROVED'
      ? '✅ PRE-APPROVED (Ready for your final word)'
      : finalVerdict === 'FLAGGED'
      ? '🚨 FLAGGED (Needs careful review)'
      : '⚠️ NEEDS CHANGES';

  const embed = new EmbedBuilder()
    .setColor(color)
    .setTitle(`[${repo}] PR #${pr.number}: ${String(pr.title).slice(0, 180)}`)
    .setURL(pr.html_url)
    .setDescription(
      `**Pre-Review Verdict:** ${badge}\n` +
        `**Author:** \`${pr.user?.login || 'unknown'}\` · **Changes:** \`+${heuristics.stats.additions}/-${heuristics.stats.deletions}\` across \`${heuristics.stats.filesChanged}\` file(s)\n` +
        `**CI:** ✅ ${heuristics.stats.passingChecks} · ⏳ ${heuristics.stats.pendingChecks} · ❌ ${heuristics.stats.failingChecks}`
    );

  if (aiSummary?.summary) {
    embed.addFields({ name: 'AI Pre-Review Summary', value: String(aiSummary.summary).slice(0, 1000) });
  }
  const flagLines = [
    ...heuristics.critical.map((c) => `• 🚨 ${c}`),
    ...heuristics.cautions.map((c) => `• ⚠️ ${c}`),
    ...(Array.isArray(aiSummary?.risks) ? aiSummary.risks.slice(0, 4).map((r) => `• 🔎 ${r}`) : [])
  ];
  embed.addFields({
    name: 'Checks & Risk Notes',
    value: flagLines.length > 0 ? flagLines.join('\n').slice(0, 1000) : 'No risk flags found.'
  });
  embed.setFooter({ text: `SHA ${String(pr.head?.sha || '').slice(0, 7)} · Owner approval required` }).setTimestamp();

  const row = new ActionRowBuilder().addComponents(
    new ButtonBuilder().setCustomId(`gh_act:merge:${repo}:${pr.number}`).setLabel('Approve & Merge').setStyle(ButtonStyle.Success),
    new ButtonBuilder().setCustomId(`gh_act:approve:${repo}:${pr.number}`).setLabel('Approve Only').setStyle(ButtonStyle.Primary),
    new ButtonBuilder().setCustomId(`gh_act:reqchanges:${repo}:${pr.number}`).setLabel('Request Changes').setStyle(ButtonStyle.Secondary),
    new ButtonBuilder().setCustomId(`gh_act:close:${repo}:${pr.number}`).setLabel('Close PR').setStyle(ButtonStyle.Danger)
  );

  return { embed, row };
}

export async function pollIncomingPrs(client, { forceReport = false } = {}) {
  const { guildId, ownerId, githubOwner } = getEnvConfig();
  if (!guildId) return { scannedRepos: 0, newCards: 0, openPrs: 0 };

  const guild = await client.guilds.fetch(guildId);
  const channel = await ensureStrictOwnerGithubChannel(guild, client);
  const repos = await listPublicOwnedRepos(githubOwner);
  const state = loadState();

  let openPrs = 0;
  let newCards = 0;

  for (const r of repos) {
    const prs = await listOpenPrs(githubOwner, r.name).catch(() => []);
    openPrs += prs.length;
    for (const pr of prs) {
      const key = `${r.name}#${pr.number}`;
      const sha = pr.head?.sha || '';
      if (!forceReport && state[key] === sha) {
        continue;
      }
      const details = await getPrDetails(githubOwner, r.name, pr.number);
      const analysis = await analyzePullRequest(details);
      const { embed, row } = buildPrEmbed(r.name, details, analysis);
      const ping =
        ownerId && (analysis.finalVerdict === 'PRE_APPROVED' || analysis.finalVerdict === 'FLAGGED')
          ? `<@${ownerId}>`
          : undefined;
      await channel.send({ content: ping, embeds: [embed], components: [row] });
      state[key] = sha;
      newCards++;
    }
  }

  saveState(state);
  return { scannedRepos: repos.length, newCards, openPrs };
}

export const githubOwnerCommands = [
  new SlashCommandBuilder()
    .setName('gh')
    .setDescription('[Owner Only] Control & review your GitHub repositories inside #owner-github')
    .addSubcommand((s) => s.setName('status').setDescription('Show live summary across all public repositories'))
    .addSubcommand((s) => s.setName('scan').setDescription('Scan open PRs and post AI pre-review cards now'))
    .addSubcommand((s) =>
      s
        .setName('prs')
        .setDescription('List open pull requests')
        .addStringOption((o) => o.setName('repo').setDescription('Optional repo name filter'))
    )
    .addSubcommand((s) =>
      s
        .setName('issues')
        .setDescription('List open issues for a repo')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
    )
    .addSubcommand((s) =>
      s
        .setName('create-issue')
        .setDescription('Create a new GitHub issue')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addStringOption((o) => o.setName('title').setDescription('Issue title').setRequired(true))
        .addStringOption((o) => o.setName('body').setDescription('Issue body').setRequired(true))
        .addStringOption((o) => o.setName('labels').setDescription('Comma-separated labels'))
    )
    .addSubcommand((s) =>
      s
        .setName('comment')
        .setDescription('Post a comment on an issue or pull request')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addIntegerOption((o) => o.setName('number').setDescription('Issue/PR number').setRequired(true))
        .addStringOption((o) => o.setName('text').setDescription('Comment text').setRequired(true))
    )
    .addSubcommand((s) =>
      s
        .setName('edit-file')
        .setDescription('Create or update a file in a GitHub repository')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addStringOption((o) => o.setName('path').setDescription('File path in repo').setRequired(true))
        .addStringOption((o) => o.setName('message').setDescription('Commit message').setRequired(true))
        .addStringOption((o) => o.setName('content').setDescription('Full file content').setRequired(true))
        .addStringOption((o) => o.setName('branch').setDescription('Branch name (default: main)'))
    )
    .addSubcommand((s) =>
      s
        .setName('repo-update')
        .setDescription('Update repository description and/or topics')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addStringOption((o) => o.setName('description').setDescription('New description'))
        .addStringOption((o) => o.setName('topics').setDescription('Comma-separated topics'))
    )
    .addSubcommand((s) =>
      s
        .setName('merge')
        .setDescription('Merge a pull request')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addIntegerOption((o) => o.setName('number').setDescription('PR number').setRequired(true))
        .addStringOption((o) =>
          o
            .setName('method')
            .setDescription('Merge strategy')
            .addChoices(
              { name: 'squash', value: 'squash' },
              { name: 'merge', value: 'merge' },
              { name: 'rebase', value: 'rebase' }
            )
        )
    )
    .addSubcommand((s) =>
      s
        .setName('close')
        .setDescription('Close an issue or pull request')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addIntegerOption((o) => o.setName('number').setDescription('Issue/PR number').setRequired(true))
        .addStringOption((o) => o.setName('comment').setDescription('Optional closing comment'))
    )
].map((c) => c.toJSON());

export async function handleGithubButton(interaction) {
  const parsed = parseGhCustomId(interaction.customId);
  if (!parsed || parsed.kind !== 'button') return false;

  if (!isStrictOwner(interaction.user.id)) {
    await interaction.reply({ content: 'Owner-only action. Access denied.', ephemeral: true });
    return true;
  }

  const { githubOwner } = getEnvConfig();
  if (parsed.action === 'reqchanges') {
    const modal = new ModalBuilder()
      .setCustomId(`gh_modal_req:${parsed.repo}:${parsed.number}`)
      .setTitle(`Request Changes — #${parsed.number}`);
    const feedbackInput = new TextInputBuilder()
      .setCustomId('feedback')
      .setLabel('Review feedback to post on GitHub')
      .setStyle(TextInputStyle.Paragraph)
      .setRequired(true)
      .setMaxLength(1500);
    modal.addComponents(new ActionRowBuilder().addComponents(feedbackInput));
    await interaction.showModal(modal);
    return true;
  }

  await interaction.deferReply({ ephemeral: true });
  try {
    if (parsed.action === 'approve') {
      await reviewPr(githubOwner, parsed.repo, parsed.number, 'APPROVE', 'Approved by repository owner.');
      await interaction.editReply(`👍 Approved **${parsed.repo}#${parsed.number}**.`);
    } else if (parsed.action === 'merge') {
      await mergePr(githubOwner, parsed.repo, parsed.number, 'squash');
      await interaction.editReply(`✅ Squash-merged **${parsed.repo}#${parsed.number}**.`);
    } else if (parsed.action === 'close') {
      await closePrOrIssue(githubOwner, parsed.repo, parsed.number, 'Closed by repository owner.');
      await interaction.editReply(`❌ Closed **${parsed.repo}#${parsed.number}**.`);
    }
  } catch (err) {
    await interaction.editReply(`Failed: ${err.message}`);
  }
  return true;
}

export async function handleGithubModal(interaction) {
  const parsed = parseGhCustomId(interaction.customId);
  if (!parsed || parsed.kind !== 'modal') return false;

  if (!isStrictOwner(interaction.user.id)) {
    await interaction.reply({ content: 'Owner-only action. Access denied.', ephemeral: true });
    return true;
  }

  await interaction.deferReply({ ephemeral: true });
  const { githubOwner } = getEnvConfig();
  const feedback = interaction.fields.getTextInputValue('feedback').trim();
  try {
    await reviewPr(githubOwner, parsed.repo, parsed.number, 'REQUEST_CHANGES', feedback);
    await interaction.editReply(`💬 Requested changes on **${parsed.repo}#${parsed.number}**.`);
  } catch (err) {
    await interaction.editReply(`Failed: ${err.message}`);
  }
  return true;
}

export async function handleGithubCommand(interaction) {
  if (interaction.commandName !== 'gh') return false;

  if (!isStrictOwner(interaction.user.id)) {
    await interaction.reply({ content: 'Owner-only command. Access denied.', ephemeral: true });
    return true;
  }
  if (!isOwnerGithubChannel(interaction.channel)) {
    await interaction.reply({
      content: 'This command is restricted exclusively to your private **#🔒│owner-github** channel.',
      ephemeral: true
    });
    return true;
  }

  const sub = interaction.options.getSubcommand();
  const { githubOwner } = getEnvConfig();
  await interaction.deferReply({ ephemeral: true });

  try {
    if (sub === 'status') {
      const repos = await listPublicOwnedRepos(githubOwner);
      const lines = repos.map(
        (r) =>
          `• **${r.name}** · \`${r.language || 'n/a'}\` · \`${r.license?.spdx_id || 'none'}\` · ⭐ ${r.stargazers_count} · issues: ${r.open_issues_count}`
      );
      const embed = new EmbedBuilder()
        .setColor(0x38bdf8)
        .setTitle(`GitHub Portfolio — ${githubOwner} (${repos.length} public repos)`)
        .setDescription(lines.join('\n').slice(0, 3900) || 'No public repos found.')
        .setTimestamp();
      await interaction.editReply({ embeds: [embed] });
      return true;
    }

    if (sub === 'scan') {
      const res = await pollIncomingPrs(interaction.client, { forceReport: true });
      await interaction.editReply(
        `Scanned **${res.scannedRepos}** repo(s): found **${res.openPrs}** open PR(s), posted **${res.newCards}** review card(s).`
      );
      return true;
    }

    if (sub === 'prs') {
      const filterRepo = interaction.options.getString('repo')?.trim();
      const targets = filterRepo ? [{ name: filterRepo }] : await listPublicOwnedRepos(githubOwner);
      const rows = [];
      for (const t of targets) {
        const prs = await listOpenPrs(githubOwner, t.name).catch(() => []);
        for (const p of prs) {
          rows.push(`• **${t.name}#${p.number}** — [${p.title}](${p.html_url}) by \`${p.user?.login}\``);
        }
      }
      await interaction.editReply(rows.length ? rows.join('\n').slice(0, 1900) : 'No open pull requests.');
      return true;
    }

    if (sub === 'issues') {
      const repo = interaction.options.getString('repo', true).trim();
      const items = await ghRequest(
        `/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/issues?state=open&per_page=20`
      );
      const onlyIssues = (Array.isArray(items) ? items : []).filter((i) => !i.pull_request);
      const rows = onlyIssues.map((i) => `• **#${i.number}** [${i.title}](${i.html_url})`);
      await interaction.editReply(rows.length ? rows.join('\n').slice(0, 1900) : `No open issues in **${repo}**.`);
      return true;
    }

    if (sub === 'create-issue') {
      const repo = interaction.options.getString('repo', true).trim();
      const title = interaction.options.getString('title', true).trim();
      const body = interaction.options.getString('body', true);
      const labelsRaw = interaction.options.getString('labels') || '';
      const labels = labelsRaw.split(',').map((s) => s.trim()).filter(Boolean);
      const created = await createIssue(githubOwner, repo, title, body, labels);
      await interaction.editReply(`Created issue **${repo}#${created.number}**: ${created.html_url}`);
      return true;
    }

    if (sub === 'comment') {
      const repo = interaction.options.getString('repo', true).trim();
      const number = interaction.options.getInteger('number', true);
      const text = interaction.options.getString('text', true);
      const res = await commentIssueOrPr(githubOwner, repo, number, text);
      await interaction.editReply(`Comment posted on **${repo}#${number}**: ${res.html_url}`);
      return true;
    }

    if (sub === 'edit-file') {
      const repo = interaction.options.getString('repo', true).trim();
      const filePath = interaction.options.getString('path', true).trim();
      const message = interaction.options.getString('message', true).trim();
      const content = interaction.options.getString('content', true);
      const branch = interaction.options.getString('branch')?.trim() || 'main';
      const res = await upsertRepoFile(githubOwner, repo, filePath, content, message, branch);
      await interaction.editReply(`Updated \`${filePath}\` in **${repo}** (${branch}): ${res.commit?.html_url || 'done'}`);
      return true;
    }

    if (sub === 'repo-update') {
      const repo = interaction.options.getString('repo', true).trim();
      const description = interaction.options.getString('description')?.trim() || undefined;
      const topicsRaw = interaction.options.getString('topics') || '';
      const topics = topicsRaw.split(',').map((s) => s.trim()).filter(Boolean);
      await updateRepoMeta(githubOwner, repo, { description, topics });
      await interaction.editReply(`Updated metadata on **${repo}**.`);
      return true;
    }

    if (sub === 'merge') {
      const repo = interaction.options.getString('repo', true).trim();
      const number = interaction.options.getInteger('number', true);
      const method = interaction.options.getString('method') || 'squash';
      await mergePr(githubOwner, repo, number, method);
      await interaction.editReply(`Merged **${repo}#${number}** using \`${method}\`.`);
      return true;
    }

    if (sub === 'close') {
      const repo = interaction.options.getString('repo', true).trim();
      const number = interaction.options.getInteger('number', true);
      const comment = interaction.options.getString('comment')?.trim();
      await closePrOrIssue(githubOwner, repo, number, comment);
      await interaction.editReply(`Closed **${repo}#${number}**.`);
      return true;
    }
  } catch (err) {
    await interaction.editReply(`Error: ${err.message}`);
  }
  return true;
}

export async function handleGithubChannelMessage(message) {
  if (!isOwnerGithubChannel(message.channel)) return false;

  if (!isStrictOwner(message.author.id)) {
    // Do not execute or leak anything to non-owners.
    await message.delete().catch(() => {});
    return true;
  }

  const content = message.content?.trim() || '';
  if (!content) return true;
  const lower = content.toLowerCase();
  const { githubOwner } = getEnvConfig();

  await message.channel.sendTyping().catch(() => {});
  try {
    if (lower === 'help') {
      await message.reply(
        '**Owner GitHub Console Commands**\n' +
          '• `status` — live summary across all public repos\n' +
          '• `scan` — scan & AI pre-review all open PRs now\n' +
          '• `prs` — list open PRs across all repos\n' +
          '• Slash commands: `/gh status`, `/gh scan`, `/gh prs`, `/gh issues`, `/gh create-issue`, `/gh comment`, `/gh edit-file`, `/gh repo-update`, `/gh merge`, `/gh close`\n' +
          '• Or type any question (draft release notes, issue ideas, code review help).'
      );
      return true;
    }
    if (lower === 'status') {
      const repos = await listPublicOwnedRepos(githubOwner);
      const lines = repos.map(
        (r) => `• **${r.name}** · \`${r.language || 'n/a'}\` · \`${r.license?.spdx_id || 'none'}\` · ⭐ ${r.stargazers_count}`
      );
      await message.reply(lines.join('\n').slice(0, 1900) || 'No public repos found.');
      return true;
    }
    if (lower === 'scan') {
      const res = await pollIncomingPrs(message.client, { forceReport: true });
      await message.reply(`Scanned **${res.scannedRepos}** repo(s) — **${res.openPrs}** open PR(s), **${res.newCards}** card(s) posted.`);
      return true;
    }
    if (lower === 'prs') {
      const repos = await listPublicOwnedRepos(githubOwner);
      const rows = [];
      for (const r of repos) {
        const prs = await listOpenPrs(githubOwner, r.name).catch(() => []);
        for (const p of prs) rows.push(`• **${r.name}#${p.number}** — ${p.title} (${p.html_url})`);
      }
      await message.reply(rows.length ? rows.join('\n').slice(0, 1900) : 'No open pull requests right now.');
      return true;
    }

    const repos = await listPublicOwnedRepos(githubOwner).catch(() => []);
    const context = repos.map((r) => `${r.name} (${r.language || 'n/a'}, ${r.license?.spdx_id || 'none'}, ${r.open_issues_count} open)`).join(', ');
    const aiReply = await callAiJson(
      `You are the owner's private GitHub engineering assistant inside Discord #owner-github. Respond in clear concise prose (plain text, not JSON). Live repos for ${githubOwner}: ${context}.`,
      content
    );
    await message.reply(aiReply ? aiReply.slice(0, 1900) : 'Type `help`, `status`, `scan`, `prs`, or use `/gh`.');
  } catch (err) {
    await message.reply(`GitHub console error: ${err.message}`);
  }
  return true;
}

export async function initGithubOwner(client) {
  const { guildId, githubOwner } = getEnvConfig();
  if (!guildId) return;
  const guild = await client.guilds.fetch(guildId);
  await ensureStrictOwnerGithubChannel(guild, client);
  console.log(`[GitHubOwner] Ready — watching ${githubOwner} public repos every 3m`);

  setTimeout(() => {
    pollIncomingPrs(client).catch((err) => console.error('[GitHubOwner] Initial poll error:', err.message));
  }, 10_000);

  setInterval(() => {
    pollIncomingPrs(client).catch((err) => console.error('[GitHubOwner] Poll error:', err.message));
  }, POLL_INTERVAL_MS);
}
