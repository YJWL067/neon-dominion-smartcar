'use strict';
// Waypoint navigation, ported from the Android APP:
//   WaypointGuidance.kt  planWaypointGuidance / shortestHeadingError
//   MainActivity.kt      waypointNavigationLoop, heading-source selection,
//                        GPS position filter and quality score, radar sectors
// Like the APP it steers only from what the FIRMWARE reports (GPS, course,
// MPU6050 yaw, LD14 points), never from the simulator's truth.
const NAV = {
  wps: [], nextId: 1,
  active: false, mode: 'NONE', idx: -1, paused: false, auto: false, reason: '',
  status: '添加航点后点「开始任务」', home: null, adding: false,
  lat: 0, lon: 0, posAt: 0, gpsFreshAt: 0, quality: 0, ready: false,
  heading: 0, headingSrc: '--', referenced: false,
  calibStart: 0, guidance: null, sectors: [null, null, null, null], cmd: { vx: 0, vy: 0 },
  timer: null,
};
const NAV_MODE = { NONE: '待机', WAYPOINT_ROUTE: '航点任务', RETURN_HOME: '返航' };
const HEADING_CALIBRATION_TIMEOUT_MS = 8000;

// ------------------------------------------------------------ geometry (same flat-earth mapping as the simulator)
function enuToLatLon(x, y) {
  const lat0 = S.world.originLat, lon0 = S.world.originLon;
  return [lat0 + y / 111320, lon0 + x / (111320 * Math.cos(lat0 * Math.PI / 180))];
}
function latLonToEnu(lat, lon) {
  const lat0 = S.world.originLat, lon0 = S.world.originLon;
  return [(lon - lon0) * 111320 * Math.cos(lat0 * Math.PI / 180), (lat - lat0) * 111320];
}

// ------------------------------------------------------------ WaypointGuidance.kt
function shortestHeadingError(target, current) { return ((target - current + 540) % 360) - 180; }
const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
function planWaypointGuidance(lat, lon, heading, tLat, tLon, speedLimit, arrivalRadiusM = 2, steeringLimit = 100) {
  const R = 6371000, rad = Math.PI / 180;
  const lat1 = lat * rad, lat2 = tLat * rad, dLat = lat2 - lat1, dLon = (tLon - lon) * rad;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) ** 2;
  const distance = R * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(Math.max(0, 1 - h)));
  const y = Math.sin(dLon) * Math.cos(lat2);
  const x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
  const bearing = (((Math.atan2(y, x) / rad) % 360) + 360) % 360;
  const error = shortestHeadingError(bearing, heading);
  if (distance <= arrivalRadiusM) return { distance, bearing, error, speed: 0, steering: 0, arrived: true };
  const maxSpeed = clamp(speedLimit, 10, 100);
  const distanceScale = clamp(distance / 8, 0.28, 1);
  const turnScale = clamp(1 - Math.abs(error) / 120, 0.2, 1);
  const forward = Math.max(10, Math.round(maxSpeed * distanceScale * turnScale));
  const maxSteering = clamp(steeringLimit, 20, 100);
  const steering = clamp(Math.round(error * 1.15), -maxSteering, maxSteering);
  return { distance, bearing, error, speed: -forward, steering, arrived: false };  // negative vx = forward
}

