import crypto from 'node:crypto';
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
  BUILTIN_PORTFOLIO_IDS,
  CHANNEL_PATTERN,
  DANGEROUS_TOOLS,
  EXCLUDED_PORTFOLIO_REPOS,
  buildPortfolioProjectEntry,
  isOwnerGithubChannel,
  isStrictOwner,
  parseGhCustomId,
  parseSidekickStep,
  runPrHeuristics,
  slugifyProjectId,
  splitDiscordChunks,
  stripThinkingTags
} from './githubOwnerCore.js';
import {
  callLlmWithFallback,
  formatDiagnostics,
  getProviderStatusSummary
} from './llmClient.js';

export { isOwnerGithubChannel, isStrictOwner, parseGhCustomId, runPrHeuristics };

const STATE_FILE = path.resolve('github-pr-state.json');
const POLL_INTERVAL_MS = 3 * 60 * 1000;
const SIDEKICK_MAX_STEPS = 15;
const SIDEKICK_HISTORY_MAX = 32; // 16 user/assistant pairs
const SIDEKICK_HISTORY_TTL_MS = 2 * 60 * 60 * 1000;
const CONFIRM_TTL_MS = 5 * 60 * 1000;

let injectedLicenseApi = null;
const sidekickHistory = new Map();
const pendingDestructiveActions = new Map();

function getEnvConfig() {
  return {
    ownerId: process.env.OWNER_ID?.trim() || '',
    guildId: process.env.GUILD_ID?.trim() || '',
    githubOwner: (process.env.GITHUB_OWNER || 'Pratwhou').trim(),
    githubToken: (process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '').trim(),
    portfolioRepo: (process.env.PORTFOLIO_REPO || 'portfolio').trim(),
    licenseUrl: (process.env.LICENSE_SERVER_URL || 'http://localhost:4000').trim().replace(/\/$/, ''),
    licenseAdminSecret: (process.env.LICENSE_ADMIN_SECRET || 'veltafk-admin-2026').trim()
  };
}

