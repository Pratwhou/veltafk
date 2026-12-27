import fs from 'node:fs';
import { EventEmitter } from 'node:events';
import bedrock from 'bedrock-protocol';
import { parseBedrockChat, stripLegacyCodes } from '../utils/chatParser.js';

const PASSIVE_BEDROCK_ENTITIES = new Set([
  'minecraft:cow', 'minecraft:pig', 'minecraft:sheep', 'minecraft:chicken',
  'minecraft:horse', 'minecraft:donkey', 'minecraft:mule', 'minecraft:villager',
  'minecraft:villager_v2', 'minecraft:wolf', 'minecraft:cat', 'minecraft:rabbit',
  'minecraft:fox', 'minecraft:bee', 'minecraft:squid', 'minecraft:glow_squid',
  'minecraft:cod', 'minecraft:salmon', 'minecraft:tropicalfish', 'minecraft:turtle',
  'minecraft:dolphin', 'minecraft:llama', 'minecraft:wandering_trader',
  'minecraft:iron_golem', 'minecraft:snow_golem', 'minecraft:allay', 'minecraft:frog',
  'minecraft:camel', 'minecraft:sniffer', 'minecraft:armadillo', 'minecraft:parrot',
  'minecraft:mooshroom', 'minecraft:axolotl', 'minecraft:goat', 'minecraft:panda'
]);

function normalizeEntityId(id) {
  if (id === undefined || id === null) return null;
  return String(id);
}

export class BedrockAdapter extends EventEmitter {
  constructor(authCacheDir, ownerEdition = false) {
    super();
    this.edition = 'bedrock';
    this.authCacheDir = authCacheDir;
    this.ownerEdition = Boolean(ownerEdition);
    this.availableCommands = [];
    this._lastAutoWelcomeMs = 0;
    this.client = null;
    this.serverConfig = null;
    this.afkConfig = {};
    this.mapPaused = false;
    this.manualDisconnect = false;
    this.lowHpTriggered = false;

    this.username = null;
    this.xuid = '';
    this.runtimeEntityId = null;
    this.position = { x: 0, y: 64, z: 0 };
    this.yaw = 0; // degrees (Bedrock convention)
    this.pitch = 0;
    this.health = 20;
    this.maxHealth = 20;
    this.food = 20;
    this.tick = 0n;
    this.serverAuthMovement = false;
    this.selectedSlot = 0;
    this.entities = new Map();
    this.activeControls = new Set();
    this.velX = 0;
    this.velZ = 0;
    this.inventorySlots = new Array(46).fill(null);

    this._statsTimer = null;
    this._mapTimer = null;
    this._moveTimer = null;
    this._antiAfkTimer = null;
    this._reconnectTimer = null;
    this._antiAfkSign = 1;
  }

  connect(serverConfig, afkConfig = {}) {
    this.cleanupTimers();
    this.manualDisconnect = false;
    this.lowHpTriggered = false;
    this.serverConfig = { ...serverConfig };
    this.afkConfig = { ...afkConfig };
    this.entities.clear();
    this.inventorySlots = new Array(46).fill(null);

    this._startClient();
  }

