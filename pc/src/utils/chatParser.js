/**
 * Minecraft Chat Parser (Java JSON ChatMessage + Legacy § formatting codes)
 * Produces safe structured segments preserving colors, formatting, clickable commands, and URLs.
 */

const LEGACY_COLOR_MAP = {
  '0': '#000000',
  '1': '#0000AA',
  '2': '#00AA00',
  '3': '#00AAAA',
  '4': '#AA0000',
  '5': '#AA00AA',
  '6': '#FFAA00',
  '7': '#AAAAAA',
  '8': '#555555',
  '9': '#5555FF',
  'a': '#55FF55',
  'b': '#55FFFF',
  'c': '#FF5555',
  'd': '#FF55FF',
  'e': '#FFFF55',
  'f': '#FFFFFF',
  // Bedrock extra legacy color codes
  'g': '#DDD605',
  'h': '#E3D4D1',
  'i': '#CECACA',
  'j': '#443A3B',
  'm': '#971607',
  'n': '#B4684D',
  'p': '#DEB12D',
  'q': '#47A036',
  's': '#2CBAA8',
  't': '#21497B',
  'u': '#9A5CC6'
};

const NAMED_COLOR_MAP = {
  black: '#52525b', // slightly lifted for AMOLED readability
  dark_blue: '#3b82f6',
  dark_green: '#16a34a',
  dark_aqua: '#06b6d4',
  dark_red: '#dc2626',
  dark_purple: '#9333ea',
  gold: '#f59e0b',
  gray: '#a1a1aa',
  dark_gray: '#71717a',
  blue: '#60a5fa',
  green: '#4ade80',
  aqua: '#22d3ee',
  red: '#f87171',
  light_purple: '#e879f9',
  yellow: '#fde047',
  white: '#f4f4f5'
};

const TRANSLATE_FALLBACKS = {
  'chat.type.text': '<%s> %s',
  'chat.type.announcement': '[%s] %s',
  'chat.type.emote': '* %s %s',
  'chat.type.admin': '[%s: %s]',
  'commands.message.display.incoming': '%s whispers to you: %s',
  'commands.message.display.outgoing': 'You whisper to %s: %s',
  'multiplayer.player.joined': '%s joined the game',
  'multiplayer.player.left': '%s left the game',
  'multiplayer.player.joined.renamed': '%s (formerly known as %s) joined the game',
  'death.attack.generic': '%s died',
  'death.attack.mob': '%s was slain by %s',
  'death.attack.player': '%s was slain by %s',
  'death.attack.fall': '%s hit the ground too hard',
  'death.attack.lava': '%s tried to swim in lava',
  'death.attack.drown': '%s drowned'
};

