# NEON DOMINION 智能车 ESP32 固件

双 ESP32-S3 智能车固件：主板负责四驱运动控制、环境采样、WebSocket 遥测和主板 OTA；副板负责 GPS、MPU6050、LD14 激光雷达采集以及独立 OTA AP。

## 当前版本

- 主板固件：`v1.7.1`
- 副板固件：`v1.7.0`
- 板间协议：`v10`（两块板都须为 1.7.x，否则主板判定副板协议不匹配）
- 主控网络：`CAR-WIFI`，WebSocket `ws://192.168.4.1:80/`
- 板间链路：UART 460800 baud、CRC16 二进制帧

完整逐端子接线、电源拓扑和首次上电步骤见 [`完整接线文档.md`](完整接线文档.md)。

## 系统架构

```text
Android APP
  │ Wi-Fi / WebSocket JSON
  ▼
主板 ESP32-S3（SmartCarMain）
  ├─ 两块 L298N / 四路电机 PWM
  ├─ DHT11、25 V 电压采样模块、蜂鸣器、GPIO48 RGB 状态灯
  ├─ WebSocket 控制与多速率增量遥测
  ├─ HTTP OTA 服务
  └─ UART 460800 / CRC16
       ▲
       │ GPS/IMU 状态帧 + LD14 点云帧 + OTA 控制命令
       ▼
副板 ESP32-S3（GpsImuNode）
  ├─ DX-GP21-A GPS / NMEA
  ├─ MPU6050 姿态融合
  ├─ LD14 UART 点云解析
  └─ 独立 OTA AP
```

## 主板功能

### 四驱控制

- 驱动两块 L298N 和四路直流电机，左右两侧分别混控。
- 差速转向包含转向死区、低速增益、原地转向静摩擦补偿和比例归一化。
- PWM 输出带加减速斜坡、正反转保护间隔、左右电机修正和输出死区。
- 当前 APP/UI 约定：`vx < 0` 前进、`vx > 0` 后退；`vy < 0` 左转、`vy > 0` 右转。
- 急停由主板车端锁存：任一客户端触发后立即停车，只有显式的 `estop_release` 才能解除（详见 `SmartCarMain/PROTOCOL.md`）。

### 遥测与传感器

- 快速层约 30 Hz：车辆输出、IMU 与导航。
- 中速层约 10 Hz：GPS 和板间链路。
- 慢速层约 1 Hz：系统、固件、内存与 GPIO48 状态灯。
- DHT11 采用约 1.2 秒采样周期、有效值缓存和 12 秒离线判定，减少短时丢样造成的“无数据”。
- 25 V 标称电压模块按 30 kΩ/7.5 kΩ 分压计算，并进行 ADC 平滑、异常值抑制和显示稳定处理；ESP32-S3 ADC 为 3.3 V，因此当前安全理论输入上限为 16.5 V。
- 遥测使用固定内存分配器与增量字段发送，降低动态内存碎片和网络积压。

### 网络与 OTA

- 维护 `CAR-WIFI` SoftAP 健康状态，限制接入数量并自动恢复异常 AP。
- WebSocket 命令带 `session_id` 和 `command_seq`，拒绝同一会话内的重复/乱序包。
- 主板 OTA 服务：`http://192.168.4.1:8080/update`。启用控制认证后需先取 `/ota/challenge` 并签名，仅 APP 可升级。
- 两块板固件内嵌 `SMARTCAR_FW_TARGET` 板卡标记，OTA 接收时校验，拒绝刷入另一块板的固件或无标记旧固件。
- `ENABLE_LINK_FAILSAFE=true`：控制心跳中断超过 750 ms 或控制 WebSocket 断开时主板自行停车。
- 可选控制认证：在 `main_secrets.h` 定义 `SMARTCAR_CONTROL_KEY` 后，控制帧和开关副板热点的动作帧都必须携带按连接挑战签名的 HMAC-SHA256。

### GPIO48 状态灯

- 启动阶段逐步点亮，自检完成后进入系统状态显示。
- 支持 OTA、低内存、命令超时、协议不匹配、副板离线、DHT11 警告、等待 APP、GPS 搜星和就绪状态。
- 首次就绪执行绿色三脉冲；GPS 首次定位和新控制命令具有短脉冲反馈；协议不匹配红紫交替。

## 副板功能

### GPS

- 支持 RMC、GGA、VTG 和 TXT NMEA 语句、校验和验证及字段新鲜度判断。
- 默认 115200 baud，并可在候选波特率间自动探测和锁定。
- 输出经纬度、海拔、速度、卫星数、HDOP、天线状态和 GPS 航向。
- GPS 航向仅在定位、速度和航向字段均有效时参与方向融合。