// ------------------------------------------------------------ telemetry -> APP navigation state
function navOnTelemetry(m) {
  const now = performance.now();
  const g = m.gps;
  if (g) {
    if (g.valid && g.data_fresh) NAV.gpsFreshAt = now;
    if (g.valid && g.latitude && g.longitude) {
      // MainActivity: reject implausible jumps (but accept anything after
      // 10 s without an accepted sample), then low-pass, stronger while slow.
      let accept = true;
      if (NAV.lat && NAV.posAt) {
        const elapsed = Math.max(0.05, (now - NAV.posAt) / 1000);
        const [ax, ay] = latLonToEnu(NAV.lat, NAV.lon), [bx, by] = latLonToEnu(g.latitude, g.longitude);
        const allowed = Math.max(25, (g.speed_mps || 0) * elapsed * 3 + 10);
        accept = Math.hypot(bx - ax, by - ay) <= allowed || elapsed >= 10;
      }
      if (accept) {
        const alpha = (g.speed_mps || 0) < 1 ? 0.18 : 0.55;
        NAV.lat = NAV.lat ? NAV.lat + (g.latitude - NAV.lat) * alpha : g.latitude;
        NAV.lon = NAV.lon ? NAV.lon + (g.longitude - NAV.lon) * alpha : g.longitude;
        NAV.posAt = now;
      }
    }
    const sats = g.satellites || 0;
    NAV.quality = !g.valid ? 0 : 35 + (g.data_fresh ? 20 : 0) +
      (sats >= 10 ? 25 : sats >= 6 ? 18 : sats >= 4 ? 10 : 3) + (g.antenna_ok ? 10 : 0) + (g.course_valid ? 10 : 0);
  }
  const t = S.tel, gps = t.gps || {}, imu = t.imu || {}, nav = t.navigation || {};
  const gpsAge = NAV.gpsFreshAt ? now - NAV.gpsFreshAt : Infinity;
  NAV.ready = !!gps.valid && !!gps.data_fresh && gpsAge <= 2500 && NAV.quality >= 55 && NAV.lat !== 0;
  if (gps.course_valid && gps.data_fresh && gpsAge <= 2500) {
    NAV.heading = gps.course_deg; NAV.headingSrc = 'GPS'; NAV.referenced = true;
  } else if (imu.valid && imu.yaw_referenced) {
    NAV.heading = imu.yaw; NAV.headingSrc = 'MPU6050'; NAV.referenced = true;
  } else if (imu.valid) {
    NAV.heading = imu.yaw; NAV.headingSrc = 'IMU相对'; NAV.referenced = false;
  } else if (nav.heading_valid) {
    NAV.heading = nav.heading_deg; NAV.headingSrc = nav.heading_source; NAV.referenced = nav.heading_source === 'GPS';
  } else {
    NAV.referenced = false;
  }
  if (m.lidar) {
    // radarSectorDistances(): front 315..45, right 45..135, rear 135..225, left 225..315.
    const sector = (a, b) => {
      let best = null;
      for (const p of (m.lidar.connected ? m.lidar.points : [])) {
        const d = p[1];
        if (d < 50 || d > 8000) continue;
        const ang = ((p[0] % 360) + 360) % 360;
        const inside = a <= b ? ang >= a && ang < b : ang >= a || ang < b;
        if (inside && (best === null || d / 1000 < best)) best = d / 1000;
      }
      return best;
    };
    NAV.sectors = [sector(315, 45), sector(45, 135), sector(135, 225), sector(225, 315)];
  }
}

function navSettings() {
  return {
    radius: Number($('navRadius').value), speed: Number($('navSpeed').value), steer: Number($('navSteer').value),
    avoid: $('navAvoid').checked, stop: Number($('navStop').value), priority: $('navPriority').checked,
    limit: Number($('speedLimit').value),
  };
}

function obstacleBlockReason(vx, vy, set) {
  const lidarOk = S.tel.lidar && S.tel.lidar.connected;
  if (!set.avoid || !lidarOk || (vx === 0 && vy === 0)) return null;
  if (vx < 0 && NAV.sectors[0] !== null && NAV.sectors[0] <= set.stop) return '前方过近';
  return null;
}

function navTarget() {
  if (NAV.mode === 'WAYPOINT_ROUTE') return NAV.wps[NAV.idx] || null;
  if (NAV.mode === 'RETURN_HOME') return NAV.home;
  return null;
}
function navTargetLabel() {
  if (NAV.mode === 'WAYPOINT_ROUTE') return NAV.wps[NAV.idx] ? NAV.wps[NAV.idx].name : '--';
  return NAV.mode === 'RETURN_HOME' ? 'HOME' : '--';
}

function setNavDrive(vx, vy) { NAV.cmd = { vx, vy }; }
function pauseAuto(reason) {
  if (!NAV.auto || NAV.reason !== reason) navLog(reason, 'warn');
  setNavDrive(0, 0);
  NAV.paused = true; NAV.auto = true; NAV.reason = reason; NAV.status = reason;
}
function navStop(reason) {
  NAV.calibStart = 0; NAV.active = false; NAV.paused = false; NAV.auto = false; NAV.reason = '';
  NAV.mode = 'NONE'; setNavDrive(0, 0); NAV.status = reason; NAV.guidance = null;
  clearInterval(NAV.timer); NAV.timer = null;
  navLog(reason, 'info');
  renderNavList();
}
function navLog(text, kind) {
  if (typeof toast === 'function') toast(`导航：${text}`, kind === 'warn' ? 'warn' : kind === 'ok' ? 'ok' : '');
}