  _startClient() {
    this._destroyClientInstance();

    const host = String(this.serverConfig.host || '').trim();
    const port = Number(this.serverConfig.port) || 19132;
    const accountLabel = String(this.serverConfig.accountLabel || 'default').trim() || 'default';

    this._emitStatus('connecting', `Connecting to Bedrock ${host}:${port}...`);

    let client;
    try {
      const options = {
        host,
        port,
        username: accountLabel,
        offline: false,               // Strictly enforced Xbox Live / Microsoft auth only
        raknetBackend: 'jsp-raknet',  // Pure JS RakNet: zero native C++ build errors on ARM64 Termux
        useRaknetWorkers: true,
        profilesFolder: this.authCacheDir,
        conLog: null,
        onMsaCode: (data) => {
          this._emitStatus('authenticating', 'Complete Microsoft / Xbox sign-in to continue');
          this.emit('msaCode', {
            userCode: data.user_code,
            verificationUri: data.verification_uri || 'https://www.microsoft.com/link',
            expiresIn: data.expires_in || 900,
            message: data.message || ''
          });
        }
      };

      if (this.serverConfig.version) {
        options.version = this.serverConfig.version;
      }

      client = bedrock.createClient(options);
    } catch (err) {
      this.emit('error', { message: `Failed to initialize Bedrock client: ${err.message}` });
      this._emitStatus('disconnected', err.message);
      return;
    }

    this.client = client;
    this.availableCommands = [];

    client.on('available_commands', (packet) => {
      const list = Array.isArray(packet?.command_data) ? packet.command_data : [];
      this.availableCommands = [...new Set(list.map((c) => String(c?.name || '').trim()).filter(Boolean))].sort();
    });

    client.on('join', () => {
      this.username = client.profile?.name || client.username || accountLabel;
      this.xuid = String(client.profile?.xuid || '');
      this._emitStatus('connecting', `Authenticated as ${this.username}, loading world...`, this.username);
    });

    client.on('start_game', (packet) => {
      this.runtimeEntityId = packet.runtime_entity_id ?? packet.entity_id ?? client.entityId ?? 1n;
      if (packet.player_position) {
        this.position = {
          x: Number(packet.player_position.x) || 0,
          y: Number(packet.player_position.y) || 64,
          z: Number(packet.player_position.z) || 0
        };
      }
      if (typeof packet.rotation?.y === 'number') this.yaw = packet.rotation.y;
      if (typeof packet.rotation?.x === 'number') this.pitch = packet.rotation.x;
      if (packet.current_tick !== undefined) {
        try { this.tick = BigInt(packet.current_tick); } catch { this.tick = 0n; }
      }
      const authMode = packet.movement_authority;
      this.serverAuthMovement =
        authMode === 'server' || authMode === 'server_with_rewind' || authMode === 1 || authMode === 2;
    });

    client.on('spawn', () => {
      this.username = client.profile?.name || client.username || this.username || accountLabel;
      this._emitStatus('online', `Connected as ${this.username}`, this.username);
      this._emitStats();
      this._emitInventory();
      this._startLoops();
    });

    client.on('text', (packet) => {
      const parsed = parseBedrockChat(packet);
      if (!parsed.plain || !parsed.plain.trim()) return;

      const keywordHit = this._matchKeyword(parsed.plain);
      this.emit('chat', {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        timestamp: Date.now(),
        position: packet.type || 'chat',
        segments: parsed.segments,
        plain: parsed.plain,
        keywordHit
      });

      if (keywordHit) {
        this.emit('alert', {
          type: 'keyword',
          keyword: keywordHit,
          message: `Keyword "${keywordHit}" matched: ${parsed.plain.slice(0, 120)}`
        });
      }

      if (this.ownerEdition && this.afkConfig.autoWelcome) {
        const lower = parsed.plain.toLowerCase();
        const selfName = String(this.username || '').toLowerCase();
        const mentionsSelf = selfName && lower.includes(selfName);
        if (!lower.includes('/welcome') && !mentionsSelf && /\bwelcome\b/i.test(parsed.plain)) {
          const now = Date.now();
          if (now - this._lastAutoWelcomeMs >= 6000) {
            this._lastAutoWelcomeMs = now;
            setTimeout(() => {
              if (this.client) this.sendChat('/welcome');
            }, 550);
          }
        }
      }
    });

    client.on('update_attributes', (packet) => {
      const targetId = normalizeEntityId(packet.runtime_entity_id);
      const myId = normalizeEntityId(this.runtimeEntityId);
      if (myId && targetId && targetId !== myId) return;

      const attrs = Array.isArray(packet.attributes) ? packet.attributes : [];
      let changed = false;
      for (const attr of attrs) {
        if (attr.name === 'minecraft:health') {
          this.health = Number(attr.current ?? this.health);
          this.maxHealth = Number(attr.max ?? 20);
          changed = true;
        } else if (attr.name === 'minecraft:player.hunger') {
          this.food = Number(attr.current ?? this.food);
          changed = true;
        }
      }
      if (changed) {
        this._emitStats();
        this._checkLowHp();
      }
    });

    client.on('move_player', (packet) => {
      const eid = normalizeEntityId(packet.runtime_id ?? packet.runtime_entity_id);
      const myId = normalizeEntityId(this.runtimeEntityId);
      if (eid && myId && eid === myId && packet.position) {
        this.position = {
          x: Number(packet.position.x) || 0,
          y: Number(packet.position.y) || 0,
          z: Number(packet.position.z) || 0
        };
        if (typeof packet.yaw === 'number') this.yaw = packet.yaw;
        if (typeof packet.pitch === 'number') this.pitch = packet.pitch;
      } else if (eid && this.entities.has(eid) && packet.position) {
        const ent = this.entities.get(eid);
        ent.x = Number(packet.position.x) || ent.x;
        ent.y = Number(packet.position.y) || ent.y;
        ent.z = Number(packet.position.z) || ent.z;
      }
    });

    client.on('add_player', (packet) => {
      const eid = normalizeEntityId(packet.runtime_id ?? packet.runtime_entity_id ?? packet.unique_id);
      if (!eid || !packet.position) return;
      this.entities.set(eid, {
        id: eid,
        type: 'player',
        name: stripLegacyCodes(packet.username || 'Player'),
        x: Number(packet.position.x) || 0,
        y: Number(packet.position.y) || 0,
        z: Number(packet.position.z) || 0,
        hostile: false
      });
    });

    client.on('add_entity', (packet) => {
      const eid = normalizeEntityId(packet.runtime_id ?? packet.runtime_entity_id ?? packet.unique_id);
      if (!eid || !packet.position) return;
      const rawType = String(packet.entity_type || 'minecraft:mob').toLowerCase();
      if (rawType.includes('item') || rawType.includes('xp_orb') || rawType.includes('arrow')) return;
      const shortName = rawType.replace(/^minecraft:/, '').replace(/_/g, ' ');
      this.entities.set(eid, {
        id: eid,
        type: 'mob',
        name: shortName,
        x: Number(packet.position.x) || 0,
        y: Number(packet.position.y) || 0,
        z: Number(packet.position.z) || 0,
        hostile: !PASSIVE_BEDROCK_ENTITIES.has(rawType)
      });
    });

    client.on('move_entity', (packet) => {
      const eid = normalizeEntityId(packet.runtime_entity_id ?? packet.runtime_id);
      if (eid && this.entities.has(eid) && packet.position) {
        const ent = this.entities.get(eid);
        ent.x = Number(packet.position.x) || ent.x;
        ent.y = Number(packet.position.y) || ent.y;
        ent.z = Number(packet.position.z) || ent.z;
      }
    });

    client.on('move_entity_delta', (packet) => {
      const eid = normalizeEntityId(packet.runtime_entity_id ?? packet.runtime_id);
      if (!eid || !this.entities.has(eid)) return;
      const ent = this.entities.get(eid);
      if (typeof packet.x === 'number') ent.x = packet.x;
      if (typeof packet.y === 'number') ent.y = packet.y;
      if (typeof packet.z === 'number') ent.z = packet.z;
    });

    client.on('remove_entity', (packet) => {
      const eid = normalizeEntityId(packet.entity_id_self ?? packet.runtime_entity_id);
      if (eid) this.entities.delete(eid);
    });

    client.on('inventory_content', (packet) => {
      if (packet.window_id !== 'inventory' && packet.window_id !== 0) return;
      const input = Array.isArray(packet.input) ? packet.input : [];
      const next = new Array(46).fill(null);
      for (let i = 0; i < Math.min(input.length, 36); i++) {
        const stack = input[i];
        if (!stack || !stack.network_id) continue;
        // Map Bedrock hotbar 0..8 -> UI hotbar slots 36..44, main 9..35 -> 9..35
        const targetSlot = i < 9 ? 36 + i : i;
        next[targetSlot] = {
          slot: targetSlot,
          name: `item_${stack.network_id}`,
          displayName: stack.extra?.custom_name || `Item #${stack.network_id}`,
          count: stack.count || 1
        };
      }
      this.inventorySlots = next;
      this._emitInventory();
    });

    client.on('disconnect', (packet) => {
      const reason = stripLegacyCodes(packet?.message || 'Disconnected by server');
      this.emit('kicked', { reason });
    });

    client.on('kick', (packet) => {
      const reason = stripLegacyCodes(packet?.message || 'Kicked by server');
      this.emit('kicked', { reason });
    });

    client.on('error', (err) => {
      const msg = err?.message || String(err);
      if (/401|UNAUTHORIZED|invalid_grant/i.test(msg) && this.authCacheDir) {
        try {
          fs.rmSync(this.authCacheDir, { recursive: true, force: true });
          fs.mkdirSync(this.authCacheDir, { recursive: true });
        } catch {}
        this.emit('error', {
          message: `${msg} — Cleared stale Bedrock auth cache; click Connect again to sign in fresh.`
        });
        return;
      }
      this.emit('error', { message: msg });
    });

    client.on('close', () => {
      this.cleanupLoops();
      if (this.manualDisconnect || this.lowHpTriggered) {
        const msg = this.lowHpTriggered
          ? 'Disconnected by Low-HP safety guard'
          : 'Disconnected';
        this._emitStatus('disconnected', msg);
        return;
      }

      if (this.afkConfig.autoReconnect) {
        const delaySec = Math.max(3, Number(this.afkConfig.reconnectDelaySec) || 10);
        this._emitStatus('reconnecting', `Connection closed. Reconnecting in ${delaySec}s...`);
        this._reconnectTimer = setTimeout(() => {
          if (!this.manualDisconnect && !this.lowHpTriggered && this.serverConfig) {
            this._startClient();
          }
        }, delaySec * 1000);
      } else {
        this._emitStatus('disconnected', 'Disconnected from Bedrock server');
      }
    });
  }

