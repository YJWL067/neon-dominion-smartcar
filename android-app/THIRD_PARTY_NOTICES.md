# Third-party notices

## Tabler Icons

Selected status-bar vector paths are adapted from [Tabler Icons](https://github.com/tabler/tabler-icons).

Copyright (c) 2020-2026 Paweł Kuna. Licensed under the MIT License.

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files, to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, subject to inclusion of the copyright and permission notice.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED.

## osmdroid

The navigation map view uses [osmdroid](https://github.com/osmdroid/osmdroid).

Copyright (c) osmdroid contributors. Licensed under the Apache License, Version 2.0.

## 天地图 (Tianditu)

Map tiles are provided by 天地图 · 国家地理信息公共服务平台 (https://www.tianditu.gov.cn)
under its free developer terms. Tile usage requires a developer key and the map
copyright notice shown on the map view.

## Android 与 Kotlin 依赖

以下库按 Apache License 2.0 使用，未做修改：

- AndroidX（Activity、Core、Lifecycle）与 Jetpack Compose / Material 3 — Google
- kotlinx.coroutines — JetBrains
- OkHttp — Square, Inc.
- LiteRT（原 TensorFlow Lite）— Google
- 华为云 OBS Android SDK（esdk-obs-android）— Huawei Technologies

单元测试使用 JUnit 4（Eclipse Public License 1.0），只参与测试，不打包进 APK。

## 雷达 AI 训练工具（tools/radar_ai）

- [Ultralytics YOLOv8](https://github.com/ultralytics/ultralytics)：AGPL-3.0。用于训练和导出模型，从官方预训练权重 `yolov8n.pt` 微调。APP 内置的 `radar_yolov8_moving_obstacle_synthetic_v2.tflite` 由此训练得到，属于 YOLOv8 的衍生模型；若对外分发 APP 或模型，需要遵守 AGPL-3.0（公开对应源码），或另行取得 Ultralytics 商业许可。
- NumPy（BSD-3-Clause）、Pillow（MIT-CMU）：用于合成数据生成和点云栅格化。

训练数据全部由 `generate_synthetic_ld14.py` 合成，或由本项目车辆的 LD14 雷达自行采集，不含第三方数据集。
