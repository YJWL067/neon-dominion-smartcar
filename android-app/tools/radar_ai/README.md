# LD14 移动障碍物合成训练

此目录用于打通“小规模合成数据 → YOLOv8n训练 → TFLite导出 → Android导入”的流程。

输入图像是三帧点云的时序RGB编码：红色为当前帧，绿色为上一帧，蓝色为更早帧。静态点在三帧重合，移动障碍物形成彩色位移轨迹。栅格化规则（v2）由 `ld14_raster.py` 统一定义，APP 端 `RadarRaster.kt` 逐像素复刻并有单元测试锁定：

- 传感器在 (128,128)，8 m 对应 116 px；每个回波点亮 3×3 像素，**所有点亮度相同**；
- 较早的两帧先按 IMU 偏航角速度积分得到的转角旋转到最新帧的车头方向。

v1 合成数据把静态点画暗、移动点画亮，模型实际学到的是“亮的就是在动”；而 APP 把所有点画成同一亮度，导致 v1 在真车上对墙体大量误报（在 v2 验证集上精确率 0.35、空场景误报 60%）。v2 去掉了亮度差，并模拟车辆自身平移与残余转角，模型必须学会“和背景运动不一致”才算移动目标。

类别只有：

```text
0 moving_obstacle
```

合成模型只能作为流程验证和后续真实LD14数据微调的初始权重，不能直接用于安全控制或自动驾驶决策。

## 已生成内容

### v2（当前 APP 内置）

- 数据集 `dataset_v2`：训练 1600 张、验证 320 张，由固定随机种子生成。
- 训练结果：`runs/moving_obstacle_synthetic_v2/`（训练曲线、混淆矩阵、`weights/best.pt`）。
- APP 内置模型：`app/src/main/assets/models/radar_yolov8_moving_obstacle_synthetic_v2.tflite`。
- 合成验证集（置信度阈值 45%）：Precision 1.00、Recall 0.65、空场景误报 0%。
- 真实 LD14 采集帧回放：确认告警率 0.9%（v1 为 24.7%）。真实数据没有人工标注，这个数字只说明误报下降，不代表检测精度。
- 真机推理：平均 38.5 ms/帧，LD14 6 Hz 下可实时运行。

### v1（已弃用，保留作对比）

- 训练集 240 张、验证集 60 张；`runs/moving_obstacle_synthetic/`。
- 合成验证指标虽高（Precision 0.973、mAP50 0.994），但因静态点暗、移动点亮的数据偏差，在 APP 实际输入上精确率只有 0.35，空场景误报 60%。v2 就是为修正这个问题而做的。

## 重建数据、训练、导出与评估

```powershell
tools\radar_ai\.venv\Scripts\python.exe tools\radar_ai\generate_synthetic_ld14.py      # dataset_v2：1600 训练 + 320 验证
tools\radar_ai\.venv\Scripts\python.exe tools\radar_ai\train_yolov8_radar.py           # runs/moving_obstacle_synthetic_v2
tools\radar_ai\.venv-export\Scripts\python.exe -c "from ultralytics import YOLO; YOLO(r'tools\radar_ai\runs\moving_obstacle_synthetic_v2\weights\best.pt').export(format='tflite', imgsz=256)"
tools\radar_ai\.venv-export\Scripts\python.exe tools\radar_ai\eval_tflite.py MODEL.tflite
```

- 训练关闭了 HSV 颜色增强（三个通道是时间，不是颜色）和 mosaic（会把传感器移出中心），开启以传感器为中心的旋转与翻转。
- `eval_tflite.py` 按 APP 的方式运行模型：同样的输入归一化、同样的框解码与 NMS（`RadarDetector.kt`），输出精确率、召回率和空场景误报率。
- `dataset_v2` 由固定随机种子生成，可随时重建，因此不纳入版本库。
- 训练从 Ultralytics 官方预训练权重 `yolov8n.pt` 起步。该文件不纳入版本库，首次训练时 Ultralytics 会自动下载；导出 TFLite 时生成的 `calibration_image_sample_data_*.npy` 也是临时文件。

当前 Ultralytics 的 LiteRT 导出只支持 Linux x86 或 macOS。Windows 上的兼容导出环境保存在 `.venv-export`，使用 8.3.228 版导出器。APP 按与训练一致的三帧 RGB 顺序栅格化真实 LD14 点云，推理功能必须由用户在 AI 面板手动开启。
