# NEON DOMINION 技术与使用手册

本文档描述 Android 控制端的当前实现、运行方式、数据链路、雷达与 AI、导航、OTA、诊断和安全配置。它面向继续开发、现场调试和后续维护人员。

> 当前 APP 版本：`1.5.1`（`versionCode 16`）  
> Android：最低 API 24，`compileSdk` / `targetSdk` 36  
> 默认主板地址：`ws://192.168.4.1:80/`

启动自检动画的状态机、数学模型、响应式布局、安全边界与真机验证详见 [`BOOT_ANIMATION_TECHNICAL_IMPLEMENTATION_1.5.0.md`](BOOT_ANIMATION_TECHNICAL_IMPLEMENTATION_1.5.0.md)。

## 1. 系统范围

NEON DOMINION 是 ESP32-S3 四驱智能车的横屏控制终端。系统由三部分组成：

- Android APP：交互、控制、遥测展示、记录、导航、OTA、雷达 AI 推理。
- ESP32-S3 主板：接收控制命令，驱动电机，采集电压和 DHT11，并转发板间数据。
- ESP32-S3 副板：采集 GPS、MPU6050 和 LD14，通过板间协议向主板发送数据，并提供独立 OTA AP。

```mermaid
flowchart LR
    APP[Android APP] <-->|WebSocket JSON| MAIN[ESP32-S3 主板]
    MAIN <-->|板间 UART 协议| NODE[ESP32-S3 副板]
    MAIN --> MOTOR[四路电机驱动]
    MAIN --> ENV[电压 / DHT11]
    NODE --> GPS[GPS]
    NODE --> IMU[MPU6050]
    NODE --> LIDAR[LD14]
    APP <-->|HTTPS 签名请求| OBS[华为云 OBS]
    APP --> MAP[天地图瓦片 / 系统 GPS]
```

## 2. 技术栈

| 层级 | 实现 |
| --- | --- |
| UI | Kotlin、Jetpack Compose、Material 3、Canvas 自绘图表 |
| 状态管理 | `TelemetryViewModel`、Compose observable state |
| 车端通信 | OkHttp 5.4 WebSocket、JSON 增量遥测 |
| 雷达推理 | LiteRT 2.2，TFLite 模型 |
| 地图与定位 | osmdroid 地图控件 + 天地图 WMTS 瓦片；Android 系统 LocationManager 定位（均免费） |
| 云固件 | 华为云 OBS Android SDK |
| 本地安全 | Android Keystore + 加密配置存储 |
| 最低/目标系统 | Android 7.0（API 24）/ Android 16（API 36） |

## 3. 代码结构

| 路径 | 职责 |
| --- | --- |
| `app/src/main/java/com/smartcar/control/MainActivity.kt` | APP 入口、连接状态机、遥测解析、导航、OTA、雷达 AI、主界面与图表 |
| `app/src/main/java/com/smartcar/control/ActionProgrammer.kt` | 模块化动作编辑、校验、执行和持久化 |
| `app/src/main/java/com/smartcar/control/ObsConfig.kt` | OBS Endpoint、桶名、区域和固件对象前缀 |
| `app/src/main/java/com/smartcar/control/SecureSecrets.kt` | Keystore 加密密钥存储与运行时凭证管理 |
| `app/src/main/res/drawable/` | 顶部状态栏矢量图标 |
| `tools/radar_ai/` | LD14 模拟数据生成、YOLOv8 训练、导出及训练结果 |
| `RADAR_DATASET_PROTOCOL.md` | LD14 点云采集文件格式 |
| `OBS_DIRECT_SETUP.md` | OBS 直接访问配置说明 |
| `docs/iterations/` | 迭代审计、真机截图和视觉验证记录 |

`MainActivity.kt` 当前同时承载状态层和大量 Compose 视图，便于快速联调，但后续建议按 `data / domain / ui / feature` 拆分，降低单文件复杂度。

## 4. APP 启动与连接流程

