import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  BUILTIN_PORTFOLIO_IDS,
  DANGEROUS_TOOLS,
  SIDEKICK_TOOL_NAMES,
  buildPortfolioProjectEntry,
  isStrictOwner,
  parseGhCustomId,
  parseSidekickStep,
  runPrHeuristics,
  slugifyProjectId,
  splitDiscordChunks,
  stripThinkingTags
} from '../src/githubOwnerCore.js';
import {
  callLlmWithFallback,
  formatDiagnostics,
  getProviderStatusSummary,
  normalizeGeminiContents,
  resetLlmState
} from '../src/llmClient.js';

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
  it('defines 48 sidekick tools including unrestricted GitHub coding tools', () => {
    assert.equal(SIDEKICK_TOOL_NAMES.size, 48);
    assert.equal(DANGEROUS_TOOLS.has('discord_delete_channel'), true);
    assert.equal(DANGEROUS_TOOLS.has('discord_kick_or_ban'), true);
    assert.equal(DANGEROUS_TOOLS.has('github_list_repos'), false);
    assert.equal(SIDEKICK_TOOL_NAMES.has('github_patch_file'), true);
    assert.equal(SIDEKICK_TOOL_NAMES.has('github_get_tree'), true);
    assert.equal(SIDEKICK_TOOL_NAMES.has('github_search_code'), true);
    assert.equal(SIDEKICK_TOOL_NAMES.has('github_raw_api'), true);
    assert.equal(SIDEKICK_TOOL_NAMES.has('portfolio_sync'), true);
  });

  it('builds safe portfolio entries and slugifies ids cleanly', () => {
    assert.equal(slugifyProjectId('My_Cool Tool!'), 'my-cool-tool');
    assert.equal(BUILTIN_PORTFOLIO_IDS.has('clauseradar'), true);
    const entry = buildPortfolioProjectEntry({
      name: 'SnapDiff',
      description: 'Fast visual diff tool. Made with AI.',
      language: 'TypeScript',
      homepage: 'https://pratwhou.github.io/snapdiff/',
      html_url: 'https://github.com/Pratwhou/snapdiff',
      license: { spdx_id: 'AGPL-3.0' },
      topics: ['web', 'diff'],
      stargazers_count: 12,
      pushed_at: '2026-12-20T00:00:00Z'
    });
    assert.equal(entry.id, 'snapdiff');
    assert.equal(entry.cat, 'web');
    assert.equal(entry.license, 'AGPL-3.0');
    assert.equal(entry.stars, 12);
    assert.equal(/made with ai/i.test(entry.summary), false);
    assert.equal(entry.liveUrl, 'https://pratwhou.github.io/snapdiff/');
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

function mockResponse(status, body, headers = {}) {
  const headerMap = new Map(Object.entries(headers).map(([k, v]) => [k.toLowerCase(), String(v)]));
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: { get: (k) => headerMap.get(String(k).toLowerCase()) ?? null },
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => (typeof body === 'string' ? JSON.parse(body) : body)
  };
}

describe('llmClient helpers & fallback', () => {
  it('merges consecutive same-role messages and extracts systemInstruction for Gemini', () => {
    const out = normalizeGeminiContents([
      { role: 'system', content: 'sys1' },
      { role: 'system', content: 'sys2' },
      { role: 'user', content: 'hello' },
      { role: 'user', content: 'follow-up' },
      { role: 'assistant', content: 'part1' },
      { role: 'assistant', content: '   ' },
      { role: 'assistant', content: 'part2' },
      { role: 'user', content: 'tool result' }
    ]);
    assert.deepEqual(out.systemInstruction, { parts: [{ text: 'sys1\n\nsys2' }] });
    assert.deepEqual(out.contents, [
      { role: 'user', parts: [{ text: 'hello\n\nfollow-up' }] },
      { role: 'model', parts: [{ text: 'part1\n\npart2' }] },
      { role: 'user', parts: [{ text: 'tool result' }] }
    ]);
  });

  it('summarizes provider status without leaking secret values', () => {
    resetLlmState();
    const secretGroq = 'gsk_supersecretvalue123456';
    const summary = getProviderStatusSummary({
      GROQ_API_KEY: secretGroq,
      GITHUB_TOKEN: 'ghp_anothersecret1234567890'
    });
    assert.match(summary, /GROQ_API_KEY.*✅ set/);
    assert.match(summary, /GEMINI_API_KEY.*❌ missing/);
    assert.match(summary, /GITHUB_TOKEN.*✅ set/);
    assert.ok(!summary.includes(secretGroq));
    assert.ok(!summary.includes('ghp_anothersecret1234567890'));
  });

  it('rotates past Groq 429 cooldowns to the next model', async () => {
    resetLlmState();
    const calledModels = [];
    const fetchImpl = async (_url, init) => {
      const body = JSON.parse(init.body);
      calledModels.push(body.model);
      if (calledModels.length === 1) {
        return mockResponse(429, { error: { message: 'rate limit' } }, { 'retry-after': '120' });
      }
      return mockResponse(200, { choices: [{ message: { content: 'ok from backup' } }] });
    };
    const res = await callLlmWithFallback([{ role: 'user', content: 'hi' }], {
      env: { GROQ_API_KEY: 'gsk_testkey_1234567890' },
      fetchImpl
    });
    assert.equal(res.text, 'ok from backup');
    assert.equal(res.provider, 'groq');
    assert.equal(calledModels.length, 2);
    assert.notEqual(calledModels[0], calledModels[1]);
  });

  it('retries Groq 400 max_tokens error using max_completion_tokens', async () => {
    resetLlmState();
    const payloads = [];
    const fetchImpl = async (_url, init) => {
      const body = JSON.parse(init.body);
      payloads.push(body);
      if (body.max_tokens !== undefined) {
        return mockResponse(400, { error: { message: 'Use max_completion_tokens instead of max_tokens' } });
      }
      return mockResponse(200, { choices: [{ message: { content: 'retried ok' } }] });
    };
    const res = await callLlmWithFallback([{ role: 'user', content: 'hi' }], {
      env: { GROQ_API_KEY: 'gsk_testkey_1234567890', GROQ_MODEL: 'custom-model' },
      fetchImpl
    });
    assert.equal(res.text, 'retried ok');
    assert.equal(payloads.length, 2);
    assert.equal(payloads[0].max_tokens, 2048);
    assert.equal(payloads[1].max_completion_tokens, 2048);
    assert.equal(payloads[1].max_tokens, undefined);
  });

  it('discovers active Groq chat models when hardcoded models return 404', async () => {
    resetLlmState();
    const calls = [];
    const fetchImpl = async (url, init) => {
      if (url.endsWith('/openai/v1/models')) {
        calls.push('discover');
        return mockResponse(200, {
          data: [
            { id: 'whisper-large-v3' },
            { id: 'meta-llama/llama-guard-4-12b' },
            { id: 'live-chat-model-99b' }
          ]
        });
      }
      const body = JSON.parse(init.body);
      calls.push(body.model);
      if (body.model === 'live-chat-model-99b') {
        return mockResponse(200, { choices: [{ message: { content: 'discovered works' } }] });
      }
      return mockResponse(404, { error: { message: 'model not found' } });
    };
    const res = await callLlmWithFallback([{ role: 'user', content: 'hi' }], {
      env: { GROQ_API_KEY: 'gsk_testkey_1234567890' },
      fetchImpl
    });
    assert.equal(res.text, 'discovered works');
    assert.equal(res.model, 'live-chat-model-99b');
    assert.ok(calls.includes('discover'));
  });

  it('fast-fails Groq 401 and falls back to Gemini cleanly', async () => {
    resetLlmState();
    const groqCalls = [];
    const fetchImpl = async (url, init) => {
      if (url.includes('api.groq.com')) {
        groqCalls.push(JSON.parse(init.body).model);
        return mockResponse(401, { error: { message: 'Invalid API Key' } });
      }
      if (url.includes('generativelanguage.googleapis.com')) {
        return mockResponse(200, {
          candidates: [{ content: { parts: [{ text: 'hello from gemini' }] } }]
        });
      }
      throw new Error(`Unexpected URL: ${url}`);
    };
    const res = await callLlmWithFallback([{ role: 'user', content: 'ping' }], {
      env: {
        GROQ_API_KEY: 'gsk_invalid_1234567890',
        GEMINI_API_KEY: 'AIzaTestKey1234567890'
      },
      fetchImpl
    });
    assert.equal(groqCalls.length, 1);
    assert.equal(res.provider, 'gemini');
    assert.equal(res.text, 'hello from gemini');
    assert.match(formatDiagnostics(res.diagnostics), /Groq HTTP 401/);
  });

  it('returns clear diagnostic message when no API keys are configured', async () => {
    resetLlmState();
    const res = await callLlmWithFallback([{ role: 'user', content: 'ping' }], {
      env: {},
      fetchImpl: async () => {
        throw new Error('should not be called');
      }
    });
    assert.equal(res.text, null);
    assert.match(formatDiagnostics(res.diagnostics), /No AI API keys configured/);
  });
});
