/* VeltLauncher Mobile PWA Client — Pure ES Module JS */

const socket = window.io();

const state = {
  activeTab: 'connect',
  config: {
    servers: [],
    macros: [],
    afk: {
      autoReconnect: true,
      reconnectDelaySec: 10,
      antiAfk: true,
      autoEat: true,
      lowHpDisconnect: false,
      lowHpThreshold: 6,
      keywordAlert: false,
      keywords: []
    }
  },
  status: {
    state: 'disconnected',
    message: 'Idle — pick a server to connect',
    edition: null,
    username: null,
    server: null
  },
  stats: null,
  msaCode: null,
  refreshingMsa: false,
  inventory: null,
  window: null,
  mapPaused: false,
  mapData: null,
  mapZoom: 1,
  sneaking: false,
  editingMacros: false,
  windowClickMode: 'left',
  selectedEdition: 'java',
  unreadChat: false,
  activeToasts: []
};

// DOM References
const $ = (id) => document.getElementById(id);

const els = {
  statusDot: $('status-dot'),
  headerServerName: $('header-server-name'),
  headerEditionBadge: $('header-edition-badge'),
  headerStatusText: $('header-status-text'),
  btnOpenMsa: $('btn-open-msa'),
  btnHeaderDisconnect: $('btn-header-disconnect'),
  statHpText: $('stat-hp-text'),
  statHpBar: $('stat-hp-bar'),
  statFoodText: $('stat-food-text'),
  statFoodBar: $('stat-food-bar'),
  statXyz: $('stat-xyz'),
  statPing: $('stat-ping'),
  statTps: $('stat-tps'),

  // Connect Tab
  activeSessionCard: $('active-session-card'),
  sessionBannerTitle: $('session-banner-title'),
  sessionBannerAccount: $('session-banner-account'),
  btnBannerDisconnect: $('btn-banner-disconnect'),
  serverList: $('server-list'),
  edJava: $('ed-java'),
  edBedrock: $('ed-bedrock'),
  addServerForm: $('add-server-form'),
  srvName: $('srv-name'),
  srvHost: $('srv-host'),
  srvPort: $('srv-port'),
  srvAccount: $('srv-account'),
  srvVersion: $('srv-version'),
  btnSaveConnect: $('btn-save-connect'),

  // Chat Tab
  chatLog: $('chat-log'),
  macroChips: $('macro-chips'),
  btnAddMacro: $('btn-add-macro'),
  btnEditMacros: $('btn-edit-macros'),
  chatForm: $('chat-form'),
  chatInput: $('chat-input'),
  badgeChatUnread: $('badge-chat-unread'),

  // Map & Controls Tab
  minimapCanvas: $('minimap-canvas'),
  mapModePill: $('map-mode-pill'),
  mapHintPill: $('map-hint-pill'),
  btnMapZoomOut: $('btn-map-zoom-out'),
  btnMapZoomIn: $('btn-map-zoom-in'),
  btnMapPause: $('btn-map-pause'),
  labelMapPause: $('label-map-pause'),
  btnStopWalk: $('btn-stop-walk'),
  stopWalkLabel: $('stop-walk-label'),
  btnSneak: $('btn-sneak'),
  btnSneakPill: $('btn-sneak-pill'),
  hotbarSlots: $('hotbar-slots'),
  heldItemName: $('held-item-name'),

  // Inventory & AFK Tab
  activeWindowCard: $('active-window-card'),
  windowTitle: $('window-title'),
  windowGrid: $('window-grid'),
  btnCloseWindow: $('btn-close-window'),
  inventoryGrid: $('inventory-grid'),
  inventoryHotbarGrid: $('inventory-hotbar-grid'),
  invSummary: $('inv-summary'),
  badgeWindowOpen: $('badge-window-open'),
  toggleAutoReconnect: $('toggle-auto-reconnect'),
  toggleAntiAfk: $('toggle-anti-afk'),
  toggleAutoEat: $('toggle-auto-eat'),
  toggleLowHp: $('toggle-low-hp'),
  sliderLowHp: $('slider-low-hp'),
  lowHpValue: $('low-hp-value'),
  toggleKeywordAlert: $('toggle-keyword-alert'),
  inputKeywords: $('input-keywords'),
  btnSaveKeywords: $('btn-save-keywords'),

  // Dialogs & Toasts
  msaModal: $('msa-modal'),
  msaCodeDisplay: $('msa-code-display'),
  msaLinkBtn: $('msa-link-btn'),
  btnCopyMsa: $('btn-copy-msa'),
  btnCopyMsaLabel: $('btn-copy-msa-label'),
  btnRefreshMsa: $('btn-refresh-msa'),
  btnCloseMsa: $('btn-close-msa'),
  macroModal: $('macro-modal'),
  macroModalForm: $('macro-modal-form'),
  macroInput: $('macro-input'),
  btnCloseMacro: $('btn-close-macro'),
  btnCancelMacro: $('btn-cancel-macro'),
  toastRegion: $('toast-region'),
  srLiveRegion: $('sr-live-region')
};

/* ---------- Utilities ---------- */

function haptic(ms = 12) {
  try {
    if (typeof navigator.vibrate === 'function') {
      navigator.vibrate(ms);
    }
  } catch {
    // Ignore on unsupported browsers
  }
}

function announceSR(text) {
  if (typeof document.ariaNotify === 'function') {
    try {
      document.ariaNotify(text);
      return;
    } catch {
      // Fallback to live region
    }
  }
  els.srLiveRegion.textContent = '';
  requestAnimationFrame(() => {
    els.srLiveRegion.textContent = text;
  });
}

function repositionPopovers() {
  let offset = 12;
  for (const el of state.activeToasts) {
    if (!el.isConnected) continue;
    el.style.setProperty('--toast-offset', `${offset}px`);
    offset += (el.offsetHeight || 44) + 8;
  }
}

function showToast(message, variant = 'info', durationMs = 3400) {
  const toast = document.createElement('div');
  toast.className = `toast-item is-${variant}`;
  const supportsPopover = 'showPopover' in HTMLElement.prototype;
  if (supportsPopover) {
    toast.setAttribute('popover', 'manual');
  }

  const msgSpan = document.createElement('span');
  msgSpan.className = 'toast-msg';
  msgSpan.textContent = message;

  const closeBtn = document.createElement('button');
  closeBtn.type = 'button';
  closeBtn.className = 'toast-close pressable';
  closeBtn.setAttribute('aria-label', 'Dismiss notification');
  closeBtn.innerHTML = '<svg class="icon-xs" viewBox="0 0 24 24" aria-hidden="true"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>';

  toast.append(msgSpan, closeBtn);
  els.toastRegion.appendChild(toast);
  state.activeToasts.push(toast);

  // Limit max concurrent toasts to 3 for mobile ergonomics
  while (state.activeToasts.length > 3) {
    const oldest = state.activeToasts.shift();
    dismissToast(oldest);
  }

  if (supportsPopover) {
    try {
      toast.showPopover();
    } catch {
      toast.classList.add('is-visible');
    }
  } else {
    requestAnimationFrame(() => toast.classList.add('is-visible'));
  }

  repositionPopovers();
  announceSR(message);

  let timer = null;
  const scheduleDismiss = () => {
    if (durationMs <= 0) return;
    clearTimeout(timer);
    timer = setTimeout(() => {
      if (toast.contains(document.activeElement)) {
        scheduleDismiss();
        return;
      }
      dismissToast(toast);
    }, durationMs);
  };

  closeBtn.addEventListener('click', () => {
    clearTimeout(timer);
    dismissToast(toast);
  });

  scheduleDismiss();
}

function dismissToast(toast) {
  if (!toast || !toast.isConnected) return;
  const idx = state.activeToasts.indexOf(toast);
  if (idx >= 0) state.activeToasts.splice(idx, 1);
  if ('hidePopover' in HTMLElement.prototype && toast.hasAttribute('popover')) {
    try { toast.hidePopover(); } catch { /* ignore */ }
  }
  toast.classList.remove('is-visible');
  setTimeout(() => {
    toast.remove();
    repositionPopovers();
  }, 220);
}

function itemAbbr(item) {
  if (!item) return '';
  const raw = String(item.displayName || item.name || '')
    .replace(/^minecraft:/i, '')
    .replace(/[_-]+/g, ' ')
    .trim();
  if (!raw) return 'ITM';
  const words = raw.split(/\s+/);
  if (words.length >= 2) {
    return (words[0].slice(0, 2) + words[1].slice(0, 2)).toUpperCase();
  }
  return words[0].slice(0, 4).toUpperCase();
}

function formatTime(ts) {
  const d = new Date(ts || Date.now());
  return d.toTimeString().slice(0, 5);
}

/* ---------- Light-Dismiss Fallback for <dialog closedby="any"> ---------- */

