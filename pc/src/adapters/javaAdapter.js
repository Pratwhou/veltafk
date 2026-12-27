import { EventEmitter } from 'node:events';
import mineflayer from 'mineflayer';
import pathfinderPkg from 'mineflayer-pathfinder';
import * as autoEatMod from 'mineflayer-auto-eat';
import tpsMod from 'mineflayer-tps';
import { parseJavaChat, stripLegacyCodes } from '../utils/chatParser.js';
import { getBlockColor } from '../utils/blockColors.js';

const { pathfinder, Movements, goals } = pathfinderPkg;
const autoEatLoader = autoEatMod.loader || autoEatMod.plugin || autoEatMod.default;
const rawTpsPlugin = tpsMod?.default || tpsMod;

const HOSTILE_MOB_TYPES = new Set([
  'hostile',
  'mob'
]);

const PASSIVE_NAMES = new Set([
  'cow', 'pig', 'sheep', 'chicken', 'horse', 'donkey', 'mule', 'villager',
  'wolf', 'cat', 'ocelot', 'rabbit', 'fox', 'bee', 'squid', 'glow_squid',
  'cod', 'salmon', 'tropical_fish', 'pufferfish', 'turtle', 'dolphin',
  'llama', 'trader_llama', 'wandering_trader', 'iron_golem', 'snow_golem',
  'allay', 'frog', 'tadpole', 'camel', 'sniffer', 'armadillo', 'bat', 'parrot',
  'mooshroom', 'strider', 'axolotl', 'goat', 'panda', 'polar_bear'
]);

const AIR_BLOCKS = new Set(['air', 'cave_air', 'void_air']);

function serializeSlot(item, slotIndex) {
  if (!item) return null;
  return {
    slot: slotIndex,
    name: item.name || 'unknown',
    displayName: item.displayName || item.name || 'Item',
    count: item.count || 1,
    maxDurability: item.maxDurability || null,
    durabilityUsed: item.durabilityUsed || 0
  };
}

function parseWindowTitle(title) {
  if (!title) return 'Container';
  if (typeof title === 'string') {
    try {
      const parsed = JSON.parse(title);
      return parseJavaChat(parsed).plain || stripLegacyCodes(title);
    } catch {
      return stripLegacyCodes(title);
    }
  }
  if (typeof title === 'object') {
    return parseJavaChat(title).plain || 'Container';
  }
  return 'Container';
}

export class JavaAdapter extends EventEmitter {
  constructor(authCacheDir, ownerEdition = false) {
    super();
    this.edition = 'java';
    this.authCacheDir = authCacheDir;
    this.ownerEdition = Boolean(ownerEdition);
    this.bot = null;
    this.serverConfig = null;
    this.afkConfig = {};
    this.mapPaused = false;
    this.manualDisconnect = false;
    this.lowHpTriggered = false;
    this.isWalking = false;
    this.walkTarget = null;
    this.activeControls = new Set();
    this.commandNodes = [];
    this.rootCommandIndex = 0;
    this._lastAutoWelcomeMs = 0;

    this._statsTimer = null;
    this._mapTimer = null;
    this._antiAfkTimer = null;
    this._reconnectTimer = null;
    this._antiAfkToggle = false;
    this._windowUpdateTimer = null;
    this._activeWindow = null;
    this._windowSlotHandler = null;
  }

  connect(serverConfig, afkConfig = {}) {
    this.cleanupTimers();
    this.manualDisconnect = false;
    this.lowHpTriggered = false;
    this.serverConfig = { ...serverConfig };
    this.afkConfig = { ...afkConfig };

    this._startBot();
  }

