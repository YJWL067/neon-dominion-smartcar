'use strict';
// Guided demos: each one drives the car through the firmware's real WebSocket
// (same frames as the APP), injects faults through the platform, and narrates
// what the firmware does, step by step, in a caption over the map.
const DEMO = { running: null, abort: false };

class DemoAbort extends Error {}
function sleep(ms) {
  return new Promise((resolve, reject) => {
    const start = performance.now();
    const tick = () => {
      if (DEMO.abort) return reject(new DemoAbort());
      if (performance.now() - start >= ms) return resolve();
      setTimeout(tick, 50);
    };
    tick();
  });
}
async function until(pred, timeoutMs) {
  const start = performance.now();
  while (performance.now() - start < timeoutMs) {
    if (DEMO.abort) throw new DemoAbort();
    if (pred()) return (performance.now() - start);
    await sleep(50);
  }
  return -1;
}
const drive = (vx, vy = 0) => { S.demoCmd = { vx, vy }; };
const wheelsStopped = () => S.sim && S.sim.car.wheels.every((w) => w[0] < 0.001);
const showTab = (name) => document.querySelector(`#tabs button[data-tab="${name}"]`).click();
function headingDiff(a, b) { return ((b - a + 540) % 360) - 180; }

function caption(title, steps) {
  $('caption').classList.remove('hidden');
  $('capTitle').textContent = title;
  $('capSteps').innerHTML = steps.map(() => '<i></i>').join('');
}
function say(stepIndex, text) {
  $('capText').textContent = text;
  [...$('capSteps').children].forEach((el, i) => { el.className = i < stepIndex ? 'done' : i === stepIndex ? 'now' : ''; });
}