1. APP 强制横屏并进入系统自检动画。
2. 自检页以模拟欧拉角驱动中央数学模型动画，同时显示主板、副板、DHT11、MPU6050、GPS 和板间协议状态。
3. 自检完成后分层展开进入驾驶界面。
4. APP 自动尝试连接 `192.168.4.1` 的 WebSocket 服务。
5. 连接失败时采用延迟重连，不恢复上一次非零控制量。
6. 连接成功后持续发送控制心跳并增量合并遥测。
7. 页面销毁或连接关闭时将控制量归零并释放连接资源。

连接小车 AP 后，AP 本身可以没有互联网。车辆控制通过局域网继续工作；手机定位优先使用 GNSS，地图联网瓦片、OBS 和在线搜索则需要手机系统能够同时使用移动数据。

## 5. 驾驶控制

### 5.1 控制方式

- 十字方向键：适合固定方向和低速调试。
- 圆形摇杆：同时输出纵向 `vx` 与横向 `vy`。
- 手机姿态：根据手机倾角映射行驶方向，包含中立区和幅度限制。

控制方式、速度上限、摇杆死区和转向增益均会持久化。速度上限范围为 10%–100%。

### 5.2 下行控制帧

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

| 字段 | 含义 |
| --- | --- |
| `vx` | 纵向控制，范围 `-100..100`；当前约定负值前进、正值后退 |
| `vy` | 横向控制，范围 `-100..100`；负值左转、正值右转 |
| `buzzer` | 蜂鸣器脉冲状态 |
| `mode` | 控制模式 |
| `emergency_stop` | APP 急停锁存状态 |
| `session_id` | 当前连接会话标识，防止旧会话命令误执行 |
| `command_seq` | 单调递增命令序号，用于识别乱序或重复帧 |

急停按下时 APP 立即输出零控制量，并阻止新的移动信号；再次按下仅解除锁存，不自动恢复旧速度。鸣笛是一次约 300 ms 的脉冲。

## 6. 主界面布局

主界面采用响应式三列布局：左侧驾驶控制，中间战术主视窗，右侧遥测与诊断。紧凑屏幕会减小间距和字号，并对不可扩展文本使用单行省略，避免裁切。

### 6.1 中部战术主视窗

- HUD：横滚、俯仰、航向、速度与高度。
- PWM：四路电机的方向、百分比和历史趋势。
- LD14：真实点云、扫描线、余辉、自适应距离环、距离颜色和动态比例尺。
- RWR：四象限运动变化强度和阈值预警。

航向策略为：有效 GPS 航向优先；GPS 航向缺失或过期时使用 MPU6050 方向角。

雷达距离范围使用带回滞的自动量程。目标突然变远时立即扩大量程；目标变近时延迟收缩，减少量程来回跳变。点云仅在扫描线经过后显示，并保留短时余辉以提升真实扫描观感。

### 6.2 右侧四页信息区

整栏可左右滑动：

1. 定位与协同：GPS、板间链路和系统事件。
2. 实时 JSON：RX/TX 帧、序号、时间、方向、来源、字节长度、吞吐率、延迟、CRC、累计流量，以及 APP→主板→副板双向拓扑粒子流。显示队列最多保存 12 帧，上行高频数据以 90 ms 为最小可视刷新周期，避免雷达包触发整栏高频重组。
3. ESP 性能：主板/副板内存、链路年龄、JSON 速率和最近 60 秒趋势。
4. 诊断记录：自动故障事件、遥测录制、CSV/JSON 导出和日志清理。

页码和滑动提示显示在栏标题内。每页保持同一容器尺寸，切换时不会影响左右两列布局。

## 7. 遥测解析与数据新鲜度

APP 对上行 JSON 使用增量合并：某帧没有出现的字段保留上一份有效值，避免 DHT11、GPS 等低频字段在两帧之间闪回“无数据”。UI 还会根据最后更新时间判断数据是否过期。

主要数据类别：