  disconnect(reason = 'User disconnected') {
    this.manualDisconnect = true;
    this.cleanupTimers();
    this._destroyClientInstance(reason);
    this._emitStatus('disconnected', reason);
  }

  async tabComplete(rawText = '') {
    const text = String(rawText || '');
    if (text.startsWith('/') && !text.includes(' ')) {
      const prefix = text.slice(1).toLowerCase();
      const matches = this.availableCommands
        .filter((c) => !prefix || c.toLowerCase().startsWith(prefix))
        .slice(0, 24);
      return { start: 1, length: text.length - 1, matches };
    }
    const lastSpace = text.lastIndexOf(' ');
    const start = lastSpace + 1;
    const prefix = text.slice(start).toLowerCase();
    const players = [...new Set(
      [...this.entities.values()].filter((e) => e.type === 'player' && e.name).map((e) => e.name)
    )];
    const matches = players
      .filter((n) => !prefix || n.toLowerCase().startsWith(prefix))
      .sort((a, b) => a.localeCompare(b))
      .slice(0, 24);
    return { start, length: text.length - start, matches };
  }

  sendChat(message) {
    if (!this.client || typeof message !== 'string') return false;
    const text = message.trim();
    if (!text) return false;
    try {
      if (text.startsWith('/')) {
        try {
          this.client.queue('command_request', {
            command: text,
            origin: {
              type: 'player',
              uuid: this.client.profile?.uuid || '00000000-0000-0000-0000-000000000000',
              request_id: ''
            },
            internal: false,
            version: 52
          });
          return true;
        } catch {
          // Fallback to chat text packet if server protocol version differs
        }
      }

      this.client.queue('text', {
        type: 'chat',
        needs_translation: false,
        source_name: this.username || this.client.username || '',
        xuid: this.xuid || '',
        platform_chat_id: '',
        filtered_message: '',
        message: text
      });
      return true;
    } catch (err) {
      this.emit('error', { message: `Bedrock chat send failed: ${err.message}` });
      return false;
    }
  }