if (!('closedBy' in HTMLDialogElement.prototype)) {
  const isOutside = (e, dialog) => {
    const r = dialog.getBoundingClientRect();
    return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
  };
  for (const dialog of document.querySelectorAll('dialog[closedby="any"]')) {
    let pressedOutside = false;
    dialog.addEventListener('pointerdown', (e) => {
      pressedOutside = isOutside(e, dialog);
    });
    dialog.addEventListener('pointerup', (e) => {
      if (pressedOutside && isOutside(e, dialog)) dialog.close();
    });
  }
}

/* ---------- Navigation Tabs ---------- */

function switchTab(tabName) {
  state.activeTab = tabName;
  haptic(10);

  document.querySelectorAll('.tab-panel').forEach((panel) => {
    panel.classList.toggle('is-active', panel.id === `tab-${tabName}`);
  });

  document.querySelectorAll('.dock-tab').forEach((btn) => {
    const active = btn.dataset.tab === tabName;
    btn.classList.toggle('is-active', active);
    if (active) btn.setAttribute('aria-current', 'page');
    else btn.removeAttribute('aria-current');
  });

  if (tabName === 'chat') {
    state.unreadChat = false;
    els.badgeChatUnread.classList.add('hidden');
    requestAnimationFrame(() => {
      els.chatLog.scrollTop = els.chatLog.scrollHeight;
    });
  } else if (tabName === 'control') {
    requestAnimationFrame(() => {
      resizeMinimapCanvas();
      renderMinimap();
    });
  }
}

document.querySelectorAll('.dock-tab').forEach((btn) => {
  btn.addEventListener('click', () => switchTab(btn.dataset.tab));
});

/* ---------- Rendering: Header & Telemetry ---------- */

function renderStatus() {
  const st = state.status || { state: 'disconnected', message: 'Idle' };
  const isActive = st.state !== 'disconnected';

  els.statusDot.className = `status-dot is-${st.state}`;
  els.headerServerName.textContent = st.server?.name || 'Not Connected';
  els.headerStatusText.textContent = st.message || st.state;

  if (st.edition) {
    els.headerEditionBadge.textContent = st.edition.toUpperCase();
    els.headerEditionBadge.className = `edition-badge is-${st.edition}`;
  } else {
    els.headerEditionBadge.className = 'edition-badge hidden';
  }

  els.btnHeaderDisconnect.classList.toggle('hidden', !isActive);
  els.btnOpenMsa.classList.toggle('hidden', !state.msaCode);

  if (isActive && st.server) {
    els.activeSessionCard.classList.remove('hidden');
    els.sessionBannerTitle.textContent = `${st.server.name} (${st.server.host}:${st.server.port})`;
    els.sessionBannerAccount.textContent = st.username
      ? `Signed in as ${st.username} · ${st.state}`
      : st.message;
  } else {
    els.activeSessionCard.classList.add('hidden');
  }

  if (st.edition === 'bedrock') {
    els.mapModePill.textContent = 'BEDROCK RADAR';
    els.mapHintPill.textContent = 'Entity radar · Use D-pad to move';
  } else if (st.edition === 'java') {
    els.mapModePill.textContent = 'JAVA TERRAIN 33x33';
    els.mapHintPill.textContent = 'Tap map to walk (pathfinder)';
  } else {
    els.mapModePill.textContent = 'RADAR 33x33';
    els.mapHintPill.textContent = 'Connect to view live map';
  }

  renderServerList();
}

function renderStats() {
  const s = state.stats;
  if (!s) {
    els.statHpText.textContent = '--/20';
    els.statHpBar.style.width = '0%';
    els.statFoodText.textContent = '--/20';
    els.statFoodBar.style.width = '0%';
    els.statXyz.textContent = '--, --, --';
    els.statPing.textContent = '-- ms';
    els.statTps.textContent = '--';
    els.btnStopWalk.classList.add('hidden');
    return;
  }

  const maxHp = s.maxHealth || 20;
  const hpPct = Math.max(0, Math.min(100, (s.health / maxHp) * 100));
  const foodPct = Math.max(0, Math.min(100, (s.food / 20) * 100));

  els.statHpText.textContent = `${Math.round(s.health)}/${maxHp}`;
  els.statHpBar.style.width = `${hpPct}%`;
  els.statFoodText.textContent = `${Math.round(s.food)}/20`;
  els.statFoodBar.style.width = `${foodPct}%`;

  els.statXyz.textContent = `${Math.round(s.x)}, ${Math.round(s.y)}, ${Math.round(s.z)}`;
  els.statPing.textContent = typeof s.ping === 'number' ? `${s.ping} ms` : 'N/A';
  els.statTps.textContent = s.tps === null || s.tps === undefined ? '--' : String(s.tps);

  if (s.isWalking && s.walkTarget) {
    els.btnStopWalk.classList.remove('hidden');
    els.stopWalkLabel.textContent = `Stop (${s.walkTarget.x}, ${s.walkTarget.z})`;
  } else {
    els.btnStopWalk.classList.add('hidden');
  }
}

/* ---------- Rendering: Tab 1 (Connect & Servers) ---------- */

function renderServerList() {
  const servers = state.config.servers || [];
  els.serverList.innerHTML = '';

  if (servers.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'glass-card empty-state';
    empty.innerHTML = '<p>No saved servers yet.</p><span class="muted-xs">Add a Java or Bedrock server below.</span>';
    els.serverList.appendChild(empty);
    return;
  }

  for (const srv of servers) {
    const isCurrent = state.status.server?.id === srv.id && state.status.state !== 'disconnected';
    const card = document.createElement('div');
    card.className = `glass-card server-card${isCurrent ? ' is-current' : ''}`;
    card.setAttribute('role', 'listitem');

    const info = document.createElement('div');
    info.className = 'server-card-info';

    const top = document.createElement('div');
    top.className = 'server-card-top';

    const badge = document.createElement('span');
    badge.className = `edition-badge is-${srv.edition}`;
    badge.textContent = srv.edition === 'bedrock' ? 'BEDROCK' : 'JAVA';

    const nameEl = document.createElement('span');
    nameEl.className = 'server-card-name';
    nameEl.textContent = srv.name;

    top.append(badge, nameEl);

    const addr = document.createElement('span');
    addr.className = 'server-card-addr';
    addr.textContent = `${srv.host}:${srv.port} · ${srv.accountLabel || 'main-account'}`;

    info.append(top, addr);

    const actions = document.createElement('div');
    actions.className = 'server-card-actions';

    const connectBtn = document.createElement('button');
    connectBtn.type = 'button';
    connectBtn.className = `btn btn-sm ${isCurrent ? 'btn-danger' : 'btn-primary'} pressable`;
    connectBtn.textContent = isCurrent ? 'Leave' : 'Connect';
    connectBtn.addEventListener('click', () => {
      haptic(14);
      if (isCurrent) {
        socket.emit('disconnectServer');
      } else {
        socket.emit('connectServer', srv.id, (res) => {
          if (res && !res.ok) showToast(res.error || 'Connection error', 'error');
          else showToast(`Connecting to ${srv.name}...`, 'info');
        });
      }
    });

    const delBtn = document.createElement('button');
    delBtn.type = 'button';
    delBtn.className = 'icon-btn is-danger pressable';
    delBtn.setAttribute('aria-label', `Delete ${srv.name}`);
    delBtn.innerHTML = '<svg class="icon-xs" viewBox="0 0 24 24" aria-hidden="true"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/></svg>';
    delBtn.addEventListener('click', () => {
      haptic(10);
      socket.emit('deleteServer', srv.id);
      showToast(`Removed ${srv.name}`, 'info');
    });

    actions.append(connectBtn, delBtn);
    card.append(info, actions);
    els.serverList.appendChild(card);
  }
}

function setFormEdition(edition) {
  state.selectedEdition = edition;
  const isBedrock = edition === 'bedrock';
  els.edJava.classList.toggle('is-selected', !isBedrock);
  els.edJava.setAttribute('aria-pressed', String(!isBedrock));
  els.edBedrock.classList.toggle('is-selected', isBedrock);
  els.edBedrock.setAttribute('aria-pressed', String(isBedrock));

  const currentPort = Number(els.srvPort.value);
  if (!currentPort || currentPort === 25565 || currentPort === 19132) {
    els.srvPort.value = isBedrock ? '19132' : '25565';
  }
}

els.edJava.addEventListener('click', () => { haptic(8); setFormEdition('java'); });
els.edBedrock.addEventListener('click', () => { haptic(8); setFormEdition('bedrock'); });

function readServerFormPayload() {
  return {
    name: els.srvName.value.trim(),
    edition: state.selectedEdition,
    host: els.srvHost.value.trim(),
    port: Number(els.srvPort.value) || (state.selectedEdition === 'bedrock' ? 19132 : 25565),
    accountLabel: els.srvAccount.value.trim() || 'main-account',
    version: els.srvVersion.value.trim()
  };
}

function submitServerForm(autoConnect) {
  if (!els.addServerForm.reportValidity()) return;
  haptic(14);
  const payload = readServerFormPayload();
  socket.emit('saveServer', payload, (res) => {
    if (!res?.ok) {
      showToast(res?.error || 'Could not save server', 'error');
      return;
    }
    els.srvName.value = '';
    els.srvHost.value = '';
    els.srvVersion.value = '';
    showToast(`Saved ${res.server.name}`, 'success');
    if (autoConnect) {
      socket.emit('connectServer', res.server.id);
    }
  });
}

