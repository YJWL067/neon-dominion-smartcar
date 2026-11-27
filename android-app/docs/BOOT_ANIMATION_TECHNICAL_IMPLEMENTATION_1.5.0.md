# NEON DOMINION v1.5.0 启动自检动画技术实现

> 适用工程：`智能车控制APP`  
> 应用包名：`com.smartcar.control`  
> 版本：`1.5.0` / `versionCode 15`  
> UI 技术栈：Kotlin、Jetpack Compose、Canvas、Coroutines  
> 主要实现文件：`app/src/main/java/com/smartcar/control/MainActivity.kt`

## 1. 目标与设计边界

启动页承担两个职责：

1. 在 APP 初始化、连接车辆和恢复持久化状态期间提供连续且可读的视觉反馈。
2. 把主板、副板、传感器和协议状态映射为成功、警告或故障，而不是始终播放固定的“全部正常”动画。

启动页不是车辆控制器。模拟姿态、四元数、粒子、波形和协议帧仅用于动画表现，不会写入遥测状态、不会发送 WebSocket 控制帧，也不会改变 `vx`、`vy`、急停或 PWM 输出。

## 2. 总体结构

```mermaid
flowchart LR
    A[MainActivity.onCreate] --> B[SmartCarApp]
    B --> C[恢复雷达 AI/导航/避障配置]
    B --> D[启动手机定位]
    B --> E[请求车辆 WebSocket 连接]
    B --> F[启动 bootStep 时间轴]
    C --> G[TelemetryViewModel]
    D --> G
    E --> G
    F --> H[BootSelfTestOverlay]
    G --> H
    H --> I[左侧六阶段诊断]
    H --> J[中央欧拉/四元数模型]
    H --> K[右侧设备波形]
    H --> L[底部分段进度]
    H --> M[分层退出转场]
    M --> N[驾驶舱主界面]
```

`SmartCarApp` 始终先在背景构建驾驶舱，再把 `BootSelfTestOverlay` 作为顶层覆盖层绘制。退出时只对覆盖层做透明度、平移和缩放动画，因此不会出现黑屏，也不需要重新创建主界面。

## 3. 启动状态机与时间轴

### 3.1 阶段定义

| `bootStep` | 阶段 | 目标进度 | 主要检查 |
| ---: | --- | ---: | --- |
| 0 | 内核唤醒 | 6% | Compose、控制核心与急停逻辑可用 |
| 1 | 无线链路 | 18% | 手机当前 Wi-Fi RSSI |
| 2 | 主板诊断 | 34% | ESP32 主板 WebSocket 在线状态 |
| 3 | 板间握手 | 52% | ESP32 副板在线状态 |
| 4 | 传感器校准 | 72% | DHT11、MPU6050、GPS 状态 |
| 5 | 通信同步 | 90% | 板间协议版本与遥测帧状态 |
| 6 | 系统就绪 | 100% | 汇总结果并准备进入驾驶舱 |

### 3.2 时间参数

- 开场等待：650 ms。
- 六个检测阶段：每阶段 1,350 ms。
- 完成态停留：2,800 ms。
- 完成态内部在 1,800 ms 后开始退出动画。
- 分层退出时长：720 ms。
- 总视觉时长约 11.5 秒，用户可随时点击右上角“跳过”。

阶段由 `LaunchedEffect(Unit)` 和 `delay()` 驱动。进度值来自固定的单调数组 `6, 18, 34, 52, 72, 90, 100`，因此不会因网络状态变化而倒退。网络和传感器状态只改变卡片颜色和结果，不阻塞进入主界面。

## 4. 状态来源与结果判定

### 4.1 真实状态输入

| 显示模块 | 数据来源 | 成功条件 | 失败处理 |
| --- | --- | --- | --- |
| 无线通信 | `rememberWifiRssi()` | RSSI > -100 dBm | 显示连接故障 |
| ESP32 主板 | `vm.connected` | WebSocket 已连接 | 红色故障 |
| ESP32 副板 | `vm.nodeOnline` | 副板遥测在线 | 红色故障 |
| DHT11 | `vm.dhtValid` | 温湿度数据有效 | 黄色警告 |
| MPU6050 | `vm.nodeOnline` | 副板链路可用 | 黄色警告 |
| GPS | `vm.gpsValid` | 车载 GPS 定位有效 | 黄色警告 |
| 板间协议 | `vm.nodeProtocolVersion` | 版本号大于 0 | 黄色警告 |
| 电机驱动 | `vm.motorDriverReady` | 主板报告驱动器就绪 | 等待或警告 |
| 电机输出 | `vm.leftMotor/rightMotor` | 自检期间输出为 0 | 非零时红色显示 |

