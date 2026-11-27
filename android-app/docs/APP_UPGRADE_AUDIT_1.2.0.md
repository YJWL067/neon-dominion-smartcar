# NEON DOMINION Android 1.2.0 升级审计

审计日期：2026-09-15

应用版本：`1.2.0`（versionCode 12）

车端协议：兼容现有 protocol v9

## 已完成升级

### 控制安全

- APP 进入后台、失去前台或连接中断时立即发送零速指令，并停止航点导航循环。
- 所有手动、姿态、编程和航点控制统一经过 `shapeDriveCommand` 限速与死区整形。
- 增加可选 HMAC-SHA256 控制帧签名。旧固件未声明支持时继续使用原协议；固件声明 `control_auth.required=true` 且 APP 未配置密钥时，APP 拒绝输出运动指令。
- 急停、OTA 和鉴权缺失均在最终发送层再次归零，避免上层遗漏。

### 遥测与导航

- DHT11 使用独立时间戳计算 `LIVE / DELAYED / EXPIRED`，不再被其他遥测帧错误续期。
- DHT11 数据过期后温湿度单独显示无效，GPS、PWM 等其他数据继续正常更新。
- 航向来源优先使用新鲜且有效的 GPS course；否则回退 MPU6050。
- 航点导航增加距离、方位角、航向误差和到达判定，并以 250 ms 周期输出受限控制量。
- 航点导航受连接状态、GPS 有效性、急停、OTA 和后台生命周期共同约束。

### 云端与密钥

- OBS AK/SK/安全令牌已从 Gradle、BuildConfig 和源码配置中移除。
- OBS 凭据改为在 APP OTA 页面录入，由 AndroidKeyStore 包装加密后保存；支持一键清除。
- 禁止应用数据参与云备份和设备迁移，避免加密密文脱离原设备密钥环境。
- 控制共享密钥同样保存在 AndroidKeyStore 中，并以密码输入形式配置。

### AI 数据生命周期

- APP 状态明确区分“采集、导出、外训、部署”，不再把模型导入描述成手机端训练。
- 导入新模型后保留已采集 LD14 数据集，防止自动删除无法复现实验。
- 模型状态、文件大小和保留数据集数量在界面中反馈。

### 工程质量

- 新增独立纯逻辑模块：控制整形、遥测新鲜度、航点引导、控制帧签名。
- 新增 4 组 JUnit 单元测试，覆盖死区/限速、时效边界、航向环绕/到达判定、HMAC 确定性。
- 工具链升级到 Android Gradle Plugin 8.13.2、Gradle 8.13、Kotlin 2.2.21 和 Java 17。
- APK 仅打包 `arm64-v8a` 与 `armeabi-v7a`，移除模拟器专用 x86 原生库。
- 添加自适应图标 monochrome 层和 Android 12+ 数据提取规则。

## 验证结果

- `:app:testDebugUnitTest`：通过。
- `:app:assembleDebug`：通过。
- `:app:assembleRelease`（R8 + 资源压缩）：通过。
- `:app:lintDebug`：通过，0 error。
- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`（83.79 MB）。
- Release APK：`app/build/outputs/apk/release/app-release-unsigned.apk`（70.14 MB，需使用正式密钥签名后发布）。
- vivo V2238A ADB 覆盖安装、冷启动和崩溃日志检查：通过。
- 当前源码规模：13 个 Kotlin 文件、10,048 行；19 个 XML 文件、151 行。

由于 Windows Gradle 测试进程无法从含中文的绝对路径加载测试类，验证命令通过临时 `R:` 驱动器映射到同一工程执行。该限制不影响 Android Studio 编译或 APK 运行。

## 兼容边界

- 控制 HMAC 目前为向前兼容能力；现有 v9 固件不声明该能力时不会启用。要强制鉴权，需要主板固件同时实现 nonce 下发、签名校验和重放保护。
- 航点导航依赖车端持续提供有效 WGS84 GPS、APP 保持前台，以及实际车辆场地调参。首次测试应架空车轮或使用低速限制。
- 华为 OBS Android SDK 的 Lint 仍报告其依赖包内部 TLS trust-manager 警告；正式发布前应结合华为 SDK 后续版本与网络抓包做专项复核。