els.addServerForm.addEventListener('submit', (e) => {
  e.preventDefault();
  submitServerForm(false);
});
els.btnSaveConnect.addEventListener('click', () => submitServerForm(true));

els.btnHeaderDisconnect.addEventListener('click', () => {
  haptic(14);
  socket.emit('disconnectServer');
});
els.btnBannerDisconnect.addEventListener('click', () => {
  haptic(14);
  socket.emit('disconnectServer');
});

/* ---------- Microsoft Sign-In Modal (<dialog>) ---------- */

function openMsaModal(data) {
  if (!data) return;
  state.refreshingMsa = false;
  state.msaCode = data;
  els.msaCodeDisplay.textContent = data.userCode || '--------';
  const uri = data.verificationUri || 'https://www.microsoft.com/link';
  els.msaLinkBtn.href = uri;
  const linkLabel = els.msaLinkBtn.querySelector('span');
  if (linkLabel) {
    linkLabel.textContent = `Open ${uri.replace(/^https?:\/\/(www\.)?/, '')}`;
  }
  els.btnOpenMsa.classList.remove('hidden');

  if (!els.msaModal.open) {
    els.msaModal.showModal();
  }
}

function closeMsaModal(clearState = false) {
  if (clearState) {
    state.msaCode = null;
    els.btnOpenMsa.classList.add('hidden');
  }
  if (els.msaModal.open) {
    els.msaModal.close();
  }
}

els.btnOpenMsa.addEventListener('click', () => {
  haptic(10);
  if (state.msaCode) openMsaModal(state.msaCode);
});
els.btnCloseMsa.addEventListener('click', () => {
  state.refreshingMsa = false;
  closeMsaModal(false);
});

els.btnRefreshMsa?.addEventListener('click', () => {
  haptic(14);
  state.refreshingMsa = true;
  state.msaCode = null;
  els.msaCodeDisplay.textContent = 'LOADING...';
  els.btnRefreshMsa.disabled = true;
  socket.emit('refreshMsa', {}, (res) => {
    setTimeout(() => {
      els.btnRefreshMsa.disabled = false;
    }, 1500);
    if (res && !res.ok) {
      state.refreshingMsa = false;
      showToast(res.error || 'Reconnect to request a new code', 'warn');
    } else {
      showToast('Requesting a fresh Microsoft sign-in code...', 'info', 2500);
    }
  });
});

els.btnCopyMsa.addEventListener('click', async () => {
  const code = state.msaCode?.userCode;
  if (!code) return;
  haptic(16);
  try {
    await navigator.clipboard.writeText(code);
  } catch {
    const tmp = document.createElement('textarea');
    tmp.value = code;
    tmp.style.position = 'fixed';
    tmp.style.opacity = '0';
    document.body.appendChild(tmp);
    tmp.select();
    document.execCommand('copy');
    tmp.remove();
  }
  els.btnCopyMsaLabel.textContent = 'Copied!';
  showToast(`Code ${code} copied to clipboard`, 'success');
  setTimeout(() => {
    els.btnCopyMsaLabel.textContent = 'Copy Code';
  }, 1800);
});

/* ---------- Rendering: Tab 2 (Chat & Macros) ---------- */

function clearChatEmptyState() {
  const empty = els.chatLog.querySelector('.empty-state');
  if (empty) empty.remove();
}

function appendChatMessage(msg, shouldScroll = true) {
  clearChatEmptyState();

  const line = document.createElement('div');
  line.className = `chat-line${msg.keywordHit ? ' is-keyword-hit' : ''}`;

  const ts = document.createElement('span');
  ts.className = 'chat-time';
  ts.textContent = formatTime(msg.timestamp);
  line.appendChild(ts);

  const segments = Array.isArray(msg.segments) && msg.segments.length
    ? msg.segments
    : [{ text: msg.plain || '' }];

  for (const seg of segments) {
    const span = document.createElement('span');
    span.textContent = seg.text || '';
    if (seg.color) span.style.color = seg.color;
    if (seg.bold) span.style.fontWeight = '700';
    if (seg.italic) span.style.fontStyle = 'italic';
    if (seg.underlined && seg.strikethrough) {
      span.style.textDecoration = 'underline line-through';
    } else if (seg.underlined) {
      span.style.textDecoration = 'underline';
    } else if (seg.strikethrough) {
      span.style.textDecoration = 'line-through';
    }
    if (seg.hoverText) span.title = seg.hoverText;

    if (seg.clickEvent) {
      span.classList.add('chat-clickable');
      span.setAttribute('role', 'button');
      span.tabIndex = 0;
      const runClick = () => {
        haptic(12);
        const { action, value } = seg.clickEvent;
        if (action === 'run_command') {
          socket.emit('sendChat', value);
          showToast(`Sent: ${value}`, 'info', 2000);
        } else if (action === 'suggest_command') {
          els.chatInput.value = value;
          els.chatInput.focus();
        } else if (action === 'open_url') {
          window.open(value, '_blank', 'noopener,noreferrer');
        } else if (action === 'copy_to_clipboard') {
          navigator.clipboard?.writeText(value).catch(() => {});
          showToast('Copied text from chat', 'success', 2000);
        }
      };
      span.addEventListener('click', runClick);
      span.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          runClick();
        }
      });
    }

    line.appendChild(span);
  }

  const nearBottom = els.chatLog.scrollHeight - els.chatLog.scrollTop - els.chatLog.clientHeight < 64;
  els.chatLog.appendChild(line);

  // Keep DOM lean on mobile
  while (els.chatLog.children.length > 180) {
    els.chatLog.firstElementChild.remove();
  }

  if (shouldScroll && nearBottom) {
    els.chatLog.scrollTop = els.chatLog.scrollHeight;
  }

  if (state.activeTab !== 'chat') {
    state.unreadChat = true;
    els.badgeChatUnread.classList.remove('hidden');
  }
}

function renderMacros() {
  const macros = state.config.macros || [];
  els.macroChips.innerHTML = '';

  for (const cmd of macros) {
    const chip = document.createElement('button');
    chip.type = 'button';
    chip.className = `macro-chip pressable${state.editingMacros ? ' is-editing' : ''}`;
    chip.setAttribute('role', 'listitem');

    if (state.editingMacros) {
      chip.innerHTML = `<span></span><svg class="icon-xs" viewBox="0 0 24 24" aria-hidden="true"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>`;
      chip.firstElementChild.textContent = cmd;
      chip.addEventListener('click', () => {
        haptic(10);
        socket.emit('deleteMacro', cmd);
      });
    } else {
      chip.textContent = cmd;
      chip.addEventListener('click', () => {
        haptic(12);
        socket.emit('sendChat', cmd, (res) => {
          if (res && !res.ok) showToast(res.error || 'Connect to a server first', 'warn');
        });
      });
    }
    els.macroChips.appendChild(chip);
  }
}

els.btnEditMacros.addEventListener('click', () => {
  haptic(10);
  state.editingMacros = !state.editingMacros;
  els.btnEditMacros.setAttribute('aria-pressed', String(state.editingMacros));
  renderMacros();
});

els.btnAddMacro.addEventListener('click', () => {
  haptic(10);
  els.macroInput.value = '';
  els.macroModal.showModal();
});

els.btnCloseMacro.addEventListener('click', () => els.macroModal.close());
els.btnCancelMacro.addEventListener('click', () => els.macroModal.close());

els.macroModalForm.addEventListener('submit', (e) => {
  e.preventDefault();
  const cmd = els.macroInput.value.trim();
  if (!cmd) return;
  haptic(12);
  socket.emit('addMacro', cmd, (res) => {
    if (res?.ok) {
      els.macroModal.close();
      showToast(`Added ${cmd}`, 'success', 2000);
    }
  });
});

els.chatForm.addEventListener('submit', (e) => {
  e.preventDefault();
  const text = els.chatInput.value.trim();
  if (!text) return;
  haptic(10);
  socket.emit('sendChat', text, (res) => {
    if (res && !res.ok) {
      showToast(res.error || 'Connect to a server first', 'warn');
      return;
    }
    els.chatInput.value = '';
  });
});

/* ---------- Tab 3: 2D Canvas Minimap & Thumb Gamepad ---------- */

function resizeMinimapCanvas() {
  const canvas = els.minimapCanvas;
  const rect = canvas.getBoundingClientRect();
  if (!rect.width || !rect.height) return;
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  canvas.width = Math.round(rect.width * dpr);
  canvas.height = Math.round(rect.height * dpr);
}

function shadeHex(hex, dy) {
  if (!hex || hex[0] !== '#' || hex.length !== 7 || !dy) return hex;
  const factor = Math.max(-32, Math.min(32, dy * 4));
  const r = Math.max(0, Math.min(255, parseInt(hex.slice(1, 3), 16) + factor));
  const g = Math.max(0, Math.min(255, parseInt(hex.slice(3, 5), 16) + factor));
  const b = Math.max(0, Math.min(255, parseInt(hex.slice(5, 7), 16) + factor));
  return `rgb(${r},${g},${b})`;
}

