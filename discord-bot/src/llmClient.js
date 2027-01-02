// Zero-dependency multi-provider LLM client with cooldown rotation,
// Groq dynamic model discovery, Gemini role merging, and sanitized diagnostics.

const GROQ_MODELS_CACHE_TTL_MS = 60 * 60 * 1000;
const NON_CHAT_GROQ_MODEL_RE = /whisper|tts|guard|safeguard|orpheus|embed|vision-preview/i;
const DEFAULT_GROQ_MODELS = [
  'llama-3.3-70b-versatile',
  'meta-llama/llama-4-scout-17b-16e-instruct',
  'llama-3.1-8b-instant',
  'qwen/qwen3.8-27b',
  'openai/gpt-oss-120b',
  'openai/gpt-oss-20b'
];
const DEFAULT_GEMINI_MODELS = [
  'gemini-3-flash-preview',
  'gemini-3.1-flash-lite-preview',
  'gemini-2.5-flash-lite',
  'gemini-2.5-flash'
];
const DEFAULT_OPENROUTER_MODELS = [
  'openrouter/free',
  'meta-llama/llama-3.3-70b-instruct:free'
];
const DEFAULT_XAI_MODELS = ['grok-3-mini', 'grok-2-latest'];
const STATUS_KEYS = [
  'GROQ_API_KEY',
  'GEMINI_API_KEY',
  'OPENROUTER_API_KEY',
  'OPENAI_API_KEY',
  'XAI_API_KEY',
  'GITHUB_TOKEN'
];

const modelCooldowns = new Map();
let groqModelsCache = { fetchedAt: 0, models: [] };
let lastDiagnostic = '';

export function resetLlmState() {
  modelCooldowns.clear();
  groqModelsCache = { fetchedAt: 0, models: [] };
  lastDiagnostic = '';
}

function collectSecretValues(env = process.env) {
  const names = [
    'GROQ_API_KEY',
    'GROQ_KEY',
    'GEMINI_API_KEY',
    'GOOGLE_API_KEY',
    'OPENROUTER_API_KEY',
    'OPENAI_API_KEY',
    'XAI_API_KEY',
    'GROK_API_KEY',
    'GITHUB_TOKEN',
    'GH_TOKEN',
    'DISCORD_TOKEN',
    'LICENSE_ADMIN_SECRET'
  ];
  return names
    .map((k) => String(env?.[k] || '').trim())
    .filter((v) => v.length >= 8);
}

function sanitizeText(raw, env = process.env) {
  let out = String(raw || '')
    .replace(/\s+/g, ' ')
    .replace(/Bearer\s+[A-Za-z0-9._~+/=-]+/gi, 'Bearer [redacted]')
    .replace(/key=[A-Za-z0-9._~+/=-]+/gi, 'key=[redacted]')
    .replace(/\b(?:gsk|sk|xai|AIza|ghp|gho|ghu|ghs|ghr|github_pat)[A-Za-z0-9._-]{10,}/g, '[redacted]');
  for (const secret of collectSecretValues(env)) {
    if (out.includes(secret)) out = out.split(secret).join('[redacted]');
  }
  return out.trim().slice(0, 140);
}

function uniqueModels(list) {
  return [...new Set(list.map((m) => String(m || '').trim()).filter(Boolean))];
}

function orderByCooldown(models) {
  const now = Date.now();
  return [
    ...models.filter((m) => (modelCooldowns.get(m) || 0) <= now),
    ...models.filter((m) => (modelCooldowns.get(m) || 0) > now)
  ];
}

function countActiveCooldowns() {
  const now = Date.now();
  let active = 0;
  for (const [k, until] of modelCooldowns.entries()) {
    if (until > now) active++;
    else modelCooldowns.delete(k);
  }
  return active;
}

function resolveEnvPresence(env, name) {
  if (name === 'GROQ_API_KEY') return Boolean((env?.GROQ_API_KEY || env?.GROQ_KEY || '').trim());
  if (name === 'GEMINI_API_KEY') return Boolean((env?.GEMINI_API_KEY || env?.GOOGLE_API_KEY || '').trim());
  if (name === 'XAI_API_KEY') return Boolean((env?.XAI_API_KEY || env?.GROK_API_KEY || '').trim());
  if (name === 'GITHUB_TOKEN') return Boolean((env?.GITHUB_TOKEN || env?.GH_TOKEN || '').trim());
  return Boolean((env?.[name] || '').trim());
}