  _startBot() {
    this._destroyBotInstance();

    const host = String(this.serverConfig.host || '').trim();
    const port = Number(this.serverConfig.port) || 25565;
    const accountLabel = String(this.serverConfig.accountLabel || 'default').trim() || 'default';

    this._emitStatus('connecting', `Connecting to ${host}:${port}...`);

    let bot;
    try {
      bot = mineflayer.createBot({
        host,
        port,
        username: accountLabel,
        auth: 'microsoft', // Strictly enforced legitimate Microsoft authentication only
        profilesFolder: this.authCacheDir,
        version: this.serverConfig.version || false,
        hideErrors: false,
        onMsaCode: (data) => {
          this._emitStatus('authenticating', 'Complete Microsoft sign-in to continue');
          this.emit('msaCode', {
            userCode: data.user_code,
            verificationUri: data.verification_uri || 'https://www.microsoft.com/link',
            expiresIn: data.expires_in || 900,
            message: data.message || ''
          });
        }
      });
    } catch (err) {
      this.emit('error', { message: `Failed to initialize Java client: ${err.message}` });
      this._emitStatus('disconnected', err.message);
      return;
    }

    this.bot = bot;
    this.commandNodes = [];
    this.rootCommandIndex = 0;

    bot._client?.on('declare_commands', (packet) => {
      this.commandNodes = Array.isArray(packet?.nodes) ? packet.nodes : [];
      this.rootCommandIndex = Number(packet?.rootIndex) || 0;
    });

    // Load plugins safely
    try {
      bot.loadPlugin(pathfinder);
    } catch (err) {
      this.emit('error', { message: `Pathfinder load warning: ${err.message}` });
    }

    try {
      if (typeof rawTpsPlugin === 'function') {
        const tpsInject = rawTpsPlugin(mineflayer);
        if (typeof tpsInject === 'function') {
          bot.loadPlugin(tpsInject);
        } else {
          bot.loadPlugin(rawTpsPlugin);
        }
      }
    } catch {
      // TPS falls back cleanly to null if unsupported on a server version
    }

    bot.once('login', () => {
      this._emitStatus('connecting', `Authenticated as ${bot.username}, spawning...`, bot.username);
    });

    bot.once('spawn', () => {
      // Configure pathfinder safe movements (no griefing/digging/pillaring)
      try {
        const movements = new Movements(bot);
        movements.canDig = false;
        movements.allow1by1towers = false;
        bot.pathfinder.setMovements(movements);
      } catch {
        // Ignore if pathfinder registry isn't ready
      }

      // Load mineflayer-auto-eat on spawn ONLY for Owner Edition (public build excludes Auto-Eat)
      if (this.ownerEdition) {
        try {
          if (typeof autoEatLoader === 'function') {
            bot.loadPlugin(autoEatLoader);
            if (bot.autoEat) {
              bot.autoEat.setOpts({
                priority: 'foodPoints',
                minHunger: 16,
                minHealth: 14,
                strictErrors: false,
                returnToLastItem: true
              });
              if (this.afkConfig.autoEat) {
                bot.autoEat.enableAuto();
              } else {
                bot.autoEat.disableAuto();
              }
              bot.autoEat.on('eatStart', (opts) => {
                this.emit('chat', this._makeSystemChat(`Auto-Eat: consuming ${opts?.food?.displayName || opts?.food?.name || 'food'}`));
              });
              bot.autoEat.on('eatFail', () => {
                // Silent fail to avoid chat spam when out of food
              });
            }
          }
        } catch (err) {
          this.emit('error', { message: `Auto-Eat init warning: ${err.message}` });
        }
      }

      this._emitStatus('online', `Connected as ${bot.username}`, bot.username);
      this._emitStats();
      this._emitInventory();
      this._startLoops();
    });

    bot.on('respawn', () => {
      this._emitStats();
      this._emitInventory();
    });

    bot.on('health', () => {
      this._emitStats();
      this._checkLowHp();
    });

    bot.on('message', (jsonMsg, position) => {
      if (position === 'game_info') return; // Skip action bar spam
      const parsed = parseJavaChat(jsonMsg);
      if (!parsed.plain || !parsed.plain.trim()) return;

      const keywordHit = this._matchKeyword(parsed.plain);
      const payload = {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        timestamp: Date.now(),
        position: position || 'chat',
        segments: parsed.segments,
        plain: parsed.plain,
        keywordHit
      };
      this.emit('chat', payload);

      if (keywordHit) {
        this.emit('alert', {
          type: 'keyword',
          keyword: keywordHit,
          message: `Keyword "${keywordHit}" matched: ${parsed.plain.slice(0, 120)}`
        });
      }

      if (this.ownerEdition && this.afkConfig.autoWelcome) {
        const lower = parsed.plain.toLowerCase();
        const selfName = String(this.bot?.username || '').toLowerCase();
        const mentionsSelf = selfName && lower.includes(selfName);
        if (!lower.includes('/welcome') && !mentionsSelf && /\bwelcome\b/i.test(parsed.plain)) {
          const now = Date.now();
          if (now - this._lastAutoWelcomeMs >= 6000) {
            this._lastAutoWelcomeMs = now;
            setTimeout(() => {
              if (this.bot) this.sendChat('/welcome');
            }, 550);
          }
        }
      }
    });

    bot.on('goal_reached', () => {
      this.isWalking = false;
      this.walkTarget = null;
      this._emitStats();
    });

    bot.on('path_stop', () => {
      this.isWalking = false;
      this.walkTarget = null;
      this._emitStats();
    });

    bot.on('path_update', (res) => {
      if (res?.status === 'noPath' || res?.status === 'timeout') {
        this.isWalking = false;
        this.walkTarget = null;
        this._emitStats();
      }
    });

    bot.inventory?.on('updateSlot', () => {
      this._emitInventory();
    });

    bot.on('heldItemChanged', () => {
      this._emitInventory();
    });

    bot.on('windowOpen', (window) => {
      this._attachWindowListeners(window);
      this._emitWindowOpen(window);
    });

    bot.on('windowClose', (window) => {
      this._detachWindowListeners();
      this.emit('windowClose', { id: window?.id ?? null });
      this._emitInventory();
    });

    bot.on('kicked', (reason) => {
      const extractKickText = (val) => {
        if (val == null) return '';
        if (typeof val === 'string') {
          try {
            return extractKickText(JSON.parse(val));
          } catch {
            return stripLegacyCodes(val);
          }
        }
        if (Array.isArray(val)) return val.map(extractKickText).filter(Boolean).join('');
        if (typeof val === 'object') {
          // Handle 1.20.4+ prismarine-nbt compound kick objects
          if (val.type === 'string' && typeof val.value === 'string') return stripLegacyCodes(val.value);
          if (val.type === 'compound' && val.value && typeof val.value === 'object') {
            return extractKickText(val.value);
          }
          if (val.type === 'list' && val.value && Array.isArray(val.value.value)) {
            return val.value.value.map(extractKickText).filter(Boolean).join('');
          }
          const parsed = parseJavaChat(val).plain;
          if (parsed && parsed !== '[object Object]') return parsed;
          const parts = [];
          if (val.text !== undefined) parts.push(extractKickText(val.text));
          if (val.translate !== undefined) parts.push(extractKickText(val.translate));
          if (val.extra !== undefined) parts.push(extractKickText(val.extra));
          if (val.with !== undefined) parts.push(extractKickText(val.with));
          const joined = parts.filter(Boolean).join(' ').trim();
          if (joined) return joined;
          try { return JSON.stringify(val); } catch { return 'Kicked by server'; }
        }
        return String(val);
      };
      const text = extractKickText(reason).trim();
      this.emit('kicked', { reason: text || 'Kicked by server' });
    });

    bot.on('error', (err) => {
      this.emit('error', { message: err?.message || String(err) });
    });

    bot.on('end', (reason) => {
      this.cleanupLoops();
      this._detachWindowListeners();
      this.isWalking = false;
      this.walkTarget = null;

      if (this.manualDisconnect || this.lowHpTriggered) {
        const msg = this.lowHpTriggered
          ? 'Disconnected by Low-HP safety guard'
          : 'Disconnected';
        this._emitStatus('disconnected', msg);
        return;
      }

      if (this.afkConfig.autoReconnect) {
        const delaySec = Math.max(3, Number(this.afkConfig.reconnectDelaySec) || 10);
        this._emitStatus('reconnecting', `Disconnected (${reason || 'connection lost'}). Reconnecting in ${delaySec}s...`);
        this._reconnectTimer = setTimeout(() => {
          if (!this.manualDisconnect && !this.lowHpTriggered && this.serverConfig) {
            this._startBot();
          }
        }, delaySec * 1000);
      } else {
        this._emitStatus('disconnected', `Disconnected (${reason || 'closed'})`);
      }
    });
  }