function renderMinimap() {
  const canvas = els.minimapCanvas;
  const ctx = canvas.getContext('2d');
  if (!ctx || !canvas.width || !canvas.height) return;

  const w = canvas.width;
  const h = canvas.height;
  const cx = w / 2;
  const cy = h / 2;

  // Pitch-dark radar canvas background
  ctx.fillStyle = '#070a10';
  ctx.fillRect(0, 0, w, h);

  const data = state.mapData;
  const gridSize = data?.gridSize || 33;
  const baseTile = Math.min(w, h) / 23;
  const tilePx = baseTile * state.mapZoom;

  // Draw Java 33x33 terrain cells if available
  if (data?.cells && Array.isArray(data.cells)) {
    const radius = Math.floor(gridSize / 2);
    const fracX = (data.exactX ?? data.centerX) - data.centerX;
    const fracZ = (data.exactZ ?? data.centerZ) - data.centerZ;
    let idx = 0;

    for (let dz = -radius; dz <= radius; dz++) {
      for (let dx = -radius; dx <= radius; dx++) {
        const cell = data.cells[idx++];
        if (!cell) continue;
        const [hex, dy] = cell;
        const px = cx + (dx - fracX) * tilePx;
        const py = cy + (dz - fracZ) * tilePx;
        if (px + tilePx < 0 || px - tilePx > w || py + tilePx < 0 || py - tilePx > h) continue;
        ctx.fillStyle = shadeHex(hex, dy);
        ctx.fillRect(Math.floor(px), Math.floor(py), Math.ceil(tilePx) + 1, Math.ceil(tilePx) + 1);
      }
    }
  } else {
    // Crisp AMOLED radar rings for Bedrock / Idle state
    ctx.strokeStyle = 'rgba(16, 185, 129, 0.14)';
    ctx.lineWidth = 1;
    for (const rBlocks of [4, 8, 12, 16]) {
      ctx.beginPath();
      ctx.arc(cx, cy, rBlocks * tilePx, 0, Math.PI * 2);
      ctx.stroke();
    }
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.05)';
    ctx.beginPath();
    ctx.moveTo(cx, 0);
    ctx.lineTo(cx, h);
    ctx.moveTo(0, cy);
    ctx.lineTo(w, cy);
    ctx.stroke();
  }

  // Subtle North marker
  ctx.fillStyle = 'rgba(148, 163, 184, 0.7)';
  ctx.font = `700 ${Math.round(w * 0.026)}px "JetBrains Mono", monospace`;
  ctx.textAlign = 'center';
  ctx.fillText('N', cx, Math.max(38, h * 0.21));

  // Walk Target marker (Java tap-to-walk)
  const walkTarget = state.stats?.walkTarget || data?.walkTarget;
  if (walkTarget && data) {
    const tx = cx + (walkTarget.x - (data.exactX ?? data.centerX)) * tilePx;
    const tz = cy + (walkTarget.z - (data.exactZ ?? data.centerZ)) * tilePx;
    ctx.strokeStyle = '#10b981';
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    ctx.arc(tx, tz, Math.max(6, tilePx * 0.65), 0, Math.PI * 2);
    ctx.stroke();
  }

  // Entities (Players = Sky Blue, Hostile = Crimson, Passive = Amber/Emerald)
  if (data?.entities) {
    for (const ent of data.entities) {
      const ex = cx + ent.dx * tilePx;
      const ez = cy + ent.dz * tilePx;
      if (ex < -10 || ex > w + 10 || ez < -10 || ez > h + 10) continue;

      const isPlayer = ent.type === 'player';
      const color = isPlayer ? '#38bdf8' : ent.hostile ? '#ef4444' : '#f59e0b';
      const dotR = isPlayer ? 5.5 : 4;

      ctx.fillStyle = color;
      ctx.beginPath();
      ctx.arc(ex, ez, dotR, 0, Math.PI * 2);
      ctx.fill();

      ctx.strokeStyle = '#06080c';
      ctx.lineWidth = 1.5;
      ctx.stroke();

      if (isPlayer && ent.name) {
        ctx.fillStyle = '#e0f2fe';
        ctx.font = `600 ${Math.max(10, Math.round(w * 0.024))}px Inter, sans-serif`;
        ctx.textAlign = 'center';
        ctx.fillText(ent.name.slice(0, 14), ex, ez - 8);
      }
    }
  }

  // Player directional arrow in center
  // Mineflayer yaw: 0 = -Z (North, up on canvas), +PI/2 = -X (West, left), -PI/2 = +X (East, right)
  const yaw = data?.yaw ?? state.stats?.yaw ?? 0;
  ctx.save();
  ctx.translate(cx, cy);
  ctx.rotate(-yaw);

  ctx.fillStyle = '#10b981';
  ctx.strokeStyle = '#022c22';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(0, -10);
  ctx.lineTo(7, 8);
  ctx.lineTo(0, 4);
  ctx.lineTo(-7, 8);
  ctx.closePath();
  ctx.fill();
  ctx.stroke();
  ctx.restore();

  // Paused overlay dim
  if (state.mapPaused) {
    ctx.fillStyle = 'rgba(6, 8, 12, 0.45)';
    ctx.fillRect(0, 0, w, h);
    ctx.fillStyle = '#fcd34d';
    ctx.font = `700 ${Math.max(12, Math.round(w * 0.032))}px "JetBrains Mono", monospace`;
    ctx.textAlign = 'center';
    ctx.fillText('BATTERY SAVER · MAP PAUSED', cx, cy + 28);
  }
}

// Tap-to-walk on canvas
els.minimapCanvas.addEventListener('click', (e) => {
  if (state.status.state !== 'online') {
    showToast('Connect to a server first', 'warn', 2000);
    return;
  }
  if (state.status.edition !== 'java') {
    showToast('Tap-to-walk is available on Java Edition', 'info', 2200);
    return;
  }
  const rect = els.minimapCanvas.getBoundingClientRect();
  const dpr = els.minimapCanvas.width / rect.width;
  const tapX = (e.clientX - rect.left) * dpr;
  const tapY = (e.clientY - rect.top) * dpr;

  const cx = els.minimapCanvas.width / 2;
  const cy = els.minimapCanvas.height / 2;
  const baseTile = Math.min(els.minimapCanvas.width, els.minimapCanvas.height) / 23;
  const tilePx = baseTile * state.mapZoom;

  const baseX = state.mapData?.exactX ?? state.stats?.x ?? 0;
  const baseZ = state.mapData?.exactZ ?? state.stats?.z ?? 0;
  const targetX = Math.round(baseX + (tapX - cx) / tilePx);
  const targetZ = Math.round(baseZ + (tapY - cy) / tilePx);

  haptic(14);
  socket.emit('walkTo', { x: targetX, z: targetZ });
  showToast(`Walking to (${targetX}, ${targetZ})`, 'success', 2000);
});

els.btnMapZoomIn.addEventListener('click', () => {
  haptic(8);
  state.mapZoom = Math.min(2.2, Number((state.mapZoom + 0.25).toFixed(2)));
  renderMinimap();
});

els.btnMapZoomOut.addEventListener('click', () => {
  haptic(8);
  state.mapZoom = Math.max(0.65, Number((state.mapZoom - 0.25).toFixed(2)));
  renderMinimap();
});

function syncMapPauseUI() {
  els.btnMapPause.setAttribute('aria-pressed', String(state.mapPaused));
  els.labelMapPause.textContent = state.mapPaused ? 'Resume' : 'Pause';
  renderMinimap();
}

els.btnMapPause.addEventListener('click', () => {
  haptic(12);
  state.mapPaused = !state.mapPaused;
  socket.emit('setMapPaused', state.mapPaused);
  syncMapPauseUI();
});

els.btnStopWalk.addEventListener('click', () => {
  haptic(14);
  socket.emit('stopWalk');
});

window.addEventListener('resize', () => {
  if (state.activeTab === 'control') {
    resizeMinimapCanvas();
    renderMinimap();
  }
});

// Gamepad Hold Buttons (WASD + Jump)
document.querySelectorAll('[data-hold]').forEach((btn) => {
  const control = btn.dataset.hold;
  let held = false;

  const press = (e) => {
    e.preventDefault();
    if (held) return;
    held = true;
    btn.classList.add('is-held');
    haptic(10);
    socket.emit('control', { control, state: true });
  };

  const release = () => {
    if (!held) return;
    held = false;
    btn.classList.remove('is-held');
    socket.emit('control', { control, state: false });
  };

  btn.addEventListener('pointerdown', press);
  btn.addEventListener('pointerup', release);
  btn.addEventListener('pointercancel', release);
  btn.addEventListener('pointerleave', release);
});

// Sneak Toggle (synced between center D-pad icon and Sneak pill)
function toggleSneak() {
  haptic(12);
  state.sneaking = !state.sneaking;
  els.btnSneak.setAttribute('aria-pressed', String(state.sneaking));
  els.btnSneakPill.setAttribute('aria-pressed', String(state.sneaking));
  socket.emit('control', { control: 'sneak', state: state.sneaking });
}