  setControl(control, state) {
    const allowed = new Set(['forward', 'back', 'left', 'right', 'jump', 'sneak', 'sprint']);
    if (!allowed.has(control)) return;
    if (state) {
      this.activeControls.add(control);
    } else {
      this.activeControls.delete(control);
    }
    this._sendMovementStep();
  }

  turn(deltaYawDeg = 0, deltaPitchDeg = 0) {
    // Match intuitive Java UI delta direction
    this.yaw = ((this.yaw - Number(deltaYawDeg || 0) + 180) % 360 + 360) % 360 - 180;
    this.pitch = Math.max(-89, Math.min(89, this.pitch - Number(deltaPitchDeg || 0)));
    this._sendPositionPacket();
    this._emitStats();
  }

  action(type) {
    if (!this.client) return;
    try {
      if (type === 'attack' || type === 'use') {
        this.client.queue('animate', {
          action_id: 'swing_arm',
          runtime_entity_id: this.runtimeEntityId ?? 1n
        });
      }
    } catch {
      // Non-fatal across protocol variants
    }
  }

  selectHotbar(slot) {
    this.selectedSlot = Math.max(0, Math.min(8, Math.floor(Number(slot) || 0)));
    this._emitInventory();
  }

  async clickWindowSlot() {
    this.emit('error', { message: 'Interactive container menu clicking is currently supported on Java Edition.' });
  }

