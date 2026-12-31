import path from 'node:path';

export const CHANNEL_PATTERN = /owner-github/i;

export const SIDEKICK_TOOL_NAMES = new Set([
  // GitHub (28 — unrestricted owner engineering & repo management)
  'github_list_repos',
  'github_scan_prs',
  'github_list_prs',
  'github_list_issues',
  'github_get_tree',
  'github_search_code',
  'github_read_file',
  'github_write_file',
  'github_patch_file',
  'github_delete_file',
  'github_list_branches',
  'github_create_branch',
  'github_create_pr',
  'github_list_commits',
  'github_get_commit',
  'github_create_issue',
  'github_comment',
  'github_review_pr',
  'github_merge_pr',
  'github_close',
  'github_update_repo',
  'github_create_repo',
  'github_delete_repo',
  'github_list_ci_runs',
  'github_get_ci_logs',
  'github_trigger_workflow',
  'github_manage_releases',
  'github_raw_api',
  // Discord (10)
  'discord_server_info',
  'discord_send_message',
  'discord_read_messages',
  'discord_create_channel',
  'discord_dm_user',
  'discord_manage_role',
  'discord_timeout_member',
  'discord_find_member',
  'discord_delete_channel',
  'discord_kick_or_ban',
  // VeltLauncher License Server (5)
  'license_stats',
  'license_list_keys',
  'license_create_key',
  'license_revoke_key',
  'license_reset_device',
  // Portfolio Website Sync (5)
  'portfolio_list',
  'portfolio_sync',
  'portfolio_add_project',
  'portfolio_remove_project',
  'portfolio_update_site'
]);

export const BUILTIN_PORTFOLIO_IDS = new Set([
  'veltlauncher',
  'clauseradar',
  'envguard',
  'cleanpic',
  'fairshare',
  'portwatch',
  'loglens'
]);

export const EXCLUDED_PORTFOLIO_REPOS = new Set([
  'portfolio',
  '.github',
  'veltafk',
  'pocketcraft-afk'
]);

export function slugifyProjectId(name) {
  return String(name || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 48);
}

export function buildPortfolioProjectEntry(repo, overrides = {}) {
  const rawName = String(repo?.name || '').trim();
  const id = slugifyProjectId(overrides.id || rawName);
  if (!id) throw new Error('Repository name cannot produce a valid project id.');

  const lang = String(repo?.language || '').trim();
  const licenseId = repo?.license?.spdx_id && repo.license.spdx_id !== 'NOASSERTION'
    ? String(repo.license.spdx_id)
    : 'Open Source';
  const topics = Array.isArray(repo?.topics) ? repo.topics.map((t) => String(t).trim()).filter(Boolean).slice(0, 4) : [];
  const homepage = String(overrides.liveUrl ?? repo?.homepage ?? '').trim();
  const safeLiveUrl = /^https?:\/\//i.test(homepage) ? homepage : '';
  const isPrivate = Boolean(repo?.private);
  const safeRepoUrl = !isPrivate && /^https?:\/\//i.test(String(repo?.html_url || ''))
    ? String(repo.html_url)
    : '';

  const lowerLang = lang.toLowerCase();
  const webTopics = topics.some((t) => /^(web|webapp|website|frontend|browser|pwa|html|css|react|vite)$/i.test(t));
  const defaultCat = (safeLiveUrl && !/cli/i.test(rawName)) || ['html', 'css', 'vue', 'svelte'].includes(lowerLang) || webTopics
    ? 'web'
    : 'systems';
  const cat = overrides.cat === 'web' || overrides.cat === 'systems' ? overrides.cat : defaultCat;

  const defaultKind = cat === 'web'
    ? 'Web App'
    : lang
    ? `${lang} Tool`
    : 'Open-Source Tool';
  const pushedYear = String(repo?.pushed_at || repo?.created_at || new Date().toISOString()).slice(0, 4);
  const cleanSummary = String(overrides.summary || repo?.description || `${rawName} — original project on GitHub.`)
    .replace(/\bmade with ai\b|\bai[- ]generated\b/gi, '')
    .trim()
    .slice(0, 260);
  const stackParts = [lang, licenseId !== 'Open Source' ? licenseId : ''].filter(Boolean);
  const stack = String(overrides.stack || (stackParts.length ? stackParts.join(' · ') : 'GitHub Repository')).trim();
  const highlights = Array.isArray(overrides.highlights) && overrides.highlights.length > 0
    ? overrides.highlights.map((h) => String(h).trim()).filter(Boolean).slice(0, 5)
    : [
        cleanSummary,
        ...(safeLiveUrl ? [`Live deployment available at ${safeLiveUrl}.`] : []),
        ...(topics.length ? [`Topics: ${topics.join(', ')}.`] : [])
      ].slice(0, 4);

  return {
    id,
    title: String(overrides.title || rawName).trim().slice(0, 64),
    cat,
    kind: String(overrides.kind || defaultKind).trim().slice(0, 32),
    year: /^\d{4}$/.test(pushedYear) ? pushedYear : '2026',
    stack: stack.slice(0, 64),
    license: String(overrides.license || licenseId).trim().slice(0, 32),
    summary: cleanSummary,
    highlights,
    liveUrl: safeLiveUrl,
    repoUrl: safeRepoUrl,
    command: String(overrides.command || '').trim().slice(0, 120),
    stars: Number(repo?.stargazers_count) || 0,
    topics
  };
}