  disconnect(reason = 'User disconnected') {
    this.manualDisconnect = true;
    this.cleanupTimers();
    this._destroyBotInstance(reason);
    this._emitStatus('disconnected', reason);
  }

  async tabComplete(rawText = '') {
    const text = String(rawText || '');
    const onlinePlayers = Object.keys(this.bot?.players || {}).filter(Boolean);
    const local = this._computeLocalSuggestions(text, onlinePlayers);
    let serverMatches = [];
    if (text.startsWith('/') && typeof this.bot?.tabComplete === 'function') {
      try {
        const res = await Promise.race([
          this.bot.tabComplete(text, true, false),
          new Promise((resolve) => setTimeout(() => resolve([]), 1200))
        ]);
        if (Array.isArray(res)) {
          serverMatches = res
            .map((entry) => (typeof entry === 'string' ? entry : entry?.match))
            .filter(Boolean);
        }
      } catch {
        serverMatches = [];
      }
    }
    const merged = [];
    const seen = new Set();
    for (const item of [...serverMatches, ...local.matches]) {
      const k = String(item).toLowerCase();
      if (!seen.has(k)) {
        seen.add(k);
        merged.push(String(item));
      }
      if (merged.length >= 24) break;
    }
    return { start: local.start, length: local.length, matches: merged };
  }