async function callLicenseApi(method, endpoint, body) {
  if (typeof injectedLicenseApi === 'function') {
    return injectedLicenseApi(method, endpoint, body);
  }
  const { licenseUrl, licenseAdminSecret } = getEnvConfig();
  const res = await fetch(`${licenseUrl}${endpoint}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      'X-Admin-Secret': licenseAdminSecret
    },
    signal: AbortSignal.timeout(15000),
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `License API HTTP ${res.status}`);
  return data;
}

function getHistory(channelId) {
  const entry = sidekickHistory.get(channelId);
  if (!entry || Date.now() - entry.updatedAt > SIDEKICK_HISTORY_TTL_MS) {
    sidekickHistory.delete(channelId);
    return [];
  }
  return entry.messages;
}

function appendHistory(channelId, userText, assistantText) {
  const prev = getHistory(channelId);
  const next = [
    ...prev,
    { role: 'user', content: String(userText).slice(0, 1800) },
    { role: 'assistant', content: String(assistantText).slice(0, 2200) }
  ].slice(-SIDEKICK_HISTORY_MAX);
  sidekickHistory.set(channelId, { updatedAt: Date.now(), messages: next });
}

function prunePendingActions() {
  const now = Date.now();
  for (const [token, entry] of pendingDestructiveActions.entries()) {
    if (now - entry.createdAt > CONFIRM_TTL_MS) {
      pendingDestructiveActions.delete(token);
    }
  }
}

function queueDestructiveAction(summary, execute) {
  prunePendingActions();
  const token = crypto.randomBytes(6).toString('hex');
  pendingDestructiveActions.set(token, { summary, execute, createdAt: Date.now() });
  return { pendingConfirmation: true, token, summary };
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
    if (role.managed) continue;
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
    'Owner-only AI Sidekick & GitHub/Server/License Command Center (strictly locked to OWNER_ID). ' +
    'Chat naturally about anything or ask me to act on GitHub, Discord, or VeltLauncher keys.';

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

// ---------------------------------------------------------------------------
// GitHub REST API Helpers
// ---------------------------------------------------------------------------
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
    const msg = data && typeof data === 'object' && data.message ? data.message : `HTTP ${res.status}`;
    throw new Error(`GitHub API ${method} ${endpoint} failed: ${msg}`);
  }
  return data;
}

async function listPublicOwnedRepos(owner) {
  const repos = await ghRequest(`/users/${encodeURIComponent(owner)}/repos?type=owner&sort=updated&per_page=100`);
  return (Array.isArray(repos) ? repos : []).filter((r) => !r.fork && !r.archived);
}

async function listAllOwnedRepos(owner) {
  const { githubToken } = getEnvConfig();
  if (githubToken) {
    const repos = await ghRequest('/user/repos?affiliation=owner&sort=updated&per_page=100', { requireAuth: true });
    return Array.isArray(repos) ? repos : [];
  }
  return listPublicOwnedRepos(owner);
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

async function readRepoFile(owner, repo, filePath, branch = 'main', { startLine, endLine } = {}) {
  const encodedPath = filePath.split('/').map(encodeURIComponent).join('/');
  const endpoint = `/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${encodedPath}?ref=${encodeURIComponent(branch)}`;
  const data = await ghRequest(endpoint);
  if (!data || Array.isArray(data)) {
    throw new Error(`Path "${filePath}" is a directory or not found.`);
  }
  if (data.encoding === 'base64' && data.content) {
    const decoded = Buffer.from(data.content.replace(/\s/g, ''), 'base64').toString('utf8');
    const lines = decoded.split(/\r?\n/);
    const totalLines = lines.length;
    const s = Math.max(1, Number(startLine) || 1);
    const e = Math.min(totalLines, Number(endLine) || Math.min(totalLines, s + 249));
    const numbered = lines.slice(s - 1, e).map((line, i) => `${s + i}: ${line}`).join('\n');
    const content = numbered.length > 12000 ? numbered.slice(0, 12000) + '\n... [truncated — pass narrower startLine/endLine]' : numbered;
    return { path: data.path, sha: data.sha, size: data.size, totalLines, startLine: s, endLine: e, content };
  }
  return { path: data.path, sha: data.sha, size: data.size, content: '(binary or unsupported encoding)' };
}

async function patchRepoFile(owner, repo, filePath, target, replacement, message, branch = 'main', replaceAll = false) {
  const encodedPath = filePath.split('/').map(encodeURIComponent).join('/');
  const endpoint = `/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${encodedPath}`;
  const existing = await ghRequest(`${endpoint}?ref=${encodeURIComponent(branch)}`, { requireAuth: true });
  if (!existing || Array.isArray(existing) || existing.encoding !== 'base64') {
    throw new Error(`Cannot patch "${filePath}" (missing, directory, or binary).`);
  }
  const raw = Buffer.from(existing.content.replace(/\s/g, ''), 'base64').toString('utf8');
  if (!target) throw new Error('target text is required for github_patch_file.');
  const firstIdx = raw.indexOf(target);
  if (firstIdx === -1) {
    throw new Error(`Target snippet not found in ${filePath}. Read the exact lines first with github_read_file.`);
  }
  if (!replaceAll && raw.indexOf(target, firstIdx + 1) !== -1) {
    throw new Error(`Target snippet appears multiple times in ${filePath}. Include more surrounding context or pass replaceAll: true.`);
  }
  const updated = replaceAll ? raw.split(target).join(replacement) : raw.slice(0, firstIdx) + replacement + raw.slice(firstIdx + target.length);
  const res = await ghRequest(endpoint, {
    method: 'PUT',
    requireAuth: true,
    body: {
      message: message || `Patch ${filePath}`,
      content: Buffer.from(updated, 'utf8').toString('base64'),
      branch,
      sha: existing.sha
    }
  });
  return { ok: true, path: filePath, branch, commitUrl: res.commit?.html_url || null, sha: res.commit?.sha || null };
}

async function deleteRepoFile(owner, repo, filePath, message, branch = 'main') {
  const encodedPath = filePath.split('/').map(encodeURIComponent).join('/');
  const endpoint = `/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${encodedPath}`;
  const existing = await ghRequest(`${endpoint}?ref=${encodeURIComponent(branch)}`, { requireAuth: true });
  if (!existing || Array.isArray(existing) || !existing.sha) {
    throw new Error(`File "${filePath}" not found on branch ${branch}.`);
  }
  const res = await ghRequest(endpoint, {
    method: 'DELETE',
    requireAuth: true,
    body: { message: message || `Delete ${filePath}`, sha: existing.sha, branch }
  });
  return { ok: true, deleted: filePath, branch, sha: res.commit?.sha || null };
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

async function updateRepoMeta(owner, repo, { description, homepage, topics, isPrivate, defaultBranch, archived }) {
  const results = {};
  const patch = {};
  if (description !== undefined) patch.description = description;
  if (homepage !== undefined) patch.homepage = homepage;
  if (isPrivate !== undefined) patch.private = Boolean(isPrivate);
  if (defaultBranch !== undefined) patch.default_branch = String(defaultBranch).trim();
  if (archived !== undefined) patch.archived = Boolean(archived);
  if (Object.keys(patch).length > 0) {
    results.repo = await ghRequest(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}`, {
      method: 'PATCH',
      requireAuth: true,
      body: patch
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

// ---------------------------------------------------------------------------
// Discord Resolution Helpers
// ---------------------------------------------------------------------------
async function resolveGuildChannel(guild, query) {
  const q = String(query || '').trim().replace(/^<#(\d+)>$/, '$1').replace(/^#/, '');
  if (!q) throw new Error('Channel name or ID is required.');
  const channels = await guild.channels.fetch();
  return (
    channels.get(q) ||
    channels.find((c) => c && c.name.toLowerCase() === q.toLowerCase()) ||
    channels.find((c) => c && c.name.toLowerCase().includes(q.toLowerCase())) ||
    null
  );
}

async function resolveGuildMember(guild, query) {
  const q = String(query || '').trim().replace(/^<@!?(\d+)>$/, '$1').replace(/^@/, '');
  if (!q) throw new Error('Member username, display name, or ID is required.');
  if (/^\d{15,22}$/.test(q)) {
    const byId = await guild.members.fetch(q).catch(() => null);
    if (byId) return byId;
  }
  const searched = await guild.members.search({ query: q, limit: 10 }).catch(() => null);
  if (searched && searched.size > 0) {
    return (
      searched.find((m) => m.user.username.toLowerCase() === q.toLowerCase()) ||
      searched.find((m) => m.displayName.toLowerCase() === q.toLowerCase()) ||
      searched.first()
    );
  }
  const all = await guild.members.fetch().catch(() => null);
  if (!all) return null;
  return (
    all.find((m) => m.user.username.toLowerCase() === q.toLowerCase()) ||
    all.find((m) => m.displayName.toLowerCase() === q.toLowerCase()) ||
    all.find((m) => m.user.username.toLowerCase().includes(q.toLowerCase()) || m.displayName.toLowerCase().includes(q.toLowerCase())) ||
    null
  );
}

async function resolveGuildRole(guild, query) {
  const q = String(query || '').trim().replace(/^<@&(\d+)>$/, '$1').replace(/^@/, '');
  const roles = await guild.roles.fetch();
  return (
    roles.get(q) ||
    roles.find((r) => r.name.toLowerCase() === q.toLowerCase()) ||
    roles.find((r) => r.name.toLowerCase().includes(q.toLowerCase())) ||
    null
  );
}

async function readPortfolioJson(filePath, fallback) {
  const { githubOwner, portfolioRepo } = getEnvConfig();
  try {
    const file = await readRepoFile(githubOwner, portfolioRepo, filePath, 'main');
    const parsed = JSON.parse(file.content);
    return parsed ?? fallback;
  } catch (err) {
    if (String(err.message).includes('404') || String(err.message).toLowerCase().includes('not found')) {
      return fallback;
    }
    throw err;
  }
}

async function listPortfolioState() {
  const [siteConfig, extraProjects] = await Promise.all([
    readPortfolioJson('public/site-config.json', { heroEyebrow: '', heroCopy: '', hiddenProjects: [] }),
    readPortfolioJson('public/extra-projects.json', [])
  ]);
  return {
    siteConfig: siteConfig && typeof siteConfig === 'object' ? siteConfig : { hiddenProjects: [] },
    extraProjects: Array.isArray(extraProjects) ? extraProjects : []
  };
}

async function saveExtraProjects(list, message) {
  const { githubOwner, portfolioRepo } = getEnvConfig();
  const payload = JSON.stringify(list, null, 2) + '\n';
  return upsertRepoFile(githubOwner, portfolioRepo, 'public/extra-projects.json', payload, message, 'main');
}

async function saveSiteConfig(cfg, message) {
  const { githubOwner, portfolioRepo } = getEnvConfig();
  const payload = JSON.stringify(cfg, null, 2) + '\n';
  return upsertRepoFile(githubOwner, portfolioRepo, 'public/site-config.json', payload, message, 'main');
}

function shouldSkipPortfolioRepo(repo, ownerLower) {
  const nameLower = String(repo?.name || '').toLowerCase();
  const id = slugifyProjectId(repo?.name || '');
  if (!nameLower || repo.fork || repo.archived || repo.private) return true;
  if (nameLower === ownerLower) return true;
  if (EXCLUDED_PORTFOLIO_REPOS.has(nameLower)) return true;
  if (BUILTIN_PORTFOLIO_IDS.has(id)) return true;
  return false;
}

// ---------------------------------------------------------------------------
// 34 All-Access Sidekick Tools (compact guide to minimize prompt token burn)
// ---------------------------------------------------------------------------
const SIDEKICK_TOOL_GUIDE = `Tools (owner={OWNER}; private VeltLauncher repo is "veltafk": app/ Android Kotlin, pc/ Desktop Node, pc-launcher/ C#, license-server/, discord-bot/):
GH READ/SEARCH: github_list_repos{} | github_get_tree{repo,path?,branch?,recursive?,filter?} | github_search_code{repo,query} | github_read_file{repo,path,branch?,startLine?,endLine?} | github_list_branches{repo} | github_list_commits{repo,branch?,limit?} | github_get_commit{repo,sha} | github_list_prs{repo?} | github_scan_prs{} | github_list_issues{repo} | github_list_ci_runs{repo} | github_get_ci_logs{repo,runId}
GH WRITE/SHIP: github_patch_file{repo,path,target,replacement,message,branch?,replaceAll?} | github_write_file{repo,path,content,message,branch?} | github_delete_file{repo,path,message,branch?} | github_create_branch{repo,newBranch,fromBranch?} | github_create_pr{repo,title,head,base?,body?,draft?} | github_merge_pr{repo,number,method?} | github_review_pr{repo,number,event,body} | github_comment{repo,number,body} | github_close{repo,number,comment?} | github_create_issue{repo,title,body,labels?} | github_trigger_workflow{repo,workflow,ref?,inputs?} | github_manage_releases{action:list|create|delete,repo,tag?,name?,body?,draft?,prerelease?,releaseId?} | github_update_repo{repo,description?,homepage?,topics?,private?,defaultBranch?,archived?} | github_create_repo{name,description?,private?} | github_delete_repo{repo} | github_raw_api{method,endpoint,body?}
WEB: portfolio_list{} | portfolio_sync{dryRun?,include?} | portfolio_add_project{repo,title?,summary?,cat?:web|systems,kind?,liveUrl?,stack?,command?,highlights?} | portfolio_remove_project{id,restore?} | portfolio_update_site{heroEyebrow?,heroCopy?}
DC: discord_server_info{} | discord_send_message{channel,content,title?} | discord_read_messages{channel,limit?} | discord_create_channel{name,type?,topic?,privateOwnerOnly?} | discord_dm_user{user,content} | discord_manage_role{user,role,action:add|remove} | discord_timeout_member{user,minutes,reason?} | discord_find_member{query} | discord_delete_channel{channel}*(confirm)* | discord_kick_or_ban{user,action:kick|ban,reason?}*(confirm)*
LIC: license_stats{} | license_list_keys{filter?:online|active|unused|all} | license_create_key{note,amount?,unit?,adFree?} | license_revoke_key{key,revoked?} | license_reset_device{key}`;

async function executeSidekickTool(tool, args, { client, guild }) {
  const { githubOwner } = getEnvConfig();

  switch (tool) {
    // --- GitHub (Unrestricted Owner Engineering) ---
    case 'github_list_repos': {
      const repos = await listAllOwnedRepos(githubOwner);
      return repos.map((r) => ({
        name: r.name,
        private: Boolean(r.private),
        defaultBranch: r.default_branch || 'main',
        language: r.language,
        license: r.license?.spdx_id || null,
        stars: r.stargazers_count,
        openIssuesAndPrs: r.open_issues_count,
        homepage: r.homepage || null,
        url: r.html_url
      }));
    }
    case 'github_get_tree': {
      const repo = String(args.repo || 'veltafk').trim();
      const branch = String(args.branch || 'main').trim();
      const subPath = String(args.path || '').trim().replace(/^\/+|\/+$/g, '');
      const filter = String(args.filter || '').trim().toLowerCase();
      if (args.recursive || filter) {
        const tree = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/git/trees/${encodeURIComponent(branch)}?recursive=1`);
        let items = (Array.isArray(tree?.tree) ? tree.tree : []).map((t) => ({ path: t.path, type: t.type, size: t.size }));
        if (subPath) items = items.filter((i) => i.path === subPath || i.path.startsWith(`${subPath}/`));
        if (filter) items = items.filter((i) => i.path.toLowerCase().includes(filter));
        return { repo, branch, totalMatched: items.length, items: items.slice(0, 200) };
      }
      const encPath = subPath ? `/${subPath.split('/').map(encodeURIComponent).join('/')}` : '';
      const data = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/contents${encPath}?ref=${encodeURIComponent(branch)}`);
      const list = Array.isArray(data) ? data : [data];
      return { repo, branch, path: subPath || '/', items: list.map((i) => ({ name: i.name, path: i.path, type: i.type, size: i.size })) };
    }
    case 'github_search_code': {
      const repo = String(args.repo || 'veltafk').trim();
      const q = `${String(args.query || '').trim()} repo:${githubOwner}/${repo}`;
      const res = await ghRequest(`/search/code?q=${encodeURIComponent(q)}&per_page=20`, { requireAuth: true });
      return {
        totalCount: res?.total_count || 0,
        items: (Array.isArray(res?.items) ? res.items : []).map((i) => ({ path: i.path, name: i.name, url: i.html_url }))
      };
    }
    case 'github_scan_prs': {
      return pollIncomingPrs(client, { forceReport: true });
    }
    case 'github_list_prs': {
      const targets = args.repo ? [{ name: String(args.repo).trim() }] : await listAllOwnedRepos(githubOwner);
      const out = [];
      for (const t of targets) {
        const prs = await listOpenPrs(githubOwner, t.name).catch(() => []);
        for (const p of prs) {
          out.push({ repo: t.name, number: p.number, title: p.title, author: p.user?.login, url: p.html_url });
        }
      }
      return out;
    }
    case 'github_list_issues': {
      const repo = String(args.repo || '').trim();
      const items = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/issues?state=open&per_page=20`);
      return (Array.isArray(items) ? items : [])
        .filter((i) => !i.pull_request)
        .map((i) => ({ number: i.number, title: i.title, labels: i.labels?.map((l) => l.name) || [], url: i.html_url }));
    }
    case 'github_read_file': {
      return readRepoFile(
        githubOwner,
        String(args.repo || 'veltafk').trim(),
        String(args.path || '').trim(),
        String(args.branch || 'main').trim(),
        { startLine: args.startLine, endLine: args.endLine }
      );
    }
    case 'github_patch_file': {
      return patchRepoFile(
        githubOwner,
        String(args.repo || 'veltafk').trim(),
        String(args.path || '').trim(),
        String(args.target ?? ''),
        String(args.replacement ?? ''),
        String(args.message || 'Patch file via Owner Coding Agent').trim(),
        String(args.branch || 'main').trim(),
        Boolean(args.replaceAll)
      );
    }
    case 'github_write_file': {
      const res = await upsertRepoFile(
        githubOwner,
        String(args.repo || 'veltafk').trim(),
        String(args.path || '').trim(),
        String(args.content ?? ''),
        String(args.message || 'Update file via Owner Coding Agent').trim(),
        String(args.branch || 'main').trim()
      );
      return { ok: true, commitUrl: res.commit?.html_url || null, sha: res.commit?.sha || null };
    }
    case 'github_delete_file': {
      return deleteRepoFile(
        githubOwner,
        String(args.repo || 'veltafk').trim(),
        String(args.path || '').trim(),
        String(args.message || 'Delete file via Owner Coding Agent').trim(),
        String(args.branch || 'main').trim()
      );
    }
    case 'github_list_branches': {
      const repo = String(args.repo || 'veltafk').trim();
      const list = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/branches?per_page=50`);
      return (Array.isArray(list) ? list : []).map((b) => ({ name: b.name, sha: b.commit?.sha?.slice(0, 8), protected: Boolean(b.protected) }));
    }
    case 'github_create_branch': {
      const repo = String(args.repo || 'veltafk').trim();
      const newBranch = String(args.newBranch || '').trim();
      const fromBranch = String(args.fromBranch || 'main').trim();
      const refData = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/git/ref/heads/${encodeURIComponent(fromBranch)}`, { requireAuth: true });
      const created = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/git/refs`, {
        method: 'POST',
        requireAuth: true,
        body: { ref: `refs/heads/${newBranch}`, sha: refData.object.sha }
      });
      return { ok: true, branch: newBranch, sha: created.object?.sha };
    }
    case 'github_create_pr': {
      const repo = String(args.repo || 'veltafk').trim();
      const pr = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/pulls`, {
        method: 'POST',
        requireAuth: true,
        body: {
          title: String(args.title || '').trim(),
          head: String(args.head || '').trim(),
          base: String(args.base || 'main').trim(),
          body: String(args.body || ''),
          draft: Boolean(args.draft)
        }
      });
      return { ok: true, number: pr.number, url: pr.html_url };
    }
    case 'github_list_commits': {
      const repo = String(args.repo || 'veltafk').trim();
      const branch = String(args.branch || 'main').trim();
      const limit = Math.min(25, Math.max(1, Number(args.limit) || 10));
      const list = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/commits?sha=${encodeURIComponent(branch)}&per_page=${limit}`);
      return (Array.isArray(list) ? list : []).map((c) => ({
        sha: c.sha?.slice(0, 8),
        message: c.commit?.message?.split('\n')[0],
        author: c.commit?.author?.name,
        date: c.commit?.author?.date
      }));
    }
    case 'github_get_commit': {
      const repo = String(args.repo || 'veltafk').trim();
      const sha = String(args.sha || '').trim();
      const c = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/commits/${encodeURIComponent(sha)}`);
      return {
        sha: c.sha?.slice(0, 8),
        message: c.commit?.message,
        stats: c.stats,
        files: (Array.isArray(c.files) ? c.files : []).slice(0, 20).map((f) => ({
          filename: f.filename,
          status: f.status,
          additions: f.additions,
          deletions: f.deletions,
          patch: f.patch ? f.patch.slice(0, 1200) : ''
        }))
      };
    }
    case 'github_create_issue': {
      const labels = Array.isArray(args.labels) ? args.labels.map(String) : [];
      const created = await createIssue(githubOwner, String(args.repo || '').trim(), String(args.title || '').trim(), String(args.body || ''), labels);
      return { ok: true, number: created.number, url: created.html_url };
    }
    case 'github_comment': {
      const res = await commentIssueOrPr(githubOwner, String(args.repo || '').trim(), Number(args.number), String(args.body || ''));
      return { ok: true, url: res.html_url };
    }
    case 'github_review_pr': {
      const event = ['APPROVE', 'REQUEST_CHANGES', 'COMMENT'].includes(String(args.event).toUpperCase())
        ? String(args.event).toUpperCase()
        : 'COMMENT';
      const res = await reviewPr(githubOwner, String(args.repo || '').trim(), Number(args.number), event, String(args.body || ''));
      return { ok: true, state: res.state, url: res.html_url };
    }
    case 'github_merge_pr': {
      const method = ['squash', 'merge', 'rebase'].includes(args.method) ? args.method : 'squash';
      const res = await mergePr(githubOwner, String(args.repo || '').trim(), Number(args.number), method);
      return { ok: true, merged: res.merged, message: res.message };
    }
    case 'github_close': {
      await closePrOrIssue(githubOwner, String(args.repo || '').trim(), Number(args.number), args.comment ? String(args.comment) : undefined);
      return { ok: true, closed: `${args.repo}#${args.number}` };
    }
    case 'github_update_repo': {
      await updateRepoMeta(githubOwner, String(args.repo || '').trim(), {
        description: args.description !== undefined ? String(args.description) : undefined,
        homepage: args.homepage !== undefined ? String(args.homepage) : undefined,
        topics: Array.isArray(args.topics) ? args.topics.map(String) : undefined,
        isPrivate: args.private !== undefined ? Boolean(args.private) : undefined,
        defaultBranch: args.defaultBranch !== undefined ? String(args.defaultBranch) : undefined,
        archived: args.archived !== undefined ? Boolean(args.archived) : undefined
      });
      return { ok: true, repo: args.repo };
    }
    case 'github_create_repo': {
      const created = await ghRequest('/user/repos', {
        method: 'POST',
        requireAuth: true,
        body: {
          name: String(args.name || '').trim(),
          description: String(args.description || '').trim(),
          private: Boolean(args.private)
        }
      });
      return { ok: true, name: created.full_name, url: created.html_url, private: created.private };
    }
    case 'github_delete_repo': {
      const repo = String(args.repo || '').trim();
      await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}`, {
        method: 'DELETE',
        requireAuth: true
      });
      return { ok: true, deletedRepo: `${githubOwner}/${repo}` };
    }
    case 'github_list_ci_runs': {
      const repo = String(args.repo || 'veltafk').trim();
      const data = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/actions/runs?per_page=8`);
      return (Array.isArray(data?.workflow_runs) ? data.workflow_runs : []).map((r) => ({
        id: r.id,
        name: r.name,
        status: r.status,
        conclusion: r.conclusion,
        branch: r.head_branch,
        url: r.html_url
      }));
    }
    case 'github_get_ci_logs': {
      const repo = String(args.repo || 'veltafk').trim();
      const runId = Number(args.runId);
      const data = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/actions/runs/${runId}/jobs`);
      return (Array.isArray(data?.jobs) ? data.jobs : []).map((j) => ({
        name: j.name,
        status: j.status,
        conclusion: j.conclusion,
        steps: (j.steps || []).map((s) => ({ name: s.name, conclusion: s.conclusion }))
      }));
    }
    case 'github_trigger_workflow': {
      const repo = String(args.repo || 'veltafk').trim();
      const workflow = String(args.workflow || '').trim();
      const ref = String(args.ref || 'main').trim();
      await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/actions/workflows/${encodeURIComponent(workflow)}/dispatches`, {
        method: 'POST',
        requireAuth: true,
        body: { ref, inputs: args.inputs && typeof args.inputs === 'object' ? args.inputs : {} }
      });
      return { ok: true, triggered: workflow, repo, ref };
    }
    case 'github_manage_releases': {
      const repo = String(args.repo || 'veltafk').trim();
      const action = String(args.action || 'list').toLowerCase();
      if (action === 'create') {
        const created = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/releases`, {
          method: 'POST',
          requireAuth: true,
          body: {
            tag_name: String(args.tag || '').trim(),
            name: String(args.name || args.tag || '').trim(),
            body: String(args.body || ''),
            draft: Boolean(args.draft),
            prerelease: Boolean(args.prerelease)
          }
        });
        return { ok: true, id: created.id, tag: created.tag_name, url: created.html_url };
      }
      if (action === 'delete') {
        const id = Number(args.releaseId);
        await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/releases/${id}`, {
          method: 'DELETE',
          requireAuth: true
        });
        return { ok: true, deletedReleaseId: id };
      }
      const list = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/releases?per_page=15`);
      return (Array.isArray(list) ? list : []).map((r) => ({ id: r.id, tag: r.tag_name, name: r.name, draft: r.draft, url: r.html_url }));
    }
    case 'github_raw_api': {
      const method = String(args.method || 'GET').toUpperCase();
      const endpoint = String(args.endpoint || '').trim();
      if (!endpoint.startsWith('/')) throw new Error('endpoint must start with "/" (e.g. /repos/Pratwhou/veltafk/labels)');
      return ghRequest(endpoint, { method, requireAuth: true, body: args.body });
    }

    // --- Discord Server ---
    case 'discord_server_info': {
      const channels = await guild.channels.fetch();
      const roles = await guild.roles.fetch();
      return {
        name: guild.name,
        memberCount: guild.memberCount,
        channels: [...channels.values()]
          .filter(Boolean)
          .slice(0, 40)
          .map((c) => ({ id: c.id, name: c.name, type: c.type })),
        roles: [...roles.values()]
          .filter((r) => r.name !== '@everyone')
          .slice(0, 35)
          .map((r) => ({ id: r.id, name: r.name }))
      };
    }
    case 'discord_send_message': {
      const ch = await resolveGuildChannel(guild, args.channel);
      if (!ch || !ch.isTextBased()) throw new Error(`Text channel "${args.channel}" not found.`);
      if (args.title) {
        const embed = new EmbedBuilder().setColor(0x55aaff).setTitle(String(args.title).slice(0, 250)).setDescription(String(args.content || '').slice(0, 4000));
        const sent = await ch.send({ embeds: [embed] });
        return { ok: true, channel: ch.name, messageId: sent.id };
      }
      const sent = await ch.send(String(args.content || '').slice(0, 1950));
      return { ok: true, channel: ch.name, messageId: sent.id };
    }
    case 'discord_read_messages': {
      const ch = await resolveGuildChannel(guild, args.channel);
      if (!ch || !ch.isTextBased()) throw new Error(`Text channel "${args.channel}" not found.`);
      const limit = Math.min(25, Math.max(1, Number(args.limit) || 10));
      const msgs = await ch.messages.fetch({ limit });
      return [...msgs.values()]
        .reverse()
        .map((m) => ({ author: m.author?.tag || 'unknown', content: (m.content || '').slice(0, 300), embeds: m.embeds.length }));
    }
    case 'discord_create_channel': {
      const typeMap = { text: ChannelType.GuildText, voice: ChannelType.GuildVoice, category: ChannelType.GuildCategory };
      const chType = typeMap[String(args.type || 'text').toLowerCase()] ?? ChannelType.GuildText;
      const overwrites = [];
      if (args.privateOwnerOnly) {
        const { ownerId } = getEnvConfig();
        overwrites.push({ id: guild.id, deny: [PermissionFlagsBits.ViewChannel] });
        overwrites.push({ id: client.user.id, allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.ReadMessageHistory] });
        if (ownerId) {
          overwrites.push({ id: ownerId, allow: [PermissionFlagsBits.ViewChannel, PermissionFlagsBits.SendMessages, PermissionFlagsBits.ReadMessageHistory] });
        }
      }
      const created = await guild.channels.create({
        name: String(args.name || '').trim(),
        type: chType,
        topic: args.topic ? String(args.topic) : undefined,
        permissionOverwrites: overwrites.length > 0 ? overwrites : undefined
      });
      return { ok: true, id: created.id, name: created.name };
    }
    case 'discord_dm_user': {
      const member = await resolveGuildMember(guild, args.user);
      if (!member) throw new Error(`Member "${args.user}" not found.`);
      await member.send(String(args.content || '').slice(0, 1950));
      return { ok: true, sentTo: member.user.tag };
    }
    case 'discord_manage_role': {
      const member = await resolveGuildMember(guild, args.user);
      if (!member) throw new Error(`Member "${args.user}" not found.`);
      const role = await resolveGuildRole(guild, args.role);
      if (!role) throw new Error(`Role "${args.role}" not found.`);
      if (args.action === 'remove') {
        await member.roles.remove(role);
      } else {
        await member.roles.add(role);
      }
      return { ok: true, member: member.user.tag, role: role.name, action: args.action === 'remove' ? 'removed' : 'added' };
    }
    case 'discord_timeout_member': {
      const member = await resolveGuildMember(guild, args.user);
      if (!member) throw new Error(`Member "${args.user}" not found.`);
      const mins = Math.max(0, Math.min(40320, Number(args.minutes) || 0));
      await member.timeout(mins > 0 ? mins * 60 * 1000 : null, String(args.reason || 'Updated by Owner Sidekick'));
      return { ok: true, member: member.user.tag, timeoutMinutes: mins };
    }
    case 'discord_find_member': {
      const q = String(args.query || '').trim();
      const searched = await guild.members.search({ query: q, limit: 10 }).catch(() => null);
      if (!searched) return [];
      return [...searched.values()].map((m) => ({
        id: m.id,
        username: m.user.username,
        displayName: m.displayName,
        roles: m.roles.cache.filter((r) => r.name !== '@everyone').map((r) => r.name)
      }));
    }
    case 'discord_delete_channel': {
      const ch = await resolveGuildChannel(guild, args.channel);
      if (!ch) throw new Error(`Channel "${args.channel}" not found.`);
      if (isOwnerGithubChannel(ch)) throw new Error('Refusing to delete the active #owner-github channel.');
      return queueDestructiveAction(`Delete Discord channel **#${ch.name}** (\`${ch.id}\`)`, async () => {
        const name = ch.name;
        await ch.delete('Confirmed by Owner via Sidekick');
        return `🗑️ Deleted channel **#${name}**.`;
      });
    }
    case 'discord_kick_or_ban': {
      const member = await resolveGuildMember(guild, args.user);
      if (!member) throw new Error(`Member "${args.user}" not found.`);
      if (isStrictOwner(member.id)) throw new Error('Refusing to kick/ban the server owner.');
      const action = String(args.action || 'kick').toLowerCase() === 'ban' ? 'ban' : 'kick';
      const reason = String(args.reason || 'Confirmed by Owner via Sidekick');
      return queueDestructiveAction(`${action.toUpperCase()} member **${member.user.tag}** (Reason: ${reason})`, async () => {
        if (action === 'ban') await member.ban({ reason });
        else await member.kick(reason);
        return `✅ Executed **${action}** on **${member.user.tag}**.`;
      });
    }

    // --- VeltLauncher License Server ---
    case 'license_stats': {
      const data = await callLicenseApi('GET', '/api/admin/keys');
      const online = (data.keys || []).filter((k) => k.online).map((k) => ({
        key: k.key,
        note: k.note,
        mcUsername: k.mcUsername,
        serverHost: k.serverHost
      }));
      return { stats: data.stats, online };
    }
    case 'license_list_keys': {
      const data = await callLicenseApi('GET', '/api/admin/keys');
      const filter = String(args.filter || 'all').toLowerCase();
      let keys = (data.keys || []).filter((k) => (filter === 'all' ? true : filter === 'online' ? k.online : k.status === filter));
      return keys.slice(0, 20).map((k) => ({
        key: k.key,
        status: k.status,
        online: Boolean(k.online),
        duration: k.durationLabel,
        note: k.note,
        adFree: k.adFree,
        revoked: Boolean(k.revoked)
      }));
    }
    case 'license_create_key': {
      const unit = ['minutes', 'hours', 'days', 'years', 'lifetime'].includes(args.unit) ? args.unit : 'days';
      const amount = Number(args.amount) || 30;
      const data = await callLicenseApi('POST', '/api/admin/keys', {
        note: String(args.note || 'Created via Owner Sidekick').trim(),
        amount,
        unit,
        lifetime: unit === 'lifetime',
        adFree: args.adFree !== false
      });
      return { ok: true, key: data.key };
    }
    case 'license_revoke_key': {
      const key = String(args.key || '').trim();
      const revoked = args.revoked !== false;
      const data = await callLicenseApi('PATCH', `/api/admin/keys/${encodeURIComponent(key)}`, { revoked });
      return { ok: true, key: data.key };
    }
    case 'license_reset_device': {
      const key = String(args.key || '').trim();
      const data = await callLicenseApi('PATCH', `/api/admin/keys/${encodeURIComponent(key)}`, { resetDevice: true });
      return { ok: true, key: data.key };
    }

    // --- Portfolio Website Sync ---
    case 'portfolio_list': {
      const { siteConfig, extraProjects } = await listPortfolioState();
      return {
        builtinProjects: [...BUILTIN_PORTFOLIO_IDS],
        hiddenProjects: Array.isArray(siteConfig.hiddenProjects) ? siteConfig.hiddenProjects : [],
        extraProjects: extraProjects.map((p) => ({ id: p.id, title: p.title, cat: p.cat, liveUrl: p.liveUrl, repoUrl: p.repoUrl })),
        heroEyebrow: siteConfig.heroEyebrow || null
      };
    }
    case 'portfolio_sync': {
      const ownerLower = githubOwner.toLowerCase();
      const includeSet = Array.isArray(args.include)
        ? new Set(args.include.map((n) => String(n).trim().toLowerCase()).filter(Boolean))
        : null;
      const [{ extraProjects }, repos] = await Promise.all([
        listPortfolioState(),
        listPublicOwnedRepos(githubOwner)
      ]);
      const existingIds = new Set(extraProjects.map((p) => slugifyProjectId(p.id)));
      const candidates = repos.filter((r) => {
        if (shouldSkipPortfolioRepo(r, ownerLower)) return false;
        const id = slugifyProjectId(r.name);
        if (existingIds.has(id)) return false;
        if (includeSet && !includeSet.has(r.name.toLowerCase()) && !includeSet.has(id)) return false;
        return true;
      });
      const added = candidates.map((r) => buildPortfolioProjectEntry(r));
      if (args.dryRun || added.length === 0) {
        return {
          ok: true,
          dryRun: Boolean(args.dryRun),
          foundCount: added.length,
          candidates: added.map((p) => ({ id: p.id, title: p.title, cat: p.cat, stack: p.stack, liveUrl: p.liveUrl }))
        };
      }
      const nextList = [...extraProjects, ...added];
      const commitRes = await saveExtraProjects(
        nextList,
        `Sync ${added.length} GitHub project(s) via Owner Sidekick: ${added.map((a) => a.id).join(', ')}`
      );
      return {
        ok: true,
        addedCount: added.length,
        added: added.map((p) => ({ id: p.id, title: p.title, cat: p.cat })),
        commitUrl: commitRes.commit?.html_url || null,
        note: 'Committed to portfolio repo; GitHub Actions deploys live updates to Firebase Hosting automatically.'
      };
    }
    case 'portfolio_add_project': {
      const repoName = String(args.repo || '').trim();
      if (!repoName) throw new Error('repo name is required.');
      const repoData = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repoName)}`);
      if (repoData.private && !args.liveUrl) {
        throw new Error(`Repo "${repoName}" is private. Refuse to expose private source links automatically.`);
      }
      const entry = buildPortfolioProjectEntry(repoData, {
        title: args.title,
        summary: args.summary,
        cat: args.cat,
        kind: args.kind,
        liveUrl: args.liveUrl,
        stack: args.stack,
        command: args.command,
        highlights: args.highlights
      });
      const { extraProjects } = await listPortfolioState();
      const filtered = extraProjects.filter((p) => slugifyProjectId(p.id) !== entry.id);
      const nextList = [...filtered, entry];
      const commitRes = await saveExtraProjects(nextList, `Add/update portfolio project: ${entry.id}`);
      return {
        ok: true,
        project: { id: entry.id, title: entry.title, cat: entry.cat, liveUrl: entry.liveUrl, repoUrl: entry.repoUrl },
        commitUrl: commitRes.commit?.html_url || null
      };
    }
    case 'portfolio_remove_project': {
      const id = slugifyProjectId(args.id || args.repo || '');
      if (!id) throw new Error('Project id is required.');
      const { siteConfig, extraProjects } = await listPortfolioState();
      if (BUILTIN_PORTFOLIO_IDS.has(id)) {
        const currentHidden = new Set(Array.isArray(siteConfig.hiddenProjects) ? siteConfig.hiddenProjects.map(String) : []);
        if (args.restore) currentHidden.delete(id);
        else currentHidden.add(id);
        const nextCfg = { ...siteConfig, hiddenProjects: [...currentHidden] };
        const commitRes = await saveSiteConfig(nextCfg, `${args.restore ? 'Restore' : 'Hide'} built-in project: ${id}`);
        return { ok: true, id, hidden: !args.restore, commitUrl: commitRes.commit?.html_url || null };
      }
      const nextList = extraProjects.filter((p) => slugifyProjectId(p.id) !== id);
      if (nextList.length === extraProjects.length) {
        return { ok: false, error: `Project "${id}" was not found in extra-projects.json.` };
      }
      const commitRes = await saveExtraProjects(nextList, `Remove portfolio project: ${id}`);
      return { ok: true, removed: id, commitUrl: commitRes.commit?.html_url || null };
    }
    case 'portfolio_update_site': {
      const { siteConfig } = await listPortfolioState();
      const nextCfg = { ...siteConfig };
      if (args.heroEyebrow !== undefined) nextCfg.heroEyebrow = String(args.heroEyebrow).trim().slice(0, 80);
      if (args.heroCopy !== undefined) nextCfg.heroCopy = String(args.heroCopy).trim().slice(0, 420);
      const commitRes = await saveSiteConfig(nextCfg, 'Update portfolio site copy via Owner Sidekick');
      return { ok: true, siteConfig: nextCfg, commitUrl: commitRes.commit?.html_url || null };
    }

    default:
      throw new Error(`Unknown tool: ${tool}`);
  }
}

// ---------------------------------------------------------------------------
// Automated PR Pre-Reviewer
// ---------------------------------------------------------------------------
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
  const llmResult = await callLlmWithFallback(
    [
      { role: 'system', content: systemPrompt },
      { role: 'user', content: userPrompt }
    ],
    { maxTokens: 700, temperature: 0.2 }
  );
  const raw = llmResult.text;
  if (raw) {
    try {
      const cleaned = stripThinkingTags(raw).replace(/^```json\s*/i, '').replace(/```$/i, '').trim();
      aiSummary = JSON.parse(cleaned);
    } catch {
      aiSummary = { summary: stripThinkingTags(raw).slice(0, 350), risks: [] };
    }
  }

  let finalVerdict = heuristics.verdict;
  if (heuristics.critical.length === 0 && aiSummary?.verdict && ['PRE_APPROVED', 'NEEDS_CHANGES', 'FLAGGED'].includes(aiSummary.verdict)) {
    finalVerdict = aiSummary.verdict;
  }

  return { heuristics, aiSummary, finalVerdict };
}

function buildPrEmbed(repo, details, analysis) {
  const { pr } = details;
  const { heuristics, aiSummary, finalVerdict } = analysis;
  const color = finalVerdict === 'PRE_APPROVED' ? 0x47b840 : finalVerdict === 'FLAGGED' ? 0xe53935 : 0x47b840;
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

// ---------------------------------------------------------------------------
// Slash Commands (/gh) — kept alongside natural-language Sidekick
// ---------------------------------------------------------------------------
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
    .addSubcommand((s) => s.setName('portfolio-list').setDescription('List projects currently shown on your live portfolio'))
    .addSubcommand((s) =>
      s
        .setName('portfolio-sync')
        .setDescription('Scan GitHub for new public repos and add them to your portfolio')
        .addBooleanOption((o) => o.setName('dry_run').setDescription('Preview candidates without committing'))
    )
    .addSubcommand((s) =>
      s
        .setName('portfolio-add')
        .setDescription('Add or update a GitHub repo on your portfolio website')
        .addStringOption((o) => o.setName('repo').setDescription('Repository name').setRequired(true))
        .addStringOption((o) => o.setName('title').setDescription('Display title override'))
        .addStringOption((o) => o.setName('summary').setDescription('Short description override'))
        .addStringOption((o) =>
          o
            .setName('category')
            .setDescription('Portfolio category')
            .addChoices({ name: 'Web App', value: 'web' }, { name: 'Desktop & CLI', value: 'systems' })
        )
        .addStringOption((o) => o.setName('live_url').setDescription('Optional live URL override'))
    )
    .addSubcommand((s) =>
      s
        .setName('portfolio-remove')
        .setDescription('Remove an added project or hide/restore a built-in project')
        .addStringOption((o) => o.setName('id').setDescription('Project id or repo name').setRequired(true))
        .addBooleanOption((o) => o.setName('restore').setDescription('Restore a hidden built-in project'))
    )
].map((c) => c.toJSON());

// ---------------------------------------------------------------------------
// Button, Modal, Command & Conversational Sidekick Handlers
// ---------------------------------------------------------------------------
export async function handleGithubButton(interaction) {
  const parsed = parseGhCustomId(interaction.customId);
  if (!parsed) return false;

  if (!isStrictOwner(interaction.user.id)) {
    await interaction.reply({ content: 'Owner-only action. Access denied.', ephemeral: true });
    return true;
  }

  if (parsed.kind === 'confirm') {
    prunePendingActions();
    const pending = pendingDestructiveActions.get(parsed.token);
    pendingDestructiveActions.delete(parsed.token);
    if (!pending) {
      await interaction.reply({ content: 'This confirmation has expired or was already used.', ephemeral: true });
      return true;
    }
    if (parsed.action === 'cancel') {
      await interaction.update({ content: `Cancelled: ${pending.summary}`, embeds: [], components: [] });
      return true;
    }
    await interaction.deferUpdate();
    try {
      const outcome = await pending.execute();
      await interaction.editReply({ content: outcome, embeds: [], components: [] });
    } catch (err) {
      await interaction.editReply({ content: `Action failed: ${err.message}`, embeds: [], components: [] });
    }
    return true;
  }

  if (parsed.kind !== 'button') return false;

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
        (r) => `• **${r.name}** · \`${r.language || 'n/a'}\` · \`${r.license?.spdx_id || 'none'}\` · ⭐ ${r.stargazers_count} · issues: ${r.open_issues_count}`
      );
      const embed = new EmbedBuilder()
        .setColor(0x55aaff)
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
      const items = await ghRequest(`/repos/${encodeURIComponent(githubOwner)}/${encodeURIComponent(repo)}/issues?state=open&per_page=20`);
      const onlyIssues = (Array.isArray(items) ? items : []).filter((i) => !i.pull_request);
      const rows = onlyIssues.map((i) => `• **#${i.number}** [${i.title}](${i.html_url})`);
      await interaction.editReply(rows.length ? rows.join('\n').slice(0, 1900) : `No open issues in **${repo}**.`);
      return true;
    }
    if (sub === 'create-issue') {
      const repo = interaction.options.getString('repo', true).trim();
      const title = interaction.options.getString('title', true).trim();
      const body = interaction.options.getString('body', true);
      const labels = (interaction.options.getString('labels') || '').split(',').map((s) => s.trim()).filter(Boolean);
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
      const topics = (interaction.options.getString('topics') || '').split(',').map((s) => s.trim()).filter(Boolean);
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
    if (sub === 'portfolio-list') {
      const res = await executeSidekickTool('portfolio_list', {}, { client: interaction.client, guild: interaction.guild });
      const lines = [
        `**Built-in (${res.builtinProjects.length}):** ${res.builtinProjects.join(', ')}`,
        res.hiddenProjects.length ? `**Hidden:** ${res.hiddenProjects.join(', ')}` : null,
        res.extraProjects.length
          ? `**Added from GitHub (${res.extraProjects.length}):**\n` + res.extraProjects.map((p) => `• **${p.title}** (\`${p.id}\`, ${p.cat})`).join('\n')
          : '**Added from GitHub:** none yet'
      ].filter(Boolean);
      await interaction.editReply(lines.join('\n').slice(0, 1900));
      return true;
    }
    if (sub === 'portfolio-sync') {
      const dryRun = interaction.options.getBoolean('dry_run') ?? false;
      const res = await executeSidekickTool('portfolio_sync', { dryRun }, { client: interaction.client, guild: interaction.guild });
      if (dryRun) {
        const lines = res.candidates.map((c) => `• **${c.title}** (\`${c.id}\`, ${c.cat}, ${c.stack})`);
        await interaction.editReply(lines.length ? `**Candidates (${lines.length}):**\n${lines.join('\n')}` : 'No new public GitHub repos to add.');
      } else if (res.addedCount) {
        await interaction.editReply(`Added **${res.addedCount}** project(s): ${res.added.map((a) => `\`${a.id}\``).join(', ')}.\n${res.commitUrl || ''}`);
      } else {
        await interaction.editReply('Portfolio is already synced — no new public GitHub repos found.');
      }
      return true;
    }
    if (sub === 'portfolio-add') {
      const res = await executeSidekickTool(
        'portfolio_add_project',
        {
          repo: interaction.options.getString('repo', true).trim(),
          title: interaction.options.getString('title')?.trim() || undefined,
          summary: interaction.options.getString('summary')?.trim() || undefined,
          cat: interaction.options.getString('category') || undefined,
          liveUrl: interaction.options.getString('live_url')?.trim() || undefined
        },
        { client: interaction.client, guild: interaction.guild }
      );
      await interaction.editReply(`Published **${res.project.title}** (\`${res.project.id}\`) to portfolio.\n${res.commitUrl || ''}`);
      return true;
    }
    if (sub === 'portfolio-remove') {
      const res = await executeSidekickTool(
        'portfolio_remove_project',
        {
          id: interaction.options.getString('id', true).trim(),
          restore: interaction.options.getBoolean('restore') ?? false
        },
        { client: interaction.client, guild: interaction.guild }
      );
      await interaction.editReply(res.ok ? `Updated portfolio for \`${res.id || res.removed}\`.\n${res.commitUrl || ''}` : res.error);
      return true;
    }
  } catch (err) {
    await interaction.editReply(`Error: ${err.message}`);
  }
  return true;
}

