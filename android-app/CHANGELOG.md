# NEON DOMINION 更新日志

本文档记录 Android 控制端的用户可见功能、技术实现、安全边界和验证结果。版本号来自 `app/build.gradle.kts`，Git 提交号用于定位对应源码。

版本格式遵循 `主版本.功能版本.修订版本`：

- 主版本：架构或协议发生不兼容变化。
- 功能版本：增加完整功能模块。
- 修订版本：兼容性、稳定性或视觉细节升级。

## [未发布]

1.5.1 之后已合入、尚未升版本号的改动。

### 地图与定位

- 高德地图替换为 Android 系统 GPS + osmdroid + 天地图瓦片，全链路统一 WGS-84；旧版 GCJ-02 航点和轨迹只在显示时转换（`CoordinateTransform`）。
- 天地图 Key 来自被 Git 忽略的 `tianditu-secrets.properties`。

### 安全

- 控制帧使用 HMAC-SHA256 签名，并带每次连接生成的 nonce，与固件控制协议 v3 对应。
- OTA 上传增加挑战/应答；`FirmwareImage` 校验 `SMARTCAR_FW_TARGET` 标记，防止主板、副板固件刷反。
- OBS AK/SK 和副板热点密码只保存在 AndroidKeyStore 中；修复 KeyStore IV 报错，凭证输入框改用 ASCII 键盘。

### 雷达 AI v2

- `ld14_raster.py` 成为唯一的栅格化规范，APP 端 `RadarRaster.kt` 与之逐像素一致，并由单元测试锁定。
- 按 IMU 偏航角对较早的帧做旋转补偿，采集格式升级为 `ld14.pointcloud.v2`。
- `RadarDetector` 解码目标框并做 NMS，雷达页显示目标方位和距离（例如“右前 2.4 m”）。
- 内置模型升级为 v2：真实采集帧确认告警率从 24.7% 降到 0.9%；真机平均推理 38.5 ms。

### 界面与修复

- 新的开机自检动画：3×3 实时自检格、虹膜展开进入主界面，开机掉帧从约 45% 降到约 13%。
- 新的自适应启动图标。
- DHT11 读数过期时间与主板一致（12.5 s），避免提前显示“--”。

### 对应提交

- `cdf4b6f` — `feat: Tianditu map, signed control, boot self-test and new icon`
- `e18c38b` — `fix: expire DHT11 readings on the main board's 12 s horizon`
- `0034999` — `feat: radar AI v2 - consistent raster, yaw compensation, target boxes`

## [1.5.1] - 2026-09-16

### 实时数据链视觉重构

- 将右侧整栏第 2 页重构为独立的 `JSON LINK // 实时数据链` 战术终端。
- 新增 APP → ESP32 主板 → ESP32 副板的双向拓扑视图。
- TX 使用青色出站通道，RX 使用粉色入站通道，并加入连续流动粒子。
- 三个拓扑节点分别显示 APP 控制端、主板在线状态和副板同步状态。
- 根据 `vm.connected` 与 `vm.nodeOnline` 实时切换节点亮度、颜色和 ONLINE/OFFLINE/WAIT 状态。

### JSON 帧终端

- 新增固定列标题，避免高频数据到达时内容左右跳动。
- 每条可视帧展示：
  - `SEQ`：四位循环帧序号。
  - `TIME`：接收或发送时间。
  - `DIR`：RX/TX 方向。
  - `SRC`：主板、副板或 APP。
  - `LEN`：UTF-8 帧长度。
  - `PAYLOAD`：带语法着色的 JSON 内容。
- 最新一帧增加方向色背景和边框，便于观察实时更新。
- JSON Key、字符串、数值、布尔值、`null` 和标点使用不同颜色。
- 紧凑横屏同屏显示 7 条记录，普通布局显示 9 条，提高单行字号并减少视觉拥挤。

### 链路指标

- 保留 RX/TX 平滑速率、最后一帧延迟和板间 CRC 状态。
- 新增 RX/TX 累计字节计数，并按 B、K、M 自动换算单位。
- `LIVE/IDLE` 和 `STREAMING/WAITING` 状态与真实连接及帧年龄联动。
- 数据源图例统一为主板、副板和 APP 三类。

### 性能与流畅度

- 可视帧队列最多保存 12 条，防止长期运行无限增长。
- RX 高频帧最小可视刷新周期维持 90 ms，避免 LD14 点云包导致整列遥测高频重组。
- 速率继续使用指数平滑，减少瞬时吞吐量数字抖动。
- 拓扑动画、流动粒子和背景扫描共用单个 Compose 无限动画时钟。
- 没有改变 WebSocket 收发、JSON 解析、控制命令或车端协议。