### MPU6050

- 读取六轴原始数据并计算横滚、俯仰、角速度和积分航向角。
- 使用低通、互补融合、静止漂移校正和异常重初始化降低抖动与漂移。
- GPS 航向可靠时对 MPU6050 航向进行缓慢校正；GPS 不可用时保持 IMU 航向输出。
- 只有在至少一次被 GPS 航向锚定后（板间 flags bit7），IMU 航向才作为导航航向；开机朝向为零点的原始积分航向不会用于转向。

### LD14 激光雷达

- LD14 TX 单向连接副板 RX，115200 baud、8N1。
- 完成厂商 CRC8 校验、角度插值、光学中心修正、置信度/邻点异常过滤；
  低置信度大跳变只在孤立出现时丢弃，同一格连续出现即视为真实变化（避免突然出现的近距障碍被永久过滤）。
- 将一周扫描整理为 180 个、每格 2° 的点云，再通过板间二进制帧发送给主板。
- 主板只转发结构化点云，不重复解析 LD14 原始串口字节。

### 副板 OTA AP

- APP 经主板发送板间命令，独立开启或关闭副板 OTA AP。
- 默认 OTA 地址：`http://192.168.5.1:8080`。
- 包含空闲超时、上传状态、版本/协议查询和升级后重启。

## 板间协议

```text
[0xA5][0x5A][protocol=10][type][length][payload][CRC16]
```

- `type=1`：GPS、MPU6050、版本、内存、复位原因与传感器状态。
- `type=2`：LD14 完整扫描点云。
- 反向命令支持开启/关闭副板 OTA AP。
- 主板统计 CRC 错误、序号间隙、重复帧、数据年龄和丢弃雷达帧。
- 完整字段与 JSON 示例见 [`SmartCarMain/PROTOCOL.md`](SmartCarMain/PROTOCOL.md)。

## 关键硬件连接

| 模块 | 主板/副板接口 |
| --- | --- |
| 主副板 UART | 主板 RX GPIO15 ← 副板 TX GPIO15；主板 TX GPIO16 → 副板 RX GPIO16 |
| GPS | 副板 RX GPIO18 ← GPS TX；副板 TX GPIO17 → GPS RX |
| MPU6050 | 副板 SDA GPIO8、SCL GPIO9 |
| LD14 | 副板 RX GPIO4 ← LD14 TX |
| DHT11 | 主板 GPIO2 |
| 25 V 电压模块 | 主板 ADC GPIO3 |
| 蜂鸣器 | 主板 GPIO1 |
| RGB 状态灯 | 主板 GPIO48 |

所有 ESP32、L298N、GPS、MPU6050、LD14、电压模块与电池负极必须共地。GPS 和板间 UART 均按 `TX → RX`、`RX ← TX` 交叉连接。

## 本地私密配置

首次克隆后：

1. `SmartCarMain/main_secrets.example.h` → `SmartCarMain/main_secrets.h`
2. `GpsImuNode/node_secrets.example.h` → `GpsImuNode/node_secrets.h`
3. 在本地文件填写主板 Wi-Fi 与副板 OTA AP 口令。

真实口令文件已由 `.gitignore` 排除，仓库只保留示例模板。

## 工程结构

```text
SmartCarMain/                 主板工程
├─ SmartCarMain.ino          网络、控制循环、遥测调度与 OTA
├─ config.h                  引脚、分压、周期与控制参数
├─ motor_drive.*             L298N 四驱差速与 PWM
├─ environment_sensor.*      DHT11 与电池采样
├─ sensor_node.*             板间帧接收与 CRC16
├─ protocol.*                JSON 命令和增量遥测
├─ status_led.*              GPIO48 状态灯状态机
└─ PROTOCOL.md               完整通信协议

GpsImuNode/                  副板工程
├─ GpsImuNode.ino            采集调度、板间发送与 OTA 命令
├─ node_config.h             引脚、串口与传感器参数
├─ node_sensors.*            GPS、MPU6050 与板间发送
├─ ld14_lidar.*              LD14 点云解析
├─ node_ota.*                独立 OTA AP
└─ sensor_node.h             协议 v10 共享结构（两份需保持一致）
```

## 编译与烧录

两个目录均可分别作为 Arduino 工程打开，目标板为 `esp32:esp32:esp32s3`。先烧录副板，再烧录主板；具体串口以设备管理器的当前枚举结果为准。

仓库不跟踪 BIN、ELF、MAP、构建缓存和烧录参数。发布固件由 OBS/OTA 流程管理。

## 迭代记录

版本历史、升级范围和 APP 真机截图索引见 [`docs/iterations/`](docs/iterations/)。
