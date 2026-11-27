# Smart Car Communication Protocol

## 下行控制（APP → 主控 ESP32-S3）

WebSocket `ws://192.168.4.1:80/`，JSON 文本帧：

```json
{"vx":80,"vy":10,"buzzer":0,"mode":0,"emergency_stop":false,"session_id":1234,"command_seq":42}
```

| 字段 | 范围 | 含义 |
|------|------|------|
| vx | -100..100 | 前后速度（当前 APP 约定负=前进，正=后退） |
| vy | -100..100 | 转向（正=右转，负=左转） |
| buzzer | 0/1 | 蜂鸣器开关 |
| mode | 0..N | 控制模式（0=手动） |
| emergency_stop | true/false | `true` 时主板立即锁存急停（车端锁存，见下文） |
| estop_release | true（可省略） | 操作员明确解除急停；仅在解除待确认期间发送 |
| session_id | u32 | APP 控制会话编号，APP 重启时更新 |
| command_seq | u32 | 会话内递增序号，重复和乱序包由主板拒绝 |
| auth_alg | `HMAC-SHA256` | 启用控制认证时携带 |
| auth_hmac | 64 位小写 hex | `HMAC-SHA256(key, nonce + "|" + canonical)` |

### 车端急停锁存（控制协议 v3）

- 任一客户端发送 `emergency_stop:true`，主板立即锁存急停并直接拉低全部
  EN 引脚（不经减速斜坡）。锁存期间电机和蜂鸣器输出强制为零，无论后续帧
  请求什么。
- 只有携带 `estop_release:true` 的帧才能解除锁存。普通的
  `emergency_stop:false` 心跳不会解除，因此第二台手机的例行心跳无法远程
  解除第一台手机的急停。
- `vehicle.emergency_stop_latched` 回传的是车端真实锁存状态。APP 在解除
  请求未被遥测确认前持续携带 `estop_release:true`。
- 旧版 APP 不发送 `estop_release`，搭配本固件时急停只能通过主板重启解除。

### 控制认证（可选）

在 `main_secrets.h` 定义 `SMARTCAR_CONTROL_KEY`（≥16 字符，与 APP 设置中的
控制认证密钥一致）后启用。每个 WebSocket 连接建立时主板单独下发一次挑战：

```json
{"type":"control_auth","control_auth":{"supported":true,"required":true,"nonce":"<32 hex>"}}
```

签名原文 `canonical` 为
`session_id:command_seq:vx:vy:buzzer:mode:emergency_stop:estop_release`，
布尔值写作 `true`/`false`，例如 `123456:7:-60:15:0:0:false:true`。启用后：

- 未签名或签名错误的帧一律拒绝，唯一例外是 `emergency_stop:true`：
  它仍会锁存急停（停车永远被允许），但不会推进序号、驱动电机或解除急停。
- 挑战按连接区分，某连接上录下的签名帧无法在另一连接上重放；同一连接内
  由 `command_seq` 防重放。
- `vehicle.control_auth_required` 回传当前是否强制认证。
- 开关副板 OTA 热点的动作帧同样需要签名，原文为
  `action:<action>:<session_id>:<command_seq>`（例如 `action:node_ota_ap:123456:8`），
  与控制帧共用序号防重放；验证失败时主板回复
  `{"type":"ota_ack","accepted":false,"error":"unauthorized"}`。
- 主板 OTA 上传需要一次性挑战，见下文“OTA（HTTP）”。

### 链路失效保护

`ENABLE_LINK_FAILSAFE=true`：APP 每 100 ms 发送控制心跳；当前非零指令超过
750 ms 未刷新，或当前控制 WebSocket 断开时，主板自行停车。WiFi 丢失、APP
崩溃或被系统杀死时，APP 已无法再发送零速帧，因此必须由车端兜底。

## 上行遥测（主控 → APP，多速率增量帧）

WebSocket 广播，JSON 文本帧：

主板固件 1.6.1 起采用增量遥测：`vehicle`、`imu`、`navigation` 约 30 Hz；
`gps`、`link` 约 10 Hz；`system`、`status_led` 约 1 Hz。`environment`
仍采用“变化即发送 + 1 秒保底刷新”，`lidar` 仅在新扫描到达或连接状态变化时
发送。APP 必须保留未出现在当前帧中的上一份数据，不能把省略字段解释为离线。

主板固件 1.7.0 起，`imu.yaw_referenced` 表示 MPU6050 积分航向已被 GPS 航向锚定
（需以 ≥0.5 m/s 行驶一段）。未锚定前该航向以开机朝向为零点，不是罗盘航向：
`navigation.heading_source` 此时为 `NONE`，APP 导航会先低速直行获取 GPS 航向。

主板固件 1.3.3 起增加 `status_led`，包含 GPIO48 当前状态名称以及实际
RGB 输出值。状态优先级依次为 OTA、低内存、活动控制指令超时、协议不匹配、
副板离线、DHT11 警告、等待 APP、GPS 搜星和系统就绪。首次进入就绪状态时
绿色三脉冲，协议版本不匹配时红紫交替。

链路失效保护和车端急停锁存的规则见上文“下行控制”。