### 4.2 五态模型

`BootResultState` 定义五种显示状态：

- `PENDING`：尚未轮到该模块，使用低亮灰色。
- `SCANNING`：当前正在检查，使用模块主题色和动态边框。
- `SUCCESS`：真实状态正常，使用绿色。
- `WARNING`：可降级运行但数据不可用，使用黄色。
- `FAULT`：关键链路失败，使用红色。

`bootTileState(activeStep, moduleStep, healthy, warningOnly)` 负责把时间轴、实际健康状态以及故障等级统一转换成上述状态。关键主板/副板链路使用 `FAULT`；DHT11、MPU6050、GPS 和协议缺失使用 `WARNING`，因此离线调试时 APP 仍能进入主界面。

## 5. Compose 组件层级

```text
BootSelfTestOverlay
├─ BootCircuitBackground            背景网格、扫描线、粒子
├─ Header                           品牌、百分比、阶段、跳过入口
├─ BootEnergyLinks                  主板/副板能量链路
├─ Left diagnostics
│  └─ BootDiagnosticCard × 6        六阶段中文状态卡
├─ BootEulerMathModel               中央数学姿态模型
│  ├─ BootMotorLockStrip            M1–M4 安全状态
│  ├─ BootEulerGimbalCanvas         欧拉环、坐标轴、参考球
│  └─ EulerValue × 3                Roll/Pitch/Yaw 数值
├─ Right diagnostics
│  └─ BootDeviceTile × 6
│     └─ BootSignalWaveform         专属检测波形
└─ BootProgressFooter               分段进度和完成提示
```

整个覆盖层使用一个 `rememberInfiniteTransition` 产生公共动画相位，避免每个卡片单独建立无限动画造成额外调度开销。

## 6. 动画时钟

公共时钟包含四个连续值：

| 参数 | 周期 | 用途 |
| --- | ---: | --- |
| `scanFraction` | 1,300 ms | 扫描线、波形相位、数据帧序号 |
| `pulse` | 650 ms 往返 | 边框亮度、故障脉冲、系统就绪脉冲 |
| `ringRotation` | 4,200 ms | 欧拉环和粒子轨道旋转 |
| `attitudeCycle` | 7,200 ms | 模拟 Roll/Pitch/Yaw 输入 |

`scanFraction` 使用线性重复，`pulse` 使用 Reverse 模式，保证闪烁没有突然跳变。欧拉角通过 `animateFloatAsState` 使用 380 ms 插值，进一步抑制离散帧造成的视觉抖动。

## 7. 欧拉姿态与四元数实现

### 7.1 模拟欧拉角

启动动画使用连续正弦组合生成姿态：

```text
roll  = sin(t) × 22° + sin(2t) × 4°
pitch = cos(t) × 14° + sin(3t) × 2°
yaw   = 180° + sin(t - π/2) × 150°
```

该数据只传入 `BootEulerMathModel`，与 `TelemetryViewModel.roll/pitch/heading` 完全分离。驾驶舱仍使用真实 MPU6050/GPS 航向数据。

### 7.2 旋转顺序

中央模型采用 Z-Y-X 旋转约定：

```text
R = Rz(ψ) · Ry(θ) · Rx(φ)
```

其中 `φ` 为 Roll，`θ` 为 Pitch，`ψ` 为 Yaw。

### 7.3 四元数换算

代码将三轴角转换为半角后计算：

```text
qw = cr·cp·cy + sr·sp·sy
qx = sr·cp·cy - cr·sp·sy
qy = cr·sp·cy + sr·cp·sy
qz = cr·cp·sy - sr·sp·cy
```