  closeWindow() {
    // No-op on Bedrock adapter
  }

  walkTo() {
    this.emit('error', { message: 'Tap-to-walk pathfinding is available on Java Edition; use D-pad on Bedrock.' });
  }

  stopWalk() {
    this.activeControls.clear();
  }

  setMapPaused(paused) {
    this.mapPaused = Boolean(paused);
    if (!this.mapPaused && this.client) {
      this._emitMapRadar();
    }
  }

  updateAfkConfig(nextConfig) {
    this.afkConfig = { ...this.afkConfig, ...nextConfig };
    this._checkLowHp();
  }

  _startLoops() {
    this.cleanupLoops();

    this._statsTimer = setInterval(() => {
      this._emitStats();
    }, 1000);

    this._mapTimer = setInterval(() => {
      if (!this.mapPaused) {
        this._emitMapRadar();
      }
    }, 500);

    this._moveTimer = setInterval(() => {
      if (this.activeControls.size > 0 || this.velX !== 0 || this.velZ !== 0) {
        this._sendMovementStep();
      }
    }, 50);

    this._antiAfkTimer = setInterval(() => {
      this._runAntiAfkPulse();
    }, 45000);
  }

  _sendMovementStep() {
    if (!this.client) return;
    if (Math.abs(this.velX) < 0.003) this.velX = 0;
    if (Math.abs(this.velZ) < 0.003) this.velZ = 0;

    const sneak = this.activeControls.has('sneak');
    const jump = this.activeControls.has('jump');
    let forward = 0;
    let strafe = 0;
    if (this.activeControls.has('forward')) forward += 1;
    if (this.activeControls.has('back')) forward -= 1;
    if (this.activeControls.has('right')) strafe += 1;
    if (this.activeControls.has('left')) strafe -= 1;

    let fwdImp = 0;
    let leftImp = 0;
    if (forward !== 0 || strafe !== 0) {
      const len = Math.hypot(forward, strafe);
      let ix = (-strafe / len) * 0.98;
      let iz = (forward / len) * 0.98;
      if (sneak) {
        ix *= 0.3;
        iz *= 0.3;
      }
      const sqLen = Math.hypot(ix, iz);
      if (sqLen > 0) {
        const mx = ix / sqLen;
        const mz = iz / sqLen;
        const ax = Math.abs(mx);
        const az = Math.abs(mz);
        const add = az > ax ? ax / az : az / ax;
        const clamped = Math.min(sqLen * Math.sqrt(1 + add * add), 1);
        leftImp = mx * clamped;
        fwdImp = mz * clamped;
      }
    }

    const moveSpeed = 0.1 * (0.21600002 / (0.6 * 0.6 * 0.6));
    const yawRad = (this.yaw * Math.PI) / 180;
    const sinY = Math.sin(yawRad);
    const cosY = Math.cos(yawRad);
    this.velX += (leftImp * cosY - fwdImp * sinY) * moveSpeed;
    this.velZ += (fwdImp * cosY + leftImp * sinY) * moveSpeed;

    const dx = this.velX;
    const dz = this.velZ;
    const dy = jump ? 0.42 : -0.0784000015258789;
    this.position.x += dx;
    this.position.z += dz;

    this._sendPositionPacket(forward, -strafe, dx, dy, dz);

    const drag = jump ? 0.91 : 0.546;
    this.velX *= drag;
    this.velZ *= drag;
    if (Math.abs(this.velX) < 0.003) this.velX = 0;
    if (Math.abs(this.velZ) < 0.003) this.velZ = 0;
  }

