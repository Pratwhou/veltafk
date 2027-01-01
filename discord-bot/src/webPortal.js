export function renderWebsiteHtml({ client, files, servers, keyCount, shieldEnabled }) {
  const upMin = Math.floor(process.uptime() / 60);
  const ping = Math.max(0, Math.round(client.ws?.ping || 0));

  const apkFile = files.find((f) => /\.apk$/i.test(f.name));
  const setupExe = files.find((f) => /setup.*\.exe$/i.test(f.name));
  const portableExe = files.find((f) => /\.exe$/i.test(f.name) && !/setup/i.test(f.name));
  const winFile = setupExe || portableExe;

  const srvTicker = (servers.length ? servers : [
    { name: 'DonutSMP', host: 'donutsmp.net', online: true, players: 12000, pingMs: 14 },
    { name: 'Hypixel', host: 'mc.hypixel.net', online: true, players: 18500, pingMs: 16 },
    { name: 'LifeSteal', host: 'play.lifesteal.net', online: true, players: 720, pingMs: 42 }
  ])
    .map((s) => `
      <div class="srv-card">
        <div class="srv-top">
          <strong>${s.name}</strong>
          <span class="dot-pill ${s.online ? 'on' : 'off'}">${s.online ? 'ONLINE' : 'OFFLINE'}</span>
        </div>
        <div class="srv-host">${s.host}</div>
        <div class="srv-bot">
          <span>${s.players ? `${s.players.toLocaleString()} online` : 'Monitored 24/7'}</span>
          <span class="mono acc">${s.pingMs != null ? `${s.pingMs}ms` : 'Live'}</span>
        </div>
      </div>`).join('');

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>VeltLauncher — 24/7 Java &amp; Bedrock Minecraft AFK Client</title>
<meta name="description" content="Download VeltLauncher for Android and Windows PC. 24/7 Java &amp; Bedrock AFK client with 6 live OLED themes, Vanilla 3D /shop GUI, Auto-Reconnect, and Discord Kick DMs.">
<style>
  *{box-sizing:border-box;margin:0;padding:0}
  :root{
    --bg:#06070B;--s1:#0E1017;--s2:#151822;--line:#1F2433;--line2:#2E354A;
    --ink:#F4F6FA;--ink2:#9CA4B8;--acc:#818CF8;--accInk:#07080B;--on:#22D3A0;--sky:#38BDF8;
  }
  body{
    background:var(--bg);color:var(--ink);
    font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Inter,Roboto,sans-serif;
    line-height:1.55;overflow-x:hidden;transition:background .3s,color .3s;
  }
  .aura{
    position:fixed;inset:0;pointer-events:none;z-index:0;
    background:
      radial-gradient(700px 420px at 18% 8%, color-mix(in srgb,var(--acc) 22%,transparent),transparent 70%),
      radial-gradient(580px 380px at 84% 18%, color-mix(in srgb,var(--on) 14%,transparent),transparent 70%);
  }
  .wrap{position:relative;z-index:2;max-width:1080px;margin:0 auto;padding:0 20px 80px}

  /* Navbar */
  nav{
    display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px;
    padding:20px 0;border-bottom:1px solid var(--line);
  }
  .brand{display:flex;align-items:center;gap:10px;font-weight:800;font-size:19px;text-decoration:none;color:var(--ink)}
  .crest{
    width:36px;height:36px;border-radius:10px;
    background:linear-gradient(135deg,var(--acc),var(--on));
    display:grid;place-items:center;color:#07080B;font-weight:900;font-size:14px;
  }
  .nav-right{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
  .theme-bar{display:flex;gap:5px;padding:4px;border-radius:999px;background:var(--s1);border:1px solid var(--line2)}
  .t-dot{width:16px;height:16px;border-radius:50%;border:2px solid transparent;cursor:pointer;transition:transform .15s}
  .t-dot:hover,.t-dot.active{transform:scale(1.18);border-color:#fff}
  .nav-btn{
    padding:8px 14px;border-radius:10px;background:var(--s2);border:1px solid var(--line2);
    color:var(--ink);text-decoration:none;font-size:13px;font-weight:700;
  }
  .nav-btn.primary{background:var(--acc);color:var(--accInk);border-color:var(--acc)}

  /* Hero */
  .hero{text-align:center;padding:64px 0 46px;display:flex;flex-direction:column;align-items:center;gap:18px}
  .badge{
    display:inline-flex;align-items:center;gap:8px;padding:6px 14px;border-radius:999px;
    background:color-mix(in srgb,var(--on) 14%,transparent);
    border:1px solid color-mix(in srgb,var(--on) 45%,transparent);
    color:var(--on);font-family:ui-monospace,monospace;font-size:12px;font-weight:700;
  }
  h1{font-size:clamp(34px,6vw,58px);font-weight:900;line-height:1.08;letter-spacing:-.03em;max-width:780px}
  .grad{background:linear-gradient(90deg,var(--acc),var(--on),var(--sky));-webkit-background-clip:text;color:transparent}
  .hero-sub{font-size:18px;color:var(--ink2);max-width:640px}

  /* Download Cards */
  .dl-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:18px;width:100%;max-width:820px;margin-top:16px}
  .dl-card{
    background:var(--s1);border:1px solid var(--line2);border-radius:20px;padding:24px;
    text-align:left;display:flex;flex-direction:column;gap:12px;
    box-shadow:0 18px 46px rgba(0,0,0,.35);transition:border-color .2s,transform .2s;
  }
  .dl-card:hover{border-color:var(--acc);transform:translateY(-2px)}
  .dl-head{display:flex;justify-content:space-between;align-items:center}
  .dl-plat{font-size:20px;font-weight:800;display:flex;align-items:center;gap:8px}
  .dl-tag{
    padding:4px 9px;border-radius:8px;background:color-mix(in srgb,var(--acc) 16%,transparent);
    color:var(--acc);font-family:ui-monospace,monospace;font-size:11px;font-weight:800;
  }
  .dl-meta{color:var(--ink2);font-size:13.5px}
  .dl-cta{
    display:flex;justify-content:center;align-items:center;gap:8px;
    padding:13px 18px;border-radius:12px;background:var(--acc);color:var(--accInk);
    text-decoration:none;font-weight:800;font-size:15px;margin-top:4px;
  }
  .dl-cta.alt{background:var(--on);color:#06120D}
  .dl-sublink{font-size:12px;color:var(--ink2);text-align:center}
  .dl-sublink a{color:var(--acc);text-decoration:none}

  /* Stats Strip */
  .stats{
    display:grid;grid-template-columns:repeat(auto-fit,minmax(170px,1fr));gap:12px;
    margin:36px 0 18px;
  }
  .stat{background:var(--s1);border:1px solid var(--line);border-radius:14px;padding:16px;text-align:center}
  .stat-v{font-size:24px;font-weight:900;font-family:ui-monospace,monospace;color:var(--ink)}
  .stat-l{font-size:12px;color:var(--ink2);margin-top:3px}

  /* Features */
  .sec-title{margin:54px 0 18px;font-size:26px;font-weight:800;letter-spacing:-.02em}
  .feat-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(290px,1fr));gap:14px}
  .feat{background:var(--s1);border:1px solid var(--line);border-radius:16px;padding:20px;display:flex;flex-direction:column;gap:8px}
  .feat h3{font-size:16px;font-weight:800;display:flex;align-items:center;gap:8px}
  .feat p{font-size:14px;color:var(--ink2)}

  /* Live MC Monitor */
  .srv-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(195px,1fr));gap:12px}
  .srv-card{background:var(--s1);border:1px solid var(--line);border-radius:14px;padding:14px}
  .srv-top,.srv-bot{display:flex;justify-content:space-between;align-items:center;font-size:13.5px}
  .srv-host{font-family:ui-monospace,monospace;font-size:11.5px;color:var(--ink2);margin:4px 0 8px}
  .dot-pill{padding:2px 7px;border-radius:6px;font-family:ui-monospace,monospace;font-size:10px;font-weight:800}
  .dot-pill.on{background:color-mix(in srgb,var(--on) 16%,transparent);color:var(--on)}
  .dot-pill.off{background:rgba(244,63,94,.16);color:#F43F5E}
  .mono{font-family:ui-monospace,monospace;font-weight:700}
  .acc{color:var(--acc)}

  /* CTA Footer */
  .cta-box{
    margin-top:54px;padding:32px 24px;border-radius:22px;text-align:center;
    background:linear-gradient(135deg,color-mix(in srgb,var(--acc) 18%,var(--s1)),var(--s1));
    border:1px solid var(--line2);display:flex;flex-direction:column;align-items:center;gap:12px;
  }
  footer{margin-top:46px;padding-top:20px;border-top:1px solid var(--line);display:flex;justify-content:space-between;flex-wrap:wrap;gap:10px;font-size:12.5px;color:var(--ink2)}
</style>
</head>
<body>
<div class="aura"></div>
<div class="wrap">
  <nav>
    <a class="brand" href="/"><div class="crest">VL</div>VeltLauncher</a>
    <div class="nav-right">
      <div class="theme-bar" title="Try all 6 VeltLauncher themes live!">
        <button class="t-dot active" style="background:#818CF8" onclick="setTheme('stealth',this)" aria-label="Stealth OLED"></button>
        <button class="t-dot" style="background:#F43F5E" onclick="setTheme('crimson',this)" aria-label="Crimson Noir"></button>
        <button class="t-dot" style="background:#38BDF8" onclick="setTheme('glacier',this)" aria-label="Glacier Pro"></button>
        <button class="t-dot" style="background:#F59E0B" onclick="setTheme('molten',this)" aria-label="Molten Forge"></button>
        <button class="t-dot" style="background:#A855F7" onclick="setTheme('prism',this)" aria-label="Obsidian Prism"></button>
        <button class="t-dot" style="background:#E2E8F0" onclick="setTheme('pearl',this)" aria-label="Frosted Pearl"></button>
      </div>
      <a class="nav-btn" href="#features">Features</a>
      <a class="nav-btn primary" href="https://discord.gg/bFpxf26f" target="_blank" rel="noopener">Join Discord</a>
    </div>
  </nav>

  <section class="hero">
    <div class="badge">● ALL SYSTEMS LIVE · ${ping}ms · v2.0.5 READY</div>
    <h1>24/7 Minecraft AFK.<br><span class="grad">Java &amp; Bedrock. Zero Lag.</span></h1>
    <p class="hero-sub">Run unlimited Java &amp; Bedrock accounts 24/7 with 6 live OLED themes, authentic Vanilla 3D <code>/shop</code> GUIs, pro chat automation, and instant Discord Kick DMs.</p>

    <div class="dl-grid" id="downloads">
      <div class="dl-card">
        <div class="dl-head">
          <div class="dl-plat">💻 Windows PC</div>
          <span class="dl-tag">INSTALLER .EXE</span>
        </div>
        <div class="dl-meta">Official Windows Setup Wizard — installs cleanly to your PC with Desktop &amp; Start Menu shortcuts (no admin required).</div>
        <a class="dl-cta" href="${winFile ? winFile.url : 'https://discord.gg/bFpxf26f'}">
          ⬇️ Download Windows Installer ${winFile ? `(${winFile.sizeLabel})` : ''}
        </a>
        ${portableExe && setupExe ? `<div class="dl-sublink">Prefer portable? <a href="${portableExe.url}">Download portable .exe (${portableExe.sizeLabel})</a></div>` : '<div class="dl-sublink">Windows 10 / 11 (64-bit)</div>'}
      </div>

      <div class="dl-card">
        <div class="dl-head">
          <div class="dl-plat">📱 Android</div>
          <span class="dl-tag">APK · 1-TAP OTA</span>
        </div>
        <div class="dl-meta">Native Jetpack Compose app with 6 live themes, floating glass dock, 20 TPS D-Pad, and built-in 1-tap auto-updater.</div>
        <a class="dl-cta alt" href="${apkFile ? apkFile.url : 'https://discord.gg/bFpxf26f'}">
          ⬇️ Download Android APK ${apkFile ? `(${apkFile.sizeLabel})` : ''}
        </a>
        <div class="dl-sublink">Android 8.0+ · Includes 1-tap future updates</div>
      </div>
    </div>
  </section>

  <div class="stats">
    <div class="stat"><div class="stat-v">2 Devices</div><div class="stat-l">Simultaneous per Key</div></div>
    <div class="stat"><div class="stat-v">Unlimited</div><div class="stat-l">Java &amp; Bedrock Accounts</div></div>
    <div class="stat"><div class="stat-v">${Math.floor(upMin/60)}h ${upMin%60}m</div><div class="stat-l">Live Server Uptime</div></div>
    <div class="stat"><div class="stat-v" style="color:var(--on)">${shieldEnabled ? 'ACTIVE' : 'READY'}</div><div class="stat-l">24/7 Discord Shield</div></div>
  </div>

  <h2 class="sec-title" id="features">Built for Serious AFK Players</h2>
  <div class="feat-grid">
    <div class="feat"><h3>🎨 6 Flagship Live Themes</h3><p>Switch instantly between Stealth OLED, Crimson Noir, Glacier Pro, Molten Forge, Obsidian Prism, and Frosted Pearl.</p></div>
    <div class="feat"><h3>🔐 Separate Java &amp; Bedrock Auth</h3><p>Isolated token storage means your same Microsoft email works cleanly on both Java and Bedrock without clashing.</p></div>
    <div class="feat"><h3>🛒 Authentic Vanilla 3D /shop GUI</h3><p>Real 16×16 Minecraft textures with recessed container slots, lore tooltips, and instant left/right/shift clicking.</p></div>
    <div class="feat"><h3>💬 Pro Chat &amp; Auto-Responder</h3><p>Up/Down command history arrows, live chat search, toggleable timestamps, 1-tap TPA buttons, and custom auto-replies.</p></div>
    <div class="feat"><h3>⏱️ Ring AFK Timer &amp; Looper</h3><p>Circular progress ring with 1h–12h Auto-Leave presets, Auto-Join commands, infinite Auto-Reconnect, and command loops.</p></div>
    <div class="feat"><h3>🔔 Verified Discord Kick DMs</h3><p>Verify your Discord once and toggle instant DM alerts whenever your account gets kicked or disconnected.</p></div>
  </div>

  <h2 class="sec-title">24/7 Live Minecraft Server Monitor</h2>
  <div class="srv-grid">${srvTicker}</div>

  <div class="cta-box">
    <h2 style="font-size:26px;font-weight:900">Need an Access Key or Support?</h2>
    <p style="color:var(--ink2);max-width:540px">Join our Discord server for instant keys, 24/7 support, giveaways, and the official video tutorial. One key unlocks both Android &amp; Windows PC.</p>
    <a class="nav-btn primary" style="padding:12px 24px;font-size:15px" href="https://discord.gg/bFpxf26f" target="_blank" rel="noopener">🚀 Join VeltLauncher Discord</a>
  </div>

  <footer>
    <span>© 2027 VeltLauncher · Hosted 24/7 on HeavyCore NVMe</span>
    <span>Keys Backed Up: ${keyCount} · Gateway: ${ping}ms</span>
  </footer>
</div>

<script>
const P = {
  stealth:{bg:'#06070B',s1:'#0E1017',s2:'#151822',line:'#1F2433',line2:'#2E354A',ink:'#F4F6FA',ink2:'#9CA4B8',acc:'#818CF8',accInk:'#07080B',on:'#22D3A0'},
  crimson:{bg:'#080507',s1:'#120B0F',s2:'#1D1219',line:'#261720',line2:'#3C2333',ink:'#FFF5F7',ink2:'#BDA0AA',acc:'#F43F5E',accInk:'#FFFFFF',on:'#34D399'},
  glacier:{bg:'#05090E',s1:'#0B131E',s2:'#121E2F',line:'#172538',line2:'#263C59',ink:'#F0F8FF',ink2:'#93AECB',acc:'#38BDF8',accInk:'#05090E',on:'#2DD4BF'},
  molten: {bg:'#090705',s1:'#14100C',s2:'#1F1812',line:'#281F17',line2:'#413224',ink:'#FFF8F0',ink2:'#C2AD97',acc:'#F59E0B',accInk:'#090705',on:'#4ADE80'},
  prism:  {bg:'#090B14',s1:'#111526',s2:'#181E34',line:'#222A45',line2:'#354169',ink:'#F3F6FF',ink2:'#9BA8CC',acc:'#A855F7',accInk:'#FFFFFF',on:'#22D3EE'},
  pearl:  {bg:'#F3F5FB',s1:'#FFFFFF',s2:'#EBF0FA',line:'#D6DFEE',line2:'#B8C5DF',ink:'#0F172A',ink2:'#475569',acc:'#4F46E5',accInk:'#FFFFFF',on:'#059669'}
};
function setTheme(id, btn){
  const t = P[id] || P.stealth;
  const r = document.documentElement.style;
  Object.entries(t).forEach(([k,v]) => r.setProperty('--'+k, v));
  document.querySelectorAll('.t-dot').forEach(b => b.classList.remove('active'));
  if (btn) btn.classList.add('active');
}
</script>
</body>
</html>`;
}