// MainActivity.waypointNavigationLoop, run every 250 ms like the APP.
function navTick() {
  if (!NAV.active) return;
  if (NAV.paused && !NAV.auto) return;
  const set = navSettings();
  const target = navTarget();
  const latched = S.tel.vehicle && S.tel.vehicle.emergency_stop_latched;
  if (!target) return navStop('导航任务目标不存在');
  if (!S.fwOk) return navStop('车辆连接断开，导航已停止');
  if (latched || S.estop) return navStop('急停已锁定，导航已停止');
  if (!NAV.ready) return pauseAuto('GPS丢失 · 导航安全暂停');
  if (set.priority && (!set.avoid || !(S.tel.lidar && S.tel.lidar.connected))) return pauseAuto('雷达避障链路未就绪 · 导航暂停');
  const speedCap = Math.min(set.limit, set.speed);
  if (!NAV.referenced) {
    const now = performance.now();
    if (!NAV.calibStart) { NAV.calibStart = now; navLog('航向未校准 · 直行获取 GPS 航向'); }
    const reason = obstacleBlockReason(-speedCap, 0, set);
    if (now - NAV.calibStart > HEADING_CALIBRATION_TIMEOUT_MS) pauseAuto('航向校准超时 · 请手动直行几米后继续');
    else if (reason) pauseAuto(`${reason} · 航向校准暂停`);
    else { NAV.status = '航向校准中 · 直行获取 GPS 航向'; setNavDrive(-speedCap, 0); }
    return;
  }
  NAV.calibStart = 0;
  const g = planWaypointGuidance(NAV.lat, NAV.lon, NAV.heading, target.lat, target.lon, speedCap, set.radius, set.steer);
  NAV.guidance = g;
  if (g.arrived) return advanceMission(g.distance);
  const reason = obstacleBlockReason(g.speed, g.steering, set);
  if (reason) return pauseAuto(`${reason} · 雷达优先暂停`);
  if (NAV.auto) { NAV.auto = false; NAV.paused = false; NAV.reason = ''; navLog('安全条件恢复，任务自动继续', 'ok'); }
  NAV.status = `${NAV_MODE[NAV.mode]} · ${navTargetLabel()} · ${g.distance.toFixed(1)} m · ${Math.round(g.bearing)}°`;
  setNavDrive(g.speed, g.steering);
}

function advanceMission(distance) {
  if (NAV.mode === 'WAYPOINT_ROUTE') {
    const reached = NAV.wps[NAV.idx] ? NAV.wps[NAV.idx].name : '航点';
    if (NAV.idx < NAV.wps.length - 1) {
      NAV.idx++;
      NAV.status = `已到达 ${reached} · 转向 ${navTargetLabel()}`;
      navLog(NAV.status, 'ok');
      renderNavList();
    } else navStop(`航点任务完成 · 已到达 ${reached}`);
  } else if (NAV.mode === 'RETURN_HOME') navStop(`返航完成 · 距离 ${distance.toFixed(1)} m`);
  else navStop('导航任务完成');
}

function ensureControl() {
  if (!$('takeControl').checked) $('takeControl').click();
  $('pauseHeartbeat').checked = false;
}

function navStart(mode) {
  if (!S.fwOk) { navLog('未连接主板', 'warn'); return; }
  if (mode === 'WAYPOINT_ROUTE' && !NAV.wps.length) { navLog('请先添加航点', 'warn'); return; }
  if (mode === 'RETURN_HOME' && !NAV.home) { navLog('还没有返航点：开始一次航点任务时会记下出发位置', 'warn'); return; }
  ensureControl();
  if (mode === 'WAYPOINT_ROUTE') {
    if (NAV.idx < 0 || NAV.idx >= NAV.wps.length) NAV.idx = 0;
    // The APP keeps a session home point: where the mission started.
    if (NAV.lat) NAV.home = { name: 'HOME', lat: NAV.lat, lon: NAV.lon };
  }
  NAV.mode = mode; NAV.active = true; NAV.paused = false; NAV.auto = false; NAV.reason = ''; NAV.calibStart = 0;
  NAV.status = `${NAV_MODE[mode]} · 启动`;
  clearInterval(NAV.timer);
  NAV.timer = setInterval(navTick, 250);
  navTick();
  renderNavList();
}

function navTogglePause() {
  if (!NAV.active) return;
  if (NAV.paused && !NAV.auto) { NAV.paused = false; NAV.status = '已继续'; }
  else { NAV.paused = true; NAV.auto = false; setNavDrive(0, 0); NAV.status = '已手动暂停'; }
}