- 驱动：左右轮、M1–M4 PWM、方向和驱动初始化状态。
- 环境：电池电压、温度、湿度、DHT11 错误计数。
- 姿态：横滚、俯仰、MPU 航向和滤波状态。
- GPS：经纬度、卫星数、速度、海拔、航向和定位有效性。
- LD14：点云、转速、点数、帧龄和包错误。
- 系统：主副板堆内存、运行时间、协议版本和板间链路年龄。

## 8. 性能监控与自动诊断

性能快照每 500 ms 更新一次，内存中保留最近 120 个样本，即约 60 秒趋势。ESP 性能页分别绘制主/副板内存占用、板间延迟、CRC 新增错误和 JSON RX/TX 速率曲线，并显示当前值和窗口峰值；CRC 同时保留累计总数。诊断日志最多保留 100 条，最新事件位于顶部。

内存统计只接纳带有效堆容量的遥测，避免设备离线或字段缺失时被误判为 100% 占用。CRC 使用每个 500 ms 周期的增量绘图，因此突发串口干扰会形成清晰尖峰，而不是只显示单调递增的累计线。

当前自动检测条件：

| 检测项 | 触发条件 |
| --- | --- |
| 副板离线 | APP 已连接主板，但副板遥测离线或超时 |
| PWM 驱动异常 | 控制协议支持状态反馈且电机驱动未就绪 |
| DHT11 异常 | 连续读取失败至少 3 次 |
| 主板低内存 | 可用堆内存低于总堆的 15% |
| 副板低内存 | 可用堆内存低于总堆的 15% |
| 板间高延迟 | 副板在线且链路年龄超过 500 ms |
| 雷达数据错误 | LD14 数据包错误累计值大于 0 |

状态首次异常时写入 WARN/ERROR；恢复时写入 INFO，避免每个遥测周期重复刷屏。

## 9. 遥测录制与导出

在右侧第 4 页可启动录制。录制期间每 500 ms 保存一条样本，最多 20,000 条，达到上限后丢弃最旧样本。

记录字段包括：时间戳、电压、温湿度、左右 PWM、经纬度、航向、主副板可用内存、板间链路年龄和雷达点数。

停止录制会自动导出 CSV 和 JSON：

- Android 10 及以上：`Downloads/NeonDominion/`
- Android 9 及以下：APP 专属外部下载目录
- 文件基名：`neon_telemetry_yyyyMMdd_HHmmss`

导出工作在单线程 I/O 执行器中，不阻塞 Compose 主线程。

## 10. LD14 雷达与 RWR

LD14 连接副板，由副板完成 UART 数据包解析并把标准化点云发送给主板/APP。APP 不应直接把雷达串口接到手机。

雷达视图包含：

- 顺时针扫描线与扫描扇形。
- 按扫描角度逐步揭示点云，不进行整帧突变刷新。
- 点云余辉和距离分级颜色。
- 自动距离环与同步比例尺。
- 0°/90°/180°/270°方位标记。
- 点数、转速、帧延迟、CRC/包错误和点率诊断。

RWR 将连续帧按前、右、后、左四个象限比较，显示相对运动变化。当象限强度超过阈值时进入预警状态；是否联动蜂鸣或辅助制动由用户设置决定。

## 11. 雷达 AI 工作流

APP 只采集 LD14 数据，不采集 GPS、MPU6050 或驾驶姿态。

```mermaid
flowchart LR
    CAP[APP 采集真实点云] --> JSONL[JSONL 数据集]
    JSONL --> TRAIN[PC 端 YOLOv8 训练]
    TRAIN --> EXPORT[导出 TFLite]
    EXPORT --> IMPORT[APP 导入模型]
    IMPORT --> INFER[LiteRT 端侧推理]
    INFER --> WARN[移动障碍预警]
```

推荐流程：

1. 在 AI 页面采集真实 LD14 帧。
2. 使用 `tools/radar_ai/` 清洗、标注并训练；模拟数据仅用于打通流程，不代替真实数据验证。
3. 导出与 APP 输入尺寸、输出张量约定一致的 TFLite 模型。
4. 在 APP 中导入模型并核对文件名、SHA-256 和版本号。
5. 先使用影子模式，仅记录推理结果。
6. 调整置信阈值、连续命中帧数和告警冷却。
7. 完成实车验证后再启用预警联动。