const DEMOS = [
  {
    id: 'failsafe', title: '链路失效保护', tag: '安全',
    text: 'APP 崩溃或 Wi-Fi 断开时发不出零速帧，主板必须自己停车。',
    steps: [
      ['以 50% 速度前进，网页每 100 ms 发一次控制心跳', async () => { drive(-50); await sleep(2200); }],
      ['模拟 APP 崩溃：网页停发心跳，最后一帧还是“前进”', async () => {
        $('pauseHeartbeat').checked = true;
        const last = S.lastSendAt;
        await until(wheelsStopped, 3000);
        return `主板自行停车：页面在最后一帧之后约 ${Math.round(performance.now() - last)} ms 看到 PWM 归零（含页面刷新延迟；自动测试精确测得 752 ms，COMMAND_TIMEOUT_MS = 750）`;
      }],
      ['看左侧横幅和主板页曲线：PWM 掉到 0，车速归零', async () => { await sleep(3000); }],
      ['恢复心跳，控制权回到网页', async () => { drive(0); $('pauseHeartbeat').checked = false; await sleep(1500); }],
    ],
  },
  {
    id: 'estop', title: '车端急停锁存', tag: '安全',
    text: '急停在主板上锁存：普通心跳解除不了，只有明确的 estop_release 才行。',
    steps: [
      ['前进中', async () => { drive(-55); await sleep(2000); }],
      ['按下急停：emergency_stop:true', async () => {
        estop();
        const t = await until(wheelsStopped, 1000);
        return `四路 EN 引脚立即拉低，不走减速斜坡（页面约 ${Math.max(1, Math.round(t))} ms 后看到，含刷新间隔；自动测试精确测得 1 ms）`;
      }],
      ['继续推杆，并发送 emergency_stop:false 的普通心跳', async () => {
        S.estop = false; S.release = false; drive(-55);
        await sleep(2500);
        return wheelsStopped() ? '电机仍然是 0：锁存不会被普通心跳解除（第二台手机也解除不了）' : '注意：车动了';
      }],
      ['发送 estop_release:true 解除', async () => {
        release();
        await until(() => S.tel.vehicle && S.tel.vehicle.emergency_stop_latched === false, 2000);
        await sleep(1800);
        return '锁存解除，车按新的指令起步';
      }],
      ['停车', async () => { drive(0); await sleep(1200); }],
    ],
  },
  {
    id: 'node', title: '副板掉线与板间 CRC', tag: '板间协议',
    text: '拔掉主副板之间的 460800 波特率 UART，再注入比特翻转。',
    steps: [
      ['拔掉板间 UART', async () => {
        showTab('node');
        cmd({ cmd: 'fault', name: 'boardLinkCut', value: true });
        const t = await until(() => S.tel.link && S.tel.link.node_online === false, 3000);
        return `${(t / 1000).toFixed(2)} s 后判定副板离线（NODE_TIMEOUT 500 ms），GPS / IMU 标记无效，状态灯 NODE_OFFLINE`;
      }],
      ['保持离线，观察状态灯与横幅', async () => { await sleep(2500); }],
      ['插回 UART', async () => {
        cmd({ cmd: 'fault', name: 'boardLinkCut', value: false });
        const t = await until(() => S.tel.link && S.tel.link.node_online, 3000);
        return `${(t / 1000).toFixed(2)} s 后副板重新在线`;
      }],
      ['注入比特翻转：每字节 0.08% 概率翻转 1 位', async () => {
        const before = S.tel.link ? S.tel.link.crc_errors : 0;
        cmd({ cmd: 'fault', name: 'boardLinkNoise', value: 0.0008 });
        await sleep(4500);
        cmd({ cmd: 'fault', name: 'boardLinkNoise', value: 0 });
        const after = S.tel.link ? S.tel.link.crc_errors : 0;
        return `CRC16 拦截了 ${after - before} 个坏帧，链路始终在线，坏数据没有进入主板`;
      }],
    ],
  },
  {
    id: 'imu', title: 'MPU6050 校准', tag: '传感器',
    text: '停车后发送 imu_calibrate，副板采 3 s 静止数据，算出陀螺零偏和安装倾角并写入 NVS。',
    steps: [
      ['停车并发送 imu_calibrate 动作帧', async () => {
        showTab('node'); drive(0); await sleep(1000); sendAction('imu_calibrate');
        await until(() => S.imuCal && S.imuCal.state === 'running', 2000);
      }],
      ['副板采样中：需要连续 150 个静止样本（50 Hz）', async () => {
        await until(() => S.imuCal && (S.imuCal.state === 'ok' || S.imuCal.state === 'failed'), 12000);
        const c = S.imuCal || {};
        if (c.state !== 'ok') return `校准失败：${c.error || '未知'}`;
        const tb = 0.018 * (S.sim.imu.temp - 25);
        const truth = S.sim.imu.bias.map((b) => (b + tb).toFixed(3)).join(', ');
        return `零偏 ${c.gyro_bias_dps.map((b) => b.toFixed(3)).join(', ')} °/s（真值 ${truth}）；安装倾角 ${c.level_roll.toFixed(2)}° / ${c.level_pitch.toFixed(2)}°`;
      }],
      ['校准后姿态读数回到 0°，结果已存进副板 NVS，重启后仍然有效', async () => { await sleep(4000); }],
    ],
  },
  {
    id: 'gps', title: 'GPS 遮挡与恢复', tag: '传感器',
    text: '把车“开进室内”：NMEA 语句变成无定位，固件超时后标记无效。',
    steps: [
      ['遮挡卫星信号', async () => {
        showTab('node');
        cmd({ cmd: 'fault', name: 'gpsBlocked', value: true });
        const t = await until(() => S.tel.gps && S.tel.gps.valid === false, 6000);
        return `${(t / 1000).toFixed(1)} s 后 gps.valid = false，状态灯切到 GPS_SEARCHING，航点导航会自动暂停`;
      }],
      ['保持遮挡', async () => { await sleep(2500); }],
      ['回到室外：模块约 2 s 热启动', async () => {
        cmd({ cmd: 'fault', name: 'gpsBlocked', value: false });
        const t = await until(() => S.tel.gps && S.tel.gps.valid, 8000);
        return `${(t / 1000).toFixed(1)} s 后重新定位`;
      }],
    ],
  },
  {
    id: 'lidar', title: 'LD14 点云与行人', tag: '雷达',
    text: '对照真实射线和固件解析出的点云，看行人从车前走过。',
    steps: [
      ['把车放到行人路线旁，打开真实射线', async () => {
        cmd({ cmd: 'teleport', x: 11.5, y: 4.6, h: 0 });
        $('showRays').checked = true; $('showLidar').checked = true;
        $('follow').checked = true; S.view.s = 70;
        await sleep(1500);
      }],
      ['粉色是真实射线，彩色点是固件解析的点云：CRC8、光学中心修正、闪点过滤都在副板固件里完成', async () => { await sleep(5000); }],
      ['行人从车前经过：近处的点变成红色，HUD 显示最近障碍距离', async () => {
        await until(() => { const n = S.tel.lidar && S.tel.lidar.points; return n && n.some((p) => p[1] < 1800 && (p[0] < 40 || p[0] > 320)); }, 15000);
        await sleep(3500);
      }],
      ['恢复视图', async () => { $('showRays').checked = false; $('follow').checked = false; fitView(); await sleep(800); }],
    ],
  },
  {
    id: 'nav', title: '航点自动导航', tag: '导航',
    text: '加载示例航线，APP 的导航算法只用固件上报的 GPS、航向和 LD14 绕场一圈（使用航向修正预览版副板）。',
    steps: [
      ['副板换成航向修正版（仿真预览）：原版的 MPU6050 航向积分方向相反，导航转弯时会原地打转', async () => {
        showTab('nav');
        DEMO.variantBefore = S.sim.nodeVariant;
        if (S.sim.nodeVariant !== 'yawfix') {
          cmd({ cmd: 'nodeFirmware', variant: 'yawfix' });
          await until(() => S.sim.nodeVariant === 'yawfix', 3000);
          await sleep(800);
          await until(() => S.tel.link && S.tel.link.node_online && S.tel.gps && S.tel.gps.valid, 15000);
        }
      }],
      ['回到起点，加载 7 个航点的示例航线', async () => {
        // Keep the current heading: a teleport that rotated the car would leave
        // the MPU6050's integrated yaw behind, which no real car can do.
        cmd({ cmd: 'teleport', x: 4, y: 7.5 });
        await sleep(1200);
        if (NAV.active) navStop('演示重新开始');
        navSampleRoute(); fitView();
        await sleep(1500);
      }],
      ['开始任务：航向未锚定时先低速直行，让副板用 GPS 航迹锚定 MPU6050', async () => {
        S.demoCmd = null;
        navStart('WAYPOINT_ROUTE');
        await until(() => NAV.idx >= 1 || !NAV.active, 30000);
      }],
      ['逐个到点：粉线是 APP 当前的瞄准方向，橙色十字是 APP 估计的位置（滤波后的固件 GPS）', async () => {
        await until(() => NAV.idx >= 3 || !NAV.active, 60000);
      }],
      ['行人挡在前方 0.45 m 内时雷达优先暂停，走开后自动继续', async () => {
        await until(() => !NAV.active, 150000);
        if (NAV.active) navStop(`演示时间到，任务停在 ${navTargetLabel()}`);
        return NAV.status;
      }],
      ['演示结束，副板换回原版固件', async () => {
        if (DEMO.variantBefore === 'original') cmd({ cmd: 'nodeFirmware', variant: 'original' });
        await sleep(1500);
      }],
    ],
  },
  {
    id: 'heading', title: '航向积分方向（仿真发现）', tag: '待实车核对',
    text: '原地转向时只有 MPU6050 在提供航向，固件的积分方向与真实转向相反。',
    steps: [
      ['直行 4 s：副板用 GPS 航迹锚定 MPU6050 航向', async () => {
        showTab('node');
        cmd({ cmd: 'teleport', x: 3, y: 13.5, h: 90 });
        await sleep(1000);
        drive(-80); await sleep(4000); drive(0); await sleep(1800);
        return `锚定完成：固件航向 ${fmt(S.tel.navigation.heading_deg, 1)}°，真实 ${fmt(S.sim.car.h, 1)}°`;
      }],
      ['原地右转约 90°（没有 GPS 航迹，只靠 MPU6050 积分）', async () => {
        DEMO.h0 = S.sim.car.h; DEMO.f0 = S.tel.imu.yaw;
        drive(0, 60); await sleep(700); drive(0); await sleep(1800);
      }],
      ['对比', async () => {
        const truth = headingDiff(DEMO.h0, S.sim.car.h), fwTurn = headingDiff(DEMO.f0, S.tel.imu.yaw);
        await sleep(200);
        return `真实航向变化 ${signed(truth, 1)}°，固件 imu.yaw 变化 ${signed(fwTurn, 1)}°。` +
          (truth * fwTurn < 0 ? 'MPU6050 正面朝上时 gz>0 是左转，固件按右转为正积分，需要在实车上核对安装方向。' : '方向一致。');
      }],
      ['看副板页曲线：绿线（真值）和橙线（固件）方向相反', async () => { await sleep(5000); }],
    ],
  },
];