```json
{
  "type":"smartcar_telemetry",
  "gps":{
    "valid":true,
    "latitude":22.6066835,
    "longitude":113.8289120,
    "altitude_m":14.2,
    "speed_mps":5.144,
    "course_deg":90.0,
    "course_valid":true,
    "satellites":19,
    "hdop":0.82,
    "data_fresh":true,
    "altitude_valid":true,
    "antenna_ok":true,
    "node_online":true,
    "gps_errors":0,
    "link_crc_errors":0
  },
  "imu":{
    "valid":true,
    "roll":1.23,
    "pitch":-0.50,
    "yaw_rate":2.10,
    "yaw":89.5,
    "yaw_referenced":true,
    "imu_errors":0
  },
  "navigation":{
    "heading_deg":90.0,
    "heading_source":"GPS",
    "heading_valid":true,
    "altitude_m":14.2
  },
  "lidar":{
    "connected":true,
    "frame_id":1234,
    "timestamp_ms":45678,
    "age_ms":8,
    "speed_dps":2160,
    "frequency_hz":6.0,
    "packet_errors":0,
    "points":[[0.0,1250,210],[2.0,1242,208]]
  },
  "link":{
    "protocol_version":10,
    "message_type":1,
    "node_online":true,
    "age_ms":12,
    "frames_ok":12345,
    "crc_errors":0,
    "sequence_gaps":0,
    "duplicate_frames":0,
    "gps_baud":115200,
    "lidar_dropped_frames":0,
    "imu_calibrated":true
  },
  "vehicle":{
    "speed":80,
    "steering":10,
    "stop":false,
    "mode":0,
    "vl":85,
    "vr":75,
    "emergency_stop_latched":false,
    "control_protocol_version":3,
    "control_auth_required":false,
    "command_valid":true,
    "command_session_id":1234,
    "command_seq":42,
    "command_age_ms":18,
    "motor_driver_ready":true,
    "link_failsafe_enabled":true,
    "pwm_frequency_hz":10000,
    "commands_accepted":1234,
    "commands_rejected":0
  },
  "fw":"1.7.0"
}
```

## OTA（HTTP）

- `GET http://192.168.4.1:8080/version` → `{"fw":"1.7.0","protocol_version":10}`
- `GET http://192.168.4.1:8080/ota/challenge` → `{"required":false}`，或启用控制认证时
  `{"required":true,"nonce":"<32 hex>"}`（一次性，120 秒内有效）
- `GET http://192.168.4.1:8080/update` → 上传表单（启用控制认证后仅提示使用 APP）
- `POST http://192.168.4.1:8080/update` → 固件上传 + 重启。启用控制认证时必须带请求头
  `X-OTA-Auth: HMAC-SHA256(key, nonce + "|ota")`，否则返回 403 `unauthorized`。

### 固件板卡标记（1.7.0+）

两块板的固件各内嵌 `SMARTCAR_FW_TARGET=main;` / `SMARTCAR_FW_TARGET=node;`。
APP 刷写前、主板与副板 OTA 接收时都会扫描该标记，不匹配或缺失即拒绝
（HTTP 500 `wrong_target`），防止把副板固件刷进主板（或反之）后只能 USB 恢复。
因此 1.6.x 及更早的无标记固件不能再通过 OTA 刷入。
- `GET http://192.168.4.1:8080/config` → 当前配置 JSON

## 板间通信（从板 → 主控）

UART 460800 baud 8N1，CRC16 二进制帧：

```
[0xA5][0x5A][ver=10][type][len][payload][crc16 2 bytes]
```

- `type=1`：25Hz GPS、MPU6050、版本和副板内存状态。
- `type=2`：LD14 完整扫描，180 个 2 度分箱；每点包含 `distanceMm` 和
  `confidence`。副板完成厂商 CRC8 校验、角度插值和光学中心修正，主板不再
  重复解析雷达原始字节。

Payload 结构（packed，小端）：

| 偏移 | 类型 | 字段 |
|------|------|------|
| 0 | u32 | uptimeMs |
| 4 | u32 | sequence |
| 8 | u32 | firmwareVersionCode |
| 12 | u32 | heapSizeBytes |
| 16 | u32 | freeHeapBytes |
| 20 | u32 | minFreeHeapBytes |
| 24 | i32 | latitudeE7（度×1e7） |
| 28 | i32 | longitudeE7 |
| 32 | i32 | altitudeMm |
| 36 | i32 | speedMmps |
| 40 | u16 | headingCdeg（0–35999） |
| 42 | i16 | rollCdeg |
| 44 | i16 | pitchCdeg |
| 46 | i16 | yawRateCdegps |
| 48 | u16 | yawCdeg（MPU6050 积分方向角） |
| 50 | u16 | satellites |
| 52 | u16 | gpsErrors |
| 54 | u16 | imuErrors |
| 56 | u16 | gpsHdopCenti |
| 58 | u16 | lidarDroppedFrames |
| 60 | u32 | gpsBaud |
| 64 | u8 | resetReason |
| 65 | u8 | flags（bit0=GPS定位有效，bit1=天线正常，bit2=GPS航向可用，bit3=海拔新鲜，bit4=NMEA新鲜，bit5=IMU有效，bit6=副板OTA AP，bit7=IMU航向已用GPS航向锚定（协议 v10 起；v9 为 IMU 已校准） |

CRC16 覆盖 ver+type+len+payload，多项式 0x1021，初值 0xFFFF。