这里 `cr/sr`、`cp/sp`、`cy/sy` 分别表示 Roll、Pitch、Yaw 半角的余弦与正弦。四元数在右上角实时显示，用于解释数学模型，不进入车辆姿态滤波器。

### 7.4 Canvas 绘制

`BootEulerGimbalCanvas` 使用 Compose `Canvas` 绘制：

- 24 个角度刻度。
- 三个颜色独立的欧拉环。
- X/ROLL、Y/PITCH、Z/YAW 三轴。
- 经纬参考球网格。
- 8 个轨道粒子。
- 水平扫描线。
- 完成态绿色中心点和公式颜色切换。

所有尺寸都从当前 Canvas 的 `size.minDimension` 推导，不依赖固定像素值。

## 8. M1–M4 电机安全状态条

`BootMotorLockStrip` 显示四路逻辑通道：

| 通道 | 当前数据映射 |
| --- | --- |
| M1 | `leftMotor` |
| M2 | `rightMotor` |
| M3 | `leftMotor` |
| M4 | `rightMotor` |

当前主板遥测只回传左右两组电机输出，因此 M1/M3、M2/M4 分别共享左右值。这是显示映射，不会生成四路新控制信号。

颜色规则：

- 驱动器未就绪：黄色“等待”。
- 驱动器就绪且 PWM 为 0：绿色“PWM 0 锁定”。
- 任一路 PWM 非 0：红色显示实际值。

为适配 vivo 横屏，紧凑模式卡片高度为 22 dp，M1–M4 标签使用独立行高并做垂直居中；普通模式高度为 29 dp。顶部、底部和水平内边距分别控制，避免字体基线被边框裁切。

## 9. 专属检测波形

`BootSignalWaveform` 每个卡片绘制 18 个采样段：

- DHT11：低频平滑温湿度波形。
- MPU6050：两个不同频率的正弦分量叠加。
- GPS：周期脉冲，模拟定位报文到达。
- BOARD：方波，表现数字总线状态。
- LINK：相位移动正弦波，表现板间数据链。

波形颜色由结果状态控制，因此扫描、成功、警告和故障会自动同步变化。

## 10. 响应式布局与防裁切

### 10.1 布局断点

- `compact = maxHeight < 480.dp || maxWidth < 980.dp`
- `tight = maxHeight < 390.dp`

紧凑布局会缩小外边距、面板间距、标题字号和波形高度。左侧诊断卡在紧凑模式下隐藏次要说明行，只保留阶段编号、图标、完整标题、状态和段式指示条，避免六张卡片纵向挤压。

### 10.2 三栏权重

- 左侧阶段诊断：23.5%。
- 中央数学模型：48.5%。
- 右侧设备诊断：28%。

中央区域优先保证姿态模型和 M1–M4 状态条完整显示。标题和状态统一设置 `maxLines = 1`，次要长文本使用 `TextOverflow.Ellipsis`。

### 10.3 系统安全区

主内容外层使用：

```kotlin
Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
```

因此状态栏、手势导航条和异形屏安全区不会覆盖动画内容。

## 11. 完成脉冲与退出转场

当 `activeStep >= 6` 时：

1. 中央显示绿色“系统就绪 / SYSTEM READY”脉冲。
2. 底部分段进度全部填充，并切换为绿色渐变。
3. 左侧面板向左移出。
4. 右侧面板向右移出。
5. 中央模型轻微放大并渐隐。
6. 顶部向上、底部向下退出。
7. 覆盖层 Alpha 降为 0，露出已经构建完成的驾驶舱。

系统就绪文字位于中央模型内部的独立底部安全区，公式位于 Canvas 最底部，两者通过不同垂直偏移隔离，避免重叠。

## 12. 跳过逻辑

右上角阶段文字包含“跳过 ×”点击区。点击后直接把 `showBootSequence` 设为 `false`，只移除视觉覆盖层：

- 不取消 WebSocket 重连。
- 不停止手机定位。
- 不修改遥测状态。
- 不发送控制指令。
- 不绕过急停或 OTA 安全条件。

## 13. 性能与重组控制

