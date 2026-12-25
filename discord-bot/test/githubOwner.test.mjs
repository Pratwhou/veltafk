import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  DANGEROUS_TOOLS,
  SIDEKICK_TOOL_NAMES,
  isStrictOwner,
  parseGhCustomId,
  parseSidekickStep,
  runPrHeuristics,
  splitDiscordChunks,
  stripThinkingTags
} from '../src/githubOwnerCore.js';

describe('isStrictOwner', () => {
  it('allows only exact matching OWNER_ID', () => {
    assert.equal(isStrictOwner('12345', '12345'), true);
    assert.equal(isStrictOwner('99999', '12345'), false);
    assert.equal(isStrictOwner('12345', ''), false);
    assert.equal(isStrictOwner('', '12345'), false);
  });
});

describe('parseGhCustomId', () => {
  it('parses valid button, modal, and confirm/cancel custom IDs', () => {
    assert.deepEqual(parseGhCustomId('gh_act:merge:clauseradar:12'), {
      kind: 'button',
      action: 'merge',
      repo: 'clauseradar',
      number: 12,
    });
    assert.deepEqual(parseGhCustomId('gh_modal_req:portwatch:4'), {
      kind: 'modal',
      action: 'reqchanges',
      repo: 'portwatch',
      number: 4,
    });
    assert.deepEqual(parseGhCustomId('gh_confirm:a1b2c3d4e5f6'), {
      kind: 'confirm',
      action: 'confirm',
      token: 'a1b2c3d4e5f6',
    });
    assert.deepEqual(parseGhCustomId('gh_cancel:abc123def456'), {
      kind: 'confirm',
      action: 'cancel',
      token: 'abc123def456',
    });
  });

  it('rejects malformed or unauthorized custom IDs', () => {
    assert.equal(parseGhCustomId('adm_list_keys'), null);
    assert.equal(parseGhCustomId('gh_act:delete:repo:1'), null);
    assert.equal(parseGhCustomId('gh_act:merge:bad/repo:1'), null);
    assert.equal(parseGhCustomId('gh_act:merge:repo:abc'), null);
    assert.equal(parseGhCustomId('gh_confirm:bad'), null);
    assert.equal(parseGhCustomId('gh_confirm:bad!token'), null);
  });
});

describe('stripThinkingTags & parseSidekickStep', () => {
  it('defines 29 sidekick tools and marks destructive ones dangerous', () => {
    assert.equal(SIDEKICK_TOOL_NAMES.size, 29);
    assert.equal(DANGEROUS_TOOLS.has('discord_delete_channel'), true);
    assert.equal(DANGEROUS_TOOLS.has('discord_kick_or_ban'), true);
    assert.equal(DANGEROUS_TOOLS.has('github_list_repos'), false);
  });

  it('strips <think> reasoning tags cleanly', () => {
    const out = stripThinkingTags('<think>internal plan here</think>\nHello Pratik!');
    assert.equal(out, 'Hello Pratik!');
  });

  it('parses fenced tool blocks and bare JSON tool calls', () => {
    const fenced = parseSidekickStep(
      '<think>check keys</think>\nChecking now:\n```tool\n{"tool":"license_stats","args":{}}\n```'
    );
    assert.deepEqual(fenced, {
      kind: 'tool',
      tool: 'license_stats',
      args: {},
      preface: 'Checking now:'
    });

    const bare = parseSidekickStep('{"tool":"github_create_issue","args":{"repo":"clauseradar","title":"Hi","body":"Desc"}}');
    assert.equal(bare.kind, 'tool');
    assert.equal(bare.tool, 'github_create_issue');
    assert.equal(bare.args.repo, 'clauseradar');
  });

  it('ignores unknown tool names and leaves normal prose/code replies untouched', () => {
    const unknown = parseSidekickStep('```tool\n{"tool":"delete_everything","args":{}}\n```');
    assert.equal(unknown.kind, 'reply');

    const prose = parseSidekickStep('Use `async/await` in Python like `async def fetch(): ...`');
    assert.equal(prose.kind, 'reply');
    assert.match(prose.text, /async\/await/);
  });
});

describe('splitDiscordChunks', () => {
  it('splits long replies cleanly under maxLen', () => {
    const long = Array.from({ length: 120 }, (_, i) => `Line ${i + 1}: example text content here.`).join('\n');
    const chunks = splitDiscordChunks(long, 600);
    assert.ok(chunks.length >= 6);
    for (const c of chunks) {
      assert.ok(c.length <= 600);
    }
  });
});

describe('runPrHeuristics', () => {
  it('pre-approves a clean small PR with description and passing checks', () => {
    const res = runPrHeuristics({
      pr: { body: 'Fixes typo in parser regex and adds unit test.', mergeable: true },
      files: [{ filename: 'docs/src/rules.mjs', additions: 4, deletions: 1, patch: '+ // clean fix' }],
      checks: [{ name: 'test', status: 'completed', conclusion: 'success' }],
    });
    assert.equal(res.verdict, 'PRE_APPROVED');
    assert.equal(res.critical.length, 0);
  });

  it('flags LICENSE edits, workflow edits, leaked tokens, and failing CI', () => {
    const fakePat = 'ghp_' + 'a1b2c3d4e5'.repeat(4);
    const res = runPrHeuristics({
      pr: { body: 'update', mergeable: true },
      files: [
        { filename: 'LICENSE', additions: 1, deletions: 500, patch: '+ MIT' },
        { filename: '.github/workflows/ci.yml', additions: 5, deletions: 0, patch: '+ run: echo ok' },
        { filename: 'src/app.js', additions: 1, deletions: 0, patch: `+ const tok = "${fakePat}";` },
      ],
      checks: [{ name: 'ci', status: 'completed', conclusion: 'failure' }],
    });
    assert.equal(res.verdict, 'FLAGGED');
    assert.ok(res.critical.some((c) => c.includes('license')));
    assert.ok(res.critical.some((c) => c.includes('CI/workflow')));
    assert.ok(res.critical.some((c) => c.includes('secret')));
    assert.ok(res.critical.some((c) => c.includes('Failing CI')));
  });
});