const URL_REGEX = /(https?:\/\/[^\s<>"'`]+)/gi;

function resolveColor(color) {
  if (!color || typeof color !== 'string') return null;
  if (/^#[0-9a-fA-F]{6}$/.test(color)) return color;
  const lower = color.toLowerCase();
  if (NAMED_COLOR_MAP[lower]) return NAMED_COLOR_MAP[lower];
  return null;
}

function sanitizeClickEvent(clickEvent) {
  if (!clickEvent || typeof clickEvent !== 'object') return null;
  const action = String(clickEvent.action || '').toLowerCase();
  const value = String(clickEvent.value || clickEvent.command || clickEvent.url || '').trim();
  if (!value) return null;

  if (action === 'run_command' || action === 'suggest_command' || action === 'copy_to_clipboard') {
    return { action, value };
  }
  if (action === 'open_url') {
    try {
      const parsed = new URL(value);
      if (parsed.protocol === 'http:' || parsed.protocol === 'https:') {
        return { action: 'open_url', value: parsed.href };
      }
    } catch {
      return null;
    }
  }
  return null;
}

function extractHoverText(hoverEvent) {
  if (!hoverEvent || typeof hoverEvent !== 'object') return null;
  const raw = hoverEvent.value ?? hoverEvent.contents;
  if (!raw) return null;
  if (typeof raw === 'string') return stripLegacyCodes(raw);
  if (Array.isArray(raw)) return raw.map((item) => extractPlainFromComponent(item)).join('');
  if (typeof raw === 'object') return extractPlainFromComponent(raw);
  return null;
}

export function stripLegacyCodes(str) {
  if (typeof str !== 'string') return '';
  return str.replace(/§[0-9a-fk-orxghijmnpqstu]/gi, '');
}

/**
 * Splits a single string containing legacy § codes (and auto-detects URLs if no clickEvent)
 * into clean segment objects.
 */
export function parseLegacyText(text, inheritedStyle = {}) {
  if (!text || typeof text !== 'string') return [];

  const segments = [];
  let style = {
    color: inheritedStyle.color || null,
    bold: !!inheritedStyle.bold,
    italic: !!inheritedStyle.italic,
    underlined: !!inheritedStyle.underlined,
    strikethrough: !!inheritedStyle.strikethrough,
    obfuscated: !!inheritedStyle.obfuscated,
    clickEvent: inheritedStyle.clickEvent || null,
    hoverText: inheritedStyle.hoverText || null
  };

  let buffer = '';
  const flush = () => {
    if (!buffer) return;
    if (style.clickEvent) {
      segments.push({ text: buffer, ...style });
    } else {
      // Auto-link plain http/https URLs
      let lastIndex = 0;
      let match;
      URL_REGEX.lastIndex = 0;
      while ((match = URL_REGEX.exec(buffer)) !== null) {
        if (match.index > lastIndex) {
          segments.push({ text: buffer.slice(lastIndex, match.index), ...style });
        }
        const url = match[0];
        segments.push({
          text: url,
          ...style,
          color: style.color || '#38bdf8',
          underlined: true,
          clickEvent: { action: 'open_url', value: url }
        });
        lastIndex = match.index + url.length;
      }
      if (lastIndex < buffer.length) {
        segments.push({ text: buffer.slice(lastIndex), ...style });
      }
    }
    buffer = '';
  };

  for (let i = 0; i < text.length; i++) {
    if (text[i] === '§' && i + 1 < text.length) {
      const code = text[i + 1].toLowerCase();
      flush();
      if (code === 'x' && i + 13 < text.length) {
        // BungeeCord hex format: §x§R§R§G§G§B§B
        const hexChars = [];
        let validHex = true;
        for (let k = 0; k < 6; k++) {
          if (text[i + 2 + k * 2] === '§') {
            hexChars.push(text[i + 3 + k * 2]);
          } else {
            validHex = false;
            break;
          }
        }
        if (validHex && /^[0-9a-fA-F]{6}$/.test(hexChars.join(''))) {
          style = {
            ...style,
            color: `#${hexChars.join('')}`,
            bold: false,
            italic: false,
            underlined: false,
            strikethrough: false,
            obfuscated: false
          };
          i += 13;
          continue;
        }
      }
      if (LEGACY_COLOR_MAP[code]) {
        const hex = LEGACY_COLOR_MAP[code];
        style = {
          ...style,
          color: hex === '#000000' ? '#52525b' : hex,
          bold: false,
          italic: false,
          underlined: false,
          strikethrough: false,
          obfuscated: false
        };
      } else if (code === 'l') {
        style = { ...style, bold: true };
      } else if (code === 'o') {
        style = { ...style, italic: true };
      } else if (code === 'n') {
        style = { ...style, underlined: true };
      } else if (code === 'm') {
        style = { ...style, strikethrough: true };
      } else if (code === 'k') {
        style = { ...style, obfuscated: true };
      } else if (code === 'r') {
        style = {
          color: null,
          bold: false,
          italic: false,
          underlined: false,
          strikethrough: false,
          obfuscated: false,
          clickEvent: inheritedStyle.clickEvent || null,
          hoverText: inheritedStyle.hoverText || null
        };
      }
      i++;
    } else {
      buffer += text[i];
    }
  }
  flush();
  return segments;
}

function extractPlainFromComponent(node) {
  if (!node) return '';
  if (typeof node === 'string' || typeof node === 'number') return stripLegacyCodes(String(node));
  if (Array.isArray(node)) return node.map(extractPlainFromComponent).join('');
  if (typeof node.toString === 'function' && node.json && typeof node.toString() === 'string') {
    return stripLegacyCodes(node.toString());
  }
  let out = '';
  if (typeof node.text === 'string') out += stripLegacyCodes(node.text);
  if (Array.isArray(node.extra)) out += node.extra.map(extractPlainFromComponent).join('');
  return out;
}

function walkComponent(node, inherited = {}, out = []) {
  if (node == null) return out;
  if (typeof node === 'string' || typeof node === 'number' || typeof node === 'boolean') {
    out.push(...parseLegacyText(String(node), inherited));
    return out;
  }
  if (Array.isArray(node)) {
    for (const child of node) walkComponent(child, inherited, out);
    return out;
  }

  // Unwrap prismarine-chat ChatMessage wrapper if present
  const raw = node.json && typeof node.json === 'object' ? node.json : node;

  const style = {
    color: resolveColor(raw.color) ?? inherited.color ?? null,
    bold: raw.bold !== undefined ? !!raw.bold : !!inherited.bold,
    italic: raw.italic !== undefined ? !!raw.italic : !!inherited.italic,
    underlined: raw.underlined !== undefined ? !!raw.underlined : !!inherited.underlined,
    strikethrough: raw.strikethrough !== undefined ? !!raw.strikethrough : !!inherited.strikethrough,
    obfuscated: raw.obfuscated !== undefined ? !!raw.obfuscated : !!inherited.obfuscated,
    clickEvent: sanitizeClickEvent(raw.clickEvent || raw.click_event) || inherited.clickEvent || null,
    hoverText: extractHoverText(raw.hoverEvent || raw.hover_event) || inherited.hoverText || null
  };

  if (typeof raw.text === 'string' && raw.text.length > 0) {
    out.push(...parseLegacyText(raw.text, style));
  } else if (typeof raw.translate === 'string') {
    const withArgs = Array.isArray(raw.with) ? raw.with : [];
    const template = raw.fallback || TRANSLATE_FALLBACKS[raw.translate];
    if (template) {
      let argIdx = 0;
      const parts = template.split(/(%(?:\d+\$)?s)/g);
      for (const part of parts) {
        if (!part) continue;
        const idxMatch = part.match(/^%(?:(\d+)\$)?s$/);
        if (idxMatch) {
          const idx = idxMatch[1] ? parseInt(idxMatch[1], 10) - 1 : argIdx++;
          if (withArgs[idx] !== undefined) {
            walkComponent(withArgs[idx], style, out);
          }
        } else {
          out.push(...parseLegacyText(part, style));
        }
      }
    } else if (typeof node.toString === 'function' && node.toString() !== '[object Object]') {
      // Fallback to prismarine-chat resolved translation string
      out.push(...parseLegacyText(node.toString(), style));
    } else {
      out.push(...parseLegacyText(raw.translate, style));
      for (const arg of withArgs) {
        out.push({ text: ' ', ...style });
        walkComponent(arg, style, out);
      }
    }
  } else if (typeof raw.selector === 'string') {
    out.push(...parseLegacyText(raw.selector, style));
  } else if (typeof raw.keybind === 'string') {
    out.push(...parseLegacyText(`[${raw.keybind}]`, style));
  }

  if (Array.isArray(raw.extra)) {
    for (const child of raw.extra) {
      walkComponent(child, style, out);
    }
  }

  return out;
}

/**
 * Parses a Mineflayer ChatMessage (or JSON chat object) into { segments, plain }.
 */
export function parseJavaChat(jsonMsg) {
  let segments = [];
  try {
    segments = walkComponent(jsonMsg, {}, []);
  } catch {
    segments = [];
  }

  const fallbackPlain =
    typeof jsonMsg?.toString === 'function'
      ? stripLegacyCodes(jsonMsg.toString())
      : '';

  if (segments.length === 0 && fallbackPlain) {
    segments = parseLegacyText(fallbackPlain);
  }

  const plain = segments.map((s) => s.text).join('') || fallbackPlain;
  return { segments, plain };
}

/**
 * Parses a Bedrock text packet (or plain legacy § string) into { segments, plain }.
 */
export function parseBedrockChat(packet) {
  if (typeof packet === 'string') {
    const segments = parseLegacyText(packet);
    return { segments, plain: segments.map((s) => s.text).join('') };
  }

  const source = packet?.source_name ? String(packet.source_name) : '';
  let message = packet?.message ? String(packet.message) : '';
  const params = Array.isArray(packet?.parameters) ? packet.parameters : [];

  if (packet?.needs_translation && params.length > 0) {
    let idx = 0;
    message = message.replace(/%(?:\d+\$)?s/g, () => String(params[idx++] ?? ''));
    if (message === 'chat.type.text' && params.length >= 2) {
      message = `<${params[0]}> ${params[1]}`;
    } else if (message === 'multiplayer.player.joined' && params.length >= 1) {
      message = `§e${params[0]} joined the game`;
    } else if (message === 'multiplayer.player.left' && params.length >= 1) {
      message = `§e${params[0]} left the game`;
    }
  }

  const combined =
    source && packet?.type === 'chat' && !message.startsWith(`<${source}>`)
      ? `§b<${source}>§r ${message}`
      : message;

  const segments = parseLegacyText(combined);
  return { segments, plain: segments.map((s) => s.text).join('') };
}