### 视觉修复

- 修复首轮拓扑中方向文字与 APP/MAIN/NODE 节点重叠的问题。
- 拓扑改为上下双通道和中央单行节点徽章。
- 增加拓扑区域高度，并针对紧凑横屏设置独立节点宽度、字号和行高。
- 保持终端长 JSON 单行省略，避免内容越界覆盖右侧边框。

### 版本与兼容性

- APP 版本升级至 `1.5.1`。
- `versionCode` 升级至 `16`。
- 最低系统维持 Android 7.0 / API 24。
- `compileSdk` 与 `targetSdk` 维持 API 36。
- 未修改主板、副板固件和板间协议版本。

### 验证

- Kotlin 编译通过。
- Debug APK 构建通过。
- Android Lint 通过。
- 既有单元测试通过。
- vivo V2238A / Android 16 真机安装成功。
- 完成右侧整栏滑动、离线占位状态、拓扑布局和系统安全区检查。
- Logcat 未发现 `FATAL EXCEPTION`。

### 对应提交

- `2545cbd` — `feat: refine realtime JSON data link visuals`

## [1.5.0] - 2026-09-15

### 启动自检动画

- 将开机动画扩展为内核唤醒、无线链路、主板诊断、板间握手、传感器校准、通信同步六阶段流程。
- 增加独立的 100% 系统就绪状态和分层退出转场。
- 中央数学模型使用模拟 Roll、Pitch、Yaw 驱动，并实时显示换算后的四元数。
- 增加 M1–M4 PWM 零输出锁定状态，动画不会实际驱动电机。
- 主板、副板、DHT11、MPU6050、GPS 和板间协议支持等待、扫描、成功、警告、故障五态反馈。
- 增加设备专属波形、主副板能量链、分段进度和启动页跳过入口。

### 修复

- 修复 M1–M4 启动状态条文字基线和边框裁切。
- 修复紧凑横屏六阶段卡片详情行高度不足的问题。
- 防止中央“系统就绪”脉冲与底部数学公式重叠。

### 文档

- 新增启动动画概览文档。
- 新增 351 行启动动画技术实现文档，覆盖状态机、数学公式、布局、安全边界和测试矩阵。

### 对应提交

- `09fb801` — `feat: expand tactical boot diagnostics animation`
- `44d258d` — `fix: prevent boot motor status clipping`
- `2c6b39c` — `docs: add detailed boot animation implementation guide`

## [1.4.0] - 2026-09-15

### 自动导航

- 支持从当前选中航点开始执行连续航点任务。
- 增加到点半径、导航最大速度和最大转向限制。
- GPS 数据失效超过 2.5 秒时自动归零并暂停，恢复后继续当前任务。
- 默认启用 LD14 避障最高优先级；避障链路未就绪时暂停自动任务。
- 增加任务暂停、继续、结束、返航、轨迹地图回放和车辆轨迹跟随。
- 自动导航输出继续经过急停、OTA、认证、全局速度限制和既有控制安全出口。

### 对应提交

- `03fcb13` — `feat: add autonomous waypoint and track navigation`

## [1.3.0] - 2026-09-15

### Android 与安全审计

- 完成 Android 16 / API 36 兼容性检查。
- 使用 `WindowInsets.safeDrawing` 修复状态栏和手势导航区域遮挡。
- 加固 APP 进入后台、断线、OTA 和急停时的控制归零行为。
- 扩展单元测试、Lint、Debug/Release 构建与真机验证流程。

### 对应提交

- `1f410be` — `feat: complete Android 16 app audit upgrades`

## 升级注意事项

1. 安装新 APK 前不需要清除应用数据，既有速度、控制方式、导航和雷达 AI 配置可以继续保留。
2. 由于版本采用相同包名和签名，可使用 `adb install -r` 覆盖安装。
3. 实时数据链只展示已收到或已发送的真实 JSON 帧；车辆未连接时显示 `IDLE/WAITING`，不会生成伪造遥测。
4. 数据链视觉重构不要求重新烧录主板或副板固件。
5. 若终端长期显示 `WAITING`，应先确认手机已连接小车 AP，并检查 `192.168.4.1:80` WebSocket 链路。

[1.5.1]: https://github.com/YJWL067/neon-dominion-android/compare/09fb801...2545cbd
[1.5.0]: https://github.com/YJWL067/neon-dominion-android/compare/03fcb13...09fb801
[1.4.0]: https://github.com/YJWL067/neon-dominion-android/commit/03fcb13
[1.3.0]: https://github.com/YJWL067/neon-dominion-android/commit/1f410be