  _computeLocalSuggestions(text, onlinePlayers) {
    if (!text.startsWith('/')) {
      const lastSpace = text.lastIndexOf(' ');
      const start = lastSpace + 1;
      const prefix = text.slice(start).toLowerCase();
      const matches = onlinePlayers
        .filter((n) => !prefix || n.toLowerCase().startsWith(prefix))
        .sort((a, b) => a.localeCompare(b))
        .slice(0, 24);
      return { start, length: text.length - start, matches };
    }

    const parts = text.slice(1).split(' ');
    const completed = parts.length > 1 ? parts.slice(0, -1) : [];
    const prefix = parts[parts.length - 1] || '';
    const prefixLow = prefix.toLowerCase();
    const start = text.length - prefix.length;
    const length = prefix.length;

    const nodes = this.commandNodes || [];
    if (!nodes.length) {
      const matches = completed.length
        ? onlinePlayers.filter((n) => !prefixLow || n.toLowerCase().startsWith(prefixLow)).sort().slice(0, 24)
        : [];
      return { start, length, matches };
    }

    const resolveIdx = (idx) => {
      let cur = idx;
      for (let i = 0; i < 6; i++) {
        const node = nodes[cur];
        if (!node) break;
        const r = node.redirectNode;
        if (typeof r === 'number' && nodes[r]) cur = r;
        else break;
      }
      return cur;
    };

    let frontier = new Set([resolveIdx(this.rootCommandIndex)]);
    for (const tok of completed) {
      if (!tok) continue;
      const next = new Set();
      for (const idx of frontier) {
        const node = nodes[idx];
        if (!node || !Array.isArray(node.children)) continue;
        let matchedLit = false;
        for (const ci of node.children) {
          const child = nodes[ci];
          if (!child) continue;
          const isLit = child.type === 'literal' || child.flags?.command_node_type === 1;
          const name = child.extraNodeData?.name || child.name;
          if (isLit && name && name.toLowerCase() === tok.toLowerCase()) {
            next.add(resolveIdx(ci));
            matchedLit = true;
          }
        }
        if (!matchedLit) {
          for (const ci of node.children) {
            const child = nodes[ci];
            if (!child) continue;
            const isArg = child.type === 'argument' || child.flags?.command_node_type === 2;
            if (isArg) next.add(resolveIdx(ci));
          }
        }
      }
      frontier = next;
      if (!frontier.size) break;
    }

    const literals = [];
    let wantsPlayers = false;
    for (const idx of frontier) {
      const node = nodes[idx];
      if (!node || !Array.isArray(node.children)) continue;
      for (const ci of node.children) {
        const child = nodes[ci];
        if (!child) continue;
        const isLit = child.type === 'literal' || child.flags?.command_node_type === 1;
        const isArg = child.type === 'argument' || child.flags?.command_node_type === 2;
        if (isLit) {
          const name = child.extraNodeData?.name || child.name;
          if (name && (!prefixLow || name.toLowerCase().startsWith(prefixLow))) {
            literals.push(name);
          }
        } else if (isArg) {
          wantsPlayers = true;
        }
      }
    }

    const out = [...new Set(literals)].sort((a, b) => a.localeCompare(b));
    if (completed.length && (wantsPlayers || !out.length)) {
      for (const p of onlinePlayers.filter((n) => !prefixLow || n.toLowerCase().startsWith(prefixLow)).sort()) {
        if (!out.includes(p)) out.push(p);
      }
    }
    return { start, length, matches: out.slice(0, 24) };
  }