// ------------------------------------------------------------ waypoint list
function navAddWaypoint(x, y) {
  const [lat, lon] = enuToLatLon(x, y);
  NAV.wps.push({ id: NAV.nextId, name: `WP-${NAV.nextId}`, lat, lon });
  NAV.nextId++;
  renderNavList();
}
function navSampleRoute() {
  NAV.wps = []; NAV.nextId = 1; NAV.idx = -1;
  for (const [x, y] of [[7, 7.2], [12.5, 5.2], [17, 7.6], [16.4, 13.6], [9, 13.6], [3.0, 13.6], [3.0, 8.2]]) navAddWaypoint(x, y);
}
function renderNavList() {
  const box = $('wpList');
  if (!box) return;
  box.textContent = '';
  if (!NAV.wps.length) {
    box.innerHTML = '<div class="muted wp-empty">还没有航点。点「地图打点」后在场地上单击，或加载示例航线。</div>';
    return;
  }
  NAV.wps.forEach((w, i) => {
    const [x, y] = S.world ? latLonToEnu(w.lat, w.lon) : [0, 0];
    const row = document.createElement('div');
    row.className = 'wp' + (NAV.active && NAV.mode === 'WAYPOINT_ROUTE' && i === NAV.idx ? ' current' : '') + (NAV.active && NAV.mode === 'WAYPOINT_ROUTE' && i < NAV.idx ? ' done' : '');
    row.innerHTML = `<span class="wp-no">${i + 1}</span><span class="wp-name">${w.name}</span>
      <span class="mono wp-pos">${x.toFixed(1)}, ${y.toFixed(1)} m</span>
      <span class="mono wp-ll">${w.lat.toFixed(6)}, ${w.lon.toFixed(6)}</span>
      <span class="wp-act"><button class="small" data-up="${i}">▲</button><button class="small" data-down="${i}">▼</button><button class="small" data-del="${i}">✕</button></span>`;
    box.appendChild(row);
  });
  box.querySelectorAll('[data-up]').forEach((b) => b.onclick = () => moveWp(Number(b.dataset.up), -1));
  box.querySelectorAll('[data-down]').forEach((b) => b.onclick = () => moveWp(Number(b.dataset.down), 1));
  box.querySelectorAll('[data-del]').forEach((b) => b.onclick = () => { if (!NAV.active) { NAV.wps.splice(Number(b.dataset.del), 1); renderNavList(); } });
}
function moveWp(i, d) {
  if (NAV.active) return;
  const j = i + d;
  if (j < 0 || j >= NAV.wps.length) return;
  [NAV.wps[i], NAV.wps[j]] = [NAV.wps[j], NAV.wps[i]];
  renderNavList();
}

function updateNavPanel() {
  const set = navSettings();
  setText('navRadiusText', `${set.radius.toFixed(1)} m`);
  setText('navSpeedText', `${set.speed}%`);
  setText('navSteerText', `${set.steer}%`);
  setText('navStopText', `${set.stop.toFixed(2)} m`);
  const modeText = NAV.active ? `${NAV_MODE[NAV.mode]} · ${NAV.paused ? (NAV.auto ? '自动暂停' : '暂停') : '执行中'}` : '待机';
  setText('navMode', modeText, NAV.active ? (NAV.paused ? 'warn' : 'ok') : '');
  setText('navStatus', NAV.status);
  $('navPause').textContent = NAV.paused && !NAV.auto ? '继续' : '暂停';
  $('navAddMode').classList.toggle('active', NAV.adding);
  $('navAddMode').textContent = NAV.adding ? '打点中（单击场地）' : '地图打点';
  const [ex, ey] = NAV.lat && S.world ? latLonToEnu(NAV.lat, NAV.lon) : [NaN, NaN];
  setText('navPos', NAV.lat ? `${ex.toFixed(2)}, ${ey.toFixed(2)} m` : '--');
  setText('navQuality', `${NAV.quality}${NAV.ready ? ' · 可导航' : ' · 不可导航'}`, NAV.ready ? 'ok' : 'warn');
  setText('navHeading', `${fmt(NAV.heading, 1)}° · ${NAV.headingSrc}${NAV.referenced ? '' : '（未锚定）'}`, NAV.referenced ? '' : 'warn');
  const g = NAV.guidance;
  setText('navTargetInfo', g && NAV.active ? `${g.distance.toFixed(1)} m · ${Math.round(g.bearing)}°` : '--');
  setText('navError', g && NAV.active ? `${signed(g.error, 1)}°` : '--');
  setText('navCmd', NAV.active ? `vx ${NAV.cmd.vx} · vy ${NAV.cmd.vy}` : '--');
  const s = NAV.sectors.map((d) => (d === null ? '--' : d.toFixed(2)));
  setText('navSectors', `前 ${s[0]} · 右 ${s[1]} · 后 ${s[2]} · 左 ${s[3]}`,
    NAV.sectors[0] !== null && NAV.sectors[0] <= set.stop ? 'bad' : '');
}

