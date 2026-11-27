'use strict';
// Two connections:
//   platform  ws://<host>:8090/ws  — simulated truth, fault injection
//   firmware  ws://<host>:80/      — the main board's own WebSocket; this page
//                                   is a control client exactly like the APP.
const $ = (id) => document.getElementById(id);
const S = {
  hello: null, world: null, sim: null,
  tel: {}, telRaw: '', telCount: 0, telBytes: 0, telRateT: performance.now(), telRate: 0,
  trail: [], gpsFixes: [], lidarFrames: [], lidarTruth: null, hist: [], lastSendAt: 0,
  demoCmd: null, wheelPhase: [0, 0, 0, 0], sweep: 0, lastDraw: performance.now(), cursor: null,
  platformOk: false, fwOk: false, authRequired: false, nonce: '',
  session: (Math.random() * 4e9) >>> 0, seq: 0,
  vx: 0, vy: 0, estop: false, release: false, buzzerUntil: 0,
  keys: new Set(), joy: { x: 0, y: 0, active: false },
  view: { s: 30, cx: 12, cy: 8, fitted: false }, drag: null,
  logCount: 0,
};
const RESET = ['未知', '上电', '外部复位', '软件复位', '异常', '中断看门狗', '任务看门狗', '看门狗', '深睡唤醒', '欠压', 'SDIO'];
const LED = {
  BOOT_SELF_TEST: '开机自检', MAIN_OTA: '主板升级中', LOW_MEMORY: '内存不足', COMMAND_TIMEOUT: '指令超时停车',
  PROTOCOL_MISMATCH: '板间协议不匹配', NODE_OFFLINE: '副板离线', DHT_WARNING: 'DHT11 告警', WAITING_APP: '等待 APP',
  GPS_SEARCHING: 'GPS 搜星中', READY: '系统就绪',
};
const fmt = (v, d = 2, u = '') => (v === undefined || v === null || Number.isNaN(v)) ? '--' : `${Number(v).toFixed(d)}${u}`;
const signed = (v, d = 1, u = '') => (v === undefined || v === null) ? '--' : `${v >= 0 ? '+' : ''}${Number(v).toFixed(d)}${u}`;
function setText(id, text, cls) {
  const el = $(id);
  if (!el) return;
  el.textContent = text;
  if (cls !== undefined) el.className = (el.className.split(' ').filter((c) => !['ok', 'warn', 'bad', 'info'].includes(c)).join(' ') + ' ' + cls).trim();
}
function badge(id, text, cls) { const el = $(id); el.textContent = text; el.className = 'badge ' + (cls || ''); }

// ------------------------------------------------------------ platform link
let platformWs = null;
function connectPlatform() {
  platformWs = new WebSocket(`ws://${location.host}/ws`);
  platformWs.onopen = () => { S.platformOk = true; };
  platformWs.onclose = () => { S.platformOk = false; setTimeout(connectPlatform, 1000); };
  platformWs.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.type === 'hello') { S.hello = m; connectFirmware(); }
    else if (m.type === 'world') { S.world = m; if (!S.view.fitted) fitView(); }
    else if (m.type === 'state') onState(m);
  };
}
function cmd(obj) {
  if (!platformWs || platformWs.readyState !== 1) return;
  platformWs.send(JSON.stringify(obj));
  // Teleporting is not physical: forget where the APP logic thought the car was.
  if (obj.cmd === 'teleport' && typeof NAV !== 'undefined') { NAV.lat = 0; NAV.lon = 0; NAV.posAt = 0; S.trail = []; S.gpsFixes = []; }
}

function onState(m) {
  S.sim = m;
  const c = m.car;
  const last = S.trail[S.trail.length - 1];
  if (!last || Math.hypot(last[0] - c.x, last[1] - c.y) > 0.03) {
    S.trail.push([c.x, c.y]);
    if (S.trail.length > 1500) S.trail.shift();
  }
  if (m.lidarTruth) S.lidarTruth = { d: m.lidarTruth, x: c.x, y: c.y, h: c.h };
  for (const l of m.logs) appendLog(l);
  for (const e of m.events) appendEvent(e);
}

// ------------------------------------------------------------ firmware link (as an APP)
let fw = null;
let fwRetry = null;
function connectFirmware() {
  if (fw && fw.readyState <= 1) return;
  clearTimeout(fwRetry);
  const port = S.hello ? S.hello.mainWsPort : 80;
  // 'localhost' may resolve to ::1 first; the boards listen on IPv4 only, and
  // Windows takes seconds to give up on a refused loopback connection.
  const host = location.hostname === 'localhost' ? '127.0.0.1' : location.hostname;
  fw = new WebSocket(`ws://${host}:${port}/`);
  fw.onopen = () => { S.fwOk = true; S.release = S.estop ? false : S.release; };
  fw.onclose = () => { S.fwOk = false; fwRetry = setTimeout(connectFirmware, 1000); };
  fw.onerror = () => {};
  fw.onmessage = (e) => {
    let m;
    try { m = JSON.parse(e.data); } catch { return; }
    if (m.type === 'smartcar_telemetry') {
      for (const k of Object.keys(m)) if (k !== 'type') S.tel[k] = m[k];
      // imu.cal rides only on the 10 Hz frames; the 30 Hz imu object omits it.
      if (m.imu && m.imu.cal) S.imuCal = m.imu.cal;
      S.telRaw = e.data; S.telCount++; S.telBytes += e.data.length;
      if (m.lidar && m.lidar.points && S.sim) {
        // Points are placed with the true pose at reception, kept 4 frames for afterglow.
        const c = S.sim.car;
        const world = m.lidar.points.map((p) => {
          const b = (c.h + p[0]) * Math.PI / 180, d = p[1] / 1000;
          return [c.x + d * Math.sin(b), c.y + d * Math.cos(b), d, p[2]];
        });
        S.lidarFrames.push({ pts: world, t: performance.now() });
        if (S.lidarFrames.length > 4) S.lidarFrames.shift();
      }
      if (typeof navOnTelemetry === 'function') navOnTelemetry(m);
      if (m.gps && m.gps.valid && S.world) {
        const lat0 = S.world.originLat, lon0 = S.world.originLon;
        const y = (m.gps.latitude - lat0) * 111320;
        const x = (m.gps.longitude - lon0) * 111320 * Math.cos(lat0 * Math.PI / 180);
        const lastFix = S.gpsFixes[S.gpsFixes.length - 1];
        if (!lastFix || lastFix[0] !== x || lastFix[1] !== y) { S.gpsFixes.push([x, y]); if (S.gpsFixes.length > 120) S.gpsFixes.shift(); }
      }
      if (S.release && m.vehicle && m.vehicle.emergency_stop_latched === false) S.release = false;
    } else if (m.type === 'control_auth') {
      S.authRequired = !!(m.control_auth && m.control_auth.required);
      S.nonce = (m.control_auth && m.control_auth.nonce) || '';
    } else if (m.type === 'imu_cal_ack') {
      appendEvent([S.sim ? S.sim.t : 0, 0, 'imu_cal_ack', m.accepted ? '已接受' : ('拒绝：' + (m.error || ''))]);
    }
  };
}

