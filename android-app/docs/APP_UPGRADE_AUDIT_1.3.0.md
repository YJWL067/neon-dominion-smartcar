# NEON DOMINION Android 1.3.0 升级审计

审计日期：2026-09-15

应用版本：`1.3.0`（versionCode 13）

车端协议：继续兼容 protocol v9，本轮未改动车辆控制协议和固件。

## 本轮完成项

### Android 16.1 适配

- `compileSdk` 升级至 36.1，`targetSdk` 升级至 36。
- 根座舱容器接入 `safeDrawing` 窗口边距，避免 Android 16 强制 edge-to-edge 后被状态栏或手势导航条遮挡。
- 保留横屏座舱交互，并声明 Android 16 的临时受限尺寸兼容属性；后续大屏版本应再演进为真正的自适应横竖屏布局。
- `NEARBY_WIFI_DEVICES` 权限增加明确 API 级别标注。

### 依赖与推理运行时

- Compose BOM 升级至 2026.06.01，Activity Compose 1.12.4，Core KTX 1.18.0，Lifecycle 2.10.0。
- Kotlin Coroutines 升级至 1.11.0，OkHttp 升级至 5.4.0，LiteRT 升级至 2.2.0。
- 没有绕过 AAR 元数据校验。高于上述版本的部分 2026.09 组件要求 API 37 与 AGP 9.1，超出当前 AGP 8.13.2 对 API 36.1 的兼容边界，因此按可验证的最高兼容版本锁定。

### 状态与持久化

- `TelemetryViewModel` 改为 `AndroidViewModel`，统一持有 Application Context，消除页面重建后持久化上下文缺失的风险。
- OTA、雷达 AI、导航、驾驶设置与 OBS 配置恢复不再依赖某个 Activity 实例。
- SharedPreferences 写入统一改用 AndroidX `edit` 扩展，减少漏调用 `apply()` 的维护风险。
- OBS 凭据保存与清除统一通过 Application Context 和 AndroidKeyStore 加密存储。

### Compose 性能与质量

- Long / Double 状态改用 `mutableLongStateOf` / `mutableDoubleStateOf`，避免高频遥测和动画状态更新时的装箱分配。
- 时间显示使用固定格式 Locale，消除 Compose 非可观察 Locale 的 Lint 错误。
- 代码中未发现明文 AK、SK、控制密钥或地图 Key；示例配置仅保留空值或占位符。

## 验证结果

- `:app:checkDebugAarMetadata`：通过。
- `:app:testDebugUnitTest`：通过。
- `:app:assembleDebug`：通过。
- `:app:assembleRelease`（R8 + 资源压缩）：通过。
- `:app:lintDebug`：通过，0 error。
- Debug APK：约 95.6 MiB。
- Release APK：约 78.4 MiB，当前为 unsigned，发布前仍需正式签名。
- vivo V2238A（Android 16 / API 36）覆盖安装、冷启动、启动动画与主座舱截图检查：通过；系统栏不再遮挡应用内容。
- Android 源码：13 个 Kotlin 文件、10,072 行；资源 XML：19 个文件、156 行。

## 已确认的兼容边界

- 华为 OBS Android SDK 3.25.4 的依赖包内部仍触发 trust-manager Lint 警告；应用自身已禁用明文流量，正式云发布仍建议迁移到服务端签名或华为后续修复版 SDK。
- 当前 APK 只包含 `arm64-v8a` 与 `armeabi-v7a`，面向实体手机，不提供 ChromeOS x86_64 原生包。
- 固定横屏是驾驶座舱当前交互约束。Android 16 兼容属性只是过渡措施，不替代未来的大屏自适应布局。
- LiteRT 2.2.0 上游包自身会报告重复 namespace 提示，但不阻断编译、R8 或安装。