// ------------------------------------------------------------ map overlay
function drawNav(ctx, dpr, sc) {
  if (!S.world) return;
  const pts = NAV.wps.map((w) => latLonToEnu(w.lat, w.lon));
  const radius = Number($('navRadius').value);
  if (pts.length > 1) {
    ctx.setLineDash([6 * dpr, 6 * dpr]);
    ctx.strokeStyle = 'rgba(255,255,255,.35)'; ctx.lineWidth = 1.5 * dpr;
    ctx.beginPath();
    pts.forEach(([x, y], i) => { const [sx, sy] = toScreen(x, y); if (i) ctx.lineTo(sx, sy); else ctx.moveTo(sx, sy); });
    ctx.stroke();
    ctx.setLineDash([]);
  }
  pts.forEach(([x, y], i) => {
    const [sx, sy] = toScreen(x, y);
    const current = NAV.active && NAV.mode === 'WAYPOINT_ROUTE' && i === NAV.idx;
    const done = NAV.active && NAV.mode === 'WAYPOINT_ROUTE' && i < NAV.idx;
    ctx.strokeStyle = current ? 'rgba(255,43,145,.8)' : 'rgba(255,255,255,.18)';
    ctx.setLineDash([3 * dpr, 4 * dpr]); ctx.lineWidth = 1 * dpr;
    ctx.beginPath(); ctx.arc(sx, sy, radius * sc, 0, Math.PI * 2); ctx.stroke(); ctx.setLineDash([]);
    ctx.fillStyle = current ? '#ff2b91' : done ? 'rgba(57,255,136,.85)' : 'rgba(230,240,255,.9)';
    ctx.beginPath(); ctx.arc(sx, sy, 9 * dpr, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = '#050811'; ctx.font = `bold ${10 * dpr}px sans-serif`; ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText(String(i + 1), sx, sy + 0.5 * dpr);
    ctx.textBaseline = 'alphabetic';
  });
  if (NAV.home) {
    const [hx, hy] = latLonToEnu(NAV.home.lat, NAV.home.lon);
    const [sx, sy] = toScreen(hx, hy);
    ctx.strokeStyle = '#39ff88'; ctx.lineWidth = 2 * dpr;
    ctx.strokeRect(sx - 8 * dpr, sy - 8 * dpr, 16 * dpr, 16 * dpr);
    ctx.fillStyle = '#39ff88'; ctx.font = `bold ${10 * dpr}px sans-serif`; ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText('H', sx, sy + 0.5 * dpr); ctx.textBaseline = 'alphabetic';
  }
  // Where the APP logic believes the car is (filtered firmware GPS), and its aim.
  if (NAV.lat) {
    const [px, py] = latLonToEnu(NAV.lat, NAV.lon);
    const [sx, sy] = toScreen(px, py);
    const target = NAV.active ? navTarget() : null;
    if (target) {
      const [tx, ty] = latLonToEnu(target.lat, target.lon);
      const [ex, ey] = toScreen(tx, ty);
      ctx.strokeStyle = 'rgba(255,43,145,.55)'; ctx.lineWidth = 1.5 * dpr;
      ctx.beginPath(); ctx.moveTo(sx, sy); ctx.lineTo(ex, ey); ctx.stroke();
    }
    ctx.strokeStyle = 'rgba(255,176,32,.95)'; ctx.lineWidth = 1.6 * dpr;
    const r = 6 * dpr;
    ctx.beginPath(); ctx.moveTo(sx - r, sy); ctx.lineTo(sx + r, sy); ctx.moveTo(sx, sy - r); ctx.lineTo(sx, sy + r); ctx.stroke();
  }
}

// ------------------------------------------------------------ wiring
function navInit() {
  $('navStart').onclick = () => navStart('WAYPOINT_ROUTE');
  $('navPause').onclick = navTogglePause;
  $('navStopBtn').onclick = () => { if (NAV.active) navStop('任务已手动停止'); };
  $('navHome').onclick = () => navStart('RETURN_HOME');
  $('navAddMode').onclick = () => { NAV.adding = !NAV.adding; };
  $('navSample').onclick = () => { if (!NAV.active) navSampleRoute(); };
  $('navClear').onclick = () => { if (!NAV.active) { NAV.wps = []; NAV.nextId = 1; NAV.idx = -1; renderNavList(); } };
  for (const b of document.querySelectorAll('[data-variant]')) {
    b.onclick = () => {
      if (NAV.active) navStop('切换副板固件，导航已停止');
      if (S.sim && S.sim.nodeVariant !== b.dataset.variant) cmd({ cmd: 'nodeFirmware', variant: b.dataset.variant });
    };
  }
  renderNavList();
  setInterval(updateNavPanel, 200);
}
navInit();