export function normalizeGeminiContents(messages) {
  const systemParts = [];
  const contents = [];

  for (const msg of Array.isArray(messages) ? messages : []) {
    const text = String(msg?.content ?? '').trim();
    if (!text) continue;
    if (msg.role === 'system') {
      systemParts.push(text);
      continue;
    }
    const role = msg.role === 'assistant' ? 'model' : 'user';
    const prev = contents[contents.length - 1];
    if (prev && prev.role === role) {
      prev.parts[0].text += `\n\n${text}`;
    } else {
      contents.push({ role, parts: [{ text }] });
    }
  }

  return {
    systemInstruction: systemParts.length > 0 ? { parts: [{ text: systemParts.join('\n\n') }] } : undefined,
    contents
  };
}

export function formatDiagnostics(diagnostics) {
  const list = (Array.isArray(diagnostics) ? diagnostics : []).filter(Boolean);
  if (list.length === 0) return 'No provider error details captured.';
  const line = list.slice(0, 6).join('; ');
  return line.length > 420 ? line.slice(0, 417) + '...' : line;
}

export function getProviderStatusSummary(env = process.env) {
  const flags = STATUS_KEYS.map((key) => ({
    key,
    configured: resolveEnvPresence(env, key)
  }));
  const cooldowns = countActiveCooldowns();
  const lines = [
    '**AI Provider Status (no secret values shown):**',
    ...flags.map((f) => `• \`${f.key}\`: ${f.configured ? '✅ set' : '❌ missing'}`),
    `• Active model cooldowns: \`${cooldowns}\``,
    `• Last error: ${lastDiagnostic ? `\`${lastDiagnostic}\`` : 'none since last restart'}`
  ];
  return lines.join('\n');
}

async function readErrorMessage(res, env) {
  try {
    const raw = await res.text();
    if (!raw) return '';
    try {
      const parsed = JSON.parse(raw);
      return sanitizeText(parsed?.error?.message || parsed?.message || raw, env);
    } catch {
      return sanitizeText(raw, env);
    }
  } catch {
    return '';
  }
}

async function discoverGroqModels(groqKey, fetchImpl, env) {
  const now = Date.now();
  if (groqModelsCache.models.length > 0 && now - groqModelsCache.fetchedAt < GROQ_MODELS_CACHE_TTL_MS) {
    return groqModelsCache.models;
  }
  try {
    const res = await fetchImpl('https://api.groq.com/openai/v1/models', {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${groqKey}`,
        'User-Agent': 'VeltLauncher-Discord-Bot/1.6'
      },
      signal: AbortSignal.timeout(10000)
    });
    if (!res.ok) return [];
    const data = await res.json();
    const ids = (Array.isArray(data?.data) ? data.data : [])
      .map((item) => String(item?.id || '').trim())
      .filter((id) => id && !NON_CHAT_GROQ_MODEL_RE.test(id));
    groqModelsCache = { fetchedAt: now, models: ids };
    return ids;
  } catch (err) {
    console.error('[LLM] Groq model discovery failed:', sanitizeText(err?.message, env));
    return [];
  }
}

