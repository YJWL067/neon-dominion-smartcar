# NEON DOMINION 智能车控制 APP

面向 ESP32-S3 四驱智能车的横屏 Android 控制端。界面采用赛博朋克战术座舱风格，集成实时驾驶、遥测、LD14 雷达、AI 推理、导航、动作编程和主副板 OTA 管理。

## 当前版本

- APP：`v1.5.1`（`versionCode 16`）
- 最低系统：Android 7.0 / API 24
- `compileSdk` / `targetSdk`：36
- 技术栈：Kotlin、Jetpack Compose、OkHttp WebSocket、LiteRT、osmdroid + 天地图（地图）、Android 系统定位、华为云 OBS SDK
- 默认车端地址：`ws://192.168.4.1:80/`
- 版本更新记录：[`CHANGELOG.md`](CHANGELOG.md)

完整的架构、协议、OTA、雷达 AI、诊断、构建和故障排查说明见 [`docs/TECHNICAL_GUIDE.md`](docs/TECHNICAL_GUIDE.md)。Android 16 审计见 [`docs/APP_UPGRADE_AUDIT_1.3.0.md`](docs/APP_UPGRADE_AUDIT_1.3.0.md)，自动导航升级见 [`docs/NAVIGATION_UPGRADE_1.4.0.md`](docs/NAVIGATION_UPGRADE_1.4.0.md)，启动动画概览见 [`docs/BOOT_ANIMATION_UPGRADE_1.5.0.md`](docs/BOOT_ANIMATION_UPGRADE_1.5.0.md)，详细实现见 [`docs/BOOT_ANIMATION_TECHNICAL_IMPLEMENTATION_1.5.0.md`](docs/BOOT_ANIMATION_TECHNICAL_IMPLEMENTATION_1.5.0.md)。

## 主要功能

### 驾驶控制

- 十字方向键、圆形摇杆、手机姿态三种控制方式，可在设置中切换并持久化。
- 10%–100% 速度上限、摇杆死区、转向增益和精细驾驶曲线。
- 急停采用 APP 侧锁存：按下立即发送零输出，再次按下解除；解除后不会恢复旧控制量。
- 鸣笛为单次 300 ms 脉冲，松手或急停不会留下持续输出。
- 可选 LD14 障碍物预警或辅助制动，支持前、后、侧向保护距离自定义。

### 动作编程器

- 通过模块化动作块组合前进、后退、转向、等待、鸣笛和循环逻辑。
- 支持参数编辑、单步运行、暂停、继续、停止和流程校验。
- 动作方案保存在应用私有配置中，重启后可恢复。

### 战术主视窗

- 专业姿态 HUD：横滚、俯仰、航向、高度、速度及动态航向刻度。
- 航向来源自动选择：GPS 航向有效时优先使用 GPS，否则使用 MPU6050 积分方向角。
- 四路 PWM 监控：M1–M4 双向输出、百分比、趋势曲线和全局概览。
- LD14 雷达：真实点云、扫描线、自适应距离环、距离配色、比例尺及链路诊断。
- RWR 四象限运动预警：按方向显示风险强度，并与阈值/蜂鸣提示联动。

### 雷达 AI

- 仅采集 LD14 点云，不采集 GPS、IMU 或驾驶姿态数据。
- 点云数据集按 JSONL 保存到应用专属目录。
- 支持导入 LiteRT/TFLite 模型、SHA-256 识别、模型版本展示、回滚与持久化。
- 提供移动障碍物推理、推理进度、置信度、连续命中次数、告警冷却和影子模式。
- 模型训练由 `tools/radar_ai/` 本地工具链完成；APP 负责采集、导入和端侧推理。

### GPS、航点与轨迹

- 显示车辆 GPS 状态、经纬度、卫星数、速度、海拔、航向和数据新鲜度。
- 手机定位使用 Android 系统 GPS（WGS-84，免费、无需 Key、可离线）；地图使用免费的天地图瓦片，与车辆 GPS 坐标系一致。
- 支持保存、排序、删除和选择航点，并可从选中项开始下发连续航点任务。
- 自动导航支持到点半径、独立速度/转向上限、GPS 丢失暂停、LD14 避障优先、暂停/继续和返航。
- 轨迹支持记录、距离统计、本地持久化、地图回放以及基于车辆 WGS84 GPS 的轨迹跟随。

### 遥测与板间协同