  _sendPositionPacket(moveZ = 0, moveX = 0, deltaX = 0, deltaY = -0.0784000015258789, deltaZ = 0) {
    if (!this.client) return;
    this.tick += 1n;
    try {
      if (this.serverAuthMovement) {
        const jumping = this.activeControls.has('jump');
        this.client.queue('player_auth_input', {
          pitch: this.pitch,
          yaw: this.yaw,
          position: { x: this.position.x, y: this.position.y, z: this.position.z },
          move_vector: { x: moveX, z: moveZ },
          head_yaw: this.yaw,
          input_data: {
            ascend: false,
            descend: false,
            north_jump: false,
            jump_down: jumping,
            sprint_down: this.activeControls.has('sprint'),
            change_height: false,
            jumping,
            auto_jumping_in_water: false,
            sneaking: this.activeControls.has('sneak'),
            sneak_down: this.activeControls.has('sneak'),
            up: this.activeControls.has('forward'),
            down: this.activeControls.has('back'),
            left: this.activeControls.has('left'),
            right: this.activeControls.has('right'),
            vertical_collision: !jumping
          },
          input_mode: 'touch',
          play_mode: 'screen',
          interaction_model: 'touch',
          tick: this.tick,
          delta: { x: deltaX, y: deltaY, z: deltaZ }
        });
      } else {
        this.client.queue('move_player', {
          runtime_id: Number(this.runtimeEntityId ?? 1n),
          position: { x: this.position.x, y: this.position.y, z: this.position.z },
          pitch: this.pitch,
          yaw: this.yaw,
          head_yaw: this.yaw,
          mode: 'normal',
          on_ground: !this.activeControls.has('jump'),
          ridden_runtime_id: 0,
          tick: this.tick
        });
      }
    } catch {
      // Protocol versions vary slightly on optional fields; never crash the daemon
    }
  }

  _runAntiAfkPulse() {
    if (!this.afkConfig.antiAfk || !this.client || this.activeControls.size > 0) return;
    this._antiAfkSign *= -1;
    this.yaw = ((this.yaw + this._antiAfkSign * 8 + 180) % 360 + 360) % 360 - 180;
    this._sendPositionPacket(0, 0);
  }