  sendChat(message) {
    if (!this.bot || typeof message !== 'string') return false;
    const text = message.trim();
    if (!text) return false;
    try {
      this.bot.chat(text);
      return true;
    } catch (err) {
      this.emit('error', { message: `Chat failed: ${err.message}` });
      return false;
    }
  }

  setControl(control, state) {
    if (!this.bot) return;
    const allowed = new Set(['forward', 'back', 'left', 'right', 'jump', 'sneak', 'sprint']);
    if (!allowed.has(control)) return;

    const active = Boolean(state);
    if (active) {
      this.activeControls.add(control);
      if (this.isWalking && control !== 'sneak') {
        this.stopWalk();
      }
    } else {
      this.activeControls.delete(control);
    }

    try {
      this.bot.setControlState(control, active);
    } catch {
      // Ignore if bot is not spawned yet
    }
  }

  turn(deltaYawDeg = 0, deltaPitchDeg = 0) {
    if (!this.bot?.entity) return;
    const dy = (Number(deltaYawDeg) || 0) * (Math.PI / 180);
    const dp = (Number(deltaPitchDeg) || 0) * (Math.PI / 180);
    const nextYaw = this.bot.entity.yaw + dy;
    const nextPitch = Math.max(-1.55, Math.min(1.55, this.bot.entity.pitch + dp));
    try {
      this.bot.look(nextYaw, nextPitch, true);
      this._emitStats();
    } catch {
      // Ignore transient look failure
    }
  }

  action(type) {
    if (!this.bot?.entity) return;
    try {
      if (type === 'attack') {
        const target = this.bot.nearestEntity((e) => {
          if (!e || e === this.bot.entity) return false;
          if (e.type !== 'mob' && e.type !== 'player' && e.type !== 'hostile' && e.type !== 'animal') return false;
          return e.position.distanceTo(this.bot.entity.position) <= 4.2;
        });
        if (target) {
          this.bot.attack(target);
        } else {
          this.bot.swingArm('right');
        }
      } else if (type === 'use') {
        if (this.bot.heldItem) {
          this.bot.activateItem();
          setTimeout(() => {
            try { this.bot?.deactivateItem(); } catch { /* ignore */ }
          }, 250);
        } else {
          const targetBlock = this.bot.blockAtCursor(4.5);
          if (targetBlock) {
            this.bot.activateBlock(targetBlock).catch(() => {});
          } else {
            this.bot.swingArm('right');
          }
        }
      } else if (type === 'stopWalk') {
        this.stopWalk();
      }
    } catch (err) {
      this.emit('error', { message: `Action error: ${err.message}` });
    }
  }

  selectHotbar(slot) {
    if (!this.bot) return;
    const idx = Math.max(0, Math.min(8, Math.floor(Number(slot) || 0)));
    try {
      this.bot.setQuickBarSlot(idx);
      this._emitInventory();
    } catch {
      // Ignore if not spawned
    }
  }

  async clickWindowSlot(slot, button = 0, mode = 0) {
    if (!this.bot) return;
    const slotNum = Math.floor(Number(slot));
    if (!Number.isFinite(slotNum) || slotNum < 0) return;
    try {
      await this.bot.clickWindow(slotNum, Number(button) || 0, Number(mode) || 0);
      if (this.bot.currentWindow) {
        this._emitWindowOpen(this.bot.currentWindow);
      }
      this._emitInventory();
    } catch (err) {
      this.emit('error', { message: `Window click failed: ${err.message}` });
    }
  }