function sendControl(force) {
  if (!fw || fw.readyState !== 1) return;
  if (!$('takeControl').checked && !force) return;
  if ($('pauseHeartbeat').checked && !force) return;
  S.seq++;
  const buzzer = performance.now() < S.buzzerUntil ? 1 : 0;
  const frame = { vx: S.vx, vy: S.vy, buzzer, mode: 0, emergency_stop: S.estop, session_id: S.session, command_seq: S.seq };
  if (S.release) frame.estop_release = true;
  fw.send(JSON.stringify(frame));
  S.lastSendAt = performance.now();
}
function sendAction(name) {
  if (!fw || fw.readyState !== 1) return;
  S.seq++;
  fw.send(JSON.stringify({ action: name, session_id: S.session, command_seq: S.seq }));
}

function updateCommand() {
  const limit = Number($('speedLimit').value);
  let x = S.joy.x, y = S.joy.y;
  if (S.keys.size) {
    y = (S.keys.has('w') ? 1 : 0) - (S.keys.has('s') ? 1 : 0);
    x = (S.keys.has('d') ? 1 : 0) - (S.keys.has('a') ? 1 : 0);
  }
  const manual = S.keys.size > 0 || S.joy.active;
  if (manual && typeof NAV !== 'undefined' && NAV.active) navStop('手动接管，导航已停止');
  S.vx = Math.round(-y * limit);   // APP convention: negative vx drives forward
  S.vy = Math.round(x * limit);
  if (S.demoCmd && !manual) { S.vx = S.demoCmd.vx; S.vy = S.demoCmd.vy; }
  else if (typeof NAV !== 'undefined' && NAV.active && !manual) { S.vx = NAV.cmd.vx; S.vy = NAV.cmd.vy; }
  if (S.estop) { S.vx = 0; S.vy = 0; }
  setText('cmdVx', String(S.vx));
  setText('cmdVy', String(S.vy));
  setText('cmdSeq', String(S.seq));
}
setInterval(() => { updateCommand(); sendControl(false); }, 100);

// ------------------------------------------------------------ joystick + keyboard
(function joystick() {
  const pad = $('joystick'), knob = $('knob');
  const move = (e) => {
    const r = pad.getBoundingClientRect();
    let x = (e.clientX - r.left - r.width / 2) / (r.width / 2 - 27);
    let y = -(e.clientY - r.top - r.height / 2) / (r.height / 2 - 27);
    const m = Math.hypot(x, y);
    if (m > 1) { x /= m; y /= m; }
    S.joy = { x, y, active: true };
    knob.style.left = `${48 + x * 48}px`;
    knob.style.top = `${48 - y * 48}px`;
  };
  const end = () => { S.joy = { x: 0, y: 0, active: false }; knob.style.left = '48px'; knob.style.top = '48px'; };
  pad.addEventListener('pointerdown', (e) => { pad.setPointerCapture(e.pointerId); move(e); });
  pad.addEventListener('pointermove', (e) => { if (S.joy.active) move(e); });
  pad.addEventListener('pointerup', end);
  pad.addEventListener('pointercancel', end);
})();
window.addEventListener('keydown', (e) => {
  if (e.target.tagName === 'INPUT' && e.target.type !== 'checkbox' && e.target.type !== 'range') return;
  const k = e.key.toLowerCase();
  if ('wasd'.includes(k) && k.length === 1) S.keys.add(k);
  if (k === ' ') { estop(); e.preventDefault(); }
  if (k === 'r') release();
  if (k === 'h') horn();
});
window.addEventListener('keyup', (e) => S.keys.delete(e.key.toLowerCase()));
window.addEventListener('blur', () => S.keys.clear());

function estop() { S.estop = true; S.release = false; sendControl(true); }
function release() { S.estop = false; S.release = true; sendControl(true); }
function horn() { S.buzzerUntil = performance.now() + 300; sendControl(true); }
$('btnEstop').onclick = estop;
$('btnRelease').onclick = release;
$('btnHorn').onclick = horn;
$('btnImuCal').onclick = () => sendAction('imu_calibrate');
$('speedLimit').oninput = () => setText('speedLimitText', `${$('speedLimit').value}%`);

// ------------------------------------------------------------ tabs, faults, controls
for (const b of document.querySelectorAll('#tabs button')) {
  b.onclick = () => {
    for (const x of document.querySelectorAll('#tabs button')) x.classList.toggle('active', x === b);
    for (const body of document.querySelectorAll('.tab-body')) body.classList.toggle('hidden', body.dataset.body !== b.dataset.tab);
  };
}
for (const input of document.querySelectorAll('[data-fault]')) {
  input.onchange = () => cmd({ cmd: 'fault', name: input.dataset.fault, value: input.checked });
}
$('linkNoise').onchange = () => cmd({ cmd: 'fault', name: 'boardLinkNoise', value: $('linkNoise').checked ? 0.0008 : 0 });
for (const b of document.querySelectorAll('[data-act]')) {
  b.onclick = () => {
    const board = Number(b.dataset.board);
    if (b.dataset.act === 'power') cmd({ cmd: 'power', board, on: !(S.sim && S.sim.boards[board].powered) });
    else cmd({ cmd: b.dataset.act, board });
  };
}
const slider = (id, textId, fmtText, send) => {
  $(id).oninput = () => setText(textId, fmtText($(id).value));
  $(id).onchange = () => send(Number($(id).value));
};
slider('soc', 'socText', (v) => `${v}%`, (v) => cmd({ cmd: 'battery', soc: v / 100 }));
slider('envT', 'envTText', (v) => `${v} °C`, (v) => cmd({ cmd: 'env', t: v }));
slider('envH', 'envHText', (v) => `${v} %`, (v) => cmd({ cmd: 'env', h: v }));
$('gpsBaud').onchange = () => cmd({ cmd: 'gpsBaud', value: Number($('gpsBaud').value) });
$('rate').onchange = () => cmd({ cmd: 'rate', value: Number($('rate').value) });
$('clearLog').onclick = () => { $('log').textContent = ''; S.logCount = 0; };
for (const f of document.querySelectorAll('.logf')) f.onchange = applyLogFilter;

// ------------------------------------------------------------ logs and events
function appendLog(l) {
  const [t, board, text] = l;
  const div = document.createElement('div');
  div.className = `b${board}`;
  div.dataset.board = board;
  const tag = board === 0 ? '主板' : board === 1 ? '副板' : '平台';
  div.innerHTML = `<span class="t">${t.toFixed(3).padStart(9)}</span> <b>[${tag}]</b> `;
  div.appendChild(document.createTextNode(text));
  const log = $('log');
  const stick = log.scrollTop + log.clientHeight >= log.scrollHeight - 30;
  if (!isLogVisible(board)) div.classList.add('hidden');
  log.appendChild(div);
  if (++S.logCount > 1200) { log.removeChild(log.firstChild); S.logCount--; }
  if (stick) log.scrollTop = log.scrollHeight;
}
function isLogVisible(board) {
  for (const f of document.querySelectorAll('.logf')) if (Number(f.value) === board) return f.checked;
  return true;
}
function applyLogFilter() {
  for (const d of $('log').children) d.classList.toggle('hidden', !isLogVisible(Number(d.dataset.board)));
}
const EVENT_NAMES = {
  boot: '固件启动', power_off: '断电', wifi_ap: '热点开启', wifi_off: '热点关闭', fault: '故障注入',
  ota_begin: 'OTA 开始写入', ota_written: 'OTA 写入完成', ota_abort: 'OTA 中止', ota_failed: 'OTA 失败',
  collision: '碰撞', imu_cal_ack: 'IMU 校准应答',
};
function appendEvent(e) {
  const [t, board, name, detail] = e;
  const div = document.createElement('div');
  const tag = board === 0 ? '主板' : board === 1 ? '副板' : '平台';
  div.textContent = `${t.toFixed(2).padStart(8)}  ${tag}  ${EVENT_NAMES[name] || name}  ${detail || ''}`;
  const box = $('events');
  box.prepend(div);
  const kind = { boot: 'ok', power_off: 'bad', wifi_off: 'warn', fault: 'warn', ota_written: 'ok', ota_abort: 'bad',
    ota_failed: 'bad', collision: 'warn', imu_cal_ack: '' }[name];
  if (kind !== undefined) toast(`${tag} · ${EVENT_NAMES[name] || name}`, kind, detail);
  while (box.children.length > 120) box.removeChild(box.lastChild);
}