- 背景、能量链、欧拉环和波形均使用 Compose `Canvas`，不创建位图资源。
- 无限动画共用一个 Transition，减少定时器数量。
- 真实遥测状态通过 Compose State 触发局部重组。
- 模拟数据仅保存在 Composable 计算路径中，不进入 ViewModel，也不进行磁盘写入。
- 所有循环绘制数量固定：24 个刻度、18 个波形采样、8 个轨道粒子、12 个进度段，时间复杂度稳定。

## 14. 安全保证

启动动画必须维持以下不变量：

1. 不调用 `setDrive()`、`send()`、`soundHorn()` 或 OTA 写入接口。
2. 不修改 `vx`、`vy`、`buzzer`、`emergencyStopActive`。
3. 电机状态条只读取遥测值。
4. 模拟姿态不覆盖真实 IMU/GPS 状态。
5. 模块故障只改变显示，不阻塞用户进入急停和诊断界面。
6. APP 进入后台时仍由既有生命周期处理器归零控制输出，启动动画不会改变该逻辑。

## 15. 构建与验证

### 15.1 构建命令

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease --no-daemon
```

### 15.2 真机验证矩阵

| 场景 | 预期结果 |
| --- | --- |
| 主副板均离线 | 主板/副板红色，传感器黄色，仍能进入主界面 |
| 主板在线、副板离线 | 主板绿色、副板红色，板间协议黄色 |
| DHT11 无数据 | DHT11 黄色，不影响其他模块 |
| GPS 未定位 | GPS 黄色并显示未定位 |
| M1–M4 未就绪 | 四路显示黄色“等待”且文字完整 |
| PWM 意外非零 | 对应通道显示红色实际值 |
| 点击跳过 | 立即进入驾驶舱且连接流程继续 |
| 完整播放 | 进度单调到 100%，完成态脉冲后分层退出 |
| Android 16 横屏 | 状态栏和手势条不覆盖内容，无文字裁切 |

### 15.3 当前验证结果

- Debug APK 编译通过。
- Release APK、R8 和 Android Lint 通过。
- 单元测试通过。
- vivo V2238A / Android 16 真机完成冷启动、六阶段播放、100% 完成态、跳过入口和 M1–M4 防裁切验证。
- Logcat 未发现 `FATAL EXCEPTION`。

## 16. 维护与扩展建议

### 新增检测阶段

同时更新以下位置：

1. `SmartCarApp` 的阶段循环数量。
2. `phaseTitles`、`phaseCodes` 和进度数组。
3. 左侧 `BootDiagnosticCard`。
4. 右侧设备卡或状态输入。
5. 完成态阈值和测试矩阵。

三个阶段数组长度必须一致，最后一个索引必须是独立完成态。

### 接入四路独立 PWM

当车端协议提供 M1–M4 独立字段后，应在 `TelemetryViewModel` 增加四个只读状态，并直接传给 `BootMotorLockStrip`。在协议升级前不要通过左右值推测四轮机械状态。

### 增加启动诊断详情

可把每个阶段耗时和最终结果保存到内存中的一次性诊断对象，在主界面“系统事件”分页展示。默认不建议持久化每次动画帧，避免无意义的存储写入。

## 17. 代码索引

| 功能 | 文件位置 |
| --- | --- |
| 启动阶段调度 | `MainActivity.kt`：`SmartCarApp` |
| 覆盖层与退出转场 | `MainActivity.kt`：`BootSelfTestOverlay` |
| 电路背景 | `MainActivity.kt`：`BootCircuitBackground` |
| 主副板能量链 | `MainActivity.kt`：`BootEnergyLinks` |
| 左侧阶段卡 | `MainActivity.kt`：`BootDiagnosticCard` |
| 欧拉/四元数模型 | `MainActivity.kt`：`BootEulerMathModel` |
| M1–M4 状态条 | `MainActivity.kt`：`BootMotorLockStrip` |
| 欧拉环 Canvas | `MainActivity.kt`：`BootEulerGimbalCanvas` |
| 五态映射 | `MainActivity.kt`：`bootTileState` |
| 设备诊断卡 | `MainActivity.kt`：`BootDeviceTile` |
| 设备波形 | `MainActivity.kt`：`BootSignalWaveform` |
| 底部进度 | `MainActivity.kt`：`BootProgressFooter` |