async function callGroqModel({ model, groqKey, messages, temperature, maxTokens, timeoutMs, fetchImpl, env, useCompletionTokens = false }) {
  const payload = {
    model,
    temperature,
    messages,
    ...(useCompletionTokens ? { max_completion_tokens: maxTokens } : { max_tokens: maxTokens })
  };
  return fetchImpl('https://api.groq.com/openai/v1/chat/completions', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${groqKey}`,
      'User-Agent': 'VeltLauncher-Discord-Bot/1.6'
    },
    signal: AbortSignal.timeout(timeoutMs),
    body: JSON.stringify(payload)
  });
}

async function tryGroq({ messages, maxTokens, temperature, timeoutMs, fetchImpl, env, diagnostics }) {
  const groqKey = (env?.GROQ_API_KEY || env?.GROQ_KEY || '').trim();
  if (!groqKey) return { configured: false, text: null };

  const candidates = orderByCooldown(uniqueModels([env?.GROQ_MODEL, ...DEFAULT_GROQ_MODELS]));
  const tried = new Set();
  let authFailed = false;
  let hadModelError = false;

  const attemptModel = async (model) => {
    tried.add(model);
    try {
      let res = await callGroqModel({ model, groqKey, messages, temperature, maxTokens, timeoutMs, fetchImpl, env });
      if (!res.ok && res.status === 400) {
        const errMsg = await readErrorMessage(res, env);
        if (/max_tokens/i.test(errMsg)) {
          res = await callGroqModel({
            model,
            groqKey,
            messages,
            temperature,
            maxTokens,
            timeoutMs,
            fetchImpl,
            env,
            useCompletionTokens: true
          });
        } else {
          hadModelError = true;
          diagnostics.push(`Groq ${model}: HTTP 400${errMsg ? ` (${errMsg})` : ''}`);
          return null;
        }
      }

      if (res.ok) {
        modelCooldowns.delete(model);
        const data = await res.json();
        const text = data?.choices?.[0]?.message?.content?.trim();
        if (text) return { text, provider: 'groq', model };
        diagnostics.push(`Groq ${model}: empty response`);
        return null;
      }

      if (res.status === 401 || res.status === 403) {
        diagnostics.push(`Groq HTTP ${res.status}: auth/access rejected`);
        authFailed = true;
        return null;
      }

      if (res.status === 429) {
        const retrySec = Number(res.headers?.get?.('retry-after')) || 60;
        modelCooldowns.set(model, Date.now() + Math.min(Math.max(retrySec, 15), 300) * 1000);
        diagnostics.push(`Groq ${model}: HTTP 429 rate-limited`);
        return null;
      }

      const errMsg = await readErrorMessage(res, env);
      if (res.status === 400 || res.status === 404) hadModelError = true;
      diagnostics.push(`Groq ${model}: HTTP ${res.status}${errMsg ? ` (${errMsg})` : ''}`);
      return null;
    } catch (err) {
      diagnostics.push(`Groq ${model}: ${sanitizeText(err?.message || 'network error', env)}`);
      return null;
    }
  };

  for (const model of candidates) {
    const hit = await attemptModel(model);
    if (hit) return { configured: true, ...hit };
    if (authFailed) return { configured: true, text: null };
  }

  if (!authFailed && hadModelError) {
    const discovered = await discoverGroqModels(groqKey, fetchImpl, env);
    const extras = discovered.filter((id) => !tried.has(id)).slice(0, 3);
    for (const model of extras) {
      const hit = await attemptModel(model);
      if (hit) return { configured: true, ...hit };
      if (authFailed) break;
    }
  }

  return { configured: true, text: null };
}

async function tryGemini({ messages, maxTokens, temperature, timeoutMs, fetchImpl, env, diagnostics }) {
  const geminiKey = (env?.GEMINI_API_KEY || env?.GOOGLE_API_KEY || '').trim();
  if (!geminiKey) return { configured: false, text: null };

  const { systemInstruction, contents } = normalizeGeminiContents(messages);
  if (contents.length === 0) return { configured: true, text: null };

  const models = uniqueModels([env?.GEMINI_MODEL, ...DEFAULT_GEMINI_MODELS]);
  for (const model of models) {
    try {
      const res = await fetchImpl(
        `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'x-goog-api-key': geminiKey,
            'User-Agent': 'VeltLauncher-Discord-Bot/1.6'
          },
          signal: AbortSignal.timeout(timeoutMs),
          body: JSON.stringify({
            ...(systemInstruction ? { systemInstruction } : {}),
            contents,
            generationConfig: {
              temperature,
              maxOutputTokens: maxTokens
            }
          })
        }
      );
      if (res.ok) {
        const data = await res.json();
        const text = data?.candidates?.[0]?.content?.parts
          ?.map((p) => p?.text || '')
          .join('')
          .trim();
        if (text) return { configured: true, text, provider: 'gemini', model };
        diagnostics.push(`Gemini ${model}: empty response`);
        continue;
      }
      if (res.status === 401 || res.status === 403) {
        diagnostics.push(`Gemini HTTP ${res.status}: auth/access rejected`);
        return { configured: true, text: null };
      }
      const errMsg = await readErrorMessage(res, env);
      diagnostics.push(`Gemini ${model}: HTTP ${res.status}${errMsg ? ` (${errMsg})` : ''}`);
    } catch (err) {
      diagnostics.push(`Gemini ${model}: ${sanitizeText(err?.message || 'network error', env)}`);
    }
  }
  return { configured: true, text: null };
}