// ------------------------------------------------------------ panels (10 Hz)
function updatePanels() {
  const sim = S.sim, t = S.tel;
  setText('chipPlatform', S.platformOk ? '已连接' : '连接中', S.platformOk ? 'ok' : 'warn');
  const ctrl = !S.fwOk ? '未连接' : !$('takeControl').checked ? '只看遥测' : $('pauseHeartbeat').checked ? '心跳暂停' : '控制中';
  setText('chipControl', ctrl, !S.fwOk ? 'bad' : ctrl === '控制中' ? 'ok' : 'info');
  if (!sim) return;
  setText('chipTime', `${sim.t.toFixed(1)} s`);
  const boardText = (b) => !b.powered ? ['断电', 'bad'] : !b.running ? ['启动中', 'warn'] : ['运行中', 'ok'];
  const [mt, mc] = boardText(sim.boards[0]); setText('chipMain', `${t.fw ? 'v' + t.fw + ' ' : ''}${mt}`, mc);
  const [nt, nc] = boardText(sim.boards[1]);
  const fix = sim.nodeVariant === 'yawfix';
  setText('chipNode', `${t.link && t.link.node_fw ? 'v' + t.link.node_fw + ' ' : ''}${fix ? '修正预览 · ' : ''}${nt}`, fix && nc === 'ok' ? 'warn' : nc);
  for (const b of document.querySelectorAll('[data-variant]')) {
    b.classList.toggle('active', b.dataset.variant === sim.nodeVariant);
    b.classList.toggle('fix', b.dataset.variant === 'yawfix');
  }
  setText('variantNote', fix
    ? '预览版只在仿真里把副板 z 轴角速度取负（node_sensors.cpp 一行），仓库里的固件没有改动。'
    : '原版固件：原地转向时 MPU6050 航向往反方向积分，低速转弯较多的航线可能原地打转（见「一键演示 → 航向积分方向」）。');
  const real = sim.clients.filter((c) => !c.virtual && c.board === 0);
  setText('chipClients', `${new Set(real.map((c) => c.remote)).size}`);
  $('pwr0').textContent = sim.boards[0].powered ? '主板断电' : '主板上电';
  $('pwr1').textContent = sim.boards[1].powered ? '副板断电' : '副板上电';

  // truth card
  const c = sim.car;
  setText('tSpeed', `${fmt(c.v, 2)} m/s`);
  setText('tYaw', `${signed(c.w, 1)} °/s`);
  setText('tHeading', `${fmt(c.h, 1)}°`);
  setText('tOdo', `${fmt(c.odo, 1)} m`);
  setText('tAtt', `${signed(c.roll, 1)}° / ${signed(c.pitch, 1)}°`);
  setText('tPos', `${fmt(c.x, 1)}, ${fmt(c.y, 1)} m`);
  setText('tBat', `${fmt(sim.bat.v, 2)} V · ${(sim.bat.soc * 100).toFixed(0)}%`);
  setText('tCur', `${fmt(sim.bat.i, 2)} A`);

  // wheels from pin truth
  c.wheels.forEach((w, i) => {
    const [duty, dir, rpm, cur] = w;
    const bar = document.querySelector(`#w${i} .bar i`);
    const pct = Math.min(1, duty) * 50;
    bar.className = dir === -1 ? 'rev' : dir === 2 ? 'brake' : '';
    if (dir === 2) { bar.style.left = '0%'; bar.style.width = `${duty * 100}%`; }
    else if (dir === -1) { bar.style.left = `${50 - pct}%`; bar.style.width = `${pct}%`; }
    else { bar.style.left = '50%'; bar.style.width = dir === 1 ? `${pct}%` : '0%'; }
    const dirText = dir === 1 ? '前进' : dir === -1 ? '后退' : dir === 2 ? '制动' : '滑行';
    document.querySelector(`#w${i} .wv`).textContent = `${dirText} ${(duty * 100).toFixed(0)}% · ${fmt(rpm, 0)} rpm · ${fmt(cur, 2)} A`;
  });
  const v = t.vehicle || {};
  badge('driverBadge', v.motor_driver_ready ? `PWM ${((v.pwm_frequency_hz || 0) / 1000).toFixed(0)} kHz 就绪` : '未就绪', v.motor_driver_ready ? 'ok' : 'warn');
  setText('fVl', v.vl !== undefined ? `${v.vl}%` : '--');
  setText('fVr', v.vr !== undefined ? `${v.vr}%` : '--');
  setText('fCmdAge', v.command_age_ms !== undefined ? `${v.command_age_ms} ms` : '--', v.command_age_ms > 750 ? 'warn' : '');
  setText('fEstop', v.emergency_stop_latched ? '已锁存' : '未锁存', v.emergency_stop_latched ? 'bad' : 'ok');
  setText('fCmds', v.commands_accepted !== undefined ? `${v.commands_accepted} / ${v.commands_rejected}` : '--');
  setText('fBuzzer', c.buzzer ? '鸣响' : '静音', c.buzzer ? 'warn' : '');

  const rgb = sim.boards[0].rgb;
  const peak = Math.max(1, ...rgb);
  const k = 255 / Math.max(peak, 60);
  $('led').style.background = `rgb(${rgb.map((x) => Math.round(x * k)).join(',')})`;
  $('led').style.boxShadow = peak > 1 ? `0 0 ${10 + peak / 3}px rgb(${rgb.map((x) => Math.round(x * k)).join(',')})` : 'none';
  const ledState = t.status_led ? t.status_led.state : '';
  setText('ledState', ledState ? `${LED[ledState] || ledState}  ${ledState}` : '--');
  setText('ledRgb', `GPIO48 RGB ${rgb.join(', ')}（固件故意调暗，显示时放大）`);
  const sys = t.system || {};
  setText('fFw', t.fw ? `v${t.fw}` : '--');
  setText('fUptime', sys.uptime_ms !== undefined ? `${(sys.uptime_ms / 1000).toFixed(0)} s` : '--');
  setText('fReset', sys.reset_reason !== undefined ? RESET[sys.reset_reason] || sys.reset_reason : '--');
  setText('fHeap', sys.free_heap_bytes !== undefined ? `${(sys.free_heap_bytes / 1024).toFixed(0)} KB` : '--');
  setText('fLoops', `${(sim.boards[0].loops / 1000).toFixed(1)} k/s`);
  setText('fCpu', `${sim.boards[0].tasks} 个`);

  const env = t.environment || {};
  setText('cBatT', `${fmt(sim.bat.v, 2)} V`);
  setText('cBatF', env.battery_voltage !== undefined ? `${fmt(env.battery_voltage, 2)} V` : '--', env.voltage_valid === false ? 'bad' : '');
  setText('cTempT', `${fmt(sim.env.t, 1)} °C`);
  setText('cTempF', env.dht_valid ? `${env.temperature_c} °C` : '--');
  setText('cHumT', `${fmt(sim.env.h, 0)} %`);
  setText('cHumF', env.dht_valid ? `${env.humidity_percent} %` : '--');
  setText('cDhtT', sim.faults.dhtUnplugged ? '已断线' : sim.faults.dhtNoisy ? '时序受扰' : '正常', sim.faults.dhtUnplugged || sim.faults.dhtNoisy ? 'warn' : 'ok');
  setText('cDhtF', env.dht_valid === undefined ? '--' : env.dht_valid ? `有效 · ${(env.dht_age_ms / 1000).toFixed(1)} s 前 · 错误 ${env.dht_errors}` : `离线 · 错误 ${env.dht_errors}`, env.dht_valid ? 'ok' : 'bad');

  // node: GPS
  const g = t.gps || {};
  badge('gpsBadge', g.valid ? '已定位' : g.node_online === false ? '副板离线' : '未定位', g.valid ? 'ok' : 'warn');
  setText('gFixT', sim.gps.fix ? '3D 定位' : (sim.faults.gpsBlocked ? '遮挡' : sim.faults.gpsAntennaOpen ? '天线开路' : '搜星中'), sim.gps.fix ? 'ok' : 'warn');
  setText('gFixF', g.valid === undefined ? '--' : g.valid ? '有效' : '无效', g.valid ? 'ok' : 'warn');
  setText('gSatT', `${sim.gps.sats} / ${fmt(sim.gps.hdop, 2)}`);
  setText('gSatF', g.satellites !== undefined ? `${g.satellites} / ${fmt(g.hdop, 2)}` : '--');
  setText('gLatT', fmt(sim.gps.lat, 7));
  setText('gLatF', g.valid ? fmt(g.latitude, 7) : '--');
  setText('gLonT', fmt(sim.gps.lon, 7));
  setText('gLonF', g.valid ? fmt(g.longitude, 7) : '--');
  setText('gSpdT', `${fmt(Math.abs(c.v), 2)} m/s · ${fmt(c.h, 0)}°`);
  setText('gSpdF', g.valid ? `${fmt(g.speed_mps, 2)} m/s · ${g.course_valid ? fmt(g.course_deg, 0) + '°' : '航迹无效'}` : '--');
  setText('gBaudT', `${sim.gps.baud}`);
  setText('gBaudF', t.link ? `${t.link.gps_baud}` : '--', t.link && t.link.gps_baud !== sim.gps.baud ? 'warn' : '');

  // node: IMU
  const im = t.imu || {};
  const nav = t.navigation || {};
  badge('imuBadge', im.valid ? (im.yaw_referenced ? '有效 · 航向已锚定' : '有效 · 航向未锚定') : '无效', im.valid ? 'ok' : 'warn');
  setText('iRollT', `${signed(c.roll, 2)}°（右倾为正）`);
  setText('iRollF', im.roll !== undefined ? `${signed(im.roll, 2)}°` : '--');
  setText('iPitchT', `${signed(c.pitch, 2)}°（抬头为正）`);
  setText('iPitchF', im.pitch !== undefined ? `${signed(im.pitch, 2)}°` : '--');
  setText('iRateT', `${signed(c.w, 1)} °/s（顺时针为正）`);
  setText('iRateF', im.yaw_rate !== undefined ? `${signed(im.yaw_rate, 1)} °/s` : '--', im.yaw_rate !== undefined && Math.abs(c.w) > 5 && Math.sign(c.w) !== Math.sign(im.yaw_rate) ? 'warn' : '');
  setText('iHeadT', `${fmt(c.h, 1)}°`);
  setText('iHeadF', nav.heading_valid ? `${fmt(nav.heading_deg, 1)}° · ${nav.heading_source}` : `-- · ${nav.heading_source || ''}`);
  const tb = 0.018 * (sim.imu.temp - 25);
  setText('iBiasT', sim.imu.bias.map((b) => (b + tb).toFixed(3)).join(', '));
  const cal = S.imuCal || {};
  setText('iBiasF', cal.gyro_bias_dps ? cal.gyro_bias_dps.map((b) => b.toFixed(3)).join(', ') + ` · ${cal.bias_source}` : '--');
  setText('iMountT', `${signed(sim.imu.mount[0], 2)}°, ${signed(sim.imu.mount[1], 2)}°`);
  setText('iMountF', cal.level_valid ? `${signed(cal.level_roll, 2)}°, ${signed(cal.level_pitch, 2)}°` : '未校准');
  $('calBar').style.width = `${cal.progress || 0}%`;
  const calStates = { idle: '未进行', running: '采样中（请保持静止）', ok: '完成', failed: '失败' };
  setText('calText', cal.state ? `校准：${calStates[cal.state] || cal.state}${cal.error ? ' · ' + cal.error : ''} · 累计 ${cal.count} 次 · 芯片 ${fmt(cal.temp_c, 1)} °C` : '校准状态 --');

  // node: LD14
  const ld = t.lidar || {};
  badge('lidarBadge', ld.connected ? '在线' : '离线', ld.connected ? 'ok' : 'bad');
  setText('lHz', ld.frequency_hz !== undefined ? `${fmt(ld.frequency_hz, 2)} Hz` : '--');
  setText('lPts', ld.points ? `${ld.points.length} / 180` : '--');
  setText('lFrame', ld.frame_id !== undefined ? `${ld.frame_id}` : '--');
  setText('lErr', ld.packet_errors !== undefined ? `${ld.packet_errors}` : '--');
  setText('lDrop', t.link ? `${t.link.lidar_dropped_frames}` : '--');
  if (ld.points && ld.points.length) {
    let best = ld.points[0];
    for (const p of ld.points) if (p[1] < best[1]) best = p;
    setText('lNear', `${(best[1] / 1000).toFixed(2)} m @ ${best[0].toFixed(0)}°`, best[1] < 500 ? 'bad' : best[1] < 1000 ? 'warn' : '');
  } else setText('lNear', '--');

  const lk = t.link || {};
  badge('linkBadge', lk.node_online ? '副板在线' : '副板离线', lk.node_online ? 'ok' : 'bad');
  setText('kOk', lk.frames_ok !== undefined ? `${lk.frames_ok}` : '--');
  setText('kCrc', lk.crc_errors !== undefined ? `${lk.crc_errors}` : '--', lk.crc_errors > 0 ? 'warn' : '');
  setText('kGap', lk.sequence_gaps !== undefined ? `${lk.sequence_gaps}` : '--');
  setText('kAge', lk.age_ms !== undefined ? `${lk.age_ms} ms` : '--', lk.age_ms > 500 ? 'bad' : '');
  setText('kUp', lk.node_uptime_ms !== undefined ? `${(lk.node_uptime_ms / 1000).toFixed(0)} s` : '--');
  setText('kBytes', `${(sim.link.m2n / 1024).toFixed(1)} K / ${(sim.link.n2m / 1024).toFixed(0)} K`);

  // fault checkboxes follow the platform (another page may change them)
  for (const input of document.querySelectorAll('[data-fault]')) {
    const value = sim.faults[input.dataset.fault];
    if (value !== undefined && document.activeElement !== input) input.checked = !!value;
  }
  if (document.activeElement !== $('linkNoise')) $('linkNoise').checked = sim.faults.boardLinkNoise > 0;

  // raw JSON
  const now = performance.now();
  if (now - S.telRateT > 1000) {
    S.telRate = S.telCount * 1000 / (now - S.telRateT);
    S.telKbps = S.telBytes / 1024 * 1000 / (now - S.telRateT);
    S.telCount = 0; S.telBytes = 0; S.telRateT = now;
  }
  if (!document.querySelector('[data-body="json"]').classList.contains('hidden') && S.telRaw) {
    setText('jsonMeta', `${S.telRate.toFixed(1)} 帧/s · ${(S.telKbps || 0).toFixed(1)} KB/s · 本帧 ${S.telRaw.length} B`);
    try { $('json').textContent = JSON.stringify(JSON.parse(S.telRaw), (k, val) => (k === 'points' ? `[${val.length} 个点]` : val), 2); } catch { /* ignore */ }
  }
}
setInterval(updatePanels, 100);