els.btnSneak.addEventListener('click', toggleSneak);
els.btnSneakPill.addEventListener('click', toggleSneak);

// Look / Turn Buttons
document.querySelectorAll('[data-turn-yaw]').forEach((btn) => {
  btn.addEventListener('click', () => {
    haptic(8);
    socket.emit('turn', {
      deltaYaw: Number(btn.dataset.turnYaw) || 0,
      deltaPitch: Number(btn.dataset.turnPitch) || 0
    });
  });
});

// Attack / Use Actions
document.querySelectorAll('[data-action]').forEach((btn) => {
  btn.addEventListener('click', () => {
    haptic(14);
    socket.emit('action', { type: btn.dataset.action });
  });
});

/* ---------- Tab 3 & 4: Hotbar, Inventory & Container Clicker ---------- */

function createSlotElement({ slotIndex, labelNum, item, selected, onClick }) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = `slot-tile pressable${item ? ' has-item' : ''}${selected ? ' is-selected' : ''}`;
  btn.title = item ? `${item.displayName} x${item.count}` : `Empty slot ${slotIndex}`;
  btn.setAttribute('aria-label', btn.title);

  if (labelNum !== undefined) {
    const num = document.createElement('span');
    num.className = 'slot-num';
    num.textContent = String(labelNum);
    btn.appendChild(num);
  }

  if (item) {
    const abbr = document.createElement('span');
    abbr.className = 'slot-abbr';
    abbr.textContent = itemAbbr(item);
    btn.appendChild(abbr);

    if (item.count > 1) {
      const cnt = document.createElement('span');
      cnt.className = 'slot-count';
      cnt.textContent = String(item.count);
      btn.appendChild(cnt);
    }

    if (item.maxDurability && item.durabilityUsed > 0) {
      const pct = Math.max(0, Math.min(100, ((item.maxDurability - item.durabilityUsed) / item.maxDurability) * 100));
      const bar = document.createElement('span');
      bar.className = 'slot-durability';
      const fill = document.createElement('span');
      fill.className = 'slot-durability-fill';
      fill.style.width = `${pct}%`;
      if (pct < 25) fill.style.background = '#ef4444';
      else if (pct < 55) fill.style.background = '#f59e0b';
      bar.appendChild(fill);
      btn.appendChild(bar);
    }
  }

  btn.addEventListener('click', onClick);
  return btn;
}

function getClickParams() {
  if (state.windowClickMode === 'right') return { button: 1, mode: 0 };
  if (state.windowClickMode === 'shift') return { button: 0, mode: 1 };
  return { button: 0, mode: 0 };
}

function renderInventoryAndHotbar() {
  const slots = state.inventory?.slots || [];
  const activeQuick = state.inventory?.quickBarSlot ?? 0;

  // Held item label
  const held = state.inventory?.heldItem || slots[36 + activeQuick];
  els.heldItemName.textContent = held ? `${held.displayName}${held.count > 1 ? ` x${held.count}` : ''}` : 'Empty Hand';

  // Control tab 9-slot hotbar (indices 36..44)
  els.hotbarSlots.innerHTML = '';
  for (let i = 0; i < 9; i++) {
    const item = slots[36 + i] || null;
    els.hotbarSlots.appendChild(
      createSlotElement({
        slotIndex: 36 + i,
        labelNum: i + 1,
        item,
        selected: i === activeQuick,
        onClick: () => {
          haptic(10);
          socket.emit('selectHotbar', { slot: i });
          if (state.inventory) state.inventory.quickBarSlot = i;
          renderInventoryAndHotbar();
        }
      })
    );
  }

  // Inventory Tab: Main 27 slots (9..35)
  els.inventoryGrid.innerHTML = '';
  let occupied = 0;
  for (let s = 9; s <= 35; s++) {
    const item = slots[s] || null;
    if (item) occupied++;
    els.inventoryGrid.appendChild(
      createSlotElement({
        slotIndex: s,
        item,
        selected: false,
        onClick: () => {
          haptic(10);
          const { button, mode } = getClickParams();
          socket.emit('clickWindowSlot', { slot: s, button, mode });
        }
      })
    );
  }

  // Inventory Tab: Hotbar 9 slots (36..44)
  els.inventoryHotbarGrid.innerHTML = '';
  for (let i = 0; i < 9; i++) {
    const s = 36 + i;
    const item = slots[s] || null;
    if (item) occupied++;
    els.inventoryHotbarGrid.appendChild(
      createSlotElement({
        slotIndex: s,
        labelNum: i + 1,
        item,
        selected: i === activeQuick,
        onClick: () => {
          haptic(10);
          socket.emit('selectHotbar', { slot: i });
        }
      })
    );
  }

  els.invSummary.textContent = `${occupied} / 36 slots`;
}

function renderActiveWindow() {
  const win = state.window;
  if (!win) {
    els.activeWindowCard.classList.add('hidden');
    els.badgeWindowOpen.classList.add('hidden');
    return;
  }

  els.activeWindowCard.classList.remove('hidden');
  els.badgeWindowOpen.classList.remove('hidden');
  els.windowTitle.textContent = win.title || 'Container';
  els.windowGrid.innerHTML = '';

  const containerCount = Math.min(win.inventoryStart || win.slotCount || 27, win.slots?.length || 0);
  for (let i = 0; i < containerCount; i++) {
    const item = win.slots[i] || null;
    els.windowGrid.appendChild(
      createSlotElement({
        slotIndex: i,
        item,
        selected: false,
        onClick: () => {
          haptic(12);
          const { button, mode } = getClickParams();
          socket.emit('clickWindowSlot', { slot: i, button, mode });
        }
      })
    );
  }
}

document.querySelectorAll('[data-click-mode]').forEach((btn) => {
  btn.addEventListener('click', () => {
    haptic(8);
    state.windowClickMode = btn.dataset.clickMode;
    document.querySelectorAll('[data-click-mode]').forEach((b) => {
      b.classList.toggle('is-selected', b === btn);
    });
  });
});

els.btnCloseWindow.addEventListener('click', () => {
  haptic(10);
  socket.emit('closeWindow');
});

/* ---------- Tab 4: AFK Suite Toggles ---------- */

function updateSliderVisual(val) {
  const hp = Number(val) || 6;
  els.lowHpValue.textContent = `${hp} HP (${(hp / 2).toFixed(1)} hearts)`;
  const pct = ((hp - 1) / 18) * 100;
  els.sliderLowHp.style.setProperty('--progress', `${pct}%`);
}

function renderAfkSettings() {
  const afk = state.config.afk || {};
  els.toggleAutoReconnect.checked = Boolean(afk.autoReconnect);
  els.toggleAntiAfk.checked = Boolean(afk.antiAfk);
  els.toggleAutoEat.checked = Boolean(afk.autoEat);
  els.toggleLowHp.checked = Boolean(afk.lowHpDisconnect);
  els.sliderLowHp.value = String(afk.lowHpThreshold ?? 6);
  updateSliderVisual(afk.lowHpThreshold ?? 6);
  els.toggleKeywordAlert.checked = Boolean(afk.keywordAlert);
  els.inputKeywords.value = Array.isArray(afk.keywords) ? afk.keywords.join(', ') : '';
}

function sendAfkPatch(patch) {
  haptic(10);
  socket.emit('updateAfk', patch);
}

els.toggleAutoReconnect.addEventListener('change', (e) => sendAfkPatch({ autoReconnect: e.target.checked }));
els.toggleAntiAfk.addEventListener('change', (e) => sendAfkPatch({ antiAfk: e.target.checked }));
els.toggleAutoEat.addEventListener('change', (e) => sendAfkPatch({ autoEat: e.target.checked }));
els.toggleLowHp.addEventListener('change', (e) => sendAfkPatch({ lowHpDisconnect: e.target.checked }));
els.toggleKeywordAlert.addEventListener('change', (e) => sendAfkPatch({ keywordAlert: e.target.checked }));

els.sliderLowHp.addEventListener('input', (e) => updateSliderVisual(e.target.value));
els.sliderLowHp.addEventListener('change', (e) => sendAfkPatch({ lowHpThreshold: Number(e.target.value) }));

els.btnSaveKeywords.addEventListener('click', () => {
  const keywords = els.inputKeywords.value
    .split(',')
    .map((k) => k.trim())
    .filter(Boolean);
  sendAfkPatch({ keywords });
  showToast(`Saved ${keywords.length} alert keyword(s)`, 'success', 2200);
});

/* ---------- Socket.IO Event Handlers ---------- */