export const DANGEROUS_TOOLS = new Set([
  'discord_delete_channel',
  'discord_kick_or_ban'
]);

const SECRET_PATTERNS = [
  { label: 'AWS access key pattern', regex: /\b(?:AKIA|ASIA)[0-9A-Z]{16}\b/ },
  { label: 'GitHub PAT pattern', regex: /\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{36,}\b/ },
  { label: 'GitHub fine-grained token pattern', regex: /\bgithub_pat_[A-Za-z0-9_]{60,}\b/ },
  { label: 'Stripe live key pattern', regex: /\b(?:sk|rk)_live_[0-9A-Za-z]{20,}\b/ },
  { label: 'Private key header', regex: /-----BEGIN (?:RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY-----/ },
  { label: 'Discord token pattern', regex: /\b[MN][A-Za-z\d]{23,28}\.[A-Za-z\d_-]{6}\.[A-Za-z\d_-]{27,38}\b/ }
];

export function isStrictOwner(userId, configuredOwnerId = process.env.OWNER_ID?.trim() || '') {
  return Boolean(configuredOwnerId && userId && String(userId) === String(configuredOwnerId));
}

export function isOwnerGithubChannel(channel) {
  return Boolean(channel && CHANNEL_PATTERN.test(channel.name || ''));
}

export function parseGhCustomId(customId) {
  if (typeof customId !== 'string') return null;
  if (customId.startsWith('gh_act:')) {
    const parts = customId.split(':');
    if (parts.length !== 4) return null;
    const [, action, repo, numStr] = parts;
    const number = Number(numStr);
    if (!['merge', 'approve', 'reqchanges', 'close'].includes(action)) return null;
    if (!/^[A-Za-z0-9._-]+$/.test(repo)) return null;
    if (!Number.isInteger(number) || number <= 0) return null;
    return { kind: 'button', action, repo, number };
  }
  if (customId.startsWith('gh_modal_req:')) {
    const parts = customId.split(':');
    if (parts.length !== 3) return null;
    const [, repo, numStr] = parts;
    const number = Number(numStr);
    if (!/^[A-Za-z0-9._-]+$/.test(repo)) return null;
    if (!Number.isInteger(number) || number <= 0) return null;
    return { kind: 'modal', action: 'reqchanges', repo, number };
  }
  if (customId.startsWith('gh_confirm:') || customId.startsWith('gh_cancel:')) {
    const parts = customId.split(':');
    if (parts.length !== 2) return null;
    const [prefix, token] = parts;
    if (!/^[a-z0-9]{6,24}$/i.test(token)) return null;
    return {
      kind: 'confirm',
      action: prefix === 'gh_confirm' ? 'confirm' : 'cancel',
      token
    };
  }
  return null;
}

export function stripThinkingTags(text) {
  return String(text || '')
    .replace(/<think>[\s\S]*?<\/think>/gi, '')
    .trim();
}

export function parseSidekickStep(rawText) {
  const cleaned = stripThinkingTags(rawText);
  if (!cleaned) return { kind: 'reply', text: '' };

  // 1. Prefer fenced ```tool ... ``` or ```json ... ``` blocks containing {"tool": "...", "args": {...}}
  const fenceRe = /```(?:tool|json)?\s*\r?\n([\s\S]*?)```/gi;
  let match;
  while ((match = fenceRe.exec(cleaned)) !== null) {
    const candidate = match[1].trim();
    if (!candidate.startsWith('{') || !candidate.endsWith('}')) continue;
    try {
      const parsed = JSON.parse(candidate);
      if (
        parsed &&
        typeof parsed === 'object' &&
        typeof parsed.tool === 'string' &&
        SIDEKICK_TOOL_NAMES.has(parsed.tool)
      ) {
        const args = parsed.args && typeof parsed.args === 'object' && !Array.isArray(parsed.args) ? parsed.args : {};
        const preface = cleaned.slice(0, match.index).trim();
        return { kind: 'tool', tool: parsed.tool, args, preface };
      }
    } catch {
      // Not valid JSON tool block; keep scanning
    }
  }

  // 2. Fallback: standalone bare JSON object {"tool": "...", "args": {...}}
  if (cleaned.startsWith('{') && cleaned.endsWith('}')) {
    try {
      const parsed = JSON.parse(cleaned);
      if (
        parsed &&
        typeof parsed === 'object' &&
        typeof parsed.tool === 'string' &&
        SIDEKICK_TOOL_NAMES.has(parsed.tool)
      ) {
        const args = parsed.args && typeof parsed.args === 'object' && !Array.isArray(parsed.args) ? parsed.args : {};
        return { kind: 'tool', tool: parsed.tool, args, preface: '' };
      }
    } catch {
      // Plain text reply that happens to start/end with braces
    }
  }

  return { kind: 'reply', text: cleaned };
}

export function splitDiscordChunks(text, maxLen = 3900) {
  const str = String(text || '').trim();
  if (!str) return [''];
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

/**
 * Deterministic security & quality heuristics for incoming pull requests.
 */
export function runPrHeuristics({ pr, files = [], checks = [] }) {
  const critical = [];
  const cautions = [];
  const totalChanges = files.reduce((acc, f) => acc + (f.additions || 0) + (f.deletions || 0), 0);

  for (const f of files) {
    const name = f.filename || '';
    if (/^license(?:\.md|\.txt)?$/i.test(path.basename(name))) {
      critical.push(`Modifies license file: \`${name}\``);
    }
    if (/^\.github\/workflows\//i.test(name)) {
      critical.push(`Modifies CI/workflow file: \`${name}\``);
    }
    const patch = f.patch || '';
    if (patch) {
      for (const line of patch.split('\n')) {
        if (!line.startsWith('+') || line.startsWith('+++')) continue;
        for (const sig of SECRET_PATTERNS) {
          if (sig.regex.test(line)) {
            critical.push(`Possible secret detected in \`${name}\` (${sig.label})`);
            break;
          }
        }
      }
    }
  }

  const failingChecks = checks.filter(
    (c) => c.status === 'completed' && ['failure', 'timed_out', 'action_required'].includes(c.conclusion)
  );
  const pendingChecks = checks.filter((c) => c.status !== 'completed');
  if (failingChecks.length > 0) {
    critical.push(`Failing CI check(s): ${failingChecks.map((c) => c.name).slice(0, 3).join(', ')}`);
  }
  if (pendingChecks.length > 0) {
    cautions.push(`${pendingChecks.length} CI check(s) still pending`);
  }

  const bodyLen = (pr?.body || '').trim().length;
  if (bodyLen < 15) {
    cautions.push('PR description is missing or very short (<15 chars)');
  }
  if (files.length > 25 || totalChanges > 1000) {
    cautions.push(`Large PR (${files.length} files, ${totalChanges} changed lines)`);
  }
  if (pr?.mergeable === false) {
    cautions.push('Has merge conflicts with base branch');
  }

  let verdict = 'PRE_APPROVED';
  if (critical.length > 0) {
    verdict = 'FLAGGED';
  } else if (cautions.length >= 2) {
    verdict = 'NEEDS_CHANGES';
  }

  return {
    verdict,
    critical,
    cautions,
    stats: {
      filesChanged: files.length,
      additions: files.reduce((a, f) => a + (f.additions || 0), 0),
      deletions: files.reduce((a, f) => a + (f.deletions || 0), 0),
      failingChecks: failingChecks.length,
      pendingChecks: pendingChecks.length,
      passingChecks: checks.filter((c) => c.conclusion === 'success').length
    }
  };
}