// ------------------------------------------------------------ map
const canvas = $('map');
const ctx = canvas.getContext('2d');
function fitView() {
  const r = canvas.getBoundingClientRect();
  if (!S.world || !r.width) return;
  S.view.s = Math.min(r.width / (S.world.width + 1.5), r.height / (S.world.height + 1.5));
  S.view.cx = S.world.width / 2;
  S.view.cy = S.world.height / 2;
  S.view.fitted = true;
}
const toScreen = (x, y) => [canvas.width / 2 + (x - S.view.cx) * S.view.s * devicePixelRatio,
                            canvas.height / 2 - (y - S.view.cy) * S.view.s * devicePixelRatio];
const toWorld = (px, py) => [S.view.cx + (px * devicePixelRatio - canvas.width / 2) / (S.view.s * devicePixelRatio),
                             S.view.cy - (py * devicePixelRatio - canvas.height / 2) / (S.view.s * devicePixelRatio)];

canvas.addEventListener('wheel', (e) => {
  e.preventDefault();
  const r = canvas.getBoundingClientRect();
  const [wx, wy] = toWorld(e.clientX - r.left, e.clientY - r.top);
  const k = e.deltaY < 0 ? 1.15 : 1 / 1.15;
  S.view.s = Math.max(8, Math.min(400, S.view.s * k));
  const [nx, ny] = toWorld(e.clientX - r.left, e.clientY - r.top);
  S.view.cx += wx - nx; S.view.cy += wy - ny;
}, { passive: false });
canvas.addEventListener('pointerdown', (e) => {
  const r = canvas.getBoundingClientRect();
  const [wx, wy] = toWorld(e.clientX - r.left, e.clientY - r.top);
  const car = S.sim && S.sim.car;
  canvas.setPointerCapture(e.pointerId);
  if (car && Math.hypot(wx - car.x, wy - car.y) < 0.4) S.drag = { kind: 'car', x: wx, y: wy };
  else S.drag = { kind: 'pan', px: e.clientX, py: e.clientY, cx: S.view.cx, cy: S.view.cy, wx, wy, moved: 0 };
});
canvas.addEventListener('pointermove', (e) => {
  const r = canvas.getBoundingClientRect();
  S.cursor = toWorld(e.clientX - r.left, e.clientY - r.top);
  if (!S.drag) return;
  if (S.drag.kind === 'pan') {
    S.drag.moved = Math.max(S.drag.moved, Math.hypot(e.clientX - S.drag.px, e.clientY - S.drag.py));
    S.view.cx = S.drag.cx - (e.clientX - S.drag.px) / S.view.s;
    S.view.cy = S.drag.cy + (e.clientY - S.drag.py) / S.view.s;
  } else {
    [S.drag.x, S.drag.y] = toWorld(e.clientX - r.left, e.clientY - r.top);
  }
});
canvas.addEventListener('pointerleave', () => { S.cursor = null; });
canvas.addEventListener('pointerup', () => {
  if (S.drag && S.drag.kind === 'pan' && S.drag.moved < 4 && typeof NAV !== 'undefined' && NAV.adding && !NAV.active &&
      S.world && S.drag.wx > 0.2 && S.drag.wy > 0.2 && S.drag.wx < S.world.width - 0.2 && S.drag.wy < S.world.height - 0.2) {
    navAddWaypoint(S.drag.wx, S.drag.wy);
    S.view.cx = S.drag.cx; S.view.cy = S.drag.cy;
  }
  if (S.drag && S.drag.kind === 'car' && S.sim) {
    cmd({ cmd: 'teleport', x: S.drag.x, y: S.drag.y, h: S.sim.car.h });
    S.trail = [];
  }
  S.drag = null;
});
new ResizeObserver(() => {
  const r = canvas.getBoundingClientRect();
  canvas.width = Math.round(r.width * devicePixelRatio);
  canvas.height = Math.round(r.height * devicePixelRatio);
  if (!S.view.fitted) fitView();
}).observe(canvas);