socket.on('bootstrap', (data) => {
  if (data.config) state.config = data.config;
  if (data.status) state.status = data.status;
  state.stats = data.stats || null;
  state.inventory = data.inventory || null;
  state.window = data.window || null;
  state.mapPaused = Boolean(data.mapPaused);
  state.sessions = Array.isArray(data.sessions) ? data.sessions : [];
  state.activeSessionId = data.activeSessionId || null;

  renderStatus();
  renderStats();
  renderMacros();
  renderInventoryAndHotbar();
  renderActiveWindow();
  renderAfkSettings();
  syncMapPauseUI();
  renderMultiAccountUI();

  els.chatLog.innerHTML = '';
  if (Array.isArray(data.chatHistory) && data.chatHistory.length > 0) {
    for (const msg of data.chatHistory) {
      appendChatMessage(msg, false);
    }
    els.chatLog.scrollTop = els.chatLog.scrollHeight;
  }

  if (data.msaCode) {
    openMsaModal(data.msaCode);
  }
});

socket.on('configUpdate', (cfg) => {
  state.config = cfg;
  renderServerList();
  renderMacros();
  renderAfkSettings();
  renderMultiAccountUI();
});

socket.on('sessionsUpdate', ({ activeSessionId, sessions } = {}) => {
  state.activeSessionId = activeSessionId || null;
  state.sessions = Array.isArray(sessions) ? sessions : [];
  renderMultiAccountUI();
});

socket.on('chatReplay', (history) => {
  els.chatLog.innerHTML = '';
  if (Array.isArray(history)) {
    for (const msg of history) {
      appendChatMessage(msg, false);
    }
    els.chatLog.scrollTop = els.chatLog.scrollHeight;
  }
});

socket.on('accountLoggedIn', (acc) => {
  if (acc) {
    showToast(`Signed in as ${acc.username} (${acc.edition.toUpperCase()})`, 'success', 3500);
  }
  renderMultiAccountUI();
});

socket.on('status', (status) => {
  state.status = status;
  if (status.state === 'disconnected') {
    state.stats = null;
    state.mapData = null;
    state.window = null;
    renderStats();
    renderActiveWindow();
    renderMinimap();
  }
  renderStatus();
  updateSessionTimerUi();
});