async function tryLocalSidekickFallback(content, { client, guild }) {
  const text = String(content || '').trim();
  const lower = text.toLowerCase();

  if (lower === 'help' || lower === 'commands') {
    return (
      '**Owner Sidekick — Direct Zero-AI Commands:**\n' +
      '• `ai status` / `diag` — check configured AI keys, cooldowns, and last error\n' +
      '• `status` / `repos` — list public GitHub repos\n' +
      '• `scan` / `scan prs` — scan open PRs and post review cards\n' +
      '• `prs [repo]` — list open pull requests\n' +
      '• `issues <repo>` — list open issues for a repo\n' +
      '• `ci <repo>` — list recent GitHub Actions runs\n' +
      '• `stats` / `online` / `keys` — show VeltLauncher license stats & online keys\n' +
      '• `server` / `server info` — show Discord server summary\n' +
      '• `portfolio` / `portfolio sync` / `portfolio add <repo>` / `portfolio remove <id>` — manage your live portfolio website\n' +
      '• `clear` — reset chat memory\n\n' +
      'Slash commands: `/gh status`, `/gh scan`, `/gh prs`, `/gh issues`, `/gh create-issue`, `/gh comment`, `/gh edit-file`, `/gh repo-update`, `/gh merge`, `/gh close`, `/gh portfolio-list`, `/gh portfolio-sync`, `/gh portfolio-add`, `/gh portfolio-remove`.'
    );
  }

  if (/^(?:status|repos|list repos)$/.test(lower)) {
    const repos = await executeSidekickTool('github_list_repos', {}, { client, guild });
    if (!repos.length) return 'No public repositories found.';
    return `**Public Repositories (${repos.length}):**\n` + repos.map((r) => `• **[${r.name}](${r.url})** · \`${r.language || 'n/a'}\` · \`${r.license || 'none'}\` · ⭐ ${r.stars} · open: ${r.openIssuesAndPrs}`).join('\n');
  }

  if (/^(?:scan|scan prs|check prs)$/.test(lower)) {
    const res = await executeSidekickTool('github_scan_prs', {}, { client, guild });
    return `Scanned **${res.scannedRepos}** repo(s): found **${res.openPrs}** open PR(s), posted **${res.newCards}** review card(s).`;
  }

  const prsMatch = text.match(/^(?:list\s+)?prs(?:\s+([A-Za-z0-9._-]+))?$/i);
  if (prsMatch) {
    const prs = await executeSidekickTool('github_list_prs', prsMatch[1] ? { repo: prsMatch[1] } : {}, { client, guild });
    if (!prs.length) return prsMatch[1] ? `No open PRs in **${prsMatch[1]}**.` : 'No open PRs across public repos.';
    return `**Open Pull Requests (${prs.length}):**\n` + prs.map((p) => `• **${p.repo}#${p.number}** — [${p.title}](${p.url}) by \`${p.author || 'unknown'}\``).join('\n');
  }

  const issuesMatch = text.match(/^issues\s+([A-Za-z0-9._-]+)$/i);
  if (issuesMatch) {
    const issues = await executeSidekickTool('github_list_issues', { repo: issuesMatch[1] }, { client, guild });
    if (!issues.length) return `No open issues in **${issuesMatch[1]}**.`;
    return `**Open Issues — ${issuesMatch[1]} (${issues.length}):**\n` + issues.map((i) => `• **#${i.number}** [${i.title}](${i.url})`).join('\n');
  }

  const ciMatch = text.match(/^ci\s+([A-Za-z0-9._-]+)$/i);
  if (ciMatch) {
    const runs = await executeSidekickTool('github_list_ci_runs', { repo: ciMatch[1] }, { client, guild });
    if (!runs.length) return `No recent workflow runs in **${ciMatch[1]}**.`;
    return `**Recent CI Runs — ${ciMatch[1]}:**\n` + runs.map((r) => `• **${r.name}** (\`${r.branch}\`) — \`${r.conclusion || r.status}\` · [run](${r.url})`).join('\n');
  }

  if (/^(?:stats|online|keys)$/.test(lower)) {
    const { stats = {}, online = [] } = await executeSidekickTool('license_stats', {}, { client, guild });
    const lines = [
      '**VeltLauncher License Stats:**',
      `• Total: \`${stats.total ?? 0}\` · Active: \`${stats.active ?? 0}\` · Unused: \`${stats.unused ?? 0}\` · Online: \`${stats.online ?? online.length}\``
    ];
    if (online.length > 0) {
      lines.push('', '**Online Sessions:**');
      for (const s of online.slice(0, 15)) {
        lines.push(`• \`${s.key}\` — ${s.mcUsername || s.note || 'unknown'} (${s.serverHost || 'n/a'})`);
      }
    }
    return lines.join('\n');
  }

  if (/^(?:server|server info)$/.test(lower)) {
    const info = await executeSidekickTool('discord_server_info', {}, { client, guild });
    return `**${info.name}** — **${info.memberCount}** members · **${info.channels.length}** channels listed · **${info.roles.length}** roles listed.`;
  }

  if (/^(?:portfolio|portfolio list)$/.test(lower)) {
    const res = await executeSidekickTool('portfolio_list', {}, { client, guild });
    return `**Portfolio Projects:**\n• Built-in (${res.builtinProjects.length}): ${res.builtinProjects.join(', ')}\n• Added from GitHub (${res.extraProjects.length}): ${res.extraProjects.map((p) => p.id).join(', ') || 'none'}`;
  }

  const portSyncMatch = lower.match(/^portfolio\s+sync(?:\s+(preview|dry))?$/);
  if (portSyncMatch) {
    const dryRun = Boolean(portSyncMatch[1]);
    const res = await executeSidekickTool('portfolio_sync', { dryRun }, { client, guild });
    if (dryRun) {
      return res.candidates.length
        ? `**New GitHub repos ready to add (${res.candidates.length}):**\n` + res.candidates.map((c) => `• **${c.title}** (\`${c.id}\`, ${c.cat})`).join('\n')
        : 'No new public GitHub repos to add.';
    }
    return res.addedCount
      ? `Synced **${res.addedCount}** new project(s) to portfolio: ${res.added.map((a) => `\`${a.id}\``).join(', ')}. Firebase Hosting updates automatically.`
      : 'Portfolio is already up to date with GitHub.';
  }

  const portAddMatch = text.match(/^portfolio\s+add\s+([A-Za-z0-9._-]+)$/i);
  if (portAddMatch) {
    const res = await executeSidekickTool('portfolio_add_project', { repo: portAddMatch[1] }, { client, guild });
    return `Published **${res.project.title}** (\`${res.project.id}\`) to portfolio.`;
  }

  const portRemMatch = text.match(/^portfolio\s+remove\s+([A-Za-z0-9._-]+)$/i);
  if (portRemMatch) {
    const res = await executeSidekickTool('portfolio_remove_project', { id: portRemMatch[1] }, { client, guild });
    return res.ok ? `Removed/hid \`${res.id || res.removed}\` on portfolio.` : res.error;
  }

  return null;
}