async function runDemo(def) {
  if (DEMO.running) return;
  if (!S.fwOk) { toast('还没连上主板，稍等几秒再试', 'warn'); return; }
  DEMO.running = def.id; DEMO.abort = false;
  renderDemos();
  if (!$('takeControl').checked) $('takeControl').click();
  $('pauseHeartbeat').checked = false;
  if (S.estop) release();
  S.demoCmd = { vx: 0, vy: 0 };
  caption(`演示：${def.title}`, def.steps);
  try {
    for (let i = 0; i < def.steps.length; i++) {
      const [text, fn] = def.steps[i];
      say(i, text);
      const result = await fn();
      if (result) { say(i, `${text} —— ${result}`); await sleep(2600); }
    }
    say(def.steps.length, '演示结束');
  } catch (e) {
    if (!(e instanceof DemoAbort)) { console.error(e); say(0, `演示出错：${e.message}`); }
    else say(0, '演示已停止');
    if (def.id === 'nav' && NAV.active) navStop('演示已停止');
  } finally {
    if (def.id === 'nav' && NAV.active) navStop('演示已停止');
    S.demoCmd = null;
    $('pauseHeartbeat').checked = false;
    for (const f of ['boardLinkCut', 'gpsBlocked']) if (S.sim && S.sim.faults[f]) cmd({ cmd: 'fault', name: f, value: false });
    if (S.sim && S.sim.faults.boardLinkNoise > 0) cmd({ cmd: 'fault', name: 'boardLinkNoise', value: 0 });
    DEMO.running = null;
    renderDemos();
    setTimeout(() => { if (!DEMO.running) $('caption').classList.add('hidden'); }, 4000);
  }
}

function renderDemos() {
  const box = $('demoList');
  box.innerHTML = '';
  for (const d of DEMOS) {
    const el = document.createElement('div');
    el.className = 'demo' + (DEMO.running === d.id ? ' running' : '');
    el.innerHTML = `<h4>${d.title}<span class="tag">${d.tag}</span></h4><p>${d.text}</p>`;
    const b = document.createElement('button');
    b.textContent = DEMO.running === d.id ? '进行中' : '开始';
    b.disabled = !!DEMO.running;
    b.onclick = () => runDemo(d);
    el.appendChild(b);
    box.appendChild(el);
  }
}
$('capStop').onclick = () => { DEMO.abort = true; };
renderDemos();