function draw() {
  requestAnimationFrame(draw);
  const W = canvas.width, H = canvas.height, dpr = devicePixelRatio;
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.fillStyle = '#050811';
  ctx.fillRect(0, 0, W, H);
  if (!S.world || !S.sim) return;
  const sim = S.sim, car = sim.car, sc = S.view.s * dpr;
  if ($('follow').checked) { S.view.cx = car.x; S.view.cy = car.y; }

  // grid
  const [x0, y1] = toWorld(0, 0), [x1, y0] = toWorld(W / dpr, H / dpr);
  ctx.lineWidth = 1;
  for (let gx = Math.floor(x0); gx <= x1; gx++) {
    const [sx] = toScreen(gx, 0);
    ctx.strokeStyle = gx % 5 === 0 ? 'rgba(0,229,255,.10)' : 'rgba(0,229,255,.035)';
    ctx.beginPath(); ctx.moveTo(sx, 0); ctx.lineTo(sx, H); ctx.stroke();
  }
  for (let gy = Math.floor(y0); gy <= y1; gy++) {
    const [, sy] = toScreen(0, gy);
    ctx.strokeStyle = gy % 5 === 0 ? 'rgba(0,229,255,.10)' : 'rgba(0,229,255,.035)';
    ctx.beginPath(); ctx.moveTo(0, sy); ctx.lineTo(W, sy); ctx.stroke();
  }
  // arena
  const [ax, ay] = toScreen(0, S.world.height);
  ctx.strokeStyle = 'rgba(0,229,255,.7)'; ctx.lineWidth = 2 * dpr;
  ctx.strokeRect(ax, ay, S.world.width * sc, S.world.height * sc);
  ctx.font = `${11 * dpr}px "Microsoft YaHei UI", sans-serif`;
  for (const o of S.world.obstacles) {
    ctx.fillStyle = 'rgba(120,150,190,.25)'; ctx.strokeStyle = 'rgba(160,190,230,.6)'; ctx.lineWidth = 1.2 * dpr;
    if (o.kind === 0) {
      const [sx, sy] = toScreen(o.x - o.w / 2, o.y + o.h / 2);
      ctx.fillRect(sx, sy, o.w * sc, o.h * sc); ctx.strokeRect(sx, sy, o.w * sc, o.h * sc);
    } else {
      const [sx, sy] = toScreen(o.x, o.y);
      ctx.beginPath(); ctx.arc(sx, sy, o.r * sc, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
    }
    const [lx, ly] = toScreen(o.x, o.y);
    ctx.fillStyle = 'rgba(200,220,245,.65)'; ctx.textAlign = 'center';
    ctx.fillText(o.label, lx, ly - (o.kind === 0 ? o.h / 2 : o.r) * sc - 4 * dpr);
  }
  if (sim.faults.movingObstacle) {
    for (const m of sim.movers) {
      const [sx, sy] = toScreen(m[0], m[1]);
      ctx.fillStyle = 'rgba(255,176,32,.25)'; ctx.strokeStyle = '#ffb020'; ctx.lineWidth = 1.5 * dpr;
      ctx.beginPath(); ctx.arc(sx, sy, m[2] * sc, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
      ctx.fillStyle = '#ffcf70'; ctx.textAlign = 'center'; ctx.fillText('行人', sx, sy - m[2] * sc - 4 * dpr);
    }
  }
  // trail
  if ($('showTrail').checked && S.trail.length > 1) {
    ctx.strokeStyle = 'rgba(57,255,136,.45)'; ctx.lineWidth = 2 * dpr; ctx.beginPath();
    S.trail.forEach((p, i) => { const [sx, sy] = toScreen(p[0], p[1]); if (i) ctx.lineTo(sx, sy); else ctx.moveTo(sx, sy); });
    ctx.stroke();
  }
  // GPS fixes reported by the firmware
  if ($('showGps').checked) {
    S.gpsFixes.forEach((p, i) => {
      const [sx, sy] = toScreen(p[0], p[1]);
      ctx.fillStyle = `rgba(255,176,32,${0.15 + 0.85 * i / S.gpsFixes.length})`;
      ctx.beginPath(); ctx.arc(sx, sy, 2.4 * dpr, 0, Math.PI * 2); ctx.fill();
    });
  }
  // true rays
  if ($('showRays').checked && S.lidarTruth) {
    const lt = S.lidarTruth;
    ctx.strokeStyle = 'rgba(255,43,145,.12)'; ctx.lineWidth = 1;
    const [ox, oy] = toScreen(lt.x, lt.y);
    ctx.beginPath();
    lt.d.forEach((mm, i) => {
      if (!mm) return;
      const b = (lt.h + i * 2) * Math.PI / 180, d = mm / 1000;
      const [sx, sy] = toScreen(lt.x + d * Math.sin(b), lt.y + d * Math.cos(b));
      ctx.moveTo(ox, oy); ctx.lineTo(sx, sy);
    });
    ctx.stroke();
  }
  // firmware point cloud
  if ($('showLidar').checked && S.tel.lidar && S.tel.lidar.connected) {
    const n = S.lidarFrames.length;
    S.lidarFrames.forEach((f, k) => {
      const age = (n - 1 - k);            // 0 = newest
      const fade = age === 0 ? 1 : 0.42 / age;
      const size = (age === 0 ? 3.4 : 2.4) * dpr;
      for (const [x, y, d, conf] of f.pts) {
        const [sx, sy] = toScreen(x, y);
        // near returns warm, far returns cyan (like the APP's PPI)
        const col = d < 0.6 ? '255,77,94' : d < 1.5 ? '255,176,32' : '0,229,255';
        ctx.fillStyle = `rgba(${col},${(0.35 + Math.min(1, conf / 255) * 0.65) * fade})`;
        ctx.fillRect(sx - size / 2, sy - size / 2, size, size);
      }
    });
  }
  if (typeof drawNav === 'function') drawNav(ctx, dpr, sc);
  // car
  let cx = car.x, cy = car.y;
  if (S.drag && S.drag.kind === 'car') { cx = S.drag.x; cy = S.drag.y; }
  const [sx, sy] = toScreen(cx, cy);
  const nowT = performance.now(), dt = Math.min(0.1, (nowT - S.lastDraw) / 1000);
  S.lastDraw = nowT;
  drawCar(sx, sy, car, sc, dpr, dt);
  // heading arrows: truth (green) and firmware navigation heading (magenta)
  const arrow = (h, color, len) => {
    const b = h * Math.PI / 180;
    const [ex, ey] = toScreen(cx + len * Math.sin(b), cy + len * Math.cos(b));
    ctx.strokeStyle = color; ctx.lineWidth = 2 * dpr;
    ctx.beginPath(); ctx.moveTo(sx, sy); ctx.lineTo(ex, ey); ctx.stroke();
  };
  arrow(car.h, 'rgba(57,255,136,.9)', 0.75);
  const nav = S.tel.navigation;
  if (nav && nav.heading_valid) arrow(nav.heading_deg, 'rgba(255,43,145,.9)', 0.6);
  // north + scale
  ctx.fillStyle = '#8fb4d8'; ctx.textAlign = 'center'; ctx.font = `${12 * dpr}px sans-serif`;
  ctx.fillText('N ↑', W - 30 * dpr, 22 * dpr);
  const [s0x, s0y] = [16 * dpr, 24 * dpr];
  ctx.strokeStyle = '#8fb4d8'; ctx.lineWidth = 2 * dpr;
  ctx.beginPath(); ctx.moveTo(s0x, s0y); ctx.lineTo(s0x + sc, s0y); ctx.stroke();
  ctx.textAlign = 'left'; ctx.fillText('1 m', s0x + sc + 6 * dpr, s0y + 4 * dpr);
}
function drawCar(sx, sy, car, sc, dpr, dt) {
  const sim = S.sim;
  ctx.save();
  ctx.translate(sx, sy);
  ctx.rotate(car.h * Math.PI / 180);
  const L = 0.27 * sc, Wd = 0.17 * sc;  // chassis; wheels sit outside on a 0.17 m track
  const latched = S.tel.vehicle && S.tel.vehicle.emergency_stop_latched;
  if (latched) {
    ctx.strokeStyle = 'rgba(255,43,145,.9)'; ctx.lineWidth = 2 * dpr; ctx.setLineDash([5 * dpr, 4 * dpr]);
    ctx.beginPath(); ctx.arc(0, 0, 0.3 * sc, 0, Math.PI * 2); ctx.stroke(); ctx.setLineDash([]);
  }
  if (car.buzzer) {
    for (let k = 0; k < 2; k++) {
      const ph = ((performance.now() / 420) + k / 2) % 1;
      ctx.strokeStyle = `rgba(255,176,32,${0.9 * (1 - ph)})`; ctx.lineWidth = 1.5 * dpr;
      ctx.beginPath(); ctx.arc(0, 0, (0.24 + ph * 0.35) * sc, 0, Math.PI * 2); ctx.stroke();
    }
  }
  if (car.hit) {
    ctx.fillStyle = 'rgba(255,77,94,.18)';
    ctx.beginPath(); ctx.arc(0, 0, 0.26 * sc, 0, Math.PI * 2); ctx.fill();
  }
  // shadow
  ctx.fillStyle = 'rgba(0,0,0,.45)';
  ctx.beginPath(); ctx.roundRect(-Wd / 2 - 0.035 * sc + 2 * dpr, -L / 2 + 3 * dpr, Wd + 0.07 * sc, L, 6 * dpr); ctx.fill();
  // wheels with rolling tread
  const wheelPos = [[-1, 1], [1, 1], [-1, -1], [1, -1]];  // FL FR RL RR
  const ww = 0.028 * sc, wl = 0.066 * sc;
  car.wheels.forEach((w, i) => {
    const [duty, dir, rpm] = w;
    S.wheelPhase[i] = ((S.wheelPhase[i] + (rpm / 60) * dt * 6) % 1 + 1) % 1;
    const [px, py] = wheelPos[i];
    const x = px > 0 ? Wd / 2 + 0.004 * sc : -Wd / 2 - 0.004 * sc - ww;
    const y = -py * L * 0.3 - wl / 2;
    ctx.fillStyle = '#121822';
    ctx.fillRect(x, y, ww, wl);
    ctx.strokeStyle = 'rgba(160,180,210,.35)'; ctx.lineWidth = Math.max(1, 0.004 * sc);
    for (let k = 0; k < 4; k++) {
      const ty = y + (((k / 4) + S.wheelPhase[i]) % 1) * wl;
      ctx.beginPath(); ctx.moveTo(x, ty); ctx.lineTo(x + ww, ty); ctx.stroke();
    }
    const tint = dir === 1 ? '0,229,255' : dir === -1 ? '255,43,145' : dir === 2 ? '255,176,32' : null;
    if (tint) { ctx.fillStyle = `rgba(${tint},${0.25 + duty * 0.6})`; ctx.fillRect(x, y, ww, wl); }
  });
  // chassis
  const grad = ctx.createLinearGradient(0, -L / 2, 0, L / 2);
  grad.addColorStop(0, '#16304f'); grad.addColorStop(1, '#0c1a2e');
  ctx.fillStyle = grad; ctx.strokeStyle = latched ? '#ff2b91' : '#00e5ff'; ctx.lineWidth = 1.5 * dpr;
  ctx.beginPath(); ctx.roundRect(-Wd / 2, -L / 2, Wd, L, 5 * dpr); ctx.fill(); ctx.stroke();
  // front bumper + headlights (the APP's forward direction)
  ctx.fillStyle = '#00e5ff';
  ctx.fillRect(-Wd / 2 + 0.01 * sc, -L / 2 - 0.006 * sc, Wd - 0.02 * sc, 0.008 * sc);
  ctx.fillStyle = 'rgba(220,250,255,.95)';
  ctx.beginPath(); ctx.arc(-Wd / 2 + 0.022 * sc, -L / 2 + 0.012 * sc, 0.008 * sc, 0, Math.PI * 2); ctx.fill();
  ctx.beginPath(); ctx.arc(Wd / 2 - 0.022 * sc, -L / 2 + 0.012 * sc, 0.008 * sc, 0, Math.PI * 2); ctx.fill();
  // two ESP32-S3 boards and the battery pack
  ctx.fillStyle = 'rgba(30,90,60,.9)';
  ctx.fillRect(-Wd / 2 + 0.012 * sc, 0.03 * sc, Wd * 0.42, 0.07 * sc);           // main board
  ctx.fillRect(Wd / 2 - 0.012 * sc - Wd * 0.38, 0.035 * sc, Wd * 0.38, 0.06 * sc); // node board
  ctx.fillStyle = 'rgba(70,80,110,.9)';
  ctx.fillRect(-Wd * 0.3, -0.105 * sc, Wd * 0.6, 0.045 * sc);                      // 3S pack
  // GPIO48 status LED on the main board
  const rgb = sim.boards[0].rgb, peak = Math.max(...rgb);
  const k = 255 / Math.max(peak, 60);
  ctx.fillStyle = peak > 0 ? `rgb(${rgb.map((v) => Math.round(v * k)).join(',')})` : '#1a2230';
  if (peak > 0) { ctx.shadowColor = ctx.fillStyle; ctx.shadowBlur = 8 * dpr; }
  ctx.beginPath(); ctx.arc(-Wd / 2 + 0.03 * sc, 0.065 * sc, 0.01 * sc, 0, Math.PI * 2); ctx.fill();
  ctx.shadowBlur = 0;
  // LD14 turret and its scan line, turning at the reported frequency
  const lidarOn = !!(S.tel.lidar && S.tel.lidar.connected);
  const hz = lidarOn ? (S.tel.lidar.frequency_hz || 6) : 0;
  S.sweep = (S.sweep + hz * 360 * dt) % 360;
  ctx.fillStyle = '#0a0f18'; ctx.strokeStyle = lidarOn ? '#5ff3ff' : '#3a4a60'; ctx.lineWidth = 1.2 * dpr;
  ctx.beginPath(); ctx.arc(0, -0.02 * sc, 0.032 * sc, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
  if (lidarOn) {
    const a = S.sweep * Math.PI / 180;
    ctx.strokeStyle = 'rgba(95,243,255,.9)';
    ctx.beginPath(); ctx.moveTo(0, -0.02 * sc); ctx.lineTo(Math.sin(a) * 0.03 * sc, -0.02 * sc - Math.cos(a) * 0.03 * sc); ctx.stroke();
  }
  ctx.restore();
  // faint sweep fan on the ground
  if (lidarOn && S.view.s > 25) {
    const b = (car.h + S.sweep) * Math.PI / 180;
    const fan = ctx.createRadialGradient(sx, sy, 0, sx, sy, 2.5 * sc);
    fan.addColorStop(0, 'rgba(0,229,255,.16)'); fan.addColorStop(1, 'rgba(0,229,255,0)');
    ctx.fillStyle = fan;
    ctx.beginPath(); ctx.moveTo(sx, sy);
    ctx.arc(sx, sy, 2.5 * sc, b - Math.PI / 2 - 0.35, b - Math.PI / 2); ctx.closePath(); ctx.fill();
  }
}

// ------------------------------------------------------------ toasts
const toastBox = document.createElement('div');
toastBox.className = 'toasts';
document.body.appendChild(toastBox);
function toast(text, kind = '', detail = '') {
  const div = document.createElement('div');
  div.className = `toast ${kind}`;
  div.textContent = text;
  if (detail) { const sm = document.createElement('small'); sm.textContent = detail; div.appendChild(sm); }
  toastBox.prepend(div);
  while (toastBox.children.length > 5) toastBox.removeChild(toastBox.lastChild);
  setTimeout(() => div.remove(), 4200);
}

// ------------------------------------------------------------ charts
class Chart {
  constructor(canvasId, legendId, series, fixed) {
    this.c = $(canvasId); this.legend = $(legendId); this.series = series; this.fixed = fixed;
    this.legend.innerHTML = series.map((s, i) => `<span><i style="background:${s.color}"></i>${s.label}<b id="${legendId}_${i}">--</b></span>`).join('');
  }
  draw(hist) {
    const c = this.c, dpr = devicePixelRatio;
    const w = Math.round(c.clientWidth * dpr), h = Math.round(c.clientHeight * dpr);
    if (!w || !h) return;
    if (c.width !== w || c.height !== h) { c.width = w; c.height = h; }
    const g = c.getContext('2d');
    g.clearRect(0, 0, w, h);
    let lo, hi;
    if (this.fixed) {
      [lo, hi] = this.fixed;
    } else {
      let m = 10;
      for (const p of hist) for (const s of this.series) { const v = s.get(p); if (v !== null && v !== undefined) m = Math.max(m, Math.abs(v)); }
      m *= 1.15; lo = -m; hi = m;
    }
    const padL = 34 * dpr, padR = 6 * dpr, padT = 6 * dpr, padB = 16 * dpr;
    const X = (age) => padL + (1 - age / 20) * (w - padL - padR);
    const Y = (v) => padT + (hi - v) / (hi - lo) * (h - padT - padB);
    g.font = `${10 * dpr}px Consolas, monospace`; g.fillStyle = '#5d7590'; g.textAlign = 'right';
    for (const v of [hi, hi / 2, 0, lo / 2, lo]) {
      g.strokeStyle = v === 0 ? 'rgba(255,255,255,.25)' : 'rgba(0,229,255,.07)'; g.lineWidth = 1;
      g.beginPath(); g.moveTo(padL, Y(v)); g.lineTo(w - padR, Y(v)); g.stroke();
      g.fillText(String(Math.round(v)), padL - 4 * dpr, Y(v) + 3 * dpr);
    }
    g.textAlign = 'center';
    for (const a of [20, 15, 10, 5, 0]) g.fillText(a ? `-${a}s` : '现在', X(a), h - 3 * dpr);
    const now = performance.now() / 1000;
    this.series.forEach((s, i) => {
      g.strokeStyle = s.color; g.lineWidth = (s.width || 1.6) * dpr; g.setLineDash(s.dash ? s.dash.map((d) => d * dpr) : []);
      g.beginPath();
      let pen = false;
      for (const p of hist) {
        const v = s.get(p);
        const age = now - p.t;
        if (v === null || v === undefined || age > 20) { pen = false; continue; }
        const x = X(age), y = Y(Math.max(lo, Math.min(hi, v)));
        if (pen) g.lineTo(x, y); else { g.moveTo(x, y); pen = true; }
      }
      g.stroke();
      const last = hist.length ? s.get(hist[hist.length - 1]) : null;
      const el = $(`${this.legend.id}_${i}`);
      if (el) el.textContent = last === null || last === undefined ? '--' : `${last.toFixed(s.digits || 0)}${s.unit || ''}`;
    });
    g.setLineDash([]);
  }
}
const chartMain = new Chart('chartMain', 'legendMain', [
  { label: '指令 -vx', color: 'rgba(255,255,255,.75)', get: (p) => p.cmd, unit: '%', dash: [4, 3] },
  { label: '固件 PWM 左', color: '#00e5ff', get: (p) => p.vl, unit: '%' },
  { label: '固件 PWM 右', color: '#ff2b91', get: (p) => p.vr, unit: '%' },
  { label: '真实车速', color: '#39ff88', get: (p) => p.v, unit: ' cm/s', width: 2 },
], [-110, 110]);
const chartImu = new Chart('chartImu', 'legendImu', [
  { label: '真实横摆角速度', color: '#39ff88', get: (p) => p.wT, unit: ' °/s', width: 2 },
  { label: '固件 imu.yaw_rate', color: '#ffb020', get: (p) => p.wF, unit: ' °/s' },
], null);

function sampleHistory() {
  if (!S.sim) return;
  const v = S.tel.vehicle || {}, im = S.tel.imu || {};
  S.hist.push({
    t: performance.now() / 1000,
    cmd: v.speed !== undefined ? -v.speed : null,
    vl: v.vl !== undefined ? -v.vl : null,
    vr: v.vr !== undefined ? -v.vr : null,
    v: S.sim.car.v * 100,
    wT: S.sim.car.w,
    wF: im.yaw_rate !== undefined ? im.yaw_rate : null,
  });
  while (S.hist.length && performance.now() / 1000 - S.hist[0].t > 21) S.hist.shift();
  if (!document.querySelector('[data-body="main"]').classList.contains('hidden')) chartMain.draw(S.hist);
  if (!document.querySelector('[data-body="node"]').classList.contains('hidden')) chartImu.draw(S.hist);
}
setInterval(sampleHistory, 100);

// ------------------------------------------------------------ HUD, banners, cursor
function updateOverlay() {
  const sim = S.sim, t = S.tel;
  $('joystick').classList.toggle('disabled', !$('takeControl').checked);
  if (!sim) return;
  setText('hudSpeed', `${fmt(Math.abs(sim.car.v), 2)} m/s`);
  setText('hudHeading', `${fmt(sim.car.h, 0)}°`);
  const nav = t.navigation;
  setText('hudNav', nav && nav.heading_valid ? `${fmt(nav.heading_deg, 0)}° ${nav.heading_source}` : '无效', nav && nav.heading_valid ? '' : 'warn');
  setText('hudBat', `${fmt(sim.bat.v, 2)} V`, sim.bat.v < 10.8 ? 'warn' : '');
  let near = null;
  if (t.lidar && t.lidar.connected && t.lidar.points) for (const p of t.lidar.points) if (near === null || p[1] < near) near = p[1];
  setText('hudNear', near === null ? '--' : `${(near / 1000).toFixed(2)} m`, near !== null && near < 450 ? 'bad' : near !== null && near < 1000 ? 'warn' : '');

  const banners = [];
  const v = t.vehicle || {};
  if (!sim.boards[0].powered) banners.push(['red', '主板断电']);
  else if (!sim.boards[0].running) banners.push(['amber', '主板启动中…']);
  else if (!S.fwOk) banners.push(['amber', '网页未连上主板 WebSocket，正在重连']);
  if (v.emergency_stop_latched) banners.push(['red', '急停已锁存 · 只有 estop_release 能解除']);
  const active = (v.speed || 0) !== 0 || (v.steering || 0) !== 0;
  if (S.fwOk && active && v.command_age_ms > 750) banners.push(['red', `链路失效保护：${v.command_age_ms} ms 未收到新指令，主板已自行停车`]);
  if (sim.boards[0].running && t.link && t.link.node_online === false) banners.push(['amber', '副板离线：GPS / IMU / LD14 数据无效']);
  if (sim.car.hit) banners.push(['amber', '碰撞']);
  if (typeof NAV !== 'undefined' && NAV.active) banners.push([NAV.paused ? 'amber' : 'cyan', `${NAV_MODE[NAV.mode]} · ${NAV.status}`]);
  const html = banners.map(([c, txt]) => `<div class="banner ${c}">${txt}</div>`).join('');
  if ($('banners').innerHTML !== html) $('banners').innerHTML = html;

  if (S.cursor && S.world) {
    const [x, y] = S.cursor;
    const lat = S.world.originLat + y / 111320, lon = S.world.originLon + x / (111320 * Math.cos(S.world.originLat * Math.PI / 180));
    const add = typeof NAV !== 'undefined' && NAV.adding ? ' · 单击添加航点' : '';
    setText('mapHint', `x ${x.toFixed(2)} m  y ${y.toFixed(2)} m · ${lat.toFixed(6)}°N ${lon.toFixed(6)}°E${add}`);
  } else {
    setText('mapHint', typeof NAV !== 'undefined' && NAV.adding ? '打点模式：单击场地添加航点' : '拖动小车可以搬到别处 · 拖动空白处平移 · 滚轮缩放');
  }
}
setInterval(updateOverlay, 100);
$('btnFit').onclick = () => { $('follow').checked = false; fitView(); };
$('btnClearTrail').onclick = () => { S.trail = []; S.gpsFixes = []; };

requestAnimationFrame(draw);
connectPlatform();
