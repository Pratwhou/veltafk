import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { isStrictOwner, parseGhCustomId, runPrHeuristics } from '../src/githubOwnerCore.js';

describe('isStrictOwner', () => {
  it('allows only exact matching OWNER_ID', () => {
    assert.equal(isStrictOwner('12345', '12345'), true);
    assert.equal(isStrictOwner('99999', '12345'), false);
    assert.equal(isStrictOwner('12345', ''), false);
    assert.equal(isStrictOwner('', '12345'), false);
  });
});

describe('parseGhCustomId', () => {
  it('parses valid button and modal custom IDs', () => {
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
  });

  it('rejects malformed or unauthorized custom IDs', () => {
    assert.equal(parseGhCustomId('adm_list_keys'), null);
    assert.equal(parseGhCustomId('gh_act:delete:repo:1'), null);
    assert.equal(parseGhCustomId('gh_act:merge:bad/repo:1'), null);
    assert.equal(parseGhCustomId('gh_act:merge:repo:abc'), null);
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