训练成功后的原始采集数据不会在未经确认的情况下自动删除；模型升级应先验证、保留回滚版本，再按数据保留策略清理。

## 12. GPS、航点与轨迹

- 车辆 GPS 提供 WGS-84 坐标、卫星数、速度、海拔和航向。
- 手机定位来自 Android 系统 GNSS/网络定位，地图为天地图（CGCS2000，与 WGS-84 一致），全链路统一为 WGS-84，无需 GCJ-02 纠偏。旧版本保存的 GCJ02 航点/轨迹仅在显示时转换。
- 航点支持添加当前位置、选择、排序和删除；任务从选中航点开始，按列表顺序连续执行。
- 导航闭环由 APP 根据车辆 WGS84 GPS、当前航向与目标方位计算速度/转向，并继续经过统一控制整形与发送出口。
- 到点半径、最大速度、最大转向可独立设置；GPS 超时或强制雷达避障链路失效时输出归零并暂停，条件恢复后自动继续。
- 任务支持用户暂停/继续、结束和返回任务起点；返航点在首次启动自动任务时记录。
- 轨迹支持开始、暂停、结束、距离统计、持久化、地图回放和轨迹跟随。旧版 GCJ02 轨迹只用于显示，自动跟随仅接受 WGS84 轨迹。

连接无互联网的车辆 AP 时：

- 车控 WebSocket 使用车辆 Wi-Fi 局域网。
- 手机位置优先使用手机 GNSS，因此即使 AP 无网络也能更新经纬度。
- 地图新瓦片、OBS 下载需要移动数据或其他可联网通道；已浏览过的瓦片缓存在本地，可离线显示。
- Android 可能需要关闭“自动切换 Wi-Fi”限制，并允许 APP 定位权限和移动数据并行访问。

## 13. OTA 与 OBS

### 13.1 主板 OTA

主板通道使用 `CAR-WIFI · 192.168.4.1`。APP 可选择本地固件或 OBS 固件，执行校验后上传到车端 OTA 服务。

### 13.2 副板 OTA AP

APP 先通过主板控制链请求副板开启 `CAR-NODE-OTA`，然后请求 Android 连接 `192.168.5.1` 的副板 AP。Android 10 及以上首次切换网络时会显示系统确认框。升级完成后应关闭 AP 并恢复主板连接。

### 13.3 固件对象

OBS 固件前缀为 `智能车固件/`。常规 Arduino OTA 只需要应用镜像，例如：

- 主板：`SmartCarMain.ino.bin`
- 副板：`GpsImuNode.ino.bin`

`bootloader.bin`、`partitions.bin` 和 `merged.bin` 用于完整串口烧录或恢复，不应作为普通应用 OTA 包上传。

私有桶返回 HTTP 403 通常表示请求未签名或凭证权限不足。APP 必须使用 OBS SDK 签名访问，不能把对象 HTTPS 地址当作公开下载地址直接请求。

## 14. 本地安全配置

仓库仅提交非敏感模板。构建期配置与运行期凭证分离：

| 模板 | 本地文件 | 配置项 |
| --- | --- | --- |
| `tianditu-secrets.properties.example` | `tianditu-secrets.properties` | `TIANDITU_KEY` |

OBS 永久 AK/SK 与副板 OTA 热点密码均在APP内输入，由AndroidKeyStore加密保存，不进入APK。

安全注意事项：

- 不提交 AK/SK、API Key、Wi-Fi 密码、签名文件、`local.properties` 或生成 APK。
- 已在聊天、截图或 Git 历史中暴露的长期密钥必须在云平台撤销并重新生成。
- 长期密钥绝不内置进 APK；APP 内保存的 OBS 永久 AK/SK 应来自仅授权固件目录的专用 IAM 子用户，手机丢失时立即在控制台停用。
- 发布构建启用 R8 混淆和资源裁剪，但混淆不能替代凭证轮换和最小权限策略。
- OBS IAM 权限应限制到指定桶和 `智能车固件/` 前缀。