async function tryOpenAiCompatible({
  provider,
  label,
  url,
  apiKey,
  models,
  messages,
  maxTokens,
  temperature,
  timeoutMs,
  fetchImpl,
  env,
  diagnostics
}) {
  if (!apiKey) return { configured: false, text: null };
  for (const model of uniqueModels(models)) {
    try {
      const res = await fetchImpl(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${apiKey}`,
          'User-Agent': 'VeltLauncher-Discord-Bot/1.6'
        },
        signal: AbortSignal.timeout(timeoutMs),
        body: JSON.stringify({
          model,
          temperature,
          max_tokens: maxTokens,
          messages
        })
      });
      if (res.ok) {
        const data = await res.json();
        const text = data?.choices?.[0]?.message?.content?.trim();
        if (text) return { configured: true, text, provider, model };
        diagnostics.push(`${label} ${model}: empty response`);
        continue;
      }
      if (res.status === 401 || res.status === 403) {
        diagnostics.push(`${label} HTTP ${res.status}: auth/access rejected`);
        return { configured: true, text: null };
      }
      const errMsg = await readErrorMessage(res, env);
      diagnostics.push(`${label} ${model}: HTTP ${res.status}${errMsg ? ` (${errMsg})` : ''}`);
    } catch (err) {
      diagnostics.push(`${label} ${model}: ${sanitizeText(err?.message || 'network error', env)}`);
    }
  }
  return { configured: true, text: null };
}

export async function callLlmWithFallback(
  messagesInput,
  optionsInput = {}
) {
  let messages = messagesInput;
  let opts = optionsInput || {};
  if (!Array.isArray(messagesInput) && messagesInput && Array.isArray(messagesInput.messages)) {
    messages = messagesInput.messages;
    opts = { ...messagesInput, ...opts };
  }
  const { maxTokens = 2048, temperature = 0.4, timeoutMs = 20000, fetchImpl = fetch, env = process.env } = opts;
  const diagnostics = [];
  let configuredCount = 0;

  const attempts = [
    () => tryGemini({ messages, maxTokens, temperature, timeoutMs, fetchImpl, env, diagnostics }),
    () => tryGroq({ messages, maxTokens, temperature, timeoutMs, fetchImpl, env, diagnostics }),
    () =>
      tryOpenAiCompatible({
        provider: 'openrouter',
        label: 'OpenRouter',
        url: 'https://openrouter.ai/api/v1/chat/completions',
        apiKey: (env?.OPENROUTER_API_KEY || '').trim(),
        models: [env?.OPENROUTER_MODEL, ...DEFAULT_OPENROUTER_MODELS],
        messages,
        maxTokens,
        temperature,
        timeoutMs,
        fetchImpl,
        env,
        diagnostics
      }),
    () =>
      tryOpenAiCompatible({
        provider: 'openai',
        label: 'OpenAI',
        url: 'https://api.openai.com/v1/chat/completions',
        apiKey: (env?.OPENAI_API_KEY || '').trim(),
        models: [env?.OPENAI_MODEL || 'gpt-4o-mini'],
        messages,
        maxTokens,
        temperature,
        timeoutMs,
        fetchImpl,
        env,
        diagnostics
      }),
    () =>
      tryOpenAiCompatible({
        provider: 'xai',
        label: 'xAI',
        url: 'https://api.x.ai/v1/chat/completions',
        apiKey: (env?.XAI_API_KEY || env?.GROK_API_KEY || '').trim(),
        models: [env?.XAI_MODEL, ...DEFAULT_XAI_MODELS],
        messages,
        maxTokens,
        temperature,
        timeoutMs,
        fetchImpl,
        env,
        diagnostics
      }),
    () =>
      tryOpenAiCompatible({
        provider: 'github-models',
        label: 'GitHub Models',
        url: 'https://models.github.ai/inference/chat/completions',
        apiKey: (env?.GITHUB_TOKEN || env?.GH_TOKEN || '').trim(),
        models: ['openai/gpt-4o-mini'],
        messages,
        maxTokens,
        temperature,
        timeoutMs,
        fetchImpl,
        env,
        diagnostics
      })
  ];

  for (const run of attempts) {
    const res = await run();
    if (res.configured) configuredCount++;
    if (res.text) {
      lastDiagnostic = '';
      return {
        text: res.text,
        provider: res.provider,
        model: res.model,
        diagnostics
      };
    }
  }

  if (configuredCount === 0) {
    diagnostics.push(
      'No AI API keys configured in environment (set GROQ_API_KEY, GEMINI_API_KEY, OPENROUTER_API_KEY, OPENAI_API_KEY, or XAI_API_KEY)'
    );
  }

  lastDiagnostic = formatDiagnostics(diagnostics);
  console.error('[LLM]', lastDiagnostic);
  return {
    text: null,
    provider: null,
    model: null,
    diagnostics
  };
}