  closeWindow() {
    if (!this.bot?.currentWindow) return;
    try {
      this.bot.closeWindow(this.bot.currentWindow);
    } catch {
      // Ignore
    }
  }

  walkTo(x, z) {
    if (!this.bot?.entity || !this.bot?.pathfinder) return;
    const tx = Math.round(Number(x));
    const tz = Math.round(Number(z));
    if (!Number.isFinite(tx) || !Number.isFinite(tz)) return;
    try {
      this.walkTarget = { x: tx, z: tz };
      this.isWalking = true;
      this.bot.pathfinder.setGoal(new goals.GoalXZ(tx, tz));
      this._emitStats();
    } catch (err) {
      this.isWalking = false;
      this.walkTarget = null;
      this.emit('error', { message: `Pathfinding failed: ${err.message}` });
    }
  }

  stopWalk() {
    if (!this.bot?.pathfinder) return;
    try {
      this.bot.pathfinder.setGoal(null);
      this.bot.clearControlStates();
    } catch {
      // Ignore
    }
    this.isWalking = false;
    this.walkTarget = null;
    this._emitStats();
  }

  setMapPaused(paused) {
    this.mapPaused = Boolean(paused);
    if (!this.mapPaused && this.bot?.entity) {
      this._scanAndEmitMap();
    }
  }

  updateAfkConfig(nextConfig) {
    this.afkConfig = { ...this.afkConfig, ...nextConfig };
    if (this.ownerEdition && this.bot?.autoEat) {
      try {
        if (this.afkConfig.autoEat) {
          this.bot.autoEat.enableAuto();
        } else {
          this.bot.autoEat.disableAuto();
        }
      } catch {
        // Ignore
      }
    }
    this._checkLowHp();
  }

  _startLoops() {
    this.cleanupLoops();

    this._statsTimer = setInterval(() => {
      this._emitStats();
    }, 1000);

    this._mapTimer = setInterval(() => {
      if (!this.mapPaused) {
        this._scanAndEmitMap();
      }
    }, 500);

    this._antiAfkTimer = setInterval(() => {
      this._runAntiAfkPulse();
    }, 45000);
  }

  _runAntiAfkPulse() {
    if (!this.afkConfig.antiAfk || !this.bot?.entity) return;
    if (this.isWalking || this.activeControls.size > 0) return;
    try {
      this._antiAfkToggle = !this._antiAfkToggle;
      if (this._antiAfkToggle) {
        const origYaw = this.bot.entity.yaw;
        const origPitch = this.bot.entity.pitch;
        this.bot.look(origYaw + 0.18, origPitch, true);
        setTimeout(() => {
          if (this.bot?.entity && !this.isWalking && this.activeControls.size === 0) {
            try { this.bot.look(origYaw, origPitch, true); } catch { /* ignore */ }
          }
        }, 450);
      } else {
        this.bot.setControlState('jump', true);
        setTimeout(() => {
          try { this.bot?.setControlState('jump', false); } catch { /* ignore */ }
        }, 180);
      }
    } catch {
      // Ignore transient anti-AFK errors
    }
  }

  _checkLowHp() {
    if (!this.bot || !this.afkConfig.lowHpDisconnect) return;
    const threshold = Number(this.afkConfig.lowHpThreshold) || 6;
    const hp = this.bot.health;
    if (typeof hp === 'number' && hp > 0 && hp <= threshold && !this.lowHpTriggered) {
      this.lowHpTriggered = true;
      this.emit('alert', {
        type: 'lowHp',
        message: `Low HP (${hp.toFixed(1)} <= ${threshold}) — auto-disconnecting to protect account!`
      });
      this.cleanupTimers();
      this._destroyBotInstance('Low HP safety disconnect');
      this._emitStatus('disconnected', `Low HP safety disconnect (${hp.toFixed(1)} HP)`);
    }
  }