const OWNER_GH_ANYWHERE_RE = /\b(github|pull request|\bpr\b|\bprs\b|repo|repos|commit|commits|branch|merge|codebase|issue|issues|autofix|patch|veltafk|mineflayer|clauseradar|review.*pr|fix.*pr|pr.*change|change.*pr)\b/i;

export async function handleGithubChannelMessage(message, deps = {}) {
  if (deps.licenseApi) injectedLicenseApi = deps.licenseApi;
  const inDedicatedGh = isOwnerGithubChannel(message.channel);
  if (!inDedicatedGh) {
    if (!isStrictOwner(message.author.id)) return false;
    const chName = message.channel?.name || '';
    const inControlCh = /support-questions|admin|staff|owner/i.test(chName) && !/admin-logs|audit-logs/i.test(chName);
    const txt = String(message.content || '').trim();
    const botId = message.client?.user?.id;
    const mentioned = botId && (txt.includes(`<@${botId}>`) || txt.includes(`<@!${botId}>`));
    const hasRecentGhThread = sidekickHistory.has(message.channel.id) && /\b(fix|change|update|merge|approve|close|push|yes|do it|retry|pr)\b/i.test(txt);
    if (!((inControlCh || mentioned) && (OWNER_GH_ANYWHERE_RE.test(txt) || hasRecentGhThread))) {
      return false;
    }
  }

  if (!isStrictOwner(message.author.id)) {
    await message.delete().catch(() => {});
    return true;
  }

  const content = message.content?.trim() || '';
  if (!content) return true;
  const lower = content.toLowerCase();

  if (lower === 'clear' || lower === 'reset chat' || lower === 'clear memory') {
    sidekickHistory.delete(message.channel.id);
    await message.reply('Cleared our conversation memory.');
    return true;
  }

  if (lower === 'ai status' || lower === 'diag' || lower === 'provider status') {
    await message.reply({
      embeds: [new EmbedBuilder().setColor(0x55aaff).setDescription(getProviderStatusSummary())]
    });
    return true;
  }

  const { githubOwner } = getEnvConfig();
  await message.channel.sendTyping().catch(() => {});

  const systemPrompt =
    `You are **Pratik's Unrestricted Owner AI Engineering Agent** inside private #owner-github (strictly owner-locked). ` +
    `You have full GitHub coding & repo authority across ALL of ${githubOwner}'s public & private repos (including "veltafk" — VeltLauncher Android/PC/License/Bot), plus Discord (${message.guild?.name || 'VeltLauncher'}), Portfolio, and VeltLauncher licenses. ` +
    `When asked to add a feature or fix a bug on VeltLauncher or any repo: explore files with github_get_tree/github_search_code, read exact line ranges with github_read_file, apply surgical edits with github_patch_file (or create new files with github_write_file), and commit directly (or on a branch + PR if asked). ` +
    `Never print raw secrets/tokens/env values. When live data/action is needed, emit ONLY:\n` +
    '```tool\n{"tool":"name","args":{...}}\n```\n' +
    `Wait for tool results; never fabricate success. Otherwise reply directly in concise Markdown with commit/PR links.\n` +
    SIDEKICK_TOOL_GUIDE.replace('{OWNER}', githubOwner);

  const history = getHistory(message.channel.id);
  const workingMessages = [
    { role: 'system', content: systemPrompt },
    ...history,
    { role: 'user', content }
  ];

  const toolsUsed = [];
  const confirmations = [];
  let finalReply = null;
  let usedErrorFallback = false;

  try {
    for (let step = 0; step < SIDEKICK_MAX_STEPS; step++) {
      const llmResult = await callLlmWithFallback(workingMessages, { maxTokens: 4096, temperature: 0.3 });
      const raw = llmResult.text;
      if (!raw) {
        let localReply = null;
        try {
          localReply = await tryLocalSidekickFallback(content, { client: message.client, guild: message.guild });
        } catch (err) {
          localReply = `Direct command failed: ${err.message}`;
        }
        const diagLine = formatDiagnostics(llmResult.diagnostics);
        if (localReply) {
          finalReply = `${localReply}\n\n*(AI offline — handled locally. Diagnostics: ${diagLine})*`;
          usedErrorFallback = true;
        } else {
          finalReply =
            `AI providers are temporarily unavailable right now.\n` +
            `**Diagnostics:** ${diagLine}\n` +
            `You can still type \`ai status\`, \`status\`, \`scan\`, \`prs\`, \`stats\`, or use \`/gh\` slash commands.`;
          usedErrorFallback = true;
        }
        break;
      }

      const parsed = parseSidekickStep(raw);
      if (parsed.kind === 'reply') {
        finalReply = parsed.text;
        break;
      }

      toolsUsed.push(parsed.tool);
      await message.channel.sendTyping().catch(() => {});

      let toolResult;
      try {
        toolResult = await executeSidekickTool(parsed.tool, parsed.args, {
          client: message.client,
          guild: message.guild
        });
      } catch (err) {
        toolResult = { ok: false, error: err.message };
      }

      if (DANGEROUS_TOOLS.has(parsed.tool) && toolResult?.pendingConfirmation) {
        confirmations.push(toolResult);
        workingMessages.push({ role: 'assistant', content: `\`\`\`tool\n${JSON.stringify({ tool: parsed.tool, args: parsed.args })}\n\`\`\`` });
        workingMessages.push({
          role: 'user',
          content: `Tool result (${parsed.tool}): Queued for owner confirmation via buttons. Briefly tell the owner to click Confirm or Cancel below to execute: ${toolResult.summary}`
        });
      } else {
        const serialized = JSON.stringify(toolResult).slice(0, 14000);
        workingMessages.push({ role: 'assistant', content: `\`\`\`tool\n${JSON.stringify({ tool: parsed.tool, args: parsed.args })}\n\`\`\`` });
        workingMessages.push({ role: 'user', content: `Tool result (${parsed.tool}):\n${serialized}` });
      }
    }

    if (!finalReply) {
      finalReply =
        toolsUsed.length > 0
          ? `Finished running: ${toolsUsed.map((t) => `\`${t}\``).join(', ')}. Let me know if you want to continue.`
          : 'Done.';
    }

    if (!usedErrorFallback) {
      appendHistory(message.channel.id, content, finalReply);
    }

    const chunks = splitDiscordChunks(finalReply, 3900);
    const footerText =
      toolsUsed.length > 0
        ? `Owner Sidekick · Actions: ${[...new Set(toolsUsed)].join(', ')}`
        : 'Owner Sidekick · Type "clear" to reset memory';

    for (let i = 0; i < chunks.length; i++) {
      const embed = new EmbedBuilder()
        .setColor(0x55aaff)
        .setDescription(chunks[i])
        .setFooter({ text: chunks.length > 1 ? `${footerText} · Part ${i + 1}/${chunks.length}` : footerText });
      if (i === 0) await message.reply({ embeds: [embed] });
      else await message.channel.send({ embeds: [embed] });
    }

    for (const c of confirmations) {
      const confirmEmbed = new EmbedBuilder()
        .setColor(0x47b840)
        .setTitle('⚠️ Confirm Destructive Action')
        .setDescription(`${c.summary}\n\n*Expires in 5 minutes. Only the Owner can confirm.*`);
      const row = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(`gh_confirm:${c.token}`).setLabel('Confirm').setStyle(ButtonStyle.Danger),
        new ButtonBuilder().setCustomId(`gh_cancel:${c.token}`).setLabel('Cancel').setStyle(ButtonStyle.Secondary)
      );
      await message.channel.send({ embeds: [confirmEmbed], components: [row] });
    }
  } catch (err) {
    await message.reply(`Sidekick error: ${err.message}`);
  }
  return true;
}

export async function initGithubOwner(client, deps = {}) {
  if (deps.licenseApi) injectedLicenseApi = deps.licenseApi;
  const { guildId, githubOwner } = getEnvConfig();
  if (!guildId) return;
  const guild = await client.guilds.fetch(guildId);
  await ensureStrictOwnerGithubChannel(guild, client);
  console.log(`[GitHubOwner] Owner AI Sidekick ready — watching ${githubOwner} public repos every 3m`);

  setTimeout(() => {
    pollIncomingPrs(client).catch((err) => console.error('[GitHubOwner] Initial poll error:', err.message));
  }, 10_000);

  setInterval(() => {
    pollIncomingPrs(client).catch((err) => console.error('[GitHubOwner] Poll error:', err.message));
  }, POLL_INTERVAL_MS);
}
