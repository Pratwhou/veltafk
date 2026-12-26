import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { SUPPORT_QA_INACTIVITY_MS, shouldPurgeSupportQa } from '../src/supportQaPurge.js';

describe('shouldPurgeSupportQa', () => {
  it('waits a full 30m after the newest message when no typing occurred', () => {
    const start = 1_000_000;
    assert.equal(
      shouldPurgeSupportQa({ lastActivityMs: 0, newestMessageMs: start, nowMs: start + SUPPORT_QA_INACTIVITY_MS - 1 }),
      false
    );
    assert.equal(
      shouldPurgeSupportQa({ lastActivityMs: 0, newestMessageMs: start, nowMs: start + SUPPORT_QA_INACTIVITY_MS }),
      true
    );
  });

  it('defers purge when a user typed or sent a reply more recently than the newest message', () => {
    const msgTime = 1_000_000;
    const typingTime = msgTime + 20 * 60 * 1000;
    assert.equal(
      shouldPurgeSupportQa({
        lastActivityMs: typingTime,
        newestMessageMs: msgTime,
        nowMs: msgTime + SUPPORT_QA_INACTIVITY_MS + 1000
      }),
      false
    );
    assert.equal(
      shouldPurgeSupportQa({
        lastActivityMs: typingTime,
        newestMessageMs: msgTime,
        nowMs: typingTime + SUPPORT_QA_INACTIVITY_MS
      }),
      true
    );
  });

  it('never purges when no activity or messages are recorded', () => {
    assert.equal(shouldPurgeSupportQa({ lastActivityMs: 0, newestMessageMs: 0, nowMs: 9_999_999 }), false);
  });
});
