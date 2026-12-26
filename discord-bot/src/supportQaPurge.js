export const SUPPORT_QA_INACTIVITY_MS = 30 * 60 * 1000;

/**
 * Return true only when #support-questions has been quiet for at least
 * `inactivityMs` across both the latest persisted message and live activity
 * (messages, replies, and typing events).
 */
export function shouldPurgeSupportQa({
  lastActivityMs = 0,
  newestMessageMs = 0,
  nowMs = Date.now(),
  inactivityMs = SUPPORT_QA_INACTIVITY_MS
} = {}) {
  const latest = Math.max(Number(lastActivityMs) || 0, Number(newestMessageMs) || 0);
  if (latest <= 0) return false;
  return nowMs - latest >= inactivityMs;
}