- 自动连接和指数退避重连；控制指令带会话 ID 与递增序号。
- 增量解析车速、四路 PWM、电压、DHT11、GPS、MPU6050、LD14、内存和板间链路状态。
- 右侧遥测区可滑动查看 GPS、板间协同、系统事件和实时 JSON 数据链。
- JSON 数据链显示 RX/TX 帧、来源、序号、时间、字节长度、吞吐率、延迟、CRC、累计流量和 APP→主板→副板双向拓扑粒子流。
- 右侧信息区扩展为四页：定位与协同、实时 JSON、ESP 主副板性能、诊断与遥测记录。
- 性能页保留最近 60 秒主/副板内存、链路延迟、CRC 增量和 JSON RX/TX 速率曲线，并统计当前值与窗口峰值；诊断页记录状态异常和恢复事件。
- 支持以 500 ms 周期录制遥测，并导出 CSV/JSON 到 `Downloads/NeonDominion/`。
- 顶部状态栏显示连接、AI、航点、轨迹、Wi-Fi RSSI、固件/协议版本及 APP 运行时间。

### OTA 与 OBS

- 主板 OTA：通过 `192.168.4.1:8080` 上传固件。
- 副板 OTA：APP 先通过板间命令开启独立 OTA AP，再连接 `192.168.5.1:8080` 完成升级，并可独立关闭 AP。
- 支持选择本地 BIN，或从华为云 OBS 私有桶读取签名清单并下载固件。
- 升级流程包含目标核对、SHA-256 校验、电量检查、传输进度、重启等待和版本回读确认。
- OBS 连通性测试会区分网络异常、签名异常和对象不存在。

### 启动自检与视觉系统

- 多阶段中文自检动画：控制核心、无线通信、主控单元、协同副板和传感器阵列。
- 动态欧拉角数学模型、主副板能量链路、DHT11/MPU6050/GPS 专属波形及成功/警告/故障状态。
- 自检完成后显示“系统就绪”脉冲，并以分层展开动画进入主界面。
- 布局针对横屏和紧凑高度进行响应式压缩，关键文本使用单行省略避免裁切。

## 通信协议

下行控制示例：

```json
{
  "vx": -60,
  "vy": 20,
  "buzzer": 0,
  "mode": 0,
  "emergency_stop": false,
  "session_id": 1234,
  "command_seq": 42
}
```

- `vx`：`-100..100`，当前 UI 约定负值前进、正值后退。
- `vy`：`-100..100`，负值左转、正值右转。
- APP 对遥测采用增量合并；当前帧未出现的字段保留上一份有效值。
- 完整协议见固件仓库 `SmartCarMain/PROTOCOL.md`，LD14 数据集格式见 [`RADAR_DATASET_PROTOCOL.md`](RADAR_DATASET_PROTOCOL.md)。

## 本地安全配置

本地配置：

1. `tianditu-secrets.properties.example` → `tianditu-secrets.properties`（天地图免费“服务端”Key）
2. OBS 永久 AK/SK（建议专用 IAM 子用户、仅授权固件目录）在APP的“OTA升级”页输入，由AndroidKeyStore加密保存，不编入APK。
3. 副板 OTA 热点密码在APP“设置 → 副板热点密码”中输入并加密保存，不再通过 `vehicle-secrets.properties` 编入APK。

天地图 Key、OTA密码、签名文件和 `local.properties` 均被 `.gitignore` 排除。OBS AK/SK 只保存在APP加密存储中，不得写入源码或构建配置。

## 构建

使用 Android Studio 打开仓库，完成 Gradle Sync 后运行 `app`；也可在项目根目录执行：

```bash
./gradlew assembleDebug --no-daemon
```

调试 APK：`app/build/outputs/apk/debug/app-debug.apk`

## 目录

- `app/src/main/java/com/smartcar/control/MainActivity.kt`：通信状态、遥测解析、导航、OTA、雷达 AI 与主 UI。
- `app/src/main/java/com/smartcar/control/ActionProgrammer.kt`：模块化动作编程器。
- `app/src/main/java/com/smartcar/control/ObsConfig.kt`：OBS 桶、区域和对象路径配置。
- `app/src/main/java/com/smartcar/control/SecureSecrets.kt`：Android Keystore 加密密钥存储。
- `tools/radar_ai/`：LD14 模拟数据、训练和模型导出工具。
- `cloud/`：OBS 固件清单与云端辅助脚本。
- `docs/iterations/`：Git 迭代记录、代码审计图和真机 UI 截图。