## 15. 构建、安装与验证

### 15.1 环境

- Android Studio，JDK 17。
- Android SDK 34 和对应 Build Tools。
- 首次构建需要网络下载 Gradle/Maven 依赖。

### 15.2 Debug 构建

Windows：

```powershell
.\gradlew.bat assembleDebug --no-daemon
```

输出：`app/build/outputs/apk/debug/app-debug.apk`

### 15.3 ADB 覆盖安装

```powershell
adb devices -l
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell monkey -p com.smartcar.control -c android.intent.category.LAUNCHER 1
```

若出现 `INSTALL_FAILED_ABORTED: User rejected permissions`，请保持手机解锁，在手机上允许“通过 USB 安装”或厂商安全确认，然后重试。

### 15.4 最低验证清单

- APP 能完成开机动画并进入主界面，无崩溃或裁切。
- 能连接主板，断开后自动重连。
- 急停锁存、解除和鸣笛脉冲符合预期。
- 设置速度与下行控制值一致。
- GPS/MPU 航向切换正确。
- M1–M4 PWM、DHT11、电压和运行时间持续更新。
- LD14 点云平滑扫描，量程不会频繁跳变。
- 右侧四页均可滑动，性能、诊断和导出可用。
- 主板和副板 OTA 通道严格区分。

## 16. 常见问题

### APP 能连接但车辆不动

检查主板是否返回 PWM 驱动就绪状态、急停是否解除、速度上限是否为零、下行 `session_id/command_seq` 是否被固件接受，以及主板与电机驱动是否共地。使用实时 JSON 页确认控制帧确实发出，再用 PWM 页面核对反馈。

### PWM 数字跳动但电机不转

先区分“APP 命令值”和“主板实际输出反馈”。检查固件映射、ENA/ENB、电源、电机驱动输入逻辑和保护状态。不要只依据 UI 数字判断物理 PWM 已输出。

### DHT11 时有时无

APP 已采用增量字段合并；车端仍需保证 DHT11 读取周期合理、失败帧不覆盖最后有效值，并上报连续错误计数和数据年龄。过高读取频率会增加失败率。

### 雷达显示待接入

确认副板已经解析 LD14 且持续发送点云字段；主板必须原样转发相关字段。依次查看副板在线状态、雷达点数、帧龄和包错误，避免只检查 LD14 电源和 UART 接线。

### OBS 网络正常但 HTTP 403

私有桶必须签名。检查 AK/SK 是否已配置、IAM 是否允许目标对象前缀、Endpoint 与桶区域是否一致、手机系统时间是否准确。

### 地图在车辆 AP 下不更新

允许精确定位，确认手机 GNSS 已锁定；地图瓦片需要移动数据并行可用。车辆 AP 无互联网不应阻止 GNSS 坐标本身更新。

## 17. 维护约定

- 修改控制协议时，同时更新 APP、主板协议文档和板间协议版本。
- 改动 UI 时至少验证 2400×1080 类横屏和较紧凑横屏，重点检查顶部最右状态块、PWM 文本、急停/鸣笛、固件/运行时间和右侧分页。
- 新遥测字段必须定义单位、有效范围、缺失语义和过期时间。
- 新诊断项应使用“状态边沿写日志”，避免每帧重复记录。
- OTA 发布必须包含目标板、版本、大小、SHA-256 和回滚信息。
- 提交前执行 `git diff --check`，确认没有真实密钥和构建产物，再构建 Debug APK。

## 18. 相关文档

- [README](../README.md)
- [LD14 数据集协议](../RADAR_DATASET_PROTOCOL.md)
- [OBS 直接配置](../OBS_DIRECT_SETUP.md)
- [雷达 AI 工具说明](../tools/radar_ai/README.md)
- [迭代与截图审计](iterations/README.md)
