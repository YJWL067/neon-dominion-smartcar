# OBS 直接配置

本工程已配置桶 `carcontroller-telemetry` 和终端节点 `obs.cn-south-4.myhuaweicloud.com`。

## 配置步骤

1. 安装APP后进入“设置 → OTA升级”，在OBS凭证区填写华为云 IAM 永久访问密钥：

   - Access Key ID
   - Secret Access Key

   凭证只需填写一次，由AndroidKeyStore加密后保存在APP私有目录，不进入源码、BuildConfig或APK。
   保存时会同时清除旧版临时凭证流程遗留的 Security Token。

   永久密钥长期有效，务必使用**专用 IAM 子用户**，并且只授予该桶 `智能车固件/*` 前缀的读取与上传权限，
   不要使用主账号或带其他资源权限的密钥。手机丢失或密钥疑似泄露时，在华为云控制台停用该访问密钥后重新生成。

2. 将固件和清单上传到 OBS，保持以下路径：

   - `智能车固件/main/manifest.json`
   - `智能车固件/main/你的主板固件.bin`
   - `智能车固件/node/manifest.json`
   - `智能车固件/node/你的副板固件.bin`

   清单模板位于 `cloud/firmware-main-manifest.example.json` 和 `cloud/firmware-node-manifest.example.json`。Windows 可运行 `certutil -hashfile 固件路径 SHA256` 获取校验值，写入清单时去掉空格并使用小写。
   清单中的 `url` 只接受本桶地址（`https://carcontroller-telemetry.obs.cn-south-4.myhuaweicloud.com/…`），其他域名会被APP拒绝；推荐只写 `object_key`。

3. 选择主板或副板，先点“测试 OBS 连通性”，成功后点“下载并校验固件”。

## 发布流程

发布会覆盖所有设备读取的云端 `manifest.json`，因此只能手动进行：缓存固件后点击“发布缓存固件到 OBS（覆盖云端清单）”。
APP 会先上传固件，再更新对应的 `manifest.json`。以下固件会被拒绝发布：

- 不含与目标板卡一致的 `SMARTCAR_FW_TARGET` 标记（1.7.0 起的固件都包含）；
- 无法从文件名识别版本号（应形如 `SmartCarMain-1.7.0.bin`）。

本地刷入成功后不会再自动发布。若发布时手机连着无互联网的小车 AP，可在恢复联网后重试。

APP不会把OBS凭据写入源码或构建产物。用户清除凭据或卸载APP后，本地密文即被移除。曾在聊天、截图或日志中出现过的密钥不可继续使用。
