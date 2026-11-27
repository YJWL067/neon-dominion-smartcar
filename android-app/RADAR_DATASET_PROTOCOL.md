# LD14 Android 数据采集协议

APP 采集 WebSocket 遥测根对象中的 `lidar` 字段，外加一个累计偏航角 `ego_yaw_deg`（由 MPU6050 偏航角速度积分，用于旋转补偿）；不保存 GPS 坐标、电机或车辆控制数据。

主板发送格式：

```json
{
  "lidar": {
    "connected": true,
    "frame_id": 1234,
    "timestamp_ms": 45678,
    "age_ms": 8,
    "speed_dps": 2160,
    "frequency_hz": 6.0,
    "points": [
      [0.0, 1250, 210],
      [0.5, 1242, 208]
    ]
  }
}
```

每个点依次为：

```text
[角度(度), 距离(mm), 置信度(0-255)]
```

采集文件位于 Android 应用专属目录的 `radar-dataset` 文件夹，格式为 UTF-8 JSONL。每行包含一帧真实 LD14 点云。

## 采集行格式（`ld14.pointcloud.v2`）

```json
{
  "schema": "ld14.pointcloud.v2",
  "captured_at_ms": 1763800000000,
  "frame_id": 1234,
  "timestamp_ms": 45678,
  "speed_dps": 2160,
  "frequency_hz": 6.0,
  "ego_yaw_deg": 12.4,
  "points": [[0.0, 1250, 210]]
}
```

- `ego_yaw_deg`：车辆累计转过的偏航角（度，顺时针为正），只有相邻帧之间的差值有意义。推理时较早的帧会先按两帧的差值旋转到最新帧的车头方向；离线训练必须做同样的补偿。
- v1 文件没有该字段，只能当作“车辆静止”处理。

## 转换为训练图像

模型训练前需要把三帧点云转换为俯视栅格图，规则以 `tools/radar_ai/ld14_raster.py` 为准（APP 端 `RadarRaster.kt` 与之逐像素一致，由单元测试保证）。随后为移动目标绘制边界框和类别标签。

