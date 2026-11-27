# NEON DOMINION APP 迭代记录

本目录保存 Android 控制端的可复核迭代过程、真机 UI 截图与代码量审计结果。截图来自同一轮 ADB 真机检查，用于验证横屏布局、分页切换和关键控件是否存在裁切或重叠。

## Git 迭代

| 日期 | 提交 | 阶段 | 主要内容 |
| --- | --- | --- | --- |
| 2026-09-05 | `8171081` | 初始基线 | Android 控制端与雷达 AI 数据管线初版 |
| 2026-09-07 | `7791c1d` | 功能扩展 | 导航、AI、OTA 与控制界面升级 |
| 2026-09-13 | `8838fab` | 交互升级 | 控制 UI 分层重构、动作编程器及细节修正 |
| 2026-09-13 | `593489d` | 审计归档 | 保存真机 UI 截图和首版代码迭代审计 |
| 2026-09-13 | `0ef3e95` | 文档完善 | 汇总 APP 当前功能和安全配置说明 |
| 2026-09-13 | `74adbc0` | 视觉打磨 | 优化战术座舱布局、矢量图标和动作编程器 |
| 2026-09-13 | `0d4ba7d` | 诊断升级 | 扩展雷达、性能监控、遥测记录与完整技术手册 |
| 2026-09-13 | `8950676` | 发布链路 | 增加 GitHub Release 安全更新与自动发布工作流 |
| 2026-09-15 | `55afefb` | 安全与控制 | 加固控制生命周期、航点导航、密钥存储与测试覆盖 |
| 2026-09-15 | `03fcb13` | 自动导航 | 增加连续航点、返航、轨迹跟随与导航安全暂停 |
| 2026-09-15 | `09fb801` | 启动动画 | 扩展六阶段自检、欧拉/四元数模型与设备波形 |
| 2026-09-15 | `44d258d` | 视觉修复 | 修复启动动画 M1–M4 状态条裁切 |
| 2026-09-15 | `2c6b39c` | 技术文档 | 增加启动动画详细实现和测试说明 |
| 2026-09-16 | `2545cbd` | 数据链视觉 | 重构实时 JSON 终端、双向拓扑与累计流量显示 |

> Git 提交数是可审计的迭代下限；APP 的 `versionCode` 用于记录构建发布序号。

## 真机视觉迭代

### 1. 重构前基线

![重构前基线](screenshots/baseline-ui.png)

### 2. 第一轮层级重构检查

![第一轮重构检查](screenshots/ui-rebuild-check-1.png)

### 3. 主界面定稿对比

![主界面定稿](screenshots/ui-rebuild-final.png)

![主界面定稿第二轮](screenshots/ui-rebuild-final-2.png)

### 4. 驾驶控制与方向键

![方向键检查](screenshots/ui-dpad-check.png)

### 5. 中控 HUD

![HUD 第一轮](screenshots/ui-hud-check.png)

![HUD 第二轮](screenshots/ui-hud-check-2.png)

### 6. 四路 PWM 监控

![PWM 第一轮](screenshots/ui-pwm-check.png)

![PWM 第二轮](screenshots/ui-pwm-check-2.png)

### 7. RWR 雷达视图

![RWR 第一轮](screenshots/ui-rwr-check.png)

![RWR 第二轮](screenshots/ui-rwr-check-2.png)

## 当前总项目审计基线

- 审计日期：`2026-09-16`
- APP：`v1.5.1`，`versionCode 16`
- 主板固件：`v1.6.1`
- 副板固件：`v1.6.1`
- 板间协议：`v9`
- APP 与固件双仓库：23 次可审计 Git 提交
- 合并源码：61 个文件、13,002 行有效代码
- Git 跟踪规模：749 个文件、79.4 MB

![智能车软硬件总项目规模审计](total-project-scale-audit.jpg)

机器可读明细见 [`total-project-scale-audit.json`](total-project-scale-audit.json)。上一版审计图与数据继续保留为历史基线：[`code-iteration-audit.jpg`](code-iteration-audit.jpg)、[`code-iteration-audit.json`](code-iteration-audit.json)。

## 归档约定

- `screenshots/` 仅保存具有对比或验收价值的真机截图。
- APK、构建缓存、日志、模型训练环境与临时截图不进入仓库。
- AK/SK、地图 API Key、签名文件及 `local.properties` 始终由 `.gitignore` 排除。