  _matchKeyword(plain) {
    if (!this.afkConfig.keywordAlert) return null;
    const keywords = Array.isArray(this.afkConfig.keywords) ? this.afkConfig.keywords : [];
    const lower = plain.toLowerCase();
    for (const raw of keywords) {
      const kw = String(raw || '').trim().toLowerCase();
      if (kw && lower.includes(kw)) {
        return raw.trim();
      }
    }
    return null;
  }

  _emitStats() {
    if (!this.bot?.entity) return;
    const pos = this.bot.entity.position;
    let ping = null;
    try {
      const playerInfo = this.bot.players?.[this.bot.username];
      if (playerInfo && typeof playerInfo.ping === 'number') {
        ping = playerInfo.ping;
      }
    } catch {
      ping = null;
    }

    let tps = null;
    try {
      if (typeof this.bot.getTps === 'function') {
        const val = this.bot.getTps();
        if (typeof val === 'number' && Number.isFinite(val)) {
          tps = Number(val.toFixed(1));
        }
      }
    } catch {
      tps = null;
    }

    this.emit('stats', {
      edition: 'java',
      health: typeof this.bot.health === 'number' ? Number(this.bot.health.toFixed(1)) : 20,
      maxHealth: 20,
      food: typeof this.bot.food === 'number' ? Math.round(this.bot.food) : 20,
      saturation: typeof this.bot.foodSaturation === 'number' ? Number(this.bot.foodSaturation.toFixed(1)) : 0,
      x: Number(pos.x.toFixed(1)),
      y: Number(pos.y.toFixed(1)),
      z: Number(pos.z.toFixed(1)),
      yaw: Number(this.bot.entity.yaw.toFixed(3)),
      pitch: Number(this.bot.entity.pitch.toFixed(3)),
      ping,
      tps,
      isWalking: this.isWalking,
      walkTarget: this.walkTarget
    });
  }

  _scanAndEmitMap() {
    if (!this.bot?.entity) return;
    const pos = this.bot.entity.position;
    const origin = pos.floored();
    const radius = 16; // 33x33 grid
    const gridSize = radius * 2 + 1;
    const cells = new Array(gridSize * gridSize);

    const topOffset = 10;
    const bottomOffset = -12;

    let idx = 0;
    for (let dz = -radius; dz <= radius; dz++) {
      for (let dx = -radius; dx <= radius; dx++) {
        let color = null;
        let dyFound = 0;

        for (let dy = topOffset; dy >= bottomOffset; dy--) {
          const checkPos = origin.offset(dx, dy, dz);
          if (checkPos.y < -64 || checkPos.y > 319) continue;
          const block = this.bot.blockAt(checkPos);
          if (!block) break; // Unloaded chunk
          if (!AIR_BLOCKS.has(block.name)) {
            color = getBlockColor(block.name);
            dyFound = dy;
            break;
          }
        }
        cells[idx++] = color ? [color, dyFound] : null;
      }
    }

    const entities = [];
    const botEntities = this.bot.entities || {};
    for (const id of Object.keys(botEntities)) {
      const entity = botEntities[id];
      if (!entity || entity === this.bot.entity || !entity.position) continue;
      const dx = entity.position.x - pos.x;
      const dz = entity.position.z - pos.z;
      if (Math.abs(dx) > radius + 4 || Math.abs(dz) > radius + 4) continue;

      if (entity.type === 'player') {
        entities.push({
          id: String(entity.id),
          type: 'player',
          name: entity.username || entity.name || 'Player',
          dx: Number(dx.toFixed(2)),
          dz: Number(dz.toFixed(2)),
          hostile: false
        });
      } else if (entity.type === 'mob' || entity.type === 'hostile' || entity.type === 'animal' || entity.type === 'passive') {
        const mobName = (entity.name || entity.displayName || 'mob').toLowerCase();
        const hostile =
          entity.type === 'hostile' ||
          (HOSTILE_MOB_TYPES.has(entity.type) && !PASSIVE_NAMES.has(mobName));
        entities.push({
          id: String(entity.id),
          type: 'mob',
          name: entity.displayName || entity.name || 'Mob',
          dx: Number(dx.toFixed(2)),
          dz: Number(dz.toFixed(2)),
          hostile
        });
      }
    }

    this.emit('mapUpdate', {
      edition: 'java',
      gridSize,
      centerX: origin.x,
      centerY: origin.y,
      centerZ: origin.z,
      exactX: Number(pos.x.toFixed(2)),
      exactZ: Number(pos.z.toFixed(2)),
      yaw: Number(this.bot.entity.yaw.toFixed(3)),
      cells,
      entities,
      walkTarget: this.walkTarget
    });
  }