function updateSessionTimerUi() {
  const el = document.getElementById('stat-time');
  if (!el) return;
  const ts = state.status?.state === 'online' ? state.status?.connectedAt : null;
  if (!ts) {
    el.textContent = '00:00';
    return;
  }
  const sec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  const hrs = Math.floor(sec / 3600);
  const mins = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  el.textContent = hrs > 0 ? `${hrs}h ${String(mins).padStart(2, '0')}m` : `${String(mins).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}
setInterval(updateSessionTimerUi, 1000);

socket.on('msaCode', (data) => {
  openMsaModal(data);
  haptic(25);
});

socket.on('msaClear', () => {
  if (state.refreshingMsa) return;
  closeMsaModal(true);
});

socket.on('chat', (msg) => {
  appendChatMessage(msg, true);
});

socket.on('stats', (stats) => {
  state.stats = stats;
  renderStats();
});

socket.on('mapUpdate', (mapData) => {
  state.mapData = mapData;
  if (state.activeTab === 'control') {
    renderMinimap();
  }
});

socket.on('mapPaused', (paused) => {
  state.mapPaused = Boolean(paused);
  syncMapPauseUI();
});

socket.on('inventoryUpdate', (inv) => {
  state.inventory = inv;
  renderInventoryAndHotbar();
});

socket.on('windowOpen', (win) => {
  state.window = win;
  renderActiveWindow();
  showToast(`Menu opened: ${win.title || 'Container'}`, 'info', 2500);
});

socket.on('windowClose', () => {
  state.window = null;
  renderActiveWindow();
});

socket.on('kicked', ({ reason }) => {
  showToast(`Kicked: ${reason || 'Connection closed'}`, 'warn', 5000);
});

socket.on('botError', ({ message }) => {
  showToast(message || 'Client error', 'error', 4500);
});

socket.on('alert', ({ type, message }) => {
  haptic(40);
  showToast(message, type === 'lowHp' ? 'error' : 'warn', 6000);
});

socket.on('disconnect', () => {
  els.headerStatusText.textContent = 'Phone socket reconnecting...';
});

/* ---------- Simultaneous Multi-Account Manager & Live Session Switcher ---------- */

state.sessions = [];
state.activeSessionId = null;
state.ownerEdition = false;
state.tab = { base: '', start: 0, length: 0, matches: [], index: -1, lastApplied: null };

function ensureTabCompleteUI() {
  if (!document.getElementById('vl-tab-styles')) {
    const st = document.createElement('style');
    st.id = 'vl-tab-styles';
    st.textContent = `
      .chat-tab-suggestions {
        display: flex; align-items: center; gap: 6px; overflow-x: auto;
        padding: 4px 2px 6px;
      }
      .chat-tab-suggestions.hidden { display: none; }
      .vl-tab-chip {
        flex: 0 0 auto; background: #1E2228; border: 1px solid #3A414F;
        color: #F3F3EE; border-radius: 5px; padding: 4px 9px;
        font-family: 'JetBrains Mono', monospace; font-size: 11.5px; cursor: pointer;
      }
      .vl-tab-chip.is-active {
        background: rgba(71,184,64,0.2); border-color: #47B840; color: #8DF087;
      }
    `;
    document.head.appendChild(st);
  }
}

function applyTabMatch(base, start, length, match, appendSpace = false) {
  const s = Math.max(0, Math.min(base.length, Number(start) || 0));
  const e = Math.max(s, Math.min(base.length, s + Math.max(0, Number(length) || 0)));
  const suffix = appendSpace && !String(match).endsWith(' ') ? ' ' : '';
  return base.slice(0, s) + match + suffix + base.slice(e);
}

function clearTabSuggestions() {
  state.tab = { base: '', start: 0, length: 0, matches: [], index: -1, lastApplied: null };
  const box = document.getElementById('chat-tab-suggestions');
  if (box) {
    box.classList.add('hidden');
    box.innerHTML = '';
  }
}

function renderTabSuggestions() {
  ensureTabCompleteUI();
  const box = document.getElementById('chat-tab-suggestions');
  if (!box) return;
  const { base, start, length, matches, index } = state.tab;
  if (!matches || !matches.length) {
    box.classList.add('hidden');
    box.innerHTML = '';
    return;
  }
  box.classList.remove('hidden');
  box.innerHTML = '';
  matches.forEach((m, idx) => {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = `vl-tab-chip pressable${idx === index ? ' is-active' : ''}`;
    btn.textContent = m;
    btn.addEventListener('click', () => {
      const val = applyTabMatch(base, start, length, m, true);
      els.chatInput.value = val;
      els.chatInput.focus();
      clearTabSuggestions();
    });
    box.appendChild(btn);
  });
}

function triggerChatTabComplete() {
  const currentVal = els.chatInput.value || '';
  if (state.tab.matches.length && state.tab.index >= 0 && currentVal === state.tab.lastApplied) {
    const nextIdx = (state.tab.index + 1) % state.tab.matches.length;
    state.tab.index = nextIdx;
    const nextVal = applyTabMatch(state.tab.base, state.tab.start, state.tab.length, state.tab.matches[nextIdx]);
    state.tab.lastApplied = nextVal;
    els.chatInput.value = nextVal;
    els.chatInput.focus();
    renderTabSuggestions();
    return;
  }
  const base = currentVal;
  socket.emit('tabComplete', { text: base }, (res) => {
    if (!res || !Array.isArray(res.matches) || !res.matches.length) {
      clearTabSuggestions();
      showToast('No command suggestions available', 'info', 1600);
      return;
    }
    const nextVal = applyTabMatch(base, res.start, res.length, res.matches[0]);
    state.tab = {
      base,
      start: res.start || 0,
      length: res.length || 0,
      matches: res.matches,
      index: 0,
      lastApplied: nextVal
    };
    els.chatInput.value = nextVal;
    els.chatInput.focus();
    renderTabSuggestions();
  });
}

function ensureOwnerWelcomeToggle() {
  const list = document.querySelector('.afk-list');
  if (!list) return;
  const existing = document.getElementById('vl-owner-welcome-row');
  if (!state.ownerEdition) {
    if (existing) existing.remove();
    return;
  }
  if (!existing) {
    const row = document.createElement('label');
    row.id = 'vl-owner-welcome-row';
    row.className = 'afk-row';
    row.setAttribute('for', 'toggle-auto-welcome');
    row.innerHTML = `
      <div class="afk-row-text">
        <strong>Auto-Welcome (/welcome)</strong>
        <span>Owner Edition · Send /welcome whenever chat says "welcome"</span>
      </div>
      <input id="toggle-auto-welcome" type="checkbox" role="switch" class="ios-switch">
    `;
    list.prepend(row);
    row.querySelector('#toggle-auto-welcome').addEventListener('change', (e) => {
      socket.emit('updateAfk', { autoWelcome: Boolean(e.target.checked) });
    });
  }
  const cb = document.getElementById('toggle-auto-welcome');
  if (cb) cb.checked = state.config.afk?.autoWelcome !== false;
}

const btnChatTab = document.getElementById('btn-chat-tab');
if (btnChatTab) {
  btnChatTab.addEventListener('click', (e) => {
    e.preventDefault();
    haptic(10);
    triggerChatTabComplete();
  });
}
els.chatInput.addEventListener('keydown', (e) => {
  if (e.key === 'Tab') {
    e.preventDefault();
    triggerChatTabComplete();
  }
});
els.chatInput.addEventListener('input', () => {
  if (state.tab.lastApplied !== null && els.chatInput.value !== state.tab.lastApplied) {
    clearTabSuggestions();
  }
});
els.chatForm.addEventListener('submit', () => {
  clearTabSuggestions();
});

function syncAutoEatVisibility() {
  const autoEatInput = document.getElementById('toggle-auto-eat');
  const autoEatRow = autoEatInput?.closest('.afk-row');
  if (!autoEatRow) return;
  autoEatRow.classList.toggle('hidden', !state.ownerEdition);
}

function syncLicenseUi(lic) {
  state.license = lic || state.license || { licensed: state.ownerEdition };
  const modal = document.getElementById('license-modal');
  const chip = document.getElementById('btn-license-chip');
  const chipLabel = document.getElementById('license-chip-label');
  if (chip && chipLabel) {
    if (state.ownerEdition) {
      chip.classList.remove('hidden');
      chipLabel.textContent = 'OWNER';
      chip.style.borderColor = '#47B840';
      chip.style.color = '#8DF087';
    } else if (state.license?.licensed) {
      chip.classList.remove('hidden');
      chipLabel.textContent = state.license.lifetime ? 'LIFETIME' : 'LICENSED';
      chip.style.borderColor = '#47B840';
      chip.style.color = '#8DF087';
    } else {
      chip.classList.remove('hidden');
      chipLabel.textContent = 'UNLOCK';
      chip.style.borderColor = '#E53935';
      chip.style.color = '#FF7A75';
    }
  }
  if (!modal) return;
  if (!state.ownerEdition && !state.license?.licensed) {
    if (!modal.open) modal.showModal();
  } else if (modal.open) {
    modal.close();
  }
}

(function wireLicenseModal() {
  const modal = document.getElementById('license-modal');
  const form = document.getElementById('license-modal-form');
  const input = document.getElementById('license-key-input');
  const errEl = document.getElementById('license-error-msg');
  const btn = document.getElementById('btn-license-activate');
  const chip = document.getElementById('btn-license-chip');
  if (chip && modal) {
    chip.addEventListener('click', () => {
      if (state.ownerEdition) return;
      if (errEl) errEl.textContent = '';
      if (input && state.license?.key) input.value = state.license.key;
      if (!modal.open) modal.showModal();
    });
  }
  if (form && input && btn) {
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const key = input.value.trim().toUpperCase();
      if (!key) return;
      btn.disabled = true;
      btn.textContent = 'Verifying…';
      if (errEl) errEl.textContent = '';
      try {
        const res = await fetch('/api/license/activate', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ key })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok || !data.ok) {
          if (errEl) errEl.textContent = data.error || 'Invalid license key.';
          return;
        }
        syncLicenseUi(data.license);
        showToast('VeltLauncher PC unlocked!', 'success');
      } catch (err) {
        if (errEl) errEl.textContent = err.message || 'Network error.';
      } finally {
        btn.disabled = false;
        btn.textContent = 'Verify & Unlock';
      }
    });
  }
})();

// Native Desktop Keyboard Movement (WASD / Space) when not typing inside a form field
(function wireDesktopKeyboard() {
  const keyMap = { KeyW: 'forward', KeyS: 'back', KeyA: 'left', KeyD: 'right', Space: 'jump' };
  const held = new Set();
  const isTyping = (el) => el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT' || el.isContentEditable);
  window.addEventListener('keydown', (e) => {
    if (isTyping(document.activeElement) || e.ctrlKey || e.metaKey || e.altKey) return;
    const ctrl = keyMap[e.code];
    if (!ctrl || held.has(ctrl)) return;
    held.add(ctrl);
    e.preventDefault();
    socket.emit('control', { control: ctrl, state: true });
  });
  window.addEventListener('keyup', (e) => {
    const ctrl = keyMap[e.code];
    if (!ctrl || !held.has(ctrl)) return;
    held.delete(ctrl);
    socket.emit('control', { control: ctrl, state: false });
  });
  window.addEventListener('blur', () => {
    for (const ctrl of held) socket.emit('control', { control: ctrl, state: false });
    held.clear();
  });
})();

socket.on('licenseUpdated', (lic) => {
  syncLicenseUi(lic);
});

socket.on('bootstrap', (data) => {
  if (data && typeof data.ownerEdition === 'boolean') {
    state.ownerEdition = data.ownerEdition;
    ensureOwnerWelcomeToggle();
    syncAutoEatVisibility();
  }
  if (data && data.license) {
    syncLicenseUi(data.license);
  }
});
socket.on('configUpdate', () => {
  ensureOwnerWelcomeToggle();
  syncAutoEatVisibility();
});

ensureTabCompleteUI();

function ensureMultiAccountStyles() {
  if (document.getElementById('vl-multi-styles')) return;
  const style = document.createElement('style');
  style.id = 'vl-multi-styles';
  style.textContent = `
    #vl-sessions-bar {
      display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
      padding: 8px 14px; background: #12141B; border-bottom: 1px solid #232735;
    }
    #vl-sessions-bar.hidden { display: none; }
    .vl-sess-pill {
      display: inline-flex; align-items: center; gap: 7px; padding: 5px 10px;
      border-radius: 999px; background: #1A1D28; border: 1px solid #2A2F40;
      color: #D7DCE8; font-size: 12px; font-weight: 600; cursor: pointer;
    }
    .vl-sess-pill.is-selected {
      background: rgba(229,160,13,0.16); border-color: #E5A00D; color: #FFE3A3;
    }
    .vl-sess-dot { width: 8px; height: 8px; border-radius: 50%; background: #64748B; }
    .vl-sess-dot.online { background: #34D399; box-shadow: 0 0 6px #34D399; }
    .vl-sess-dot.connecting, .vl-sess-dot.authenticating, .vl-sess-dot.reconnecting { background: #E5A00D; }
    .vl-sess-close {
      background: transparent; border: none; color: #94A3B8; cursor: pointer;
      font-size: 14px; line-height: 1; padding: 0 2px;
    }
    .vl-sess-close:hover { color: #F87171; }
    #vl-accounts-card {
      background: #14161F; border: 1px solid #262A38; border-radius: 14px;
      padding: 14px; margin-bottom: 14px;
    }
    .vl-acc-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 10px; }
    .vl-acc-title { font-size: 14px; font-weight: 700; color: #F5F7FA; }
    .vl-acc-sub { font-size: 11px; color: #8B93A7; }
    .vl-acc-form { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
    .vl-acc-input, .vl-acc-select {
      background: #0D0E14; border: 1px solid #2A2F40; border-radius: 9px;
      color: #F2F4F8; padding: 8px 10px; font-size: 12.5px;
    }
    .vl-acc-input { flex: 1 1 140px; min-width: 120px; }
    .vl-acc-btn {
      background: #E5A00D; color: #0D0E12; border: none; border-radius: 9px;
      padding: 8px 13px; font-size: 12.5px; font-weight: 700; cursor: pointer;
    }
    .vl-acc-btn:hover { filter: brightness(1.08); }
    .vl-acc-btn.secondary {
      background: #1E2230; color: #E2E8F0; border: 1px solid #31374B;
    }
    .vl-acc-btn.danger {
      background: rgba(239,68,68,0.14); color: #FCA5A5; border: 1px solid rgba(239,68,68,0.35);
    }
    .vl-acc-list { display: flex; flex-direction: column; gap: 8px; }
    .vl-acc-row {
      display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px;
      background: #0F1118; border: 1px solid #232735; border-radius: 10px; padding: 9px 11px;
    }
    .vl-acc-meta { display: flex; align-items: center; gap: 8px; min-width: 140px; }
    .vl-acc-badge {
      font-size: 10px; font-weight: 800; padding: 2px 6px; border-radius: 5px;
      text-transform: uppercase; background: rgba(59,130,246,0.18); color: #93C5FD;
    }
    .vl-acc-badge.bedrock { background: rgba(168,85,247,0.18); color: #D8B4FE; }
    .vl-acc-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
  `;
  document.head.appendChild(style);
}

function ensureMultiAccountContainers() {
  ensureMultiAccountStyles();

  // 1. Live Multi-Account Sessions Bar (mounted right under top header)
  if (!document.getElementById('vl-sessions-bar')) {
    const bar = document.createElement('div');
    bar.id = 'vl-sessions-bar';
    bar.className = 'hidden';
    const header = document.querySelector('header');
    if (header && header.parentNode) {
      header.parentNode.insertBefore(bar, header.nextSibling);
    } else {
      document.body.prepend(bar);
    }
  }

  // 2. Dedicated Microsoft Accounts Login Manager Card at top of Connect Tab
  if (!document.getElementById('vl-accounts-card')) {
    const connectTab = document.getElementById('tab-connect');
    if (connectTab) {
      const card = document.createElement('section');
      card.id = 'vl-accounts-card';
      card.innerHTML = `
        <div class="vl-acc-head">
          <div>
            <div class="vl-acc-title">Microsoft Accounts · Multi-Account Runner</div>
            <div class="vl-acc-sub">Sign in as many accounts as you want &amp; run them simultaneously</div>
          </div>
          <button type="button" id="vl-btn-launch-all" class="vl-acc-btn secondary" title="Launch all logged-in accounts onto selected server">Launch All</button>
        </div>
        <form id="vl-acc-login-form" class="vl-acc-form">
          <input id="vl-acc-label" class="vl-acc-input" type="text" placeholder="Account label (e.g. main, alt-1, alt-2)" required />
          <select id="vl-acc-edition" class="vl-acc-select">
            <option value="java">Java Edition</option>
            <option value="bedrock">Bedrock Edition</option>
          </select>
          <button type="submit" id="vl-btn-login-acc" class="vl-acc-btn">+ Login Account</button>
        </form>
        <div id="vl-acc-list" class="vl-acc-list"></div>
      `;
      connectTab.prepend(card);

      const form = card.querySelector('#vl-acc-login-form');
      form.addEventListener('submit', (e) => {
        e.preventDefault();
        const labelEl = card.querySelector('#vl-acc-label');
        const edEl = card.querySelector('#vl-acc-edition');
        const btn = card.querySelector('#vl-btn-login-acc');
        const label = labelEl.value.trim();
        const edition = edEl.value;
        if (!label) return;
        btn.disabled = true;
        btn.textContent = 'Waiting for Microsoft...';
        showToast(`Starting Microsoft sign-in for "${label}" (${edition.toUpperCase()})...`, 'info', 3000);
        socket.emit('loginAccount', { label, edition, forceFresh: false }, (res) => {
          btn.disabled = false;
          btn.textContent = '+ Login Account';
          if (res?.ok) {
            labelEl.value = '';
          } else if (res?.error) {
            showToast(res.error, 'error', 4500);
          }
        });
      });

      card.querySelector('#vl-btn-launch-all').addEventListener('click', () => {
        const accounts = Array.isArray(state.config.accounts) ? state.config.accounts : [];
        const servers = Array.isArray(state.config.servers) ? state.config.servers : [];
        if (!accounts.length) {
          showToast('Log in at least one account first.', 'warn', 3000);
          return;
        }
        let launched = 0;
        for (const acc of accounts) {
          const srv = servers.find((s) => s.edition === acc.edition);
          if (srv) {
            socket.emit('connectServer', { serverId: srv.id, accountLabel: acc.label });
            launched++;
          }
        }
        if (launched > 0) {
          showToast(`Launching ${launched} account(s) simultaneously!`, 'success', 3000);
        } else {
          showToast('Add a matching Java/Bedrock server first.', 'warn', 3000);
        }
      });
    }
  }
}

function renderMultiAccountUI() {
  ensureMultiAccountContainers();

  // Render Live Simultaneous Sessions Bar
  const bar = document.getElementById('vl-sessions-bar');
  if (bar) {
    const list = state.sessions || [];
    if (list.length === 0) {
      bar.classList.add('hidden');
      bar.innerHTML = '';
    } else {
      bar.classList.remove('hidden');
      bar.innerHTML = '';
      for (const s of list) {
        const pill = document.createElement('div');
        pill.className = `vl-sess-pill${s.selected ? ' is-selected' : ''}`;
        pill.innerHTML = `
          <span class="vl-sess-dot ${s.state || ''}"></span>
          <span>${s.username || s.accountLabel} · ${s.serverName}</span>
          <button type="button" class="vl-sess-close" title="Disconnect this account">&times;</button>
        `;
        pill.addEventListener('click', (ev) => {
          if (ev.target.closest('.vl-sess-close')) return;
          socket.emit('selectSession', s.id);
        });
        pill.querySelector('.vl-sess-close').addEventListener('click', (ev) => {
          ev.stopPropagation();
          socket.emit('disconnectSession', s.id);
        });
        bar.appendChild(pill);
      }
      if (list.length > 1) {
        const stopAll = document.createElement('button');
        stopAll.type = 'button';
        stopAll.className = 'vl-acc-btn danger';
        stopAll.style.marginLeft = 'auto';
        stopAll.style.padding = '4px 10px';
        stopAll.textContent = `Disconnect All (${list.length})`;
        stopAll.addEventListener('click', () => socket.emit('disconnectAllSessions'));
        bar.appendChild(stopAll);
      }
    }
  }

  // Render Logged-In Microsoft Accounts List
  const accList = document.getElementById('vl-acc-list');
  if (accList) {
    const accounts = Array.isArray(state.config.accounts) ? state.config.accounts : [];
    const servers = Array.isArray(state.config.servers) ? state.config.servers : [];
    if (accounts.length === 0) {
      accList.innerHTML = '<div class="vl-acc-sub">No accounts signed in yet. Enter a label above and click <strong>+ Login Account</strong>.</div>';
      return;
    }
    accList.innerHTML = '';
    for (const acc of accounts) {
      const matchingServers = servers.filter((s) => s.edition === acc.edition);
      const row = document.createElement('div');
      row.className = 'vl-acc-row';

      const meta = document.createElement('div');
      meta.className = 'vl-acc-meta';
      meta.innerHTML = `
        <span class="vl-acc-badge ${acc.edition}">${acc.edition}</span>
        <div>
          <div style="font-size:13px;font-weight:700;color:#F5F7FA;">${acc.username || acc.label}</div>
          <div style="font-size:11px;color:#8B93A7;">Label: ${acc.label}</div>
        </div>
      `;

      const actions = document.createElement('div');
      actions.className = 'vl-acc-actions';

      const srvSel = document.createElement('select');
      srvSel.className = 'vl-acc-select';
      if (matchingServers.length === 0) {
        const opt = document.createElement('option');
        opt.value = '';
        opt.textContent = `No ${acc.edition} server saved`;
        srvSel.appendChild(opt);
      } else {
        for (const s of matchingServers) {
          const opt = document.createElement('option');
          opt.value = s.id;
          opt.textContent = `${s.name} (${s.host})`;
          srvSel.appendChild(opt);
        }
      }

      const launchBtn = document.createElement('button');
      launchBtn.type = 'button';
      launchBtn.className = 'vl-acc-btn';
      launchBtn.textContent = 'Connect';
      launchBtn.disabled = matchingServers.length === 0;
      launchBtn.addEventListener('click', () => {
        if (!srvSel.value) return;
        socket.emit('connectServer', { serverId: srvSel.value, accountLabel: acc.label }, (res) => {
          if (res?.ok) {
            showToast(`Launching ${acc.username || acc.label}...`, 'info', 2200);
          } else if (res?.error) {
            showToast(res.error, 'error', 4000);
          }
        });
      });

      const logoutBtn = document.createElement('button');
      logoutBtn.type = 'button';
      logoutBtn.className = 'vl-acc-btn danger';
      logoutBtn.textContent = 'Sign Out';
      logoutBtn.addEventListener('click', () => {
        socket.emit('logoutAccount', { id: acc.id, label: acc.label, edition: acc.edition }, () => {
          showToast(`Signed out ${acc.label}`, 'info', 2200);
        });
      });

      actions.append(srvSel, launchBtn, logoutBtn);
      row.append(meta, actions);
      accList.appendChild(row);
    }
  }
}

/* ---------- Portfolio Two-State Color Scheme Toggle ---------- */

const schemeMeta = document.querySelector('meta[name="color-scheme"]');
const themeBtn = document.getElementById('btn-theme-toggle');
const darkMql = window.matchMedia('(prefers-color-scheme: dark)');

function getRenderedScheme() {
  const c = schemeMeta?.content;
  if (c === 'light' || c === 'dark') return c;
  return darkMql.matches ? 'dark' : 'light';
}

function applyStoredScheme(val) {
  if (!schemeMeta) return;
  schemeMeta.content = val === 'light' || val === 'dark' ? val : 'light dark';
  const themeColorMeta = document.querySelector('meta[name="theme-color"]');
  if (themeColorMeta) {
    themeColorMeta.content = getRenderedScheme() === 'dark' ? '#0e0e0d' : '#f3efe7';
  }
}

if (themeBtn) {
  themeBtn.addEventListener('click', () => {
    const target = getRenderedScheme() === 'dark' ? 'light' : 'dark';
    const system = darkMql.matches ? 'dark' : 'light';
    try {
      if (target === system) {
        localStorage.removeItem('color-scheme');
        applyStoredScheme(null);
      } else {
        localStorage.setItem('color-scheme', target);
        applyStoredScheme(target);
      }
    } catch {
      applyStoredScheme(target);
    }
  });
}

window.addEventListener('storage', (e) => {
  if (e.key === 'color-scheme') applyStoredScheme(e.newValue);
});
darkMql.addEventListener('change', () => applyStoredScheme(schemeMeta?.content));

/* ---------- Initial Paint & Service Worker Registration ---------- */

renderMultiAccountUI();
renderInventoryAndHotbar();
renderStats();
resizeMinimapCanvas();
renderMinimap();

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  });
}
