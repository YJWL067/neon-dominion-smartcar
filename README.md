# NEON DOMINION 智能车系统

ESP32-S3 四驱智能车的完整软件：Android 控制 APP、主板和副板固件，以及一个让真实固件代码在电脑上运行的仿真演示平台。

参赛：第九届全国大学生网络文化节 · 数智新技艺 · 自主研发应用。

## 下载与体验

到 [Releases](../../releases) 下载：

| 文件 | 说明 |
| --- | --- |
| `NEON_DOMINION_v1.5.1.apk` | Android 控制 APP，Android 7.0 及以上，横屏使用 |
| `NEON_DOMINION_SIL_Demo_Windows.zip` | 固件仿真演示平台，Windows 10/11 解压即用 |

**没有实车也能体验**：解压演示平台，双击 `启动演示平台.bat`，浏览器打开 http://127.0.0.1:8090 。平台运行的是未经修改的主板、副板固件，带场地俯视图、实时曲线、航点自动导航、故障注入和 8 个一键演示。双击 `运行自动测试.bat` 约 6 秒跑完 68 项自动测试。

**连接实车**：手机连上小车的 Wi-Fi 热点，APP 默认地址 `ws://192.168.4.1:80/`。

## 目录

| 目录 | 内容 | 说明文档 |
| --- | --- | --- |
| [`android-app/`](android-app) | Android 控制 APP（Kotlin + Jetpack Compose）：驾驶控制、遥测、LD14 雷达与雷达 AI、航点导航、动作编程、主副板 OTA | [README](android-app/README.md)、[技术说明](android-app/docs/TECHNICAL_GUIDE.md)、[版本记录](android-app/CHANGELOG.md) |
| [`firmware/`](firmware) | ESP32-S3 固件：`SmartCarMain` 主板（电机、通信、OTA），`GpsImuNode` 副板（GPS、MPU6050、LD14），固件 1.8.0 | [README](firmware/README.md)、[完整接线文档](firmware/完整接线文档.md) |
| [`sil-platform/`](sil-platform) | 固件仿真演示平台源码：C++ 仿真内核（模拟 Arduino-ESP32、传感器、电机和车辆物理）+ 网页界面 | [README](sil-platform/README.md) |

使用方法（安装、连车、驾驶、航点导航、固件升级、仿真平台、常见问题）见 [使用说明.pdf](使用说明.pdf)（另有 [Word 版](使用说明.docx)）。

开发过程、全部提交记录和已知问题见 [开发记录与已知问题.txt](开发记录与已知问题.txt)。

## 构建

- **APP**：Android Studio 打开 `android-app/`，或在该目录运行 `gradlew assembleDebug`。地图底图需要天地图密钥：复制 `tianditu-secrets.properties.example` 为 `tianditu-secrets.properties` 并填入自己的密钥；不填也能构建，只是不显示底图。
- **固件**：Arduino IDE 或 arduino-cli（ESP32-S3）。先把 `main_secrets.example.h`、`node_secrets.example.h` 复制为 `main_secrets.h`、`node_secrets.h`，改成自己的热点口令和控制密钥。
- **仿真平台**：装有 Visual Studio（C++ 桌面开发）的 Windows 上，在 `sil-platform/` 运行 `powershell -File build.ps1`，再运行 `test.ps1` 或 `run.ps1`。

仓库不含任何真实密钥和口令。`sil-platform/config/` 里是仿真专用的虚构口令，与实车无关。

## AI 使用说明

- **作品中的 AI**：APP 的 LD14 雷达移动障碍物识别，使用在 Ultralytics YOLOv8n 预训练权重上微调的模型。训练数据由本项目脚本合成，或由本车 LD14 采集，在手机端用 LiteRT 推理，只用于提示和预警。
- **开发中的 AI**：从 2026-11-21 起使用 Anthropic 的 Claude Code 辅助编写部分代码和文档，仿真演示平台主要由 AI 编写。AI 参与的提交都带 `Co-Authored-By: Claude` 署名。
- **元器件选型**：参考了 OpenAI 的 GPT 5.6sol、GPT6 astar、GPT6.1sol 和月之暗面 Kimi2.6 的建议，最终使用哪些器件由作者决定，并在实车上验证。这些工具没有编写代码。
- 需求、整体设计、硬件搭建和实车测试由作者完成。

## 许可证

本仓库（APP、固件、仿真平台及 Release 中的安装包）以 [GNU Affero General Public License v3.0](LICENSE) 发布。

Copyright (C) 2026 YJWL067

选择 AGPL-3.0，是因为 APP 内置的雷达 AI 模型由 Ultralytics YOLOv8（AGPL-3.0）微调得到。按此许可，你可以使用、修改和再分发本项目；分发修改后的版本，或通过网络向他人提供修改后的版本时，须以同一许可公开对应源码。本项目不提供任何担保。

使用的其他开源组件仍按各自的许可证使用（Apache-2.0、MIT 等），见 [android-app/THIRD_PARTY_NOTICES.md](android-app/THIRD_PARTY_NOTICES.md)。