  _emitInventory() {
    if (!this.bot?.inventory) return;
    const rawSlots = this.bot.inventory.slots || [];
    const slots = [];
    for (let i = 0; i < rawSlots.length; i++) {
      slots.push(serializeSlot(rawSlots[i], i));
    }
    this.emit('inventoryUpdate', {
      edition: 'java',
      quickBarSlot: this.bot.quickBarSlot ?? 0,
      heldItem: serializeSlot(this.bot.heldItem, 36 + (this.bot.quickBarSlot ?? 0)),
      slots
    });
  }

  _emitWindowOpen(window) {
    if (!window) return;
    const rawSlots = window.slots || [];
    const slots = [];
    for (let i = 0; i < rawSlots.length; i++) {
      slots.push(serializeSlot(rawSlots[i], i));
    }
    this.emit('windowOpen', {
      id: window.id,
      title: parseWindowTitle(window.title),
      type: window.type || 'container',
      slotCount: rawSlots.length,
      inventoryStart: window.inventoryStart ?? rawSlots.length,
      slots
    });
  }

  _attachWindowListeners(window) {
    this._detachWindowListeners();
    this._activeWindow = window;
    this._windowSlotHandler = () => {
      if (this._windowUpdateTimer) return;
      this._windowUpdateTimer = setTimeout(() => {
        this._windowUpdateTimer = null;
        if (this.bot?.currentWindow) {
          this._emitWindowOpen(this.bot.currentWindow);
        }
      }, 120);
    };
    window.on('updateSlot', this._windowSlotHandler);
  }

  _detachWindowListeners() {
    if (this._activeWindow && this._windowSlotHandler) {
      this._activeWindow.removeListener('updateSlot', this._windowSlotHandler);
    }
    this._activeWindow = null;
    this._windowSlotHandler = null;
    if (this._windowUpdateTimer) {
      clearTimeout(this._windowUpdateTimer);
      this._windowUpdateTimer = null;
    }
  }

  _makeSystemChat(text) {
    return {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      timestamp: Date.now(),
      position: 'system',
      segments: [{ text, color: '#94a3b8', bold: false, italic: false, underlined: false, strikethrough: false, obfuscated: false, clickEvent: null, hoverText: null }],
      plain: text,
      keywordHit: null
    };
  }

  _emitStatus(state, message, username = null) {
    this.emit('status', {
      state,
      message,
      edition: 'java',
      username: username || this.bot?.username || null,
      server: this.serverConfig
        ? {
            id: this.serverConfig.id,
            name: this.serverConfig.name,
            host: this.serverConfig.host,
            port: this.serverConfig.port,
            edition: 'java'
          }
        : null
    });
  }

  cleanupLoops() {
    if (this._statsTimer) { clearInterval(this._statsTimer); this._statsTimer = null; }
    if (this._mapTimer) { clearInterval(this._mapTimer); this._mapTimer = null; }
    if (this._antiAfkTimer) { clearInterval(this._antiAfkTimer); this._antiAfkTimer = null; }
  }

  cleanupTimers() {
    this.cleanupLoops();
    if (this._reconnectTimer) { clearTimeout(this._reconnectTimer); this._reconnectTimer = null; }
  }

  _destroyBotInstance(reason = 'disconnect') {
    this._detachWindowListeners();
    if (!this.bot) return;
    const oldBot = this.bot;
    this.bot = null;
    try {
      oldBot.removeAllListeners();
      oldBot.on('error', () => {});
      oldBot.quit(reason);
    } catch {
      try { oldBot.end(); } catch { /* ignore */ }
    }
  }
}