  _checkLowHp() {
    if (!this.client || !this.afkConfig.lowHpDisconnect) return;
    const threshold = Number(this.afkConfig.lowHpThreshold) || 6;
    if (this.health > 0 && this.health <= threshold && !this.lowHpTriggered) {
      this.lowHpTriggered = true;
      this.emit('alert', {
        type: 'lowHp',
        message: `Low HP (${this.health.toFixed(1)} <= ${threshold}) — auto-disconnecting to protect account!`
      });
      this.cleanupTimers();
      this._destroyClientInstance('Low HP safety disconnect');
      this._emitStatus('disconnected', `Low HP safety disconnect (${this.health.toFixed(1)} HP)`);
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
    // Convert Bedrock yaw degrees to standard radians for consistent minimap arrow
    const yawRad = (-this.yaw * Math.PI) / 180;
    const pitchRad = (-this.pitch * Math.PI) / 180;

    this.emit('stats', {
      edition: 'bedrock',
      health: Number(this.health.toFixed(1)),
      maxHealth: Math.round(this.maxHealth || 20),
      food: Math.round(this.food),
      saturation: 0,
      x: Number(this.position.x.toFixed(1)),
      y: Number(this.position.y.toFixed(1)),
      z: Number(this.position.z.toFixed(1)),
      yaw: Number(yawRad.toFixed(3)),
      pitch: Number(pitchRad.toFixed(3)),
      ping: null,
      tps: 'N/A',
      isWalking: false,
      walkTarget: null
    });
  }

  _emitMapRadar() {
    const radius = 16;
    const entities = [];
    for (const ent of this.entities.values()) {
      const dx = ent.x - this.position.x;
      const dz = ent.z - this.position.z;
      if (Math.abs(dx) > radius + 12 || Math.abs(dz) > radius + 12) continue;
      entities.push({
        id: ent.id,
        type: ent.type,
        name: ent.name,
        dx: Number(dx.toFixed(2)),
        dz: Number(dz.toFixed(2)),
        hostile: ent.hostile
      });
    }

    const yawRad = (-this.yaw * Math.PI) / 180;
    this.emit('mapUpdate', {
      edition: 'bedrock',
      gridSize: 33,
      centerX: Math.floor(this.position.x),
      centerY: Math.floor(this.position.y),
      centerZ: Math.floor(this.position.z),
      exactX: Number(this.position.x.toFixed(2)),
      exactZ: Number(this.position.z.toFixed(2)),
      yaw: Number(yawRad.toFixed(3)),
      cells: null, // Entity radar mode on Bedrock
      entities,
      walkTarget: null
    });
  }

  _emitInventory() {
    this.emit('inventoryUpdate', {
      edition: 'bedrock',
      quickBarSlot: this.selectedSlot,
      heldItem: this.inventorySlots[36 + this.selectedSlot] || null,
      slots: this.inventorySlots
    });
  }

  _emitStatus(state, message, username = null) {
    this.emit('status', {
      state,
      message,
      edition: 'bedrock',
      username: username || this.username || null,
      server: this.serverConfig
        ? {
            id: this.serverConfig.id,
            name: this.serverConfig.name,
            host: this.serverConfig.host,
            port: this.serverConfig.port,
            edition: 'bedrock'
          }
        : null
    });
  }

  cleanupLoops() {
    if (this._statsTimer) { clearInterval(this._statsTimer); this._statsTimer = null; }
    if (this._mapTimer) { clearInterval(this._mapTimer); this._mapTimer = null; }
    if (this._moveTimer) { clearInterval(this._moveTimer); this._moveTimer = null; }
    if (this._antiAfkTimer) { clearInterval(this._antiAfkTimer); this._antiAfkTimer = null; }
  }

  cleanupTimers() {
    this.cleanupLoops();
    if (this._reconnectTimer) { clearTimeout(this._reconnectTimer); this._reconnectTimer = null; }
  }

  _destroyClientInstance(reason = 'Client leaving') {
    if (!this.client) return;
    const oldClient = this.client;
    this.client = null;
    try {
      oldClient.removeAllListeners();
      oldClient.on('error', () => {});
      oldClient.disconnect(reason);
    } catch {
      try { oldClient.close(reason); } catch { /* ignore */ }
    }
  }
}
